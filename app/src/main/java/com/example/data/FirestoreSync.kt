package com.example.data

import android.content.Context
import android.util.Log
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.roundToInt

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: OperationType,
    path: String?,
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val currentUser = try {
        Firebase.auth.currentUser
    } catch (_: Exception) {
        null
    }

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

/**
 * Non-PII read-only parent report returned from `/parentReports/{accessKey}`.
 * Keyed by SHA-256("NORMALIZED_CUSTOM_ID:PIN").
 * Contains zero parent phone numbers, emails, or plaintext PINs.
 */
@Keep
@IgnoreExtraProperties
data class CloudParentReport(
    val customId: String = "",
    val studentName: String = "",
    val standardName: String = "",
    val schoolName: String = DEFAULT_CLASS_NAME,
    val totalFees: Double = 0.0,
    val paidFees: Double = 0.0,
    val feeDueDate: String = "",
    val teacherRemarks: String = "",
    val attendanceEntries: List<CloudParentAttendanceEntry> = emptyList(),
    val testEntries: List<CloudParentTestEntry> = emptyList(),
)

sealed interface ParentReportStreamEvent {
    data class Loaded(val report: CloudParentReport) : ParentReportStreamEvent
    data object NotFound : ParentReportStreamEvent
    data class Error(val message: String, val isOffline: Boolean) : ParentReportStreamEvent
}

@Keep
@IgnoreExtraProperties
data class CloudParentAttendanceEntry(
    val title: String = "",
    val subjectName: String = "",
    val date: String = "",
    val status: String = "",
)

@Keep
@IgnoreExtraProperties
data class CloudParentTestEntry(
    val testName: String = "",
    val date: String = "",
    val totalObtained: Double = 0.0,
    val totalMax: Int = 0,
    val rows: List<CloudParentMarkRow> = emptyList(),
)

@Keep
@IgnoreExtraProperties
data class CloudParentMarkRow(
    val subjectName: String = "",
    val displayScore: String = "",
    val maxMarks: Int = 0,
    val percent: Double? = null,
    val gradeName: String = MarkGrade.EMPTY.name,
)

class FirestoreSyncManager(
    private val db: FirebaseFirestore,
) {
    constructor(context: Context) : this(
        db = FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun currentUid(): String? =
        try {
            Firebase.auth.currentUser?.uid?.takeIf { it.isNotBlank() }
        } catch (_: Exception) {
            null
        }

    private fun requireUid(): String =
        currentUid() ?: throw IllegalStateException("Please sign in with Google to sync data.")

    private fun userRoot(uid: String) = db.collection("users").document(uid)

    // ---- One-Time Safe Cloud Bootstrap & Local→Cloud Migration ----

    suspend fun bootstrapAndMigrateLocalIfNeeded(
        uid: String,
        dao: ClassDao,
        localUserId: String,
        defaultDisplayName: String,
    ): Result<Int> {
        return try {
            require(uid.isNotBlank()) { "User ID must not be blank." }
            val profileRef = userRoot(uid).collection("profile").document("main")
            val existingProfileSnap = profileRef.get().await()
            val localProfile = dao.getProfile(localUserId)
            val resolvedSchool = localProfile?.schoolName?.trim()?.ifEmpty { DEFAULT_CLASS_NAME }
                ?: DEFAULT_CLASS_NAME
            val resolvedName = localProfile?.displayName?.trim()?.ifEmpty { defaultDisplayName.ifBlank { "Teacher" } }
                ?: defaultDisplayName.ifBlank { "Teacher" }
            if (!existingProfileSnap.exists()) {
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to resolvedName.take(80),
                    "schoolName" to resolvedSchool.take(120),
                    "themeMode" to (localProfile?.themeMode ?: ThemeMode.SYSTEM.name),
                    "starterSeeded" to true,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                profileRef.set(payload).await()
            }

            // If cloud has no standards yet but local Room has existing user data, upload everything once.
            val cloudStandards = userRoot(uid).collection("standards").limit(1).get().await()
            val localStandards = dao.getAllStandards(localUserId)
            if (cloudStandards.isEmpty && localStandards.isNotEmpty()) {
                val localSubjects = dao.getAllSubjects(localUserId)
                val localStudents = dao.getAllStudents(localUserId)
                val localSheets = dao.getAllAttendance(localUserId)
                val localTests = dao.getAllTests(localUserId)

                localStandards.forEach { pushStandard(uid, it) }
                localSubjects.forEach { pushSubject(uid, it) }
                localStudents.forEach { pushStudent(uid, it) }
                localSheets.forEach { pushAttendance(uid, it) }
                localTests.forEach { pushTest(uid, it) }

                syncAllParentReports(
                    uid = uid,
                    schoolName = resolvedSchool,
                    standards = localStandards.map { StandardItem(it.id, it.name, it.createdAtMillis, it.updatedAtMillis) },
                    subjects = localSubjects.map { SubjectItem(it.id, it.standardId, it.name, it.maxMarks, it.sortOrder) },
                    students = localStudents.map {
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
                    },
                    sheets = localSheets.map {
                        AttendanceSheetItem(
                            id = it.id,
                            standardId = it.standardId,
                            title = it.title,
                            subjectName = it.subjectName,
                            date = it.date,
                            records = CacheJson.decodeStringMap(it.recordsJson),
                            updatedAtMillis = it.updatedAtMillis,
                        )
                    },
                    tests = localTests.map {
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
                    },
                )
                Result.success(localStudents.size)
            } else {
                Result.success(0)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            Result.failure(e)
        }
    }

    // ---- Real-Time Cloud → Local Room Mirroring ----

    fun startListeners(
        uid: String,
        scope: CoroutineScope,
        dao: ClassDao,
        localUserId: String,
        onError: (String) -> Unit,
    ): List<Job> {
        if (uid.isBlank()) return emptyList()
        val jobs = mutableListOf<Job>()

        jobs += scope.launch {
            val path = "users/$uid/profile"
            userRoot(uid).collection("profile")
                .snapshots()
                .catch { error ->
                    val fsErr = extractFirestoreError(error)
                    if (fsErr == null && error is CancellationException) throw error
                    if (currentUid() == uid) {
                        handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
                        onError("Cloud sync issue: ${(fsErr ?: error).localizedMessage ?: "Check connection"}")
                    }
                }
                .collect { snap ->
                    val doc = snap.documents.firstOrNull { it.id == "main" } ?: return@collect
                    val data = doc.data ?: return@collect
                    val displayName = (data["displayName"] as? String).orEmpty().ifBlank { "Teacher" }
                    val schoolName = (data["schoolName"] as? String).orEmpty().ifBlank { DEFAULT_CLASS_NAME }
                    val themeMode = (data["themeMode"] as? String).orEmpty().ifBlank { ThemeMode.SYSTEM.name }
                    val starterSeeded = (data["starterSeeded"] as? Boolean) ?: true
                    dao.upsertProfile(
                        CachedProfileEntity(
                            userId = localUserId,
                            displayName = displayName,
                            schoolName = schoolName,
                            email = Firebase.auth.currentUser?.email.orEmpty(),
                            themeMode = themeMode,
                            starterSeeded = starterSeeded,
                        )
                    )
                }
        }

        jobs += scope.launch {
            val path = "users/$uid/standards"
            userRoot(uid).collection("standards")
                .snapshots()
                .catch { error -> logListenerError(uid, path, error, onError) }
                .collect { snap ->
                    val items = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val name = (data["name"] as? String)?.trim().orEmpty()
                        if (name.isEmpty()) return@mapNotNull null
                        CachedStandardEntity(
                            id = doc.id,
                            userId = localUserId,
                            name = name,
                            createdAtMillis = (data["createdAtMillis"] as? Number)?.toLong() ?: 0L,
                            updatedAtMillis = (data["updatedAtMillis"] as? Number)?.toLong() ?: 0L,
                        )
                    }
                    dao.replaceStandards(localUserId, items)
                }
        }

        jobs += scope.launch {
            val path = "users/$uid/subjects"
            userRoot(uid).collection("subjects")
                .snapshots()
                .catch { error -> logListenerError(uid, path, error, onError) }
                .collect { snap ->
                    val items = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val name = (data["name"] as? String)?.trim().orEmpty()
                        if (name.isEmpty()) return@mapNotNull null
                        CachedSubjectEntity(
                            id = doc.id,
                            userId = localUserId,
                            standardId = (data["standardId"] as? String).orEmpty(),
                            name = name,
                            maxMarks = (data["maxMarks"] as? Number)?.toInt()?.coerceIn(1, 10000) ?: 100,
                            sortOrder = (data["sortOrder"] as? Number)?.toInt() ?: 0,
                        )
                    }
                    dao.replaceSubjects(localUserId, items)
                }
        }

        jobs += scope.launch {
            val path = "users/$uid/students"
            userRoot(uid).collection("students")
                .snapshots()
                .catch { error -> logListenerError(uid, path, error, onError) }
                .collect { snap ->
                    val items = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val name = (data["name"] as? String)?.trim().orEmpty()
                        if (name.isEmpty()) return@mapNotNull null
                        val rawSubs = (data["subjectIds"] as? List<*>)
                            ?.mapNotNull { it as? String }
                            ?.filter { it.isNotBlank() }
                            .orEmpty()
                        CachedStudentEntity(
                            id = doc.id,
                            userId = localUserId,
                            standardId = (data["standardId"] as? String).orEmpty(),
                            name = name,
                            subjectIdsJson = CacheJson.encodeStringList(rawSubs),
                            rollOrder = (data["rollOrder"] as? Number)?.toInt() ?: 0,
                            parentPhone = (data["parentPhone"] as? String).orEmpty(),
                            totalFees = (data["totalFees"] as? Number)?.toDouble() ?: 0.0,
                            paidFees = (data["paidFees"] as? Number)?.toDouble() ?: 0.0,
                            feeDueDate = (data["feeDueDate"] as? String).orEmpty(),
                            customId = normalizeCustomId((data["customId"] as? String).orEmpty()),
                            parentPin = sanitizeParentPin((data["parentPin"] as? String).orEmpty()),
                            teacherRemarks = (data["teacherRemarks"] as? String).orEmpty(),
                        )
                    }
                    dao.replaceStudents(localUserId, items)
                }
        }

        jobs += scope.launch {
            val path = "users/$uid/attendance"
            userRoot(uid).collection("attendance")
                .snapshots()
                .catch { error -> logListenerError(uid, path, error, onError) }
                .collect { snap ->
                    val items = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val rawRec = (data["records"] as? Map<*, *>)
                            ?.entries
                            ?.mapNotNull { (k, v) ->
                                val ks = k as? String ?: return@mapNotNull null
                                val vs = v as? String ?: return@mapNotNull null
                                ks to vs
                            }
                            ?.toMap()
                            .orEmpty()
                        CachedAttendanceEntity(
                            id = doc.id,
                            userId = localUserId,
                            standardId = (data["standardId"] as? String).orEmpty(),
                            title = (data["title"] as? String).orEmpty().ifBlank { "Attendance" },
                            subjectName = (data["subjectName"] as? String).orEmpty(),
                            date = (data["date"] as? String).orEmpty().ifBlank { todayIsoDate() },
                            recordsJson = CacheJson.encodeStringMap(rawRec),
                            updatedAtMillis = (data["updatedAtMillis"] as? Number)?.toLong() ?: 0L,
                        )
                    }
                    dao.replaceAttendance(localUserId, items)
                }
        }

        jobs += scope.launch {
            val path = "users/$uid/tests"
            userRoot(uid).collection("tests")
                .snapshots()
                .catch { error -> logListenerError(uid, path, error, onError) }
                .collect { snap ->
                    val items = snap.documents.mapNotNull { doc ->
                        val data = doc.data ?: return@mapNotNull null
                        val rawMax = (data["subjectMaxMarks"] as? Map<*, *>)
                            ?.entries
                            ?.mapNotNull { (k, v) ->
                                val ks = k as? String ?: return@mapNotNull null
                                val vn = (v as? Number)?.toInt() ?: return@mapNotNull null
                                ks to vn
                            }
                            ?.toMap()
                            .orEmpty()
                        val rawMarks = (data["marks"] as? Map<*, *>)
                            ?.entries
                            ?.mapNotNull { (k, v) ->
                                val ks = k as? String ?: return@mapNotNull null
                                val vs = v as? String ?: return@mapNotNull null
                                ks to vs
                            }
                            ?.toMap()
                            .orEmpty()
                        CachedTestEntity(
                            id = doc.id,
                            userId = localUserId,
                            standardId = (data["standardId"] as? String).orEmpty(),
                            className = (data["className"] as? String).orEmpty(),
                            testName = (data["testName"] as? String).orEmpty().ifBlank { "Test" },
                            date = (data["date"] as? String).orEmpty().ifBlank { todayIsoDate() },
                            subjectMaxMarksJson = CacheJson.encodeIntMap(rawMax),
                            marksJson = CacheJson.encodeStringMap(rawMarks),
                            updatedAtMillis = (data["updatedAtMillis"] as? Number)?.toLong() ?: 0L,
                        )
                    }
                    dao.replaceTests(localUserId, items)
                }
        }

        return jobs
    }

    private fun logListenerError(
        uid: String,
        path: String,
        error: Throwable,
        onError: (String) -> Unit,
    ) {
        val fsErr = extractFirestoreError(error)
        if (fsErr == null && error is CancellationException) throw error
        if (currentUid() == uid) {
            handleFirestoreError(fsErr ?: error, OperationType.LIST, path)
            onError("Cloud sync paused: ${(fsErr ?: error).localizedMessage ?: "Offline"}")
        }
    }

    private fun extractFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    // ---- Cloud Writes (called whenever owner modifies data) ----

    suspend fun pushProfile(uid: String, entity: CachedProfileEntity): Result<Unit> =
        upsertPreservingCreatedAt(
            docRef = userRoot(uid).collection("profile").document("main"),
            createFields = mapOf(
                "userId" to uid,
                "displayName" to entity.displayName.trim().take(80).ifEmpty { "Teacher" },
                "schoolName" to entity.schoolName.trim().take(120),
                "themeMode" to ThemeMode.fromRaw(entity.themeMode).name,
                "starterSeeded" to entity.starterSeeded,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            updateFields = mapOf(
                "displayName" to entity.displayName.trim().take(80).ifEmpty { "Teacher" },
                "schoolName" to entity.schoolName.trim().take(120),
                "themeMode" to ThemeMode.fromRaw(entity.themeMode).name,
                "starterSeeded" to entity.starterSeeded,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )

    suspend fun pushStandard(uid: String, entity: CachedStandardEntity): Result<Unit> =
        upsertPreservingCreatedAt(
            docRef = userRoot(uid).collection("standards").document(entity.id),
            createFields = mapOf(
                "userId" to uid,
                "name" to entity.name.trim().take(80),
                "createdAtMillis" to entity.createdAtMillis.coerceAtLeast(0L),
                "updatedAtMillis" to entity.updatedAtMillis.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            updateFields = mapOf(
                "name" to entity.name.trim().take(80),
                "createdAtMillis" to entity.createdAtMillis.coerceAtLeast(0L),
                "updatedAtMillis" to entity.updatedAtMillis.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )

    suspend fun deleteStandard(uid: String, id: String): Result<Unit> =
        deleteDoc(userRoot(uid).collection("standards").document(id))

    suspend fun pushSubject(uid: String, entity: CachedSubjectEntity): Result<Unit> =
        upsertPreservingCreatedAt(
            docRef = userRoot(uid).collection("subjects").document(entity.id),
            createFields = mapOf(
                "userId" to uid,
                "standardId" to entity.standardId,
                "name" to entity.name.trim().take(60),
                "maxMarks" to entity.maxMarks.coerceIn(1, 10000),
                "sortOrder" to entity.sortOrder.coerceIn(0, 10000),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            updateFields = mapOf(
                "standardId" to entity.standardId,
                "name" to entity.name.trim().take(60),
                "maxMarks" to entity.maxMarks.coerceIn(1, 10000),
                "sortOrder" to entity.sortOrder.coerceIn(0, 10000),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )

    suspend fun deleteSubject(uid: String, id: String): Result<Unit> =
        deleteDoc(userRoot(uid).collection("subjects").document(id))

    suspend fun pushStudent(uid: String, entity: CachedStudentEntity): Result<Unit> {
        val cleanPin = sanitizeParentPin(entity.parentPin).let { if (isValidParentPin(it)) it else "" }
        val cleanRemarks = entity.teacherRemarks.trim().take(500)
        return upsertPreservingCreatedAt(
            docRef = userRoot(uid).collection("students").document(entity.id),
            createFields = mapOf(
                "userId" to uid,
                "standardId" to entity.standardId,
                "name" to entity.name.trim().take(100),
                "subjectIds" to CacheJson.decodeStringList(entity.subjectIdsJson).take(50),
                "rollOrder" to entity.rollOrder.coerceIn(0, 100000),
                "parentPhone" to entity.parentPhone.trim().take(24),
                "totalFees" to entity.totalFees.coerceAtLeast(0.0),
                "paidFees" to entity.paidFees.coerceAtLeast(0.0),
                "feeDueDate" to entity.feeDueDate.trim().take(40),
                "customId" to normalizeCustomId(entity.customId),
                "parentPin" to cleanPin,
                "teacherRemarks" to cleanRemarks,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            updateFields = mapOf(
                "standardId" to entity.standardId,
                "name" to entity.name.trim().take(100),
                "subjectIds" to CacheJson.decodeStringList(entity.subjectIdsJson).take(50),
                "rollOrder" to entity.rollOrder.coerceIn(0, 100000),
                "parentPhone" to entity.parentPhone.trim().take(24),
                "totalFees" to entity.totalFees.coerceAtLeast(0.0),
                "paidFees" to entity.paidFees.coerceAtLeast(0.0),
                "feeDueDate" to entity.feeDueDate.trim().take(40),
                "customId" to normalizeCustomId(entity.customId),
                "parentPin" to cleanPin,
                "teacherRemarks" to cleanRemarks,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    suspend fun deleteStudent(uid: String, id: String): Result<Unit> =
        deleteDoc(userRoot(uid).collection("students").document(id))

    suspend fun pushAttendance(uid: String, entity: CachedAttendanceEntity): Result<Unit> =
        upsertPreservingCreatedAt(
            docRef = userRoot(uid).collection("attendance").document(entity.id),
            createFields = mapOf(
                "userId" to uid,
                "standardId" to entity.standardId,
                "title" to entity.title.trim().take(120).ifEmpty { "Attendance" },
                "subjectName" to entity.subjectName.trim().take(80),
                "date" to entity.date.trim().take(24),
                "records" to CacheJson.decodeStringMap(entity.recordsJson),
                "updatedAtMillis" to entity.updatedAtMillis.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            updateFields = mapOf(
                "standardId" to entity.standardId,
                "title" to entity.title.trim().take(120).ifEmpty { "Attendance" },
                "subjectName" to entity.subjectName.trim().take(80),
                "date" to entity.date.trim().take(24),
                "records" to CacheJson.decodeStringMap(entity.recordsJson),
                "updatedAtMillis" to entity.updatedAtMillis.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )

    suspend fun deleteAttendance(uid: String, id: String): Result<Unit> =
        deleteDoc(userRoot(uid).collection("attendance").document(id))

    suspend fun pushTest(uid: String, entity: CachedTestEntity): Result<Unit> =
        upsertPreservingCreatedAt(
            docRef = userRoot(uid).collection("tests").document(entity.id),
            createFields = mapOf(
                "userId" to uid,
                "standardId" to entity.standardId,
                "className" to entity.className.trim().take(100),
                "testName" to entity.testName.trim().take(120).ifEmpty { "Test" },
                "date" to entity.date.trim().take(24),
                "subjectMaxMarks" to CacheJson.decodeIntMap(entity.subjectMaxMarksJson),
                "marks" to CacheJson.decodeStringMap(entity.marksJson),
                "updatedAtMillis" to entity.updatedAtMillis.coerceAtLeast(0L),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            updateFields = mapOf(
                "standardId" to entity.standardId,
                "className" to entity.className.trim().take(100),
                "testName" to entity.testName.trim().take(120).ifEmpty { "Test" },
                "date" to entity.date.trim().take(24),
                "subjectMaxMarks" to CacheJson.decodeIntMap(entity.subjectMaxMarksJson),
                "marks" to CacheJson.decodeStringMap(entity.marksJson),
                "updatedAtMillis" to entity.updatedAtMillis.coerceAtLeast(0L),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )

    suspend fun deleteTest(uid: String, id: String): Result<Unit> =
        deleteDoc(userRoot(uid).collection("tests").document(id))

    // ---- Non-PII Parent Reports Sync & Fetch ----

    suspend fun syncParentReport(
        uid: String,
        schoolName: String,
        standardName: String,
        student: StudentItem,
        subjects: List<SubjectItem>,
        sheets: List<AttendanceSheetItem>,
        tests: List<TestRecordItem>,
    ): Result<Unit> {
        val normId = normalizeCustomId(student.customId)
        val accessKey = computeParentAccessKey(normId, student.parentPin)
        if (normId.isBlank() || accessKey.isBlank()) return Result.success(Unit)
        val attEntries = sheets
            .sortedWith(compareByDescending<AttendanceSheetItem> { it.date }.thenByDescending { it.updatedAtMillis })
            .take(300)
            .map { sh ->
                mapOf(
                    "title" to sh.title.take(120),
                    "subjectName" to sh.subjectName.take(80),
                    "date" to sh.date.take(24),
                    "status" to sh.records[student.id].orEmpty(),
                )
            }

        val enrolled = student.subjectIds.toSet()
        val testEntries = tests
            .sortedWith(compareByDescending<TestRecordItem> { it.date }.thenByDescending { it.updatedAtMillis })
            .take(100)
            .mapNotNull { t ->
                val rows = subjects
                    .filter { sub ->
                        t.rawMark(sub.id, student.id).isNotBlank() || enrolled.isEmpty() || sub.id in enrolled
                    }
                    .mapNotNull { sub ->
                        val raw = t.rawMark(sub.id, student.id)
                        if (raw.isBlank()) return@mapNotNull null
                        val maxM = t.maxForSubject(sub)
                        val parsed = parseMark(raw, maxM)
                        buildMap<String, Any> {
                            put("subjectName", sub.name.take(60))
                            put("displayScore", parsed.rawDisplay)
                            put("maxMarks", maxM)
                            parsed.percent?.let { put("percent", it) }
                            put("gradeName", parsed.grade.name)
                        }
                    }
                if (rows.isEmpty()) return@mapNotNull null
                var obtained = 0.0
                var maxSum = 0
                for (r in rows) {
                    val scoreStr = r["displayScore"] as? String ?: ""
                    val num = scoreStr.toDoubleOrNull()
                    if (num != null) {
                        obtained += num
                        maxSum += (r["maxMarks"] as? Int) ?: 0
                    }
                }
                mapOf(
                    "testName" to t.testName.take(120),
                    "date" to t.date.take(24),
                    "totalObtained" to obtained,
                    "totalMax" to maxSum,
                    "rows" to rows,
                )
            }

        val docRef = db.collection("parentReports").document(accessKey)
        val cleanSchool = schoolName.trim().ifEmpty { DEFAULT_CLASS_NAME }.take(120)
        val cleanRemarks = student.teacherRemarks.trim().take(500)
        return upsertPreservingCreatedAt(
            docRef = docRef,
            createFields = mapOf(
                "ownerId" to uid,
                "customId" to normId,
                "studentName" to student.name.trim().take(100),
                "standardName" to standardName.trim().take(80),
                "schoolName" to cleanSchool,
                "totalFees" to student.totalFees.coerceAtLeast(0.0),
                "paidFees" to student.paidFees.coerceAtLeast(0.0),
                "feeDueDate" to student.feeDueDate.trim().take(40),
                "teacherRemarks" to cleanRemarks,
                "attendanceEntries" to attEntries,
                "testEntries" to testEntries,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
            updateFields = mapOf(
                "customId" to normId,
                "studentName" to student.name.trim().take(100),
                "standardName" to standardName.trim().take(80),
                "schoolName" to cleanSchool,
                "totalFees" to student.totalFees.coerceAtLeast(0.0),
                "paidFees" to student.paidFees.coerceAtLeast(0.0),
                "feeDueDate" to student.feeDueDate.trim().take(40),
                "teacherRemarks" to cleanRemarks,
                "attendanceEntries" to attEntries,
                "testEntries" to testEntries,
                "updatedAt" to FieldValue.serverTimestamp(),
            ),
        )
    }

    suspend fun deleteParentReportByKey(accessKey: String): Result<Unit> {
        if (accessKey.length != 64) return Result.success(Unit)
        return deleteDoc(db.collection("parentReports").document(accessKey))
    }

    suspend fun deleteParentReport(customId: String, parentPin: String): Result<Unit> {
        val key = computeParentAccessKey(customId, parentPin)
        if (key.isBlank()) return Result.success(Unit)
        return deleteParentReportByKey(key)
    }

    suspend fun syncAllParentReports(
        uid: String,
        schoolName: String,
        standards: List<StandardItem>,
        subjects: List<SubjectItem>,
        students: List<StudentItem>,
        sheets: List<AttendanceSheetItem>,
        tests: List<TestRecordItem>,
    ) {
        val stdById = standards.associateBy { it.id }
        val subsByStd = subjects.groupBy { it.standardId }
        val sheetsByStd = sheets.groupBy { it.standardId }
        val testsByStd = tests.groupBy { it.standardId }
        for (stu in students) {
            if (stu.customId.isBlank() || !isValidParentPin(stu.parentPin)) continue
            syncParentReport(
                uid = uid,
                schoolName = schoolName,
                standardName = stdById[stu.standardId]?.name.orEmpty(),
                student = stu,
                subjects = subsByStd[stu.standardId].orEmpty(),
                sheets = sheetsByStd[stu.standardId].orEmpty(),
                tests = testsByStd[stu.standardId].orEmpty(),
            )
        }
    }

    suspend fun fetchParentReport(rawCustomId: String, rawPin: String): Result<CloudParentReport?> {
        val normId = normalizeCustomId(rawCustomId)
        val accessKey = computeParentAccessKey(normId, rawPin)
        if (normId.isBlank() || accessKey.isBlank()) return Result.success(null)
        val path = "parentReports/$accessKey"
        return try {
            requireUid()
            val snap = db.collection("parentReports").document(accessKey).get().await()
            Result.success(snap.toCloudParentReport(normId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, path)
            Result.failure(e)
        }
    }

    /**
     * Real-time Firestore listener (`snapshots()`) for the Parent Portal.
     * Automatically emits updates whenever the owner edits marks, attendance, fees, or teacher remarks.
     */
    fun observeParentReport(rawCustomId: String, rawPin: String): Flow<ParentReportStreamEvent> {
        val normId = normalizeCustomId(rawCustomId)
        val accessKey = computeParentAccessKey(normId, rawPin)
        if (normId.isBlank() || accessKey.isBlank()) {
            return flow { emit(ParentReportStreamEvent.NotFound) }
        }
        val path = "parentReports/$accessKey"
        return db.collection("parentReports").document(accessKey)
            .snapshots()
            .map { snap ->
                val report = snap.toCloudParentReport(normId)
                if (report != null) ParentReportStreamEvent.Loaded(report)
                else ParentReportStreamEvent.NotFound
            }
            .catch { error ->
                val fsErr = extractFirestoreError(error)
                if (fsErr == null && error is CancellationException) throw error
                val cause = fsErr ?: error
                handleFirestoreError(cause, OperationType.GET, path)
                val isOffline = isNetworkOrOfflineError(cause)
                val friendly = if (isOffline) {
                    "Offline — showing last synced report. Will update automatically when reconnected."
                } else {
                    "Could not refresh report right now."
                }
                emit(ParentReportStreamEvent.Error(friendly, isOffline))
            }
    }

    private fun DocumentSnapshot.toCloudParentReport(fallbackCustomId: String): CloudParentReport? {
        if (!exists()) return null
        val data = data ?: return null
        val attRaw = (data["attendanceEntries"] as? List<*>)?.mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            CloudParentAttendanceEntry(
                title = (m["title"] as? String).orEmpty(),
                subjectName = (m["subjectName"] as? String).orEmpty(),
                date = (m["date"] as? String).orEmpty(),
                status = (m["status"] as? String).orEmpty(),
            )
        }.orEmpty()
        val testRaw = (data["testEntries"] as? List<*>)?.mapNotNull { entry ->
            val m = entry as? Map<*, *> ?: return@mapNotNull null
            val rowsRaw = (m["rows"] as? List<*>)?.mapNotNull { row ->
                val rm = row as? Map<*, *> ?: return@mapNotNull null
                CloudParentMarkRow(
                    subjectName = (rm["subjectName"] as? String).orEmpty(),
                    displayScore = (rm["displayScore"] as? String).orEmpty(),
                    maxMarks = (rm["maxMarks"] as? Number)?.toInt() ?: 0,
                    percent = (rm["percent"] as? Number)?.toDouble(),
                    gradeName = (rm["gradeName"] as? String).orEmpty().ifBlank { MarkGrade.EMPTY.name },
                )
            }.orEmpty()
            CloudParentTestEntry(
                testName = (m["testName"] as? String).orEmpty(),
                date = (m["date"] as? String).orEmpty(),
                totalObtained = (m["totalObtained"] as? Number)?.toDouble() ?: 0.0,
                totalMax = (m["totalMax"] as? Number)?.toInt() ?: 0,
                rows = rowsRaw,
            )
        }.orEmpty()
        return CloudParentReport(
            customId = (data["customId"] as? String).orEmpty().ifBlank { fallbackCustomId },
            studentName = (data["studentName"] as? String).orEmpty(),
            standardName = (data["standardName"] as? String).orEmpty(),
            schoolName = (data["schoolName"] as? String).orEmpty().ifBlank { DEFAULT_CLASS_NAME },
            totalFees = (data["totalFees"] as? Number)?.toDouble() ?: 0.0,
            paidFees = (data["paidFees"] as? Number)?.toDouble() ?: 0.0,
            feeDueDate = (data["feeDueDate"] as? String).orEmpty(),
            teacherRemarks = (data["teacherRemarks"] as? String).orEmpty(),
            attendanceEntries = attRaw,
            testEntries = testRaw,
        )
    }

    private fun isNetworkOrOfflineError(error: Throwable?): Boolean {
        val code = (error as? FirebaseFirestoreException)?.code
        return code == FirebaseFirestoreException.Code.UNAVAILABLE ||
            code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
    }

    // ---- Helper Methods ----

    private suspend fun upsertPreservingCreatedAt(
        docRef: DocumentReference,
        createFields: Map<String, Any>,
        updateFields: Map<String, Any>,
    ): Result<Unit> = try {
        val snap = docRef.get().await()
        if (snap.exists()) {
            docRef.update(updateFields).await()
        } else {
            docRef.set(createFields).await()
        }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.WRITE, docRef.path)
        Result.failure(e)
    }

    private suspend fun deleteDoc(docRef: DocumentReference): Result<Unit> = try {
        docRef.delete().await()
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, OperationType.DELETE, docRef.path)
        Result.failure(e)
    }
}
