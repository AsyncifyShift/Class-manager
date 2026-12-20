package com.example.data

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class ClassRepository(
    private val dao: ClassDao,
) {
    constructor(context: Context) : this(
        dao = AppDatabase.getInstance(context.applicationContext).classDao(),
    )

    companion object {
        const val LOCAL_USER_ID = "local_teacher"
        private const val TAG = "ClassRepository"
    }

    val localDao: ClassDao get() = dao

    // ---- Reactive Room-backed Flows (100% on-device storage) ----

    fun observeCachedProfile(userId: String = LOCAL_USER_ID): Flow<TeacherProfileItem?> =
        dao.observeProfile(userId).map { entity ->
            entity?.let {
                TeacherProfileItem(
                    userId = it.userId,
                    displayName = it.displayName,
                    schoolName = it.schoolName,
                    email = it.email,
                    themeMode = ThemeMode.fromRaw(it.themeMode),
                    starterSeeded = it.starterSeeded,
                )
            }
        }

    fun observeCachedStandards(userId: String = LOCAL_USER_ID): Flow<List<StandardItem>> =
        dao.observeStandards(userId).map { list ->
            list.map {
                StandardItem(
                    id = it.id,
                    name = it.name,
                    createdAtMillis = it.createdAtMillis,
                    updatedAtMillis = it.updatedAtMillis,
                )
            }
        }

    fun observeCachedSubjects(userId: String = LOCAL_USER_ID): Flow<List<SubjectItem>> =
        dao.observeSubjects(userId).map { list ->
            list.map {
                SubjectItem(
                    id = it.id,
                    standardId = it.standardId,
                    name = it.name,
                    maxMarks = it.maxMarks,
                    sortOrder = it.sortOrder,
                )
            }
        }

    fun observeCachedStudents(userId: String = LOCAL_USER_ID): Flow<List<StudentItem>> =
        dao.observeStudents(userId).map { list ->
            list.map {
                StudentItem(
                    id = it.id,
                    standardId = it.standardId,
                    name = it.name,
                    subjectIds = CacheJson.decodeStringList(it.subjectIdsJson),
                    rollOrder = it.rollOrder,
                    parentPhone = it.parentPhone,
                    totalFees = it.totalFees,
                    paidFees = it.paidFees,
                    feeDueDate = it.feeDueDate,
                    customId = it.customId,
                    parentPin = it.parentPin,
                    teacherRemarks = it.teacherRemarks,
                )
            }
        }

    fun observeCachedAttendance(userId: String = LOCAL_USER_ID): Flow<List<AttendanceSheetItem>> =
        dao.observeAttendance(userId).map { list ->
            list.map {
                AttendanceSheetItem(
                    id = it.id,
                    standardId = it.standardId,
                    title = it.title,
                    subjectName = it.subjectName,
                    date = it.date,
                    records = CacheJson.decodeStringMap(it.recordsJson),
                    updatedAtMillis = it.updatedAtMillis,
                )
            }
        }

    fun observeCachedTests(userId: String = LOCAL_USER_ID): Flow<List<TestRecordItem>> =
        dao.observeTests(userId).map { list ->
            list.map {
                TestRecordItem(
                    id = it.id,
                    standardId = it.standardId,
                    className = it.className,
                    testName = it.testName,
                    date = it.date,
                    subjectMaxMarks = CacheJson.decodeIntMap(it.subjectMaxMarksJson),
                    marks = CacheJson.decodeStringMap(it.marksJson),
                    updatedAtMillis = it.updatedAtMillis,
                )
            }
        }

    // ---- One-Time Local Profile Bootstrap (no pre-loaded sample data) ----

    suspend fun ensureLocalProfile(
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> = runLocalWrite {
        val existingProfile = dao.getProfile(userId)
        if (existingProfile == null) {
            dao.upsertProfile(
                CachedProfileEntity(
                    userId = userId,
                    displayName = "Teacher",
                    schoolName = DEFAULT_CLASS_NAME,
                    email = "",
                    themeMode = ThemeMode.SYSTEM.name,
                    starterSeeded = true,
                )
            )
        } else if (existingProfile.schoolName.isBlank()) {
            dao.upsertProfile(existingProfile.copy(schoolName = DEFAULT_CLASS_NAME))
        }
    }

    // ---- Profile Mutations ----

    suspend fun updateProfile(
        displayName: String,
        schoolName: String,
        themeMode: ThemeMode,
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> {
        val cleanName = displayName.trim().take(80)
        val cleanSchool = schoolName.trim().take(120)
        if (cleanName.isEmpty()) {
            return Result.failure(IllegalArgumentException("Name cannot be empty."))
        }
        return runLocalWrite {
            val current = dao.getProfile(userId)
            dao.upsertProfile(
                CachedProfileEntity(
                    userId = userId,
                    displayName = cleanName,
                    schoolName = cleanSchool,
                    email = current?.email.orEmpty(),
                    themeMode = themeMode.name,
                    starterSeeded = current?.starterSeeded ?: true,
                )
            )
        }
    }

    // ---- Standard Mutations ----

    suspend fun addStandard(
        name: String,
        userId: String = LOCAL_USER_ID,
    ): Result<String> {
        val clean = name.trim().take(80)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Standard name cannot be empty."))
        val id = newDocId("std")
        val now = System.currentTimeMillis()
        return runLocalWriteResult {
            dao.upsertStandards(listOf(CachedStandardEntity(id, userId, clean, now, now)))
            id
        }
    }

    suspend fun renameStandard(
        standardId: String,
        newName: String,
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> {
        val clean = newName.trim().take(80)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Standard name cannot be empty."))
        val now = System.currentTimeMillis()
        return runLocalWrite {
            val existing = dao.getStandardById(userId, standardId)
                ?: throw IllegalStateException("Standard not found.")
            dao.upsertStandards(listOf(existing.copy(name = clean, updatedAtMillis = now)))
        }
    }

    suspend fun deleteStandard(
        standardId: String,
        subjects: List<SubjectItem>,
        students: List<StudentItem>,
        sheets: List<AttendanceSheetItem>,
        tests: List<TestRecordItem>,
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> = runLocalWrite {
        dao.deleteStandard(userId, standardId)
        subjects.filter { it.standardId == standardId }.forEach { dao.deleteSubject(userId, it.id) }
        students.filter { it.standardId == standardId }.forEach { dao.deleteStudent(userId, it.id) }
        sheets.filter { it.standardId == standardId }.forEach { dao.deleteAttendance(userId, it.id) }
        tests.filter { it.standardId == standardId }.forEach { dao.deleteTest(userId, it.id) }
    }

    // ---- Subject Mutations ----

    suspend fun addSubject(
        standardId: String,
        name: String,
        maxMarks: Int,
        sortOrder: Int,
        assignedStudentIds: List<String>,
        allStudentsInStandard: List<StudentItem>,
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> {
        val clean = name.trim().take(60)
        val safeMax = maxMarks.coerceIn(1, 10000)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Subject name cannot be empty."))
        val id = newDocId("sub")
        val assignedSet = assignedStudentIds.toSet()
        return runLocalWrite {
            dao.upsertSubjects(listOf(CachedSubjectEntity(id, userId, standardId, clean, safeMax, sortOrder)))
            val updatedStudents = allStudentsInStandard
                .filter { it.id in assignedSet }
                .map { student ->
                    val updatedSubs = (student.subjectIds + id).distinct().take(50)
                    CachedStudentEntity(
                        id = student.id,
                        userId = userId,
                        standardId = student.standardId,
                        name = student.name,
                        subjectIdsJson = CacheJson.encodeStringList(updatedSubs),
                        rollOrder = student.rollOrder,
                        parentPhone = student.parentPhone,
                        totalFees = student.totalFees,
                        paidFees = student.paidFees,
                        feeDueDate = student.feeDueDate,
                        customId = student.customId,
                        parentPin = student.parentPin,
                        teacherRemarks = student.teacherRemarks,
                    )
                }
            if (updatedStudents.isNotEmpty()) {
                dao.upsertStudents(updatedStudents)
            }
        }
    }

    suspend fun updateSubjectAndEnrollment(
        subject: SubjectItem,
        newName: String,
        newMaxMarks: Int,
        assignedStudentIds: Set<String>,
        allStudentsInStandard: List<StudentItem>,
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> {
        val clean = newName.trim().take(60)
        val safeMax = newMaxMarks.coerceIn(1, 10000)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Subject name cannot be empty."))
        return runLocalWrite {
            dao.upsertSubjects(
                listOf(CachedSubjectEntity(subject.id, userId, subject.standardId, clean, safeMax, subject.sortOrder))
            )
            val updatedStudents = buildList {
                allStudentsInStandard.forEach { student ->
                    val had = subject.id in student.subjectIds
                    val want = student.id in assignedStudentIds
                    if (had != want) {
                        val updatedSubs = if (want) {
                            (student.subjectIds + subject.id).distinct().take(50)
                        } else {
                            student.subjectIds.filterNot { it == subject.id }
                        }
                        add(
                            CachedStudentEntity(
                                id = student.id,
                                userId = userId,
                                standardId = student.standardId,
                                name = student.name,
                                subjectIdsJson = CacheJson.encodeStringList(updatedSubs),
                                rollOrder = student.rollOrder,
                                parentPhone = student.parentPhone,
                                totalFees = student.totalFees,
                                paidFees = student.paidFees,
                                feeDueDate = student.feeDueDate,
                                customId = student.customId,
                                parentPin = student.parentPin,
                                teacherRemarks = student.teacherRemarks,
                            )
                        )
                    }
                }
            }
            if (updatedStudents.isNotEmpty()) {
                dao.upsertStudents(updatedStudents)
            }
        }
    }

    suspend fun deleteSubject(
        subject: SubjectItem,
        allStudentsInStandard: List<StudentItem>,
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> = runLocalWrite {
        dao.deleteSubject(userId, subject.id)
        val updatedStudents = allStudentsInStandard
            .filter { subject.id in it.subjectIds }
            .map { student ->
                CachedStudentEntity(
                    id = student.id,
                    userId = userId,
                    standardId = student.standardId,
                    name = student.name,
                    subjectIdsJson = CacheJson.encodeStringList(student.subjectIds.filterNot { it == subject.id }),
                    rollOrder = student.rollOrder,
                    parentPhone = student.parentPhone,
                    totalFees = student.totalFees,
                    paidFees = student.paidFees,
                    feeDueDate = student.feeDueDate,
                    customId = student.customId,
                    parentPin = student.parentPin,
                    teacherRemarks = student.teacherRemarks,
                )
            }
        if (updatedStudents.isNotEmpty()) {
            dao.upsertStudents(updatedStudents)
        }
    }

    // ---- Student Mutations ----

    suspend fun ensureStudentCustomIds(
        userId: String = LOCAL_USER_ID,
    ): Result<Int> = runLocalWriteResult {
        val allStudents = dao.getAllStudents(userId)
        if (allStudents.isEmpty()) return@runLocalWriteResult 0
        val taken = allStudents
            .map { normalizeCustomId(it.customId) }
            .filter { it.isNotBlank() }
            .toMutableSet()
        val toUpdate = mutableListOf<CachedStudentEntity>()
        val standardNameCache = mutableMapOf<String, String>()
        for (stu in allStudents) {
            val normalized = normalizeCustomId(stu.customId)
            val newCustomId = if (normalized.isBlank()) {
                val stdName = standardNameCache.getOrPut(stu.standardId) {
                    dao.getStandardById(userId, stu.standardId)?.name.orEmpty()
                }
                val generated = generateUniqueCustomId(stdName, stu.rollOrder, taken)
                taken.add(generated)
                generated
            } else {
                normalized
            }
            val cleanPin = sanitizeParentPin(stu.parentPin)
            val newPin = if (isValidParentPin(cleanPin)) cleanPin else generateParentPin()
            if (newCustomId != stu.customId || newPin != stu.parentPin) {
                toUpdate.add(stu.copy(customId = newCustomId, parentPin = newPin))
            }
        }
        if (toUpdate.isNotEmpty()) {
            dao.upsertStudents(toUpdate)
        }
        toUpdate.size
    }

    suspend fun addStudent(
        standardId: String,
        name: String,
        subjectIds: List<String>,
        rollOrder: Int,
        parentPhone: String = "",
        totalFees: Double = 0.0,
        paidFees: Double = 0.0,
        feeDueDate: String = "",
        customId: String = "",
        parentPin: String = "",
        teacherRemarks: String = "",
        userId: String = LOCAL_USER_ID,
    ): Result<String> {
        val clean = name.trim().take(100)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Student name cannot be empty."))
        val id = newDocId("stu")
        val cleanSubs = subjectIds.distinct().take(50)
        val cleanPhone = sanitizePhoneInput(parentPhone).trim()
        val cleanTotal = totalFees.coerceAtLeast(0.0)
        val cleanPaid = paidFees.coerceAtLeast(0.0)
        val rawPin = sanitizeParentPin(parentPin)
        val finalPin = when {
            rawPin.isBlank() -> generateParentPin()
            isValidParentPin(rawPin) -> rawPin
            else -> return Result.failure(IllegalArgumentException("Parent Access PIN must be 4 to 6 digits."))
        }
        val cleanRemarks = teacherRemarks.trim().take(500)
        return runLocalWriteResult {
            val existingAll = dao.getAllStudents(userId)
            val takenIds = existingAll.map { normalizeCustomId(it.customId) }.filter { it.isNotBlank() }.toSet()
            val requestedId = normalizeCustomId(customId)
            val finalCustomId = if (requestedId.isNotBlank()) {
                if (requestedId in takenIds) {
                    throw IllegalArgumentException("Student ID \"$requestedId\" is already used by another student.")
                }
                requestedId
            } else {
                val stdName = dao.getStandardById(userId, standardId)?.name.orEmpty()
                generateUniqueCustomId(stdName, rollOrder, takenIds)
            }
            dao.upsertStudents(
                listOf(
                    CachedStudentEntity(
                        id = id,
                        userId = userId,
                        standardId = standardId,
                        name = clean,
                        subjectIdsJson = CacheJson.encodeStringList(cleanSubs),
                        rollOrder = rollOrder,
                        parentPhone = cleanPhone,
                        totalFees = cleanTotal,
                        paidFees = cleanPaid,
                        feeDueDate = feeDueDate.trim().take(30),
                        customId = finalCustomId,
                        parentPin = finalPin,
                        teacherRemarks = cleanRemarks,
                    )
                )
            )
            finalCustomId
        }
    }

    suspend fun bulkAddStudents(
        standardId: String,
        rawLines: String,
        existingNames: Set<String>,
        defaultSubjectIds: List<String>,
        startingRollOrder: Int,
        standardName: String = "",
        userId: String = LOCAL_USER_ID,
    ): Result<BulkAddResult> {
        val seen = existingNames.map { it.trim().lowercase() }.toMutableSet()
        val toAdd = mutableListOf<StudentItem>()
        var skippedDuplicates = 0
        var skippedEmpty = 0
        var roll = startingRollOrder
        val cleanSubs = defaultSubjectIds.distinct().take(50)

        return runLocalWriteResult {
            val takenIds = dao.getAllStudents(userId)
                .map { normalizeCustomId(it.customId) }
                .filter { it.isNotBlank() }
                .toMutableSet()
            val resolvedStdName = standardName.ifBlank {
                dao.getStandardById(userId, standardId)?.name.orEmpty()
            }

            rawLines.lineSequence().forEach { rawLine ->
                val line = rawLine.trim()
                if (line.isEmpty()) {
                    skippedEmpty++
                } else {
                    val (parsedName, parsedPhone, parsedCustomId) = parseBulkStudentLine(line)
                    val trimmed = parsedName.take(100)
                    if (trimmed.isEmpty()) {
                        skippedEmpty++
                    } else {
                        val key = trimmed.lowercase()
                        if (!seen.add(key)) {
                            skippedDuplicates++
                        } else {
                            val currentRoll = roll++
                            val candidateId = normalizeCustomId(parsedCustomId)
                            val finalCustomId = if (candidateId.isNotBlank() && candidateId !in takenIds) {
                                candidateId
                            } else {
                                generateUniqueCustomId(resolvedStdName, currentRoll, takenIds)
                            }
                            takenIds.add(finalCustomId)
                            toAdd.add(
                                StudentItem(
                                    id = newDocId("stu"),
                                    standardId = standardId,
                                    name = trimmed,
                                    subjectIds = cleanSubs,
                                    rollOrder = currentRoll,
                                    parentPhone = parsedPhone,
                                    customId = finalCustomId,
                                    parentPin = generateParentPin(),
                                )
                            )
                        }
                    }
                }
            }

            if (toAdd.isNotEmpty()) {
                dao.upsertStudents(
                    toAdd.map {
                        CachedStudentEntity(
                            id = it.id,
                            userId = userId,
                            standardId = it.standardId,
                            name = it.name,
                            subjectIdsJson = CacheJson.encodeStringList(it.subjectIds),
                            rollOrder = it.rollOrder,
                            parentPhone = it.parentPhone,
                            totalFees = it.totalFees,
                            paidFees = it.paidFees,
                            feeDueDate = it.feeDueDate,
                            customId = it.customId,
                            parentPin = it.parentPin,
                            teacherRemarks = it.teacherRemarks,
                        )
                    }
                )
            }
            BulkAddResult(toAdd.size, skippedDuplicates, skippedEmpty)
        }
    }

    private fun parseBulkStudentLine(line: String): Triple<String, String, String> {
        val parts = if (line.contains('\t')) {
            line.split('\t')
        } else {
            line.split(',')
        }.map { it.trim() }

        return when {
            parts.isEmpty() -> Triple("", "", "")
            parts.size == 1 -> Triple(parts[0], "", "")
            parts.size == 2 -> {
                val second = parts[1]
                val isPhone = second.count { it.isDigit() } >= 6 && second.none { it.isLetter() }
                if (isPhone) {
                    Triple(parts[0], sanitizePhoneInput(second).trim(), "")
                } else {
                    Triple(parts[0], "", second)
                }
            }
            else -> Triple(parts[0], sanitizePhoneInput(parts[1]).trim(), parts[2])
        }
    }

    suspend fun updateStudent(
        studentId: String,
        newName: String,
        subjectIds: List<String>,
        parentPhone: String,
        totalFees: Double,
        paidFees: Double,
        feeDueDate: String,
        customId: String? = null,
        parentPin: String? = null,
        teacherRemarks: String? = null,
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> {
        val clean = newName.trim().take(100)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Student name cannot be empty."))
        val cleanSubs = subjectIds.distinct().take(50)
        return runLocalWrite {
            val existing = dao.getStudentById(userId, studentId)
                ?: throw IllegalStateException("Student not found.")
            val finalCustomId = if (customId != null) {
                val requested = normalizeCustomId(customId)
                val otherIds = dao.getAllStudents(userId)
                    .filter { it.id != studentId }
                    .map { normalizeCustomId(it.customId) }
                    .filter { it.isNotBlank() }
                    .toSet()
                if (requested.isNotBlank()) {
                    if (requested in otherIds) {
                        throw IllegalArgumentException("Student ID \"$requested\" is already used by another student.")
                    }
                    requested
                } else {
                    val stdName = dao.getStandardById(userId, existing.standardId)?.name.orEmpty()
                    generateUniqueCustomId(stdName, existing.rollOrder, otherIds)
                }
            } else {
                existing.customId
            }
            val finalPin = if (parentPin != null) {
                val cleanPin = sanitizeParentPin(parentPin)
                when {
                    cleanPin.isBlank() -> if (isValidParentPin(existing.parentPin)) existing.parentPin else generateParentPin()
                    isValidParentPin(cleanPin) -> cleanPin
                    else -> throw IllegalArgumentException("Parent Access PIN must be 4 to 6 digits.")
                }
            } else {
                if (isValidParentPin(existing.parentPin)) existing.parentPin else generateParentPin()
            }
            val finalRemarks = teacherRemarks?.trim()?.take(500) ?: existing.teacherRemarks
            dao.upsertStudents(
                listOf(
                    existing.copy(
                        name = clean,
                        subjectIdsJson = CacheJson.encodeStringList(cleanSubs),
                        parentPhone = sanitizePhoneInput(parentPhone).trim(),
                        totalFees = totalFees.coerceAtLeast(0.0),
                        paidFees = paidFees.coerceAtLeast(0.0),
                        feeDueDate = feeDueDate.trim().take(30),
                        customId = finalCustomId,
                        parentPin = finalPin,
                        teacherRemarks = finalRemarks,
                    )
                )
            )
        }
    }

    suspend fun updateStudentFees(
        studentId: String,
        parentPhone: String,
        totalFees: Double,
        paidFees: Double,
        feeDueDate: String,
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> = runLocalWrite {
        val existing = dao.getStudentById(userId, studentId)
            ?: throw IllegalStateException("Student not found.")
        dao.upsertStudents(
            listOf(
                existing.copy(
                    parentPhone = sanitizePhoneInput(parentPhone).trim(),
                    totalFees = totalFees.coerceAtLeast(0.0),
                    paidFees = paidFees.coerceAtLeast(0.0),
                    feeDueDate = feeDueDate.trim().take(30),
                )
            )
        )
    }

    suspend fun addStudentFeePayment(
        studentId: String,
        amount: Double,
        feeDueDate: String? = null,
        userId: String = LOCAL_USER_ID,
    ): Result<Double> = runLocalWriteResult {
        val cleanAmount = amount.coerceAtLeast(0.0)
        val existing = dao.getStudentById(userId, studentId)
            ?: throw IllegalStateException("Student not found.")
        val newPaid = (existing.paidFees + cleanAmount).coerceAtLeast(0.0)
        dao.upsertStudents(
            listOf(
                existing.copy(
                    paidFees = newPaid,
                    feeDueDate = feeDueDate?.trim()?.take(30) ?: existing.feeDueDate,
                )
            )
        )
        newPaid
    }

    suspend fun bulkSetStandardFees(
        students: List<StudentItem>,
        totalFees: Double,
        feeDueDate: String,
        onlyUnset: Boolean = false,
        userId: String = LOCAL_USER_ID,
    ): Result<Int> = runLocalWriteResult {
        val cleanTotal = totalFees.coerceAtLeast(0.0)
        val cleanDue = feeDueDate.trim().take(30)
        val targets = if (onlyUnset) students.filter { it.totalFees <= 0.0 } else students
        val updated = targets.map { s ->
            CachedStudentEntity(
                id = s.id,
                userId = userId,
                standardId = s.standardId,
                name = s.name,
                subjectIdsJson = CacheJson.encodeStringList(s.subjectIds),
                rollOrder = s.rollOrder,
                parentPhone = s.parentPhone,
                totalFees = cleanTotal,
                paidFees = s.paidFees,
                feeDueDate = if (cleanDue.isNotEmpty() || !onlyUnset) cleanDue else s.feeDueDate,
                customId = s.customId,
                parentPin = s.parentPin,
                teacherRemarks = s.teacherRemarks,
            )
        }
        if (updated.isNotEmpty()) {
            dao.upsertStudents(updated)
        }
        updated.size
    }

    suspend fun deleteStudentCascade(
        student: StudentItem,
        sheetsInStandard: List<AttendanceSheetItem>,
        testsInStandard: List<TestRecordItem>,
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> = runLocalWrite {
        val now = System.currentTimeMillis()
        dao.deleteStudent(userId, student.id)

        val updatedSheets = sheetsInStandard
            .filter { it.records.containsKey(student.id) }
            .map { sheet ->
                val cleaned = sheet.records.toMutableMap().apply { remove(student.id) }
                CachedAttendanceEntity(
                    id = sheet.id,
                    userId = userId,
                    standardId = sheet.standardId,
                    title = sheet.title,
                    subjectName = sheet.subjectName,
                    date = sheet.date,
                    recordsJson = CacheJson.encodeStringMap(cleaned),
                    updatedAtMillis = now,
                )
            }
        if (updatedSheets.isNotEmpty()) {
            dao.upsertAttendance(updatedSheets)
        }

        val suffix = "__${student.id}"
        val updatedTests = testsInStandard
            .filter { test -> test.marks.keys.any { it.endsWith(suffix) } }
            .map { test ->
                val cleaned = test.marks.filterKeys { !it.endsWith(suffix) }
                CachedTestEntity(
                    id = test.id,
                    userId = userId,
                    standardId = test.standardId,
                    className = test.className,
                    testName = test.testName,
                    date = test.date,
                    subjectMaxMarksJson = CacheJson.encodeIntMap(test.subjectMaxMarks),
                    marksJson = CacheJson.encodeStringMap(cleaned),
                    updatedAtMillis = now,
                )
            }
        if (updatedTests.isNotEmpty()) {
            dao.upsertTests(updatedTests)
        }
    }

    // ---- Attendance Sheet Mutations ----

    suspend fun createAttendanceSheet(
        standardId: String,
        title: String,
        subjectName: String,
        date: String,
        userId: String = LOCAL_USER_ID,
    ): Result<String> {
        val cleanTitle = title.trim().take(120).ifEmpty { "Test Attendance" }
        val cleanSub = subjectName.trim().take(80)
        val cleanDate = date.trim().take(20).ifEmpty { todayIsoDate() }
        val id = newDocId("att")
        val now = System.currentTimeMillis()
        return runLocalWriteResult {
            dao.upsertAttendance(
                listOf(CachedAttendanceEntity(id, userId, standardId, cleanTitle, cleanSub, cleanDate, "{}", now))
            )
            id
        }
    }

    suspend fun updateAttendanceSheet(
        sheet: AttendanceSheetItem,
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> {
        val cleanTitle = sheet.title.trim().take(120).ifEmpty { "Test Attendance" }
        val cleanSub = sheet.subjectName.trim().take(80)
        val cleanDate = sheet.date.trim().take(20).ifEmpty { todayIsoDate() }
        val now = System.currentTimeMillis()
        return runLocalWrite {
            dao.upsertAttendance(
                listOf(
                    CachedAttendanceEntity(
                        id = sheet.id,
                        userId = userId,
                        standardId = sheet.standardId,
                        title = cleanTitle,
                        subjectName = cleanSub,
                        date = cleanDate,
                        recordsJson = CacheJson.encodeStringMap(sheet.records),
                        updatedAtMillis = now,
                    )
                )
            )
        }
    }

    suspend fun deleteAttendanceSheet(
        sheetId: String,
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> = runLocalWrite {
        dao.deleteAttendance(userId, sheetId)
    }

    // ---- Marks Test Record Mutations ----

    suspend fun createTestRecord(
        standardId: String,
        className: String,
        testName: String,
        date: String,
        subjects: List<SubjectItem>,
        userId: String = LOCAL_USER_ID,
    ): Result<String> {
        val cleanClass = className.trim().take(100)
        val cleanTest = testName.trim().take(120).ifEmpty { "Unit Test" }
        val cleanDate = date.trim().take(20).ifEmpty { todayIsoDate() }
        val maxMap = subjects.associate { it.id to it.maxMarks.coerceIn(1, 10000) }
        val id = newDocId("tst")
        val now = System.currentTimeMillis()
        return runLocalWriteResult {
            dao.upsertTests(
                listOf(
                    CachedTestEntity(
                        id = id,
                        userId = userId,
                        standardId = standardId,
                        className = cleanClass,
                        testName = cleanTest,
                        date = cleanDate,
                        subjectMaxMarksJson = CacheJson.encodeIntMap(maxMap),
                        marksJson = "{}",
                        updatedAtMillis = now,
                    )
                )
            )
            id
        }
    }

    suspend fun updateTestRecord(
        test: TestRecordItem,
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> {
        val cleanClass = test.className.trim().take(100)
        val cleanTest = test.testName.trim().take(120).ifEmpty { "Unit Test" }
        val cleanDate = test.date.trim().take(20).ifEmpty { todayIsoDate() }
        val now = System.currentTimeMillis()
        return runLocalWrite {
            dao.upsertTests(
                listOf(
                    CachedTestEntity(
                        id = test.id,
                        userId = userId,
                        standardId = test.standardId,
                        className = cleanClass,
                        testName = cleanTest,
                        date = cleanDate,
                        subjectMaxMarksJson = CacheJson.encodeIntMap(test.subjectMaxMarks),
                        marksJson = CacheJson.encodeStringMap(test.marks),
                        updatedAtMillis = now,
                    )
                )
            )
        }
    }

    suspend fun deleteTestRecord(
        testId: String,
        userId: String = LOCAL_USER_ID,
    ): Result<Unit> = runLocalWrite {
        dao.deleteTest(userId, testId)
    }

    // ---- Backup, Share & Restore (JSON) ----

    fun buildBackupJson(
        profile: TeacherProfileItem?,
        standards: List<StandardItem>,
        subjects: List<SubjectItem>,
        students: List<StudentItem>,
        sheets: List<AttendanceSheetItem>,
        tests: List<TestRecordItem>,
        standardId: String? = null,
    ): String {
        val scopedStandards = if (standardId != null) {
            standards.filter { it.id == standardId }
        } else {
            standards
        }
        val scopedSubjects = if (standardId != null) {
            subjects.filter { it.standardId == standardId }
        } else {
            subjects
        }
        val scopedStudents = if (standardId != null) {
            students.filter { it.standardId == standardId }
        } else {
            students
        }
        val scopedSheets = if (standardId != null) {
            sheets.filter { it.standardId == standardId }
        } else {
            sheets
        }
        val scopedTests = if (standardId != null) {
            tests.filter { it.standardId == standardId }
        } else {
            tests
        }

        val root = JSONObject()
        root.put("version", 1)
        root.put("scope", if (standardId != null) "standard" else "all")
        root.put("exportedAt", todayIsoDate())
        if (standardId == null && profile != null) {
            root.put("profile", JSONObject().apply {
                put("displayName", profile.displayName)
                put("schoolName", profile.schoolName)
                put("themeMode", profile.themeMode.name)
            })
        }
        root.put("standards", JSONArray().apply {
            scopedStandards.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                })
            }
        })
        root.put("subjects", JSONArray().apply {
            scopedSubjects.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("standardId", s.standardId)
                    put("name", s.name)
                    put("maxMarks", s.maxMarks)
                    put("sortOrder", s.sortOrder)
                })
            }
        })
        root.put("students", JSONArray().apply {
            scopedStudents.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("standardId", s.standardId)
                    put("name", s.name)
                    put("subjectIds", JSONArray(s.subjectIds))
                    put("rollOrder", s.rollOrder)
                    put("parentPhone", s.parentPhone)
                    put("totalFees", s.totalFees)
                    put("paidFees", s.paidFees)
                    put("feeDueDate", s.feeDueDate)
                    put("customId", s.customId)
                    put("parentPin", s.parentPin)
                    put("teacherRemarks", s.teacherRemarks)
                })
            }
        })
        root.put("attendance", JSONArray().apply {
            scopedSheets.forEach { sh ->
                put(JSONObject().apply {
                    put("id", sh.id)
                    put("standardId", sh.standardId)
                    put("title", sh.title)
                    put("subjectName", sh.subjectName)
                    put("date", sh.date)
                    put("records", JSONObject(sh.records))
                })
            }
        })
        root.put("tests", JSONArray().apply {
            scopedTests.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("standardId", t.standardId)
                    put("className", t.className)
                    put("testName", t.testName)
                    put("date", t.date)
                    put("subjectMaxMarks", JSONObject(t.subjectMaxMarks))
                    put("marks", JSONObject(t.marks))
                })
            }
        })
        return root.toString(2)
    }

    suspend fun importBackupJson(
        jsonText: String,
        userId: String = LOCAL_USER_ID,
    ): Result<String> {
        return try {
            val root = JSONObject(jsonText)
            val now = System.currentTimeMillis()
            val scope = root.optString("scope", "all")
            val stdArr = root.optJSONArray("standards") ?: JSONArray()
            val subArr = root.optJSONArray("subjects") ?: JSONArray()
            val stuArr = root.optJSONArray("students") ?: JSONArray()
            val attArr = root.optJSONArray("attendance") ?: JSONArray()
            val tstArr = root.optJSONArray("tests") ?: JSONArray()

            // Only restore teacher profile for full backups; single-class shares preserve receiver's profile
            val profileObj = if (scope != "standard") root.optJSONObject("profile") else null
            if (profileObj != null) {
                val existing = dao.getProfile(userId)
                val name = profileObj.optString("displayName").trim().take(80)
                    .ifEmpty { existing?.displayName ?: "Teacher" }
                val school = profileObj.optString("schoolName").trim().take(120)
                    .ifEmpty { existing?.schoolName?.ifBlank { DEFAULT_CLASS_NAME } ?: DEFAULT_CLASS_NAME }
                val mode = ThemeMode.fromRaw(profileObj.optString("themeMode")).name
                dao.upsertProfile(
                    CachedProfileEntity(userId, name, school, existing?.email.orEmpty(), mode, starterSeeded = true)
                )
            }

            val standards = buildList {
                for (i in 0 until stdArr.length()) {
                    val obj = stdArr.getJSONObject(i)
                    val id = sanitizeId(obj.optString("id"), "std")
                    val name = obj.optString("name").trim().take(80)
                    if (name.isEmpty()) continue
                    add(CachedStandardEntity(id, userId, name, now + i, now + i))
                }
            }
            val subjects = buildList {
                for (i in 0 until subArr.length()) {
                    val obj = subArr.getJSONObject(i)
                    val id = sanitizeId(obj.optString("id"), "sub")
                    val stdId = sanitizeId(obj.optString("standardId"), "std")
                    val name = obj.optString("name").trim().take(60)
                    if (name.isEmpty()) continue
                    add(
                        CachedSubjectEntity(
                            id = id,
                            userId = userId,
                            standardId = stdId,
                            name = name,
                            maxMarks = obj.optInt("maxMarks", 100).coerceIn(1, 10000),
                            sortOrder = obj.optInt("sortOrder", i).coerceIn(0, 10000),
                        )
                    )
                }
            }
            val importedStdNames = standards.associate { it.id to it.name }
            val takenIds = dao.getAllStudents(userId)
                .map { normalizeCustomId(it.customId) }
                .filter { it.isNotBlank() }
                .toMutableSet()
            val students = buildList {
                for (i in 0 until stuArr.length()) {
                    val obj = stuArr.getJSONObject(i)
                    val id = sanitizeId(obj.optString("id"), "stu")
                    val stdId = sanitizeId(obj.optString("standardId"), "std")
                    val name = obj.optString("name").trim().take(100)
                    if (name.isEmpty()) continue
                    val rollOrder = obj.optInt("rollOrder", i + 1).coerceIn(0, 100000)
                    val subs = obj.optJSONArray("subjectIds")?.let { arr ->
                        List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }.take(50)
                    } ?: emptyList()
                    val rawCustomId = normalizeCustomId(obj.optString("customId", ""))
                    val finalCustomId = if (rawCustomId.isNotBlank()) {
                        rawCustomId
                    } else {
                        generateUniqueCustomId(importedStdNames[stdId].orEmpty(), rollOrder, takenIds)
                    }
                    val rawPin = sanitizeParentPin(obj.optString("parentPin", ""))
                    val finalPin = if (isValidParentPin(rawPin)) rawPin else generateParentPin()
                    takenIds.add(finalCustomId)
                    add(
                        CachedStudentEntity(
                            id = id,
                            userId = userId,
                            standardId = stdId,
                            name = name,
                            subjectIdsJson = CacheJson.encodeStringList(subs),
                            rollOrder = rollOrder,
                            parentPhone = sanitizePhoneInput(obj.optString("parentPhone", "")).trim(),
                            totalFees = obj.optDouble("totalFees", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it },
                            paidFees = obj.optDouble("paidFees", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it },
                            feeDueDate = obj.optString("feeDueDate", "").trim().take(30),
                            customId = finalCustomId,
                            parentPin = finalPin,
                            teacherRemarks = obj.optString("teacherRemarks", "").trim().take(500),
                        )
                    )
                }
            }
            val sheets = buildList {
                for (i in 0 until attArr.length()) {
                    val obj = attArr.getJSONObject(i)
                    val id = sanitizeId(obj.optString("id"), "att")
                    val stdId = sanitizeId(obj.optString("standardId"), "std")
                    val title = obj.optString("title").trim().take(120).ifEmpty { "Attendance" }
                    val recObj = obj.optJSONObject("records") ?: JSONObject()
                    val recMap = buildMap<String, String> {
                        recObj.keys().forEach { k ->
                            val v = recObj.optString(k)
                            if (v == "P" || v == "A") put(k, v)
                        }
                    }
                    add(
                        CachedAttendanceEntity(
                            id = id,
                            userId = userId,
                            standardId = stdId,
                            title = title,
                            subjectName = obj.optString("subjectName").trim().take(80),
                            date = obj.optString("date").trim().take(20).ifEmpty { todayIsoDate() },
                            recordsJson = CacheJson.encodeStringMap(recMap),
                            updatedAtMillis = now,
                        )
                    )
                }
            }
            val tests = buildList {
                for (i in 0 until tstArr.length()) {
                    val obj = tstArr.getJSONObject(i)
                    val id = sanitizeId(obj.optString("id"), "tst")
                    val stdId = sanitizeId(obj.optString("standardId"), "std")
                    val testName = obj.optString("testName").trim().take(120).ifEmpty { "Test" }
                    val maxObj = obj.optJSONObject("subjectMaxMarks") ?: JSONObject()
                    val maxMap = buildMap<String, Int> {
                        maxObj.keys().forEach { k -> put(k, maxObj.optInt(k, 100).coerceIn(1, 10000)) }
                    }
                    val marksObj = obj.optJSONObject("marks") ?: JSONObject()
                    val marksMap = buildMap<String, String> {
                        marksObj.keys().forEach { k -> put(k, marksObj.optString(k)) }
                    }
                    add(
                        CachedTestEntity(
                            id = id,
                            userId = userId,
                            standardId = stdId,
                            className = obj.optString("className").trim().take(100),
                            testName = testName,
                            date = obj.optString("date").trim().take(20).ifEmpty { todayIsoDate() },
                            subjectMaxMarksJson = CacheJson.encodeIntMap(maxMap),
                            marksJson = CacheJson.encodeStringMap(marksMap),
                            updatedAtMillis = now,
                        )
                    )
                }
            }

            if (standards.isEmpty() && subjects.isEmpty() && students.isEmpty() && sheets.isEmpty() && tests.isEmpty()) {
                return Result.failure(Exception("No class data found in this file."))
            }

            if (standards.isNotEmpty()) dao.upsertStandards(standards)
            if (subjects.isNotEmpty()) dao.upsertSubjects(subjects)
            if (students.isNotEmpty()) dao.upsertStudents(students)
            if (sheets.isNotEmpty()) dao.upsertAttendance(sheets)
            if (tests.isNotEmpty()) dao.upsertTests(tests)

            val summary = if (standards.size == 1) {
                "Imported \"${standards.first().name}\" (${students.size} student${if (students.size == 1) "" else "s"})"
            } else {
                "Imported ${standards.size} standard${if (standards.size == 1) "" else "s"} & ${students.size} student${if (students.size == 1) "" else "s"}"
            }
            Result.success(summary)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Backup import failed", e)
            Result.failure(Exception("Could not import backup: ${e.localizedMessage ?: "Invalid JSON file"}"))
        }
    }

    // ---- Erase All Local Phone Data ----

    suspend fun deleteAllUserData(userId: String = LOCAL_USER_ID): Result<Unit> = runLocalWrite {
        dao.clearStandards(userId)
        dao.clearSubjects(userId)
        dao.clearStudents(userId)
        dao.clearAttendance(userId)
        dao.clearTests(userId)
        // Reset profile cleanly with starterSeeded = true so sample data doesn't reappear automatically
        dao.upsertProfile(
            CachedProfileEntity(
                userId = userId,
                displayName = "Teacher",
                schoolName = DEFAULT_CLASS_NAME,
                email = "",
                themeMode = ThemeMode.SYSTEM.name,
                starterSeeded = true,
            )
        )
    }

    private suspend fun runLocalWrite(block: suspend () -> Unit): Result<Unit> = try {
        block()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Local database write failed", e)
        Result.failure(e)
    }

    private suspend fun <T> runLocalWriteResult(block: suspend () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Local database write failed", e)
        Result.failure(e)
    }

    private fun newDocId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    private fun sanitizeId(raw: String, prefix: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
        return cleaned.ifEmpty { newDocId(prefix) }
    }
}
