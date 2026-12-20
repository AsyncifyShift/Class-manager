package com.example.ui.state

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AttendanceSheetItem
import com.example.data.CacheJson
import com.example.data.CachedAttendanceEntity
import com.example.data.CachedStandardEntity
import com.example.data.CachedStudentEntity
import com.example.data.CachedSubjectEntity
import com.example.data.CachedTestEntity
import com.example.data.ClassRepository
import com.example.data.CloudParentReport
import com.example.data.DEFAULT_CLASS_NAME
import com.example.data.FirestoreSyncManager
import com.example.data.ParentReportStreamEvent
import com.example.data.StandardItem
import com.example.data.StudentItem
import com.example.data.SubjectItem
import com.example.data.TeacherProfileItem
import com.example.data.TestRecordItem
import com.example.data.ThemeMode
import com.example.data.ThemePreferences
import com.example.data.UserRole
import com.example.data.computeParentAccessKey
import com.example.data.formatFeeAmount
import com.example.data.isValidParentPin
import com.example.data.normalizeCustomId
import com.example.data.sanitizeParentPin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class ClassDataSnapshot(
    val profile: TeacherProfileItem? = null,
    val standards: List<StandardItem> = emptyList(),
    val subjects: List<SubjectItem> = emptyList(),
    val students: List<StudentItem> = emptyList(),
    val attendanceSheets: List<AttendanceSheetItem> = emptyList(),
    val tests: List<TestRecordItem> = emptyList(),
    val isLoaded: Boolean = false,
)

class ClassViewModel(
    private val repository: ClassRepository,
    private val themePrefs: ThemePreferences,
    private val syncManager: FirestoreSyncManager? = null,
    private val currentUserId: String = ClassRepository.LOCAL_USER_ID,
) : ViewModel() {

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbar = _snackbar.asSharedFlow()

    private val _selectedStandardId = MutableStateFlow<String?>(null)
    val selectedStandardId: StateFlow<String?> = _selectedStandardId.asStateFlow()

    private val _cloudUserId = MutableStateFlow<String?>(null)
    val cloudUserId: StateFlow<String?> = _cloudUserId.asStateFlow()

    private val _cloudUserEmail = MutableStateFlow<String?>(null)
    val cloudUserEmail: StateFlow<String?> = _cloudUserEmail.asStateFlow()

    private val _cloudSynced = MutableStateFlow(false)
    val cloudSynced: StateFlow<Boolean> = _cloudSynced.asStateFlow()

    private val _isMigrating = MutableStateFlow(false)
    val isMigrating: StateFlow<Boolean> = _isMigrating.asStateFlow()

    private val _lastMigrationSummary = MutableStateFlow<String?>(null)
    val lastMigrationSummary: StateFlow<String?> = _lastMigrationSummary.asStateFlow()

    private val _syncError = MutableStateFlow<String?>(null)
    val syncError: StateFlow<String?> = _syncError.asStateFlow()

    private var listenerJobs: List<Job> = emptyList()
    private var attachJob: Job? = null

    val hasOwnerPin = themePrefs.hasOwnerPin
    val savedRole = themePrefs.savedRole
    val savedParentStudentId = themePrefs.savedParentStudentId

    val dataState: StateFlow<ClassDataSnapshot> = combine(
        repository.observeCachedProfile(currentUserId),
        repository.observeCachedStandards(currentUserId),
        repository.observeCachedSubjects(currentUserId),
        repository.observeCachedStudents(currentUserId),
        repository.observeCachedAttendance(currentUserId),
        repository.observeCachedTests(currentUserId),
    ) { args ->
        @Suppress("UNCHECKED_CAST")
        ClassDataSnapshot(
            profile = args[0] as TeacherProfileItem?,
            standards = args[1] as List<StandardItem>,
            subjects = args[2] as List<SubjectItem>,
            students = args[3] as List<StudentItem>,
            attendanceSheets = args[4] as List<AttendanceSheetItem>,
            tests = args[5] as List<TestRecordItem>,
            isLoaded = true,
        )
    }.catch { error ->
        if (error is CancellationException) throw error
        Log.w(TAG, "Error reading local database", error)
        _snackbar.tryEmit("Unable to load local class data.")
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = ClassDataSnapshot(),
    )

    init {
        viewModelScope.launch {
            val boot = repository.ensureLocalProfile(currentUserId)
            if (boot.isFailure) {
                Log.w(TAG, "Local bootstrap failed", boot.exceptionOrNull())
                emitMessage("Could not prepare local storage.")
            } else {
                repository.ensureStudentCustomIds(currentUserId)
            }
        }
    }

    override fun onCleared() {
        detachCloudUser()
        super.onCleared()
    }

    fun emitMessage(message: String) {
        _snackbar.tryEmit(message)
    }

    fun openStandard(standardId: String?) {
        _selectedStandardId.value = standardId
    }

    // ---- Cloud Sync Lifecycle (Google Sign-In → Firestore) ----

    fun attachCloudUser(
        uid: String,
        email: String?,
        displayName: String?,
    ) {
        val sm = syncManager ?: return
        if (uid.isBlank()) {
            detachCloudUser()
            return
        }
        if (_cloudUserId.value == uid && (listenerJobs.isNotEmpty() || attachJob?.isActive == true)) {
            _cloudUserEmail.value = email
            return
        }
        detachCloudUser()
        _cloudUserId.value = uid
        _cloudUserEmail.value = email
        _isMigrating.value = true
        _syncError.value = null

        attachJob = viewModelScope.launch {
            // Ensure local IDs exist before migrating anything to Firestore.
            repository.ensureLocalProfile(currentUserId)
            repository.ensureStudentCustomIds(currentUserId)

            val boot = sm.bootstrapAndMigrateLocalIfNeeded(
                uid = uid,
                dao = repository.localDao,
                localUserId = currentUserId,
                defaultDisplayName = displayName.orEmpty().ifBlank { "Teacher" },
            )
            if (_cloudUserId.value != uid) return@launch

            if (boot.isSuccess) {
                val migratedStudents = boot.getOrDefault(0)
                _isMigrating.value = false
                _cloudSynced.value = true
                _syncError.value = null
                if (migratedStudents > 0) {
                    emitMessage("Backed up $migratedStudents student${if (migratedStudents == 1) "" else "s"} to Cloud ✔")
                }
                listenerJobs = sm.startListeners(
                    uid = uid,
                    scope = viewModelScope,
                    dao = repository.localDao,
                    localUserId = currentUserId,
                    onError = { err ->
                        _syncError.value = err
                    },
                )
            } else {
                _isMigrating.value = false
                _cloudSynced.value = false
                val msg = boot.exceptionOrNull()?.localizedMessage ?: "Check internet connection"
                _syncError.value = "Cloud sync paused: $msg"
                Log.w(TAG, "Cloud bootstrap failed", boot.exceptionOrNull())
            }
        }
    }

    fun detachCloudUser() {
        attachJob?.cancel()
        attachJob = null
        listenerJobs.forEach { it.cancel() }
        listenerJobs = emptyList()
        _cloudUserId.value = null
        _cloudUserEmail.value = null
        _cloudSynced.value = false
        _isMigrating.value = false
        _syncError.value = null
    }

    fun migrateLocalDataToCloud() {
        syncAllNow(isExplicitMigration = true)
    }

    fun syncAllNow(isExplicitMigration: Boolean = false) {
        val uid = _cloudUserId.value
        val sm = syncManager
        if (uid == null || sm == null) {
            emitMessage("Sign in with Google first to migrate & sync data to Cloud.")
            return
        }
        viewModelScope.launch {
            _isMigrating.value = true
            _syncError.value = null
            try {
                val dao = repository.localDao
                repository.ensureStudentCustomIds(currentUserId)
                dao.getProfile(currentUserId)?.let { sm.pushProfile(uid, it) }
                val standards = dao.getAllStandards(currentUserId)
                val subjects = dao.getAllSubjects(currentUserId)
                val students = dao.getAllStudents(currentUserId)
                val sheets = dao.getAllAttendance(currentUserId)
                val tests = dao.getAllTests(currentUserId)
                standards.forEach { sm.pushStandard(uid, it) }
                subjects.forEach { sm.pushSubject(uid, it) }
                students.forEach { sm.pushStudent(uid, it) }
                sheets.forEach { sm.pushAttendance(uid, it) }
                tests.forEach { sm.pushTest(uid, it) }
                val schoolName = dao.getProfile(currentUserId)?.schoolName?.ifBlank { DEFAULT_CLASS_NAME }
                    ?: DEFAULT_CLASS_NAME
                sm.syncAllParentReports(
                    uid = uid,
                    schoolName = schoolName,
                    standards = standards.map { it.toDomain() },
                    subjects = subjects.map { it.toDomain() },
                    students = students.map { it.toDomain() },
                    sheets = sheets.map { it.toDomain() },
                    tests = tests.map { it.toDomain() },
                )
                _cloudSynced.value = true
                if (listenerJobs.isEmpty()) {
                    listenerJobs = sm.startListeners(
                        uid = uid,
                        scope = viewModelScope,
                        dao = dao,
                        localUserId = currentUserId,
                        onError = { _syncError.value = it },
                    )
                }
                val summary = if (isExplicitMigration) {
                    "Migrated ${standards.size} class${if (standards.size == 1) "" else "es"}, ${students.size} student${if (students.size == 1) "" else "s"}, ${sheets.size} attendance & ${tests.size} test${if (tests.size == 1) "" else "s"} to Cloud ✔"
                } else {
                    "Synced ${students.size} student${if (students.size == 1) "" else "s"} to Cloud ✔"
                }
                _lastMigrationSummary.value = summary
                emitMessage(summary)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _syncError.value = "Sync failed: ${e.localizedMessage ?: "Offline"}"
                emitMessage("Cloud sync failed. Changes remain saved on this phone.")
            } finally {
                _isMigrating.value = false
            }
        }
    }

    suspend fun fetchCloudParentReport(rawCustomId: String, rawPin: String): Result<CloudParentReport?> {
        val sm = syncManager ?: return Result.failure(IllegalStateException("Cloud sync unavailable."))
        return sm.fetchParentReport(rawCustomId, rawPin)
    }

    fun observeCloudParentReport(rawCustomId: String, rawPin: String): Flow<ParentReportStreamEvent> {
        val sm = syncManager ?: return flow {
            emit(ParentReportStreamEvent.Error("Cloud sync unavailable.", isOffline = true))
        }
        return sm.observeParentReport(rawCustomId, rawPin)
    }

    // ---- Role Session & Owner PIN ----

    suspend fun verifyOwnerPin(pin: String): Boolean = themePrefs.verifyOwnerPin(pin)

    fun setOwnerPin(pin: String?, onDone: (Boolean) -> Unit = {}) {
        val clean = pin?.trim().orEmpty()
        if (clean.isNotEmpty() && (clean.length < 4 || clean.length > 6 || !clean.all { it.isDigit() })) {
            emitMessage("PIN must be 4 to 6 digits.")
            onDone(false)
            return
        }
        viewModelScope.launch {
            themePrefs.setOwnerPin(clean.ifEmpty { null })
            emitMessage(if (clean.isEmpty()) "Owner PIN removed" else "Owner PIN saved ✔")
            onDone(true)
        }
    }

    fun saveSession(role: UserRole, parentStudentId: String? = null) {
        viewModelScope.launch {
            themePrefs.setSession(role, parentStudentId)
        }
    }

    fun findStudentByCustomIdAndPin(rawId: String, rawPin: String): StudentItem? {
        val target = normalizeCustomId(rawId)
        val cleanPin = sanitizeParentPin(rawPin)
        if (target.isEmpty() || !isValidParentPin(cleanPin)) return null
        return dataState.value.students.firstOrNull {
            normalizeCustomId(it.customId) == target &&
                sanitizeParentPin(it.parentPin) == cleanPin
        }
    }

    // ---- Theme & Profile ----

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            themePrefs.setThemeMode(mode)
            val profile = dataState.value.profile
            if (profile != null) {
                val res = repository.updateProfile(profile.displayName, profile.schoolName, mode, currentUserId)
                if (res.isSuccess) pushCurrentProfileToCloud()
            }
        }
    }

    fun updateProfile(
        displayName: String,
        schoolName: String,
        themeMode: ThemeMode,
        onDone: (Boolean) -> Unit = {},
    ) {
        val trimmed = displayName.trim()
        if (trimmed.isEmpty()) {
            emitMessage("Please enter your name.")
            onDone(false)
            return
        }
        val cleanSchool = schoolName.trim().ifEmpty { DEFAULT_CLASS_NAME }
        viewModelScope.launch {
            themePrefs.setThemeMode(themeMode)
            val res = repository.updateProfile(trimmed, cleanSchool, themeMode, currentUserId)
            if (res.isSuccess) {
                launchCloud { uid, sm ->
                    val dao = repository.localDao
                    dao.getProfile(currentUserId)?.let { sm.pushProfile(uid, it) }
                    sm.syncAllParentReports(
                        uid = uid,
                        schoolName = cleanSchool,
                        standards = dao.getAllStandards(currentUserId).map { it.toDomain() },
                        subjects = dao.getAllSubjects(currentUserId).map { it.toDomain() },
                        students = dao.getAllStudents(currentUserId).map { it.toDomain() },
                        sheets = dao.getAllAttendance(currentUserId).map { it.toDomain() },
                        tests = dao.getAllTests(currentUserId).map { it.toDomain() },
                    )
                }
                emitMessage("Profile saved ✔")
                onDone(true)
            } else {
                emitMessage(res.exceptionOrNull()?.localizedMessage ?: "Could not save profile.")
                onDone(false)
            }
        }
    }

    // ---- Standards ----

    fun addStandard(name: String, onResult: (Boolean) -> Unit = {}) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            emitMessage("Standard name cannot be empty.")
            onResult(false)
            return
        }
        if (dataState.value.standards.any { it.name.equals(trimmed, ignoreCase = true) }) {
            emitMessage("\"$trimmed\" already exists.")
            onResult(false)
            return
        }
        viewModelScope.launch {
            val res = repository.addStandard(trimmed, currentUserId)
            val newId = res.getOrNull()
            if (newId != null) {
                launchCloud { uid, sm ->
                    repository.localDao.getStandardById(currentUserId, newId)?.let { sm.pushStandard(uid, it) }
                }
                emitMessage("Added $trimmed")
                onResult(true)
            } else {
                emitMessage(res.exceptionOrNull()?.localizedMessage ?: "Failed to add standard.")
                onResult(false)
            }
        }
    }

    fun renameStandard(standardId: String, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            emitMessage("Standard name cannot be empty.")
            return
        }
        viewModelScope.launch {
            val res = repository.renameStandard(standardId, trimmed, currentUserId)
            if (res.isSuccess) {
                launchCloud { uid, sm ->
                    repository.localDao.getStandardById(currentUserId, standardId)?.let { sm.pushStandard(uid, it) }
                    syncStandardParentReports(uid, sm, standardId)
                }
                emitMessage("Renamed to $trimmed")
            } else {
                emitMessage("Rename failed: ${res.exceptionOrNull()?.localizedMessage}")
            }
        }
    }

    fun deleteStandard(standardId: String) {
        val snapshot = dataState.value
        if (_selectedStandardId.value == standardId) {
            _selectedStandardId.value = null
        }
        val stdSubjects = snapshot.subjects.filter { it.standardId == standardId }
        val stdStudents = snapshot.students.filter { it.standardId == standardId }
        val stdSheets = snapshot.attendanceSheets.filter { it.standardId == standardId }
        val stdTests = snapshot.tests.filter { it.standardId == standardId }
        viewModelScope.launch {
            val res = repository.deleteStandard(
                standardId = standardId,
                subjects = snapshot.subjects,
                students = snapshot.students,
                sheets = snapshot.attendanceSheets,
                tests = snapshot.tests,
                userId = currentUserId,
            )
            if (res.isSuccess) {
                launchCloud { uid, sm ->
                    sm.deleteStandard(uid, standardId)
                    stdSubjects.forEach { sm.deleteSubject(uid, it.id) }
                    stdStudents.forEach { stu ->
                        sm.deleteStudent(uid, stu.id)
                        if (stu.customId.isNotBlank() && isValidParentPin(stu.parentPin)) {
                            sm.deleteParentReport(stu.customId, stu.parentPin)
                        }
                    }
                    stdSheets.forEach { sm.deleteAttendance(uid, it.id) }
                    stdTests.forEach { sm.deleteTest(uid, it.id) }
                }
                emitMessage("Standard deleted")
            } else {
                emitMessage("Delete failed: ${res.exceptionOrNull()?.localizedMessage}")
            }
        }
    }

    // ---- Subjects ----

    fun addSubject(
        standardId: String,
        name: String,
        maxMarks: Int,
        assignedStudentIds: List<String>,
    ) {
        val existing = dataState.value.subjects.filter { it.standardId == standardId }
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            emitMessage("Subject name cannot be empty.")
            return
        }
        if (existing.any { it.name.equals(trimmed, ignoreCase = true) }) {
            emitMessage("Subject \"$trimmed\" already exists in this class.")
            return
        }
        val students = dataState.value.students.filter { it.standardId == standardId }
        viewModelScope.launch {
            val res = repository.addSubject(
                standardId = standardId,
                name = trimmed,
                maxMarks = maxMarks.coerceIn(1, 10000),
                sortOrder = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1,
                assignedStudentIds = assignedStudentIds,
                allStudentsInStandard = students,
                userId = currentUserId,
            )
            if (res.isSuccess) {
                pushStandardStructureToCloud(standardId)
                emitMessage("Added subject $trimmed")
            } else {
                emitMessage("Failed to add subject")
            }
        }
    }

    fun updateSubjectAndEnrollment(
        subject: SubjectItem,
        newName: String,
        newMaxMarks: Int,
        assignedStudentIds: Set<String>,
    ) {
        val students = dataState.value.students.filter { it.standardId == subject.standardId }
        viewModelScope.launch {
            val res = repository.updateSubjectAndEnrollment(
                subject = subject,
                newName = newName,
                newMaxMarks = newMaxMarks.coerceIn(1, 10000),
                assignedStudentIds = assignedStudentIds,
                allStudentsInStandard = students,
                userId = currentUserId,
            )
            if (res.isSuccess) {
                pushStandardStructureToCloud(subject.standardId)
                emitMessage("Updated ${newName.trim()}")
            } else {
                emitMessage("Update failed")
            }
        }
    }

    fun deleteSubject(subject: SubjectItem) {
        val students = dataState.value.students.filter { it.standardId == subject.standardId }
        viewModelScope.launch {
            val res = repository.deleteSubject(subject, students, currentUserId)
            if (res.isSuccess) {
                launchCloud { uid, sm ->
                    sm.deleteSubject(uid, subject.id)
                    pushStandardStudentsAndReports(uid, sm, subject.standardId)
                }
                emitMessage("Deleted ${subject.name}")
            } else {
                emitMessage("Delete failed")
            }
        }
    }

    // ---- Students ----

    fun addStudent(
        standardId: String,
        name: String,
        subjectIds: List<String>,
        parentPhone: String = "",
        totalFees: Double = 0.0,
        paidFees: Double = 0.0,
        feeDueDate: String = "",
        customId: String = "",
        parentPin: String = "",
        teacherRemarks: String = "",
        onError: (String?) -> Unit = {},
    ) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) {
            onError("Student name cannot be empty.")
            return
        }
        val existing = dataState.value.students.filter { it.standardId == standardId }
        if (existing.any { it.name.equals(trimmed, ignoreCase = true) }) {
            onError("\"$trimmed\" is already in this standard.")
            return
        }
        val normId = normalizeCustomId(customId)
        if (normId.isNotBlank() && dataState.value.students.any { normalizeCustomId(it.customId) == normId }) {
            onError("Student ID \"$normId\" is already used.")
            return
        }
        val cleanPin = sanitizeParentPin(parentPin)
        if (cleanPin.isNotBlank() && !isValidParentPin(cleanPin)) {
            onError("Parent Access PIN must be 4 to 6 digits.")
            return
        }
        onError(null)
        val nextRoll = (existing.maxOfOrNull { it.rollOrder } ?: 0) + 1
        viewModelScope.launch {
            val res = repository.addStudent(
                standardId = standardId,
                name = trimmed,
                subjectIds = subjectIds,
                rollOrder = nextRoll,
                parentPhone = parentPhone,
                totalFees = totalFees,
                paidFees = paidFees,
                feeDueDate = feeDueDate,
                customId = normId,
                parentPin = cleanPin,
                teacherRemarks = teacherRemarks,
                userId = currentUserId,
            )
            val assignedId = res.getOrNull()
            if (assignedId != null) {
                launchCloud { uid, sm ->
                    val entity = repository.localDao.getAllStudents(currentUserId)
                        .firstOrNull { normalizeCustomId(it.customId) == normalizeCustomId(assignedId) }
                    if (entity != null) {
                        sm.pushStudent(uid, entity)
                        syncSingleParentReport(uid, sm, entity)
                    }
                }
                emitMessage("Added $trimmed • ID: $assignedId")
            } else {
                emitMessage("Could not add student: ${res.exceptionOrNull()?.localizedMessage}")
            }
        }
    }

    fun bulkAddStudents(standardId: String, rawText: String, defaultSubjectIds: List<String>) {
        val existing = dataState.value.students.filter { it.standardId == standardId }
        val existingNames = existing.map { it.name }.toSet()
        val stdName = dataState.value.standards.firstOrNull { it.id == standardId }?.name.orEmpty()
        val nextRoll = (existing.maxOfOrNull { it.rollOrder } ?: 0) + 1
        viewModelScope.launch {
            val res = repository.bulkAddStudents(
                standardId = standardId,
                rawLines = rawText,
                existingNames = existingNames,
                defaultSubjectIds = defaultSubjectIds,
                startingRollOrder = nextRoll,
                standardName = stdName,
                userId = currentUserId,
            )
            val result = res.getOrNull()
            if (result != null) {
                if (result.added > 0) {
                    launchCloud { uid, sm ->
                        pushStandardStudentsAndReports(uid, sm, standardId)
                    }
                }
                val msg = buildString {
                    append("Added ${result.added} student${if (result.added == 1) "" else "s"}")
                    if (result.skippedDuplicates > 0) {
                        append(" • Skipped ${result.skippedDuplicates} duplicate${if (result.skippedDuplicates == 1) "" else "s"}")
                    }
                }
                emitMessage(msg)
            } else {
                emitMessage("Bulk add failed: ${res.exceptionOrNull()?.localizedMessage}")
            }
        }
    }

    fun updateStudent(
        student: StudentItem,
        newName: String,
        subjectIds: List<String>,
        parentPhone: String,
        totalFees: Double,
        paidFees: Double,
        feeDueDate: String,
        customId: String = student.customId,
        parentPin: String = student.parentPin,
        teacherRemarks: String = student.teacherRemarks,
        onError: (String?) -> Unit = {},
    ) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            onError("Student name cannot be empty.")
            return
        }
        val conflict = dataState.value.students.any {
            it.standardId == student.standardId &&
                it.id != student.id &&
                it.name.equals(trimmed, ignoreCase = true)
        }
        if (conflict) {
            onError("\"$trimmed\" already exists in this standard.")
            return
        }
        val normId = normalizeCustomId(customId)
        if (normId.isNotBlank() && dataState.value.students.any {
                it.id != student.id && normalizeCustomId(it.customId) == normId
            }
        ) {
            onError("Student ID \"$normId\" is already used by another student.")
            return
        }
        val cleanPin = sanitizeParentPin(parentPin)
        if (cleanPin.isNotBlank() && !isValidParentPin(cleanPin)) {
            onError("Parent Access PIN must be 4 to 6 digits.")
            return
        }
        val oldAccessKey = computeParentAccessKey(student.customId, student.parentPin)
        onError(null)
        viewModelScope.launch {
            val res = repository.updateStudent(
                studentId = student.id,
                newName = trimmed,
                subjectIds = subjectIds,
                parentPhone = parentPhone,
                totalFees = totalFees,
                paidFees = paidFees,
                feeDueDate = feeDueDate,
                customId = normId,
                parentPin = cleanPin,
                teacherRemarks = teacherRemarks,
                userId = currentUserId,
            )
            if (res.isSuccess) {
                launchCloud { uid, sm ->
                    val updated = repository.localDao.getStudentById(currentUserId, student.id)
                    if (updated != null) {
                        val newAccessKey = computeParentAccessKey(updated.customId, updated.parentPin)
                        if (oldAccessKey.isNotBlank() && oldAccessKey != newAccessKey) {
                            sm.deleteParentReportByKey(oldAccessKey)
                        }
                        sm.pushStudent(uid, updated)
                        syncSingleParentReport(uid, sm, updated)
                    }
                }
                emitMessage("Updated $trimmed")
            } else {
                emitMessage("Update failed: ${res.exceptionOrNull()?.localizedMessage}")
            }
        }
    }

    fun updateStudentFees(
        student: StudentItem,
        parentPhone: String,
        totalFees: Double,
        paidFees: Double,
        feeDueDate: String,
    ) {
        viewModelScope.launch {
            val res = repository.updateStudentFees(
                studentId = student.id,
                parentPhone = parentPhone,
                totalFees = totalFees,
                paidFees = paidFees,
                feeDueDate = feeDueDate,
                userId = currentUserId,
            )
            if (res.isSuccess) {
                pushStudentAndReportToCloud(student.id)
                emitMessage("Saved fees for ${student.name}")
            } else {
                emitMessage("Could not save fee details.")
            }
        }
    }

    fun addStudentFeePayment(
        student: StudentItem,
        amount: Double,
        feeDueDate: String? = null,
    ) {
        if (amount <= 0.0) {
            emitMessage("Enter a payment amount greater than 0.")
            return
        }
        viewModelScope.launch {
            val res = repository.addStudentFeePayment(
                studentId = student.id,
                amount = amount,
                feeDueDate = feeDueDate,
                userId = currentUserId,
            )
            val updatedPaid = res.getOrNull()
            if (updatedPaid != null) {
                pushStudentAndReportToCloud(student.id)
                emitMessage("Added ${formatFeeAmount(amount)} payment for ${student.name}")
            } else {
                emitMessage("Could not add fee payment.")
            }
        }
    }

    fun bulkSetStandardFees(
        standardId: String,
        totalFees: Double,
        feeDueDate: String,
        onlyUnset: Boolean = false,
    ) {
        val students = dataState.value.students.filter { it.standardId == standardId }
        viewModelScope.launch {
            val res = repository.bulkSetStandardFees(
                students = students,
                totalFees = totalFees,
                feeDueDate = feeDueDate,
                onlyUnset = onlyUnset,
                userId = currentUserId,
            )
            val count = res.getOrNull()
            if (count != null) {
                if (count > 0) {
                    launchCloud { uid, sm -> pushStandardStudentsAndReports(uid, sm, standardId) }
                }
                emitMessage(
                    if (count == 0) "All students already have fees set"
                    else "Updated fees for $count student${if (count == 1) "" else "s"}"
                )
            } else {
                emitMessage("Could not update fees")
            }
        }
    }

    fun deleteStudent(student: StudentItem) {
        val snapshot = dataState.value
        val sheets = snapshot.attendanceSheets.filter { it.standardId == student.standardId }
        val tests = snapshot.tests.filter { it.standardId == student.standardId }
        val affectedSheetIds = sheets.filter { it.records.containsKey(student.id) }.map { it.id }
        val suffix = "__${student.id}"
        val affectedTestIds = tests.filter { t -> t.marks.keys.any { it.endsWith(suffix) } }.map { it.id }
        viewModelScope.launch {
            val res = repository.deleteStudentCascade(student, sheets, tests, currentUserId)
            if (res.isSuccess) {
                launchCloud { uid, sm ->
                    sm.deleteStudent(uid, student.id)
                    if (student.customId.isNotBlank() && isValidParentPin(student.parentPin)) {
                        sm.deleteParentReport(student.customId, student.parentPin)
                    }
                    val dao = repository.localDao
                    affectedSheetIds.forEach { sid -> dao.getAttendanceById(currentUserId, sid)?.let { sm.pushAttendance(uid, it) } }
                    affectedTestIds.forEach { tid -> dao.getTestById(currentUserId, tid)?.let { sm.pushTest(uid, it) } }
                }
                emitMessage("Removed ${student.name}")
            } else {
                emitMessage("Remove failed")
            }
        }
    }

    // ---- Attendance ----

    fun createAttendanceSheet(
        standardId: String,
        title: String,
        subjectName: String,
        date: String,
        onCreated: (String) -> Unit = {},
    ) {
        viewModelScope.launch {
            val res = repository.createAttendanceSheet(standardId, title, subjectName, date, currentUserId)
            val id = res.getOrNull()
            if (id != null) {
                launchCloud { uid, sm ->
                    repository.localDao.getAttendanceById(currentUserId, id)?.let { sm.pushAttendance(uid, it) }
                    syncStandardParentReports(uid, sm, standardId)
                }
                emitMessage("Created attendance sheet")
                onCreated(id)
            } else {
                emitMessage("Could not create sheet")
            }
        }
    }

    fun saveAttendanceSheet(sheet: AttendanceSheetItem) {
        viewModelScope.launch {
            val res = repository.updateAttendanceSheet(sheet, currentUserId)
            if (res.isSuccess) {
                launchCloud { uid, sm ->
                    repository.localDao.getAttendanceById(currentUserId, sheet.id)?.let { sm.pushAttendance(uid, it) }
                    syncStandardParentReports(uid, sm, sheet.standardId)
                }
            } else {
                emitMessage("Could not save attendance: ${res.exceptionOrNull()?.localizedMessage}")
            }
        }
    }

    fun deleteAttendanceSheet(sheetId: String) {
        val standardId = dataState.value.attendanceSheets.firstOrNull { it.id == sheetId }?.standardId
        viewModelScope.launch {
            val res = repository.deleteAttendanceSheet(sheetId, currentUserId)
            if (res.isSuccess) {
                launchCloud { uid, sm ->
                    sm.deleteAttendance(uid, sheetId)
                    if (standardId != null) syncStandardParentReports(uid, sm, standardId)
                }
                emitMessage("Attendance sheet deleted")
            } else {
                emitMessage("Delete failed")
            }
        }
    }

    // ---- Marks Tests ----

    fun createTestRecord(
        standardId: String,
        className: String,
        testName: String,
        date: String,
        onCreated: (String) -> Unit = {},
    ) {
        val subjects = dataState.value.subjects.filter { it.standardId == standardId }
        viewModelScope.launch {
            val res = repository.createTestRecord(standardId, className, testName, date, subjects, currentUserId)
            val id = res.getOrNull()
            if (id != null) {
                launchCloud { uid, sm ->
                    repository.localDao.getTestById(currentUserId, id)?.let { sm.pushTest(uid, it) }
                }
                emitMessage("Created \"$testName\"")
                onCreated(id)
            } else {
                emitMessage("Could not create test")
            }
        }
    }

    fun saveTestRecord(test: TestRecordItem) {
        viewModelScope.launch {
            val res = repository.updateTestRecord(test, currentUserId)
            if (res.isSuccess) {
                launchCloud { uid, sm ->
                    repository.localDao.getTestById(currentUserId, test.id)?.let { sm.pushTest(uid, it) }
                    syncStandardParentReports(uid, sm, test.standardId)
                }
            } else {
                emitMessage("Could not save marks: ${res.exceptionOrNull()?.localizedMessage}")
            }
        }
    }

    fun deleteTestRecord(testId: String) {
        val standardId = dataState.value.tests.firstOrNull { it.id == testId }?.standardId
        viewModelScope.launch {
            val res = repository.deleteTestRecord(testId, currentUserId)
            if (res.isSuccess) {
                launchCloud { uid, sm ->
                    sm.deleteTest(uid, testId)
                    if (standardId != null) syncStandardParentReports(uid, sm, standardId)
                }
                emitMessage("Test deleted")
            } else {
                emitMessage("Delete failed")
            }
        }
    }

    // ---- Backup & Restore ----

    fun buildBackupJson(standardId: String? = null): String {
        val s = dataState.value
        return repository.buildBackupJson(
            profile = s.profile,
            standards = s.standards,
            subjects = s.subjects,
            students = s.students,
            sheets = s.attendanceSheets,
            tests = s.tests,
            standardId = standardId,
        )
    }

    fun importBackupJson(json: String) {
        viewModelScope.launch {
            val res = repository.importBackupJson(json, currentUserId)
            if (res.isSuccess && _cloudUserId.value != null) {
                syncAllNow()
            }
            emitMessage(res.getOrElse { "Import failed: ${it.localizedMessage}" })
        }
    }

    fun eraseAllLocalData(onComplete: (Boolean) -> Unit = {}) {
        val oldSnapshot = dataState.value
        _selectedStandardId.value = null
        viewModelScope.launch {
            val res = repository.deleteAllUserData(currentUserId)
            if (res.isSuccess) {
                launchCloud { uid, sm ->
                    oldSnapshot.standards.forEach { sm.deleteStandard(uid, it.id) }
                    oldSnapshot.subjects.forEach { sm.deleteSubject(uid, it.id) }
                    oldSnapshot.students.forEach { stu ->
                        sm.deleteStudent(uid, stu.id)
                        if (stu.customId.isNotBlank() && isValidParentPin(stu.parentPin)) {
                            sm.deleteParentReport(stu.customId, stu.parentPin)
                        }
                    }
                    oldSnapshot.attendanceSheets.forEach { sm.deleteAttendance(uid, it.id) }
                    oldSnapshot.tests.forEach { sm.deleteTest(uid, it.id) }
                    repository.localDao.getProfile(currentUserId)?.let { sm.pushProfile(uid, it) }
                }
                emitMessage(
                    if (_cloudUserId.value != null) "All cloud and local data erased"
                    else "All local data erased"
                )
                onComplete(true)
            } else {
                emitMessage("Could not erase data: ${res.exceptionOrNull()?.localizedMessage}")
                onComplete(false)
            }
        }
    }

    // ---- Internal Cloud Sync Helpers ----

    private fun launchCloud(block: suspend (uid: String, sm: FirestoreSyncManager) -> Unit) {
        val uid = _cloudUserId.value ?: return
        val sm = syncManager ?: return
        viewModelScope.launch {
            try {
                block(uid, sm)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Background cloud push failed", e)
            }
        }
    }

    private fun pushCurrentProfileToCloud() {
        launchCloud { uid, sm ->
            repository.localDao.getProfile(currentUserId)?.let { sm.pushProfile(uid, it) }
        }
    }

    private fun pushStudentAndReportToCloud(studentId: String) {
        launchCloud { uid, sm ->
            val entity = repository.localDao.getStudentById(currentUserId, studentId) ?: return@launchCloud
            sm.pushStudent(uid, entity)
            syncSingleParentReport(uid, sm, entity)
        }
    }

    private fun pushStandardStructureToCloud(standardId: String) {
        launchCloud { uid, sm ->
            val dao = repository.localDao
            dao.getAllSubjects(currentUserId).filter { it.standardId == standardId }.forEach { sm.pushSubject(uid, it) }
            pushStandardStudentsAndReports(uid, sm, standardId)
        }
    }

    private suspend fun pushStandardStudentsAndReports(uid: String, sm: FirestoreSyncManager, standardId: String) {
        val dao = repository.localDao
        val students = dao.getAllStudents(currentUserId).filter { it.standardId == standardId }
        students.forEach { sm.pushStudent(uid, it) }
        syncStandardParentReports(uid, sm, standardId)
    }

    private suspend fun syncSingleParentReport(uid: String, sm: FirestoreSyncManager, student: CachedStudentEntity) {
        if (student.customId.isBlank() || !isValidParentPin(student.parentPin)) return
        val dao = repository.localDao
        val schoolName = dao.getProfile(currentUserId)?.schoolName?.ifBlank { DEFAULT_CLASS_NAME } ?: DEFAULT_CLASS_NAME
        val stdName = dao.getStandardById(currentUserId, student.standardId)?.name.orEmpty()
        val subjects = dao.getAllSubjects(currentUserId).filter { it.standardId == student.standardId }.map { it.toDomain() }
        val sheets = dao.getAllAttendance(currentUserId).filter { it.standardId == student.standardId }.map { it.toDomain() }
        val tests = dao.getAllTests(currentUserId).filter { it.standardId == student.standardId }.map { it.toDomain() }
        sm.syncParentReport(uid, schoolName, stdName, student.toDomain(), subjects, sheets, tests)
    }

    private suspend fun syncStandardParentReports(uid: String, sm: FirestoreSyncManager, standardId: String) {
        val dao = repository.localDao
        val std = dao.getStandardById(currentUserId, standardId) ?: return
        val schoolName = dao.getProfile(currentUserId)?.schoolName?.ifBlank { DEFAULT_CLASS_NAME } ?: DEFAULT_CLASS_NAME
        val subjects = dao.getAllSubjects(currentUserId).filter { it.standardId == standardId }.map { it.toDomain() }
        val students = dao.getAllStudents(currentUserId).filter { it.standardId == standardId }.map { it.toDomain() }
        val sheets = dao.getAllAttendance(currentUserId).filter { it.standardId == standardId }.map { it.toDomain() }
        val tests = dao.getAllTests(currentUserId).filter { it.standardId == standardId }.map { it.toDomain() }
        sm.syncAllParentReports(uid, schoolName, listOf(std.toDomain()), subjects, students, sheets, tests)
    }

    private fun CachedStandardEntity.toDomain() = StandardItem(id, name, createdAtMillis, updatedAtMillis)
    private fun CachedSubjectEntity.toDomain() = SubjectItem(id, standardId, name, maxMarks, sortOrder)
    private fun CachedStudentEntity.toDomain() = StudentItem(
        id = id,
        standardId = standardId,
        name = name,
        subjectIds = CacheJson.decodeStringList(subjectIdsJson),
        rollOrder = rollOrder,
        parentPhone = parentPhone,
        totalFees = totalFees,
        paidFees = paidFees,
        feeDueDate = feeDueDate,
        customId = customId,
        parentPin = parentPin,
        teacherRemarks = teacherRemarks,
    )
    private fun CachedAttendanceEntity.toDomain() = AttendanceSheetItem(
        id = id,
        standardId = standardId,
        title = title,
        subjectName = subjectName,
        date = date,
        records = CacheJson.decodeStringMap(recordsJson),
        updatedAtMillis = updatedAtMillis,
    )
    private fun CachedTestEntity.toDomain() = TestRecordItem(
        id = id,
        standardId = standardId,
        className = className,
        testName = testName,
        date = date,
        subjectMaxMarks = CacheJson.decodeIntMap(subjectMaxMarksJson),
        marks = CacheJson.decodeStringMap(marksJson),
        updatedAtMillis = updatedAtMillis,
    )

    private companion object {
        const val TAG = "ClassViewModel"
    }
}
