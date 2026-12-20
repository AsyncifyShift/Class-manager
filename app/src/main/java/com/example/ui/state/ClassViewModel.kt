package com.example.ui.state

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AttendanceSheetItem
import com.example.data.ClassRepository
import com.example.data.StandardItem
import com.example.data.StudentItem
import com.example.data.SubjectItem
import com.example.data.TeacherProfileItem
import com.example.data.TestRecordItem
import com.example.data.ThemeMode
import com.example.data.ThemePreferences
import com.example.data.UserRole
import com.example.data.normalizeCustomId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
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
    private val currentUserId: String = ClassRepository.LOCAL_USER_ID,
) : ViewModel() {

    private val _snackbar = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbar = _snackbar.asSharedFlow()

    private val _selectedStandardId = MutableStateFlow<String?>(null)
    val selectedStandardId: StateFlow<String?> = _selectedStandardId.asStateFlow()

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

    fun emitMessage(message: String) {
        _snackbar.tryEmit(message)
    }

    fun openStandard(standardId: String?) {
        _selectedStandardId.value = standardId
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

    fun findStudentByCustomId(rawId: String): StudentItem? {
        val target = normalizeCustomId(rawId)
        if (target.isEmpty()) return null
        return dataState.value.students.firstOrNull {
            normalizeCustomId(it.customId) == target
        }
    }

    // ---- Theme & Profile ----

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            themePrefs.setThemeMode(mode)
            val profile = dataState.value.profile
            if (profile != null) {
                repository.updateProfile(profile.displayName, profile.schoolName, mode, currentUserId)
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
        viewModelScope.launch {
            themePrefs.setThemeMode(themeMode)
            val res = repository.updateProfile(trimmed, schoolName, themeMode, currentUserId)
            if (res.isSuccess) {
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
            if (res.isSuccess) {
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
            emitMessage(if (res.isSuccess) "Renamed to $trimmed" else "Rename failed: ${res.exceptionOrNull()?.localizedMessage}")
        }
    }

    fun deleteStandard(standardId: String) {
        val snapshot = dataState.value
        if (_selectedStandardId.value == standardId) {
            _selectedStandardId.value = null
        }
        viewModelScope.launch {
            val res = repository.deleteStandard(
                standardId = standardId,
                subjects = snapshot.subjects,
                students = snapshot.students,
                sheets = snapshot.attendanceSheets,
                tests = snapshot.tests,
                userId = currentUserId,
            )
            emitMessage(if (res.isSuccess) "Standard deleted" else "Delete failed: ${res.exceptionOrNull()?.localizedMessage}")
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
            emitMessage(if (res.isSuccess) "Added subject $trimmed" else "Failed to add subject")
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
            emitMessage(if (res.isSuccess) "Updated ${newName.trim()}" else "Update failed")
        }
    }

    fun deleteSubject(subject: SubjectItem) {
        val students = dataState.value.students.filter { it.standardId == subject.standardId }
        viewModelScope.launch {
            val res = repository.deleteSubject(subject, students, currentUserId)
            emitMessage(if (res.isSuccess) "Deleted ${subject.name}" else "Delete failed")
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
                userId = currentUserId,
            )
            val assignedId = res.getOrNull()
            if (assignedId != null) emitMessage("Added $trimmed • ID: $assignedId")
            else emitMessage("Could not add student: ${res.exceptionOrNull()?.localizedMessage}")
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
                userId = currentUserId,
            )
            emitMessage(if (res.isSuccess) "Updated $trimmed" else "Update failed: ${res.exceptionOrNull()?.localizedMessage}")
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
                val formatted = com.example.data.formatFeeAmount(amount)
                emitMessage("Added $formatted payment for ${student.name}")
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
        viewModelScope.launch {
            val res = repository.deleteStudentCascade(student, sheets, tests, currentUserId)
            emitMessage(if (res.isSuccess) "Removed ${student.name}" else "Remove failed")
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
            if (res.isFailure) {
                emitMessage("Could not save attendance: ${res.exceptionOrNull()?.localizedMessage}")
            }
        }
    }

    fun deleteAttendanceSheet(sheetId: String) {
        viewModelScope.launch {
            val res = repository.deleteAttendanceSheet(sheetId, currentUserId)
            emitMessage(if (res.isSuccess) "Attendance sheet deleted" else "Delete failed")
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
            if (res.isFailure) {
                emitMessage("Could not save marks: ${res.exceptionOrNull()?.localizedMessage}")
            }
        }
    }

    fun deleteTestRecord(testId: String) {
        viewModelScope.launch {
            val res = repository.deleteTestRecord(testId, currentUserId)
            emitMessage(if (res.isSuccess) "Test deleted" else "Delete failed")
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
            emitMessage(res.getOrElse { "Import failed: ${it.localizedMessage}" })
        }
    }

    fun eraseAllLocalData(onComplete: (Boolean) -> Unit = {}) {
        _selectedStandardId.value = null
        viewModelScope.launch {
            val res = repository.deleteAllUserData(currentUserId)
            if (res.isSuccess) {
                emitMessage("All local data erased")
                onComplete(true)
            } else {
                emitMessage("Could not erase data: ${res.exceptionOrNull()?.localizedMessage}")
                onComplete(false)
            }
        }
    }

    private companion object {
        const val TAG = "ClassViewModel"
    }
}
