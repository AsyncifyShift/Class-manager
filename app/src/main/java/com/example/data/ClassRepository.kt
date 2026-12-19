package com.example.data

import android.content.Context
import android.util.Log
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class ClassRepository(
    private val db: FirebaseFirestore,
    private val dao: ClassDao,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        ),
        dao = AppDatabase.getInstance(context.applicationContext).classDao(),
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before syncing.")

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    // ---- Reactive Room-backed Flows (instant offline rendering) ----

    fun observeCachedProfile(userId: String): Flow<TeacherProfileItem?> =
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

    fun observeCachedStandards(userId: String): Flow<List<StandardItem>> =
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

    fun observeCachedSubjects(userId: String): Flow<List<SubjectItem>> =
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

    fun observeCachedStudents(userId: String): Flow<List<StudentItem>> =
        dao.observeStudents(userId).map { list ->
            list.map {
                StudentItem(
                    id = it.id,
                    standardId = it.standardId,
                    name = it.name,
                    subjectIds = CacheJson.decodeStringList(it.subjectIdsJson),
                    rollOrder = it.rollOrder,
                )
            }
        }

    fun observeCachedAttendance(userId: String): Flow<List<AttendanceSheetItem>> =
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

    fun observeCachedTests(userId: String): Flow<List<TestRecordItem>> =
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

    // ---- Real-time Firestore Snapshot -> Room Sync Streams ----

    fun syncProfileStream(userId: String): Flow<Unit> =
        userDoc(userId).snapshots()
            .map { snapshot ->
                val profile = snapshot.toObject(
                    TeacherProfile::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
                if (profile != null && snapshot.exists()) {
                    dao.upsertProfile(
                        CachedProfileEntity(
                            userId = userId,
                            displayName = profile.displayName.ifBlank { "Teacher" },
                            schoolName = profile.schoolName,
                            email = profile.email,
                            themeMode = ThemeMode.fromRaw(profile.themeMode).name,
                            starterSeeded = profile.starterSeeded,
                        )
                    )
                }
            }
            .catch { error -> handleStreamError(error, OperationType.GET, "users/$userId", userId) }

    fun syncStandardsStream(userId: String): Flow<Unit> =
        userDoc(userId).collection("standards").snapshots()
            .map { snapshot ->
                val docs = snapshot.toObjects(
                    StandardDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
                dao.clearStandards(userId)
                dao.upsertStandards(
                    docs.filter { it.id.isNotBlank() }.map { doc ->
                        CachedStandardEntity(
                            id = doc.id,
                            userId = userId,
                            name = doc.name,
                            createdAtMillis = doc.createdAt?.toDate()?.time ?: System.currentTimeMillis(),
                            updatedAtMillis = doc.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                        )
                    }
                )
            }
            .catch { error -> handleStreamError(error, OperationType.LIST, "users/$userId/standards", userId) }

    fun syncSubjectsStream(userId: String): Flow<Unit> =
        userDoc(userId).collection("subjects").snapshots()
            .map { snapshot ->
                val docs = snapshot.toObjects(
                    SubjectDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
                dao.clearSubjects(userId)
                dao.upsertSubjects(
                    docs.filter { it.id.isNotBlank() }.map { doc ->
                        CachedSubjectEntity(
                            id = doc.id,
                            userId = userId,
                            standardId = doc.standardId,
                            name = doc.name,
                            maxMarks = doc.maxMarks.toInt().coerceIn(1, 10000),
                            sortOrder = doc.sortOrder.toInt(),
                        )
                    }
                )
            }
            .catch { error -> handleStreamError(error, OperationType.LIST, "users/$userId/subjects", userId) }

    fun syncStudentsStream(userId: String): Flow<Unit> =
        userDoc(userId).collection("students").snapshots()
            .map { snapshot ->
                val docs = snapshot.toObjects(
                    StudentDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
                dao.clearStudents(userId)
                dao.upsertStudents(
                    docs.filter { it.id.isNotBlank() }.map { doc ->
                        CachedStudentEntity(
                            id = doc.id,
                            userId = userId,
                            standardId = doc.standardId,
                            name = doc.name,
                            subjectIdsJson = CacheJson.encodeStringList(doc.subjectIds),
                            rollOrder = doc.rollOrder.toInt(),
                        )
                    }
                )
            }
            .catch { error -> handleStreamError(error, OperationType.LIST, "users/$userId/students", userId) }

    fun syncAttendanceStream(userId: String): Flow<Unit> =
        userDoc(userId).collection("attendance").snapshots()
            .map { snapshot ->
                val docs = snapshot.toObjects(
                    AttendanceSheetDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
                dao.clearAttendance(userId)
                dao.upsertAttendance(
                    docs.filter { it.id.isNotBlank() }.map { doc ->
                        CachedAttendanceEntity(
                            id = doc.id,
                            userId = userId,
                            standardId = doc.standardId,
                            title = doc.title,
                            subjectName = doc.subjectName,
                            date = doc.date,
                            recordsJson = CacheJson.encodeStringMap(doc.records),
                            updatedAtMillis = doc.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                        )
                    }
                )
            }
            .catch { error -> handleStreamError(error, OperationType.LIST, "users/$userId/attendance", userId) }

    fun syncTestsStream(userId: String): Flow<Unit> =
        userDoc(userId).collection("tests").snapshots()
            .map { snapshot ->
                val docs = snapshot.toObjects(
                    TestRecordDoc::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                )
                dao.clearTests(userId)
                dao.upsertTests(
                    docs.filter { it.id.isNotBlank() }.map { doc ->
                        CachedTestEntity(
                            id = doc.id,
                            userId = userId,
                            standardId = doc.standardId,
                            className = doc.className,
                            testName = doc.testName,
                            date = doc.date,
                            subjectMaxMarksJson = CacheJson.encodeIntMap(
                                doc.subjectMaxMarks.mapValues { it.value.toInt().coerceIn(1, 10000) }
                            ),
                            marksJson = CacheJson.encodeStringMap(doc.marks),
                            updatedAtMillis = doc.updatedAt?.toDate()?.time ?: System.currentTimeMillis(),
                        )
                    }
                )
            }
            .catch { error -> handleStreamError(error, OperationType.LIST, "users/$userId/tests", userId) }

    private fun handleStreamError(
        error: Throwable,
        op: OperationType,
        path: String,
        uid: String,
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) throw error
        val ex = firestoreError ?: (error as? Exception)
        if (ex != null && auth.currentUser?.uid == uid) {
            handleFirestoreError(ex, op, path)
        }
        throw error
    }

    // ---- One-Time Profile Bootstrap & Science 12th Starter Seeding ----

    suspend fun ensureProfileAndStarterData(
        userId: String,
        displayNameFallback: String,
        emailFallback: String,
    ): Result<Unit> = runFirestoreWrite(OperationType.WRITE, "users/$userId") {
        val uid = requireUserId()
        check(uid == userId) { "Session mismatch" }
        val profileRef = userDoc(uid)
        val snap = profileRef.get().await()
        if (!snap.exists()) {
            val cleanName = displayNameFallback.trim().take(80).ifEmpty { "Teacher" }
            val cleanEmail = emailFallback.trim().take(160)
            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "displayName" to cleanName,
                "schoolName" to "",
                "themeMode" to ThemeMode.SYSTEM.name,
                "starterSeeded" to true,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (cleanEmail.isNotEmpty()) {
                payload["email"] = cleanEmail
            }
            profileRef.set(payload).await()
            dao.upsertProfile(
                CachedProfileEntity(uid, cleanName, "", cleanEmail, ThemeMode.SYSTEM.name, true)
            )
            seedStarterScience12thInternal(uid)
        } else {
            val seeded = snap.getBoolean("starterSeeded") ?: false
            if (!seeded) {
                val existingStandards = userDoc(uid).collection("standards").limit(1).get().await()
                if (existingStandards.isEmpty) {
                    seedStarterScience12thInternal(uid)
                }
                profileRef.update(
                    mapOf(
                        "starterSeeded" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
        }
    }

    private suspend fun seedStarterScience12thInternal(uid: String) {
        val subjects = StarterData.buildStarterSubjects(uid)
        val students = StarterData.buildStarterStudents()
        val attendance = StarterData.buildStarterAttendance(students)
        val test = StarterData.buildStarterTest(students, subjects)
        val now = System.currentTimeMillis()

        val batch = db.batch()
        val stdRef = userDoc(uid).collection("standards").document(StarterData.STANDARD_ID)
        batch.set(
            stdRef,
            mapOf(
                "userId" to uid,
                "name" to StarterData.STANDARD_NAME,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        )
        subjects.forEach { sub ->
            batch.set(
                userDoc(uid).collection("subjects").document(sub.id),
                mapOf(
                    "userId" to uid,
                    "standardId" to sub.standardId,
                    "name" to sub.name,
                    "maxMarks" to sub.maxMarks.toLong(),
                    "sortOrder" to sub.sortOrder.toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
        }
        students.forEach { stu ->
            batch.set(
                userDoc(uid).collection("students").document(stu.id),
                mapOf(
                    "userId" to uid,
                    "standardId" to stu.standardId,
                    "name" to stu.name,
                    "subjectIds" to stu.subjectIds,
                    "rollOrder" to stu.rollOrder.toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
        }
        batch.set(
            userDoc(uid).collection("attendance").document(attendance.id),
            mapOf(
                "userId" to uid,
                "standardId" to attendance.standardId,
                "title" to attendance.title,
                "subjectName" to attendance.subjectName,
                "date" to attendance.date,
                "records" to attendance.records,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        )
        batch.set(
            userDoc(uid).collection("tests").document(test.id),
            mapOf(
                "userId" to uid,
                "standardId" to test.standardId,
                "className" to test.className,
                "testName" to test.testName,
                "date" to test.date,
                "subjectMaxMarks" to test.subjectMaxMarks.mapValues { it.value.toLong() },
                "marks" to test.marks,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        )
        batch.commit().await()

        // Cache locally right away
        dao.upsertStandards(listOf(CachedStandardEntity(StarterData.STANDARD_ID, uid, StarterData.STANDARD_NAME, now, now)))
        dao.upsertSubjects(subjects.map { CachedSubjectEntity(it.id, uid, it.standardId, it.name, it.maxMarks, it.sortOrder) })
        dao.upsertStudents(students.map { CachedStudentEntity(it.id, uid, it.standardId, it.name, CacheJson.encodeStringList(it.subjectIds), it.rollOrder) })
        dao.upsertAttendance(listOf(CachedAttendanceEntity(attendance.id, uid, attendance.standardId, attendance.title, attendance.subjectName, attendance.date, CacheJson.encodeStringMap(attendance.records), now)))
        dao.upsertTests(listOf(CachedTestEntity(test.id, uid, test.standardId, test.className, test.testName, test.date, CacheJson.encodeIntMap(test.subjectMaxMarks), CacheJson.encodeStringMap(test.marks), now)))
    }

    // ---- Profile Mutations ----

    suspend fun updateProfile(
        displayName: String,
        schoolName: String,
        themeMode: ThemeMode,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanName = displayName.trim().take(80)
        val cleanSchool = schoolName.trim().take(120)
        require(cleanName.isNotEmpty()) { "Name cannot be empty." }
        return runFirestoreWrite(OperationType.UPDATE, "users/$uid") {
            userDoc(uid).update(
                mapOf(
                    "displayName" to cleanName,
                    "schoolName" to cleanSchool,
                    "themeMode" to themeMode.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
    }

    // ---- Standard Mutations ----

    suspend fun addStandard(name: String): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val clean = name.trim().take(80)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Standard name cannot be empty."))
        val id = newDocId("std")
        val now = System.currentTimeMillis()
        dao.upsertStandards(listOf(CachedStandardEntity(id, uid, clean, now, now)))
        return runFirestoreWriteResult(OperationType.CREATE, "users/$uid/standards/$id") {
            userDoc(uid).collection("standards").document(id).set(
                mapOf(
                    "userId" to uid,
                    "name" to clean,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            id
        }
    }

    suspend fun renameStandard(standardId: String, newName: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val clean = newName.trim().take(80)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Standard name cannot be empty."))
        return runFirestoreWrite(OperationType.UPDATE, "users/$uid/standards/$standardId") {
            userDoc(uid).collection("standards").document(standardId).update(
                mapOf(
                    "name" to clean,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
    }

    suspend fun deleteStandard(
        standardId: String,
        subjects: List<SubjectItem>,
        students: List<StudentItem>,
        sheets: List<AttendanceSheetItem>,
        tests: List<TestRecordItem>,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        dao.deleteStandard(uid, standardId)
        subjects.filter { it.standardId == standardId }.forEach { dao.deleteSubject(uid, it.id) }
        students.filter { it.standardId == standardId }.forEach { dao.deleteStudent(uid, it.id) }
        sheets.filter { it.standardId == standardId }.forEach { dao.deleteAttendance(uid, it.id) }
        tests.filter { it.standardId == standardId }.forEach { dao.deleteTest(uid, it.id) }

        return runFirestoreWrite(OperationType.DELETE, "users/$uid/standards/$standardId") {
            val refs = buildList {
                add(userDoc(uid).collection("standards").document(standardId))
                subjects.filter { it.standardId == standardId }.forEach { add(userDoc(uid).collection("subjects").document(it.id)) }
                students.filter { it.standardId == standardId }.forEach { add(userDoc(uid).collection("students").document(it.id)) }
                sheets.filter { it.standardId == standardId }.forEach { add(userDoc(uid).collection("attendance").document(it.id)) }
                tests.filter { it.standardId == standardId }.forEach { add(userDoc(uid).collection("tests").document(it.id)) }
            }
            deleteRefsInBatches(refs)
        }
    }

    // ---- Subject Mutations ----

    suspend fun addSubject(
        standardId: String,
        name: String,
        maxMarks: Int,
        sortOrder: Int,
        assignedStudentIds: List<String>,
        allStudentsInStandard: List<StudentItem>,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val clean = name.trim().take(60)
        val safeMax = maxMarks.coerceIn(1, 10000)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Subject name cannot be empty."))
        val id = newDocId("sub")
        dao.upsertSubjects(listOf(CachedSubjectEntity(id, uid, standardId, clean, safeMax, sortOrder)))

        return runFirestoreWrite(OperationType.CREATE, "users/$uid/subjects/$id") {
            val batch = db.batch()
            batch.set(
                userDoc(uid).collection("subjects").document(id),
                mapOf(
                    "userId" to uid,
                    "standardId" to standardId,
                    "name" to clean,
                    "maxMarks" to safeMax.toLong(),
                    "sortOrder" to sortOrder.coerceIn(0, 10000).toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            allStudentsInStandard.filter { it.id in assignedStudentIds }.forEach { student ->
                val updated = (student.subjectIds + id).distinct().take(50)
                batch.update(
                    userDoc(uid).collection("students").document(student.id),
                    mapOf("subjectIds" to updated, "updatedAt" to FieldValue.serverTimestamp())
                )
            }
            batch.commit().await()
        }
    }

    suspend fun updateSubjectAndEnrollment(
        subject: SubjectItem,
        newName: String,
        newMaxMarks: Int,
        assignedStudentIds: Set<String>,
        allStudentsInStandard: List<StudentItem>,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val clean = newName.trim().take(60)
        val safeMax = newMaxMarks.coerceIn(1, 10000)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Subject name cannot be empty."))
        dao.upsertSubjects(listOf(CachedSubjectEntity(subject.id, uid, subject.standardId, clean, safeMax, subject.sortOrder)))

        return runFirestoreWrite(OperationType.UPDATE, "users/$uid/subjects/${subject.id}") {
            val batch = db.batch()
            batch.update(
                userDoc(uid).collection("subjects").document(subject.id),
                mapOf(
                    "name" to clean,
                    "maxMarks" to safeMax.toLong(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            allStudentsInStandard.forEach { student ->
                val had = subject.id in student.subjectIds
                val want = student.id in assignedStudentIds
                if (had != want) {
                    val updated = if (want) (student.subjectIds + subject.id).distinct().take(50)
                    else student.subjectIds.filterNot { it == subject.id }
                    batch.update(
                        userDoc(uid).collection("students").document(student.id),
                        mapOf("subjectIds" to updated, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
            }
            batch.commit().await()
        }
    }

    suspend fun deleteSubject(
        subject: SubjectItem,
        allStudentsInStandard: List<StudentItem>,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        dao.deleteSubject(uid, subject.id)
        return runFirestoreWrite(OperationType.DELETE, "users/$uid/subjects/${subject.id}") {
            val batch = db.batch()
            batch.delete(userDoc(uid).collection("subjects").document(subject.id))
            allStudentsInStandard.filter { subject.id in it.subjectIds }.forEach { student ->
                batch.update(
                    userDoc(uid).collection("students").document(student.id),
                    mapOf(
                        "subjectIds" to student.subjectIds.filterNot { it == subject.id },
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            batch.commit().await()
        }
    }

    // ---- Student Mutations ----

    suspend fun addStudent(
        standardId: String,
        name: String,
        subjectIds: List<String>,
        rollOrder: Int,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val clean = name.trim().take(100)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Student name cannot be empty."))
        val id = newDocId("stu")
        val cleanSubs = subjectIds.distinct().take(50)
        dao.upsertStudents(
            listOf(CachedStudentEntity(id, uid, standardId, clean, CacheJson.encodeStringList(cleanSubs), rollOrder))
        )
        return runFirestoreWrite(OperationType.CREATE, "users/$uid/students/$id") {
            userDoc(uid).collection("students").document(id).set(
                mapOf(
                    "userId" to uid,
                    "standardId" to standardId,
                    "name" to clean,
                    "subjectIds" to cleanSubs,
                    "rollOrder" to rollOrder.coerceIn(0, 100000).toLong(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
    }

    suspend fun bulkAddStudents(
        standardId: String,
        rawLines: String,
        existingNames: Set<String>,
        defaultSubjectIds: List<String>,
        startingRollOrder: Int,
    ): Result<BulkAddResult> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val seen = existingNames.map { it.trim().lowercase() }.toMutableSet()
        val toAdd = mutableListOf<StudentItem>()
        var skippedDuplicates = 0
        var skippedEmpty = 0
        var roll = startingRollOrder
        val cleanSubs = defaultSubjectIds.distinct().take(50)

        rawLines.lineSequence().forEach { line ->
            val trimmed = line.trim().take(100)
            if (trimmed.isEmpty()) {
                skippedEmpty++
            } else {
                val key = trimmed.lowercase()
                if (!seen.add(key)) {
                    skippedDuplicates++
                } else {
                    toAdd.add(
                        StudentItem(
                            id = newDocId("stu"),
                            standardId = standardId,
                            name = trimmed,
                            subjectIds = cleanSubs,
                            rollOrder = roll++,
                        )
                    )
                }
            }
        }

        if (toAdd.isEmpty()) {
            return Result.success(BulkAddResult(0, skippedDuplicates, skippedEmpty))
        }

        dao.upsertStudents(
            toAdd.map { CachedStudentEntity(it.id, uid, it.standardId, it.name, CacheJson.encodeStringList(it.subjectIds), it.rollOrder) }
        )

        return runFirestoreWriteResult(OperationType.CREATE, "users/$uid/students") {
            toAdd.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { student ->
                    batch.set(
                        userDoc(uid).collection("students").document(student.id),
                        mapOf(
                            "userId" to uid,
                            "standardId" to student.standardId,
                            "name" to student.name,
                            "subjectIds" to student.subjectIds,
                            "rollOrder" to student.rollOrder.toLong(),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        )
                    )
                }
                batch.commit().await()
            }
            BulkAddResult(toAdd.size, skippedDuplicates, skippedEmpty)
        }
    }

    suspend fun updateStudent(
        studentId: String,
        newName: String,
        subjectIds: List<String>,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val clean = newName.trim().take(100)
        if (clean.isEmpty()) return Result.failure(IllegalArgumentException("Student name cannot be empty."))
        val cleanSubs = subjectIds.distinct().take(50)
        return runFirestoreWrite(OperationType.UPDATE, "users/$uid/students/$studentId") {
            userDoc(uid).collection("students").document(studentId).update(
                mapOf(
                    "name" to clean,
                    "subjectIds" to cleanSubs,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
    }

    suspend fun deleteStudentCascade(
        student: StudentItem,
        sheetsInStandard: List<AttendanceSheetItem>,
        testsInStandard: List<TestRecordItem>,
    ): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        dao.deleteStudent(uid, student.id)
        return runFirestoreWrite(OperationType.DELETE, "users/$uid/students/${student.id}") {
            val batch = db.batch()
            batch.delete(userDoc(uid).collection("students").document(student.id))
            sheetsInStandard.forEach { sheet ->
                if (sheet.records.containsKey(student.id)) {
                    val cleaned = sheet.records.toMutableMap().apply { remove(student.id) }
                    batch.update(
                        userDoc(uid).collection("attendance").document(sheet.id),
                        mapOf("records" to cleaned, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
            }
            val suffix = "__${student.id}"
            testsInStandard.forEach { test ->
                if (test.marks.keys.any { it.endsWith(suffix) }) {
                    val cleaned = test.marks.filterKeys { !it.endsWith(suffix) }
                    batch.update(
                        userDoc(uid).collection("tests").document(test.id),
                        mapOf("marks" to cleaned, "updatedAt" to FieldValue.serverTimestamp())
                    )
                }
            }
            batch.commit().await()
        }
    }

    // ---- Attendance Sheet Mutations ----

    suspend fun createAttendanceSheet(
        standardId: String,
        title: String,
        subjectName: String,
        date: String,
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanTitle = title.trim().take(120).ifEmpty { "Test Attendance" }
        val cleanSub = subjectName.trim().take(80)
        val cleanDate = date.trim().take(20).ifEmpty { todayIsoDate() }
        val id = newDocId("att")
        val now = System.currentTimeMillis()
        dao.upsertAttendance(listOf(CachedAttendanceEntity(id, uid, standardId, cleanTitle, cleanSub, cleanDate, "{}", now)))
        return runFirestoreWriteResult(OperationType.CREATE, "users/$uid/attendance/$id") {
            userDoc(uid).collection("attendance").document(id).set(
                mapOf(
                    "userId" to uid,
                    "standardId" to standardId,
                    "title" to cleanTitle,
                    "subjectName" to cleanSub,
                    "date" to cleanDate,
                    "records" to emptyMap<String, String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            id
        }
    }

    suspend fun updateAttendanceSheet(sheet: AttendanceSheetItem): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanTitle = sheet.title.trim().take(120).ifEmpty { "Test Attendance" }
        val cleanSub = sheet.subjectName.trim().take(80)
        val cleanDate = sheet.date.trim().take(20).ifEmpty { todayIsoDate() }
        val now = System.currentTimeMillis()
        dao.upsertAttendance(
            listOf(
                CachedAttendanceEntity(
                    sheet.id, uid, sheet.standardId, cleanTitle, cleanSub, cleanDate,
                    CacheJson.encodeStringMap(sheet.records), now
                )
            )
        )
        return runFirestoreWrite(OperationType.UPDATE, "users/$uid/attendance/${sheet.id}") {
            userDoc(uid).collection("attendance").document(sheet.id).update(
                mapOf(
                    "title" to cleanTitle,
                    "subjectName" to cleanSub,
                    "date" to cleanDate,
                    "records" to sheet.records,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
    }

    suspend fun deleteAttendanceSheet(sheetId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        dao.deleteAttendance(uid, sheetId)
        return runFirestoreWrite(OperationType.DELETE, "users/$uid/attendance/$sheetId") {
            userDoc(uid).collection("attendance").document(sheetId).delete().await()
        }
    }

    // ---- Marks Test Record Mutations ----

    suspend fun createTestRecord(
        standardId: String,
        className: String,
        testName: String,
        date: String,
        subjects: List<SubjectItem>,
    ): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanClass = className.trim().take(100)
        val cleanTest = testName.trim().take(120).ifEmpty { "Unit Test" }
        val cleanDate = date.trim().take(20).ifEmpty { todayIsoDate() }
        val maxMap = subjects.associate { it.id to it.maxMarks.coerceIn(1, 10000) }
        val id = newDocId("tst")
        val now = System.currentTimeMillis()
        dao.upsertTests(
            listOf(
                CachedTestEntity(
                    id, uid, standardId, cleanClass, cleanTest, cleanDate,
                    CacheJson.encodeIntMap(maxMap), "{}", now
                )
            )
        )
        return runFirestoreWriteResult(OperationType.CREATE, "users/$uid/tests/$id") {
            userDoc(uid).collection("tests").document(id).set(
                mapOf(
                    "userId" to uid,
                    "standardId" to standardId,
                    "className" to cleanClass,
                    "testName" to cleanTest,
                    "date" to cleanDate,
                    "subjectMaxMarks" to maxMap.mapValues { it.value.toLong() },
                    "marks" to emptyMap<String, String>(),
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            id
        }
    }

    suspend fun updateTestRecord(test: TestRecordItem): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanClass = test.className.trim().take(100)
        val cleanTest = test.testName.trim().take(120).ifEmpty { "Unit Test" }
        val cleanDate = test.date.trim().take(20).ifEmpty { todayIsoDate() }
        val now = System.currentTimeMillis()
        dao.upsertTests(
            listOf(
                CachedTestEntity(
                    test.id, uid, test.standardId, cleanClass, cleanTest, cleanDate,
                    CacheJson.encodeIntMap(test.subjectMaxMarks), CacheJson.encodeStringMap(test.marks), now
                )
            )
        )
        return runFirestoreWrite(OperationType.UPDATE, "users/$uid/tests/${test.id}") {
            userDoc(uid).collection("tests").document(test.id).update(
                mapOf(
                    "className" to cleanClass,
                    "testName" to cleanTest,
                    "date" to cleanDate,
                    "subjectMaxMarks" to test.subjectMaxMarks.mapValues { it.value.coerceIn(1, 10000).toLong() },
                    "marks" to test.marks,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
    }

    suspend fun deleteTestRecord(testId: String): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        dao.deleteTest(uid, testId)
        return runFirestoreWrite(OperationType.DELETE, "users/$uid/tests/$testId") {
            userDoc(uid).collection("tests").document(testId).delete().await()
        }
    }

    // ---- Backup & Restore (JSON) ----

    fun buildBackupJson(
        profile: TeacherProfileItem?,
        standards: List<StandardItem>,
        subjects: List<SubjectItem>,
        students: List<StudentItem>,
        sheets: List<AttendanceSheetItem>,
        tests: List<TestRecordItem>,
    ): String {
        val root = JSONObject()
        root.put("version", 1)
        root.put("exportedAt", todayIsoDate())
        root.put("profile", JSONObject().apply {
            put("displayName", profile?.displayName ?: "")
            put("schoolName", profile?.schoolName ?: "")
            put("themeMode", profile?.themeMode?.name ?: ThemeMode.SYSTEM.name)
        })
        root.put("standards", JSONArray().apply {
            standards.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                })
            }
        })
        root.put("subjects", JSONArray().apply {
            subjects.forEach { s ->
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
            students.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("standardId", s.standardId)
                    put("name", s.name)
                    put("subjectIds", JSONArray(s.subjectIds))
                    put("rollOrder", s.rollOrder)
                })
            }
        })
        root.put("attendance", JSONArray().apply {
            sheets.forEach { sh ->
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
            tests.forEach { t ->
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

    suspend fun importBackupJson(jsonText: String): Result<String> {
        val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Not signed in"))
        return try {
            val root = JSONObject(jsonText)
            val stdArr = root.optJSONArray("standards") ?: JSONArray()
            val subArr = root.optJSONArray("subjects") ?: JSONArray()
            val stuArr = root.optJSONArray("students") ?: JSONArray()
            val attArr = root.optJSONArray("attendance") ?: JSONArray()
            val tstArr = root.optJSONArray("tests") ?: JSONArray()

            val batchWrites = mutableListOf<Pair<com.google.firebase.firestore.DocumentReference, Map<String, Any>>>()

            for (i in 0 until stdArr.length()) {
                val obj = stdArr.getJSONObject(i)
                val id = sanitizeId(obj.optString("id"), "std")
                val name = obj.optString("name").trim().take(80)
                if (name.isEmpty()) continue
                batchWrites.add(
                    userDoc(uid).collection("standards").document(id) to mapOf(
                        "userId" to uid, "name" to name,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            for (i in 0 until subArr.length()) {
                val obj = subArr.getJSONObject(i)
                val id = sanitizeId(obj.optString("id"), "sub")
                val stdId = sanitizeId(obj.optString("standardId"), "std")
                val name = obj.optString("name").trim().take(60)
                if (name.isEmpty()) continue
                batchWrites.add(
                    userDoc(uid).collection("subjects").document(id) to mapOf(
                        "userId" to uid, "standardId" to stdId, "name" to name,
                        "maxMarks" to obj.optInt("maxMarks", 100).coerceIn(1, 10000).toLong(),
                        "sortOrder" to obj.optInt("sortOrder", i).coerceIn(0, 10000).toLong(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            for (i in 0 until stuArr.length()) {
                val obj = stuArr.getJSONObject(i)
                val id = sanitizeId(obj.optString("id"), "stu")
                val stdId = sanitizeId(obj.optString("standardId"), "std")
                val name = obj.optString("name").trim().take(100)
                if (name.isEmpty()) continue
                val subs = obj.optJSONArray("subjectIds")?.let { arr ->
                    List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }.take(50)
                } ?: emptyList()
                batchWrites.add(
                    userDoc(uid).collection("students").document(id) to mapOf(
                        "userId" to uid, "standardId" to stdId, "name" to name,
                        "subjectIds" to subs,
                        "rollOrder" to obj.optInt("rollOrder", i + 1).coerceIn(0, 100000).toLong(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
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
                batchWrites.add(
                    userDoc(uid).collection("attendance").document(id) to mapOf(
                        "userId" to uid, "standardId" to stdId, "title" to title,
                        "subjectName" to obj.optString("subjectName").trim().take(80),
                        "date" to obj.optString("date").trim().take(20).ifEmpty { todayIsoDate() },
                        "records" to recMap,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            for (i in 0 until tstArr.length()) {
                val obj = tstArr.getJSONObject(i)
                val id = sanitizeId(obj.optString("id"), "tst")
                val stdId = sanitizeId(obj.optString("standardId"), "std")
                val testName = obj.optString("testName").trim().take(120).ifEmpty { "Test" }
                val maxObj = obj.optJSONObject("subjectMaxMarks") ?: JSONObject()
                val maxMap = buildMap<String, Long> {
                    maxObj.keys().forEach { k -> put(k, maxObj.optInt(k, 100).coerceIn(1, 10000).toLong()) }
                }
                val marksObj = obj.optJSONObject("marks") ?: JSONObject()
                val marksMap = buildMap<String, String> {
                    marksObj.keys().forEach { k -> put(k, marksObj.optString(k)) }
                }
                batchWrites.add(
                    userDoc(uid).collection("tests").document(id) to mapOf(
                        "userId" to uid, "standardId" to stdId,
                        "className" to obj.optString("className").trim().take(100),
                        "testName" to testName,
                        "date" to obj.optString("date").trim().take(20).ifEmpty { todayIsoDate() },
                        "subjectMaxMarks" to maxMap,
                        "marks" to marksMap,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }

            batchWrites.chunked(400).forEach { chunk ->
                val batch = db.batch()
                chunk.forEach { (ref, map) -> batch.set(ref, map) }
                batch.commit().await()
            }
            Result.success("Imported ${stdArr.length()} standards & ${stuArr.length()} students")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e("ClassRepository", "Backup import failed", e)
            handleFirestoreError(e, OperationType.WRITE, "users/$uid/backup")
            Result.failure(Exception("Could not import backup: ${e.localizedMessage ?: "Invalid JSON file"}"))
        }
    }

    // ---- Delete Entire User Account Data ----

    suspend fun deleteAllUserData(
        userId: String,
        standards: List<StandardItem>,
        subjects: List<SubjectItem>,
        students: List<StudentItem>,
        sheets: List<AttendanceSheetItem>,
        tests: List<TestRecordItem>,
    ): Result<Unit> = runFirestoreWrite(OperationType.DELETE, "users/$userId") {
        val refs = buildList {
            standards.forEach { add(userDoc(userId).collection("standards").document(it.id)) }
            subjects.forEach { add(userDoc(userId).collection("subjects").document(it.id)) }
            students.forEach { add(userDoc(userId).collection("students").document(it.id)) }
            sheets.forEach { add(userDoc(userId).collection("attendance").document(it.id)) }
            tests.forEach { add(userDoc(userId).collection("tests").document(it.id)) }
            add(userDoc(userId))
        }
        deleteRefsInBatches(refs)
        dao.clearStandards(userId)
        dao.clearSubjects(userId)
        dao.clearStudents(userId)
        dao.clearAttendance(userId)
        dao.clearTests(userId)
        dao.clearProfile(userId)
    }

    private suspend fun deleteRefsInBatches(refs: List<com.google.firebase.firestore.DocumentReference>) {
        refs.chunked(400).forEach { chunk ->
            val batch = db.batch()
            chunk.forEach { batch.delete(it) }
            batch.commit().await()
        }
    }

    private suspend fun runFirestoreWrite(
        op: OperationType,
        path: String,
        block: suspend () -> Unit,
    ): Result<Unit> = try {
        block()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, op, path)
        Result.failure(e)
    }

    private suspend fun <T> runFirestoreWriteResult(
        op: OperationType,
        path: String,
        block: suspend () -> T,
    ): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, op, path)
        Result.failure(e)
    }

    private fun newDocId(prefix: String): String =
        "${prefix}_${UUID.randomUUID().toString().replace("-", "").take(16)}"

    private fun sanitizeId(raw: String, prefix: String): String {
        val cleaned = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").take(100)
        return cleaned.ifEmpty { newDocId(prefix) }
    }
}
