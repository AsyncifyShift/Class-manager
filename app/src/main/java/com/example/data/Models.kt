package com.example.data

import androidx.compose.runtime.Immutable
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

const val DEFAULT_CLASS_NAME = "Educate Academy"

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

enum class UserRole {
    OWNER,
    PARENT;

    companion object {
        fun fromRaw(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: OWNER
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

// ---- Clean Domain UI Models ----

@Immutable
data class TeacherProfileItem(
    val userId: String,
    val displayName: String,
    val schoolName: String,
    val email: String,
    val themeMode: ThemeMode,
    val starterSeeded: Boolean,
)

@Immutable
data class StandardItem(
    val id: String,
    val name: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)

@Immutable
data class SubjectItem(
    val id: String,
    val standardId: String,
    val name: String,
    val maxMarks: Int,
    val sortOrder: Int,
)

enum class FeeStatus(val label: String) {
    NOT_SET("Not set"),
    PAID("Paid"),
    PARTIAL("Partial"),
    UNPAID("Unpaid"),
}

@Immutable
data class StudentItem(
    val id: String,
    val standardId: String,
    val name: String,
    val subjectIds: List<String>,
    val rollOrder: Int,
    val parentPhone: String = "",
    val totalFees: Double = 0.0,
    val paidFees: Double = 0.0,
    val feeDueDate: String = "",
    val customId: String = "",
    val parentPin: String = "",
    val teacherRemarks: String = "",
) {
    val pendingFees: Double
        get() = (totalFees - paidFees).coerceAtLeast(0.0)

    val feeStatus: FeeStatus
        get() = when {
            totalFees <= 0.0 -> FeeStatus.NOT_SET
            pendingFees <= 0.0 -> FeeStatus.PAID
            paidFees > 0.0 -> FeeStatus.PARTIAL
            else -> FeeStatus.UNPAID
        }
}

@Immutable
data class FeeStats(
    val totalExpected: Double,
    val totalCollected: Double,
    val totalPending: Double,
    val unpaidOrPartialCount: Int,
    val paidCount: Int,
)

fun computeFeeStats(students: List<StudentItem>): FeeStats {
    var expected = 0.0
    var collected = 0.0
    var pending = 0.0
    var dueCount = 0
    var paidCount = 0
    for (s in students) {
        if (s.totalFees > 0.0) {
            expected += s.totalFees
            collected += s.paidFees.coerceAtLeast(0.0).coerceAtMost(s.totalFees)
            val rem = s.pendingFees
            pending += rem
            if (rem > 0.0) dueCount++ else paidCount++
        }
    }
    return FeeStats(
        totalExpected = expected,
        totalCollected = collected,
        totalPending = pending,
        unpaidOrPartialCount = dueCount,
        paidCount = paidCount,
    )
}

fun formatFeeAmount(amount: Double): String {
    val safe = if (amount < 0.0) 0.0 else amount
    return if (safe % 1.0 == 0.0) {
        "₹${safe.toLong()}"
    } else {
        "₹${String.format(Locale.US, "%.2f", safe)}"
    }
}

fun sanitizePhoneInput(raw: String): String =
    raw.filter { it.isDigit() || it == '+' || it == ' ' || it == '-' }.take(20)

fun normalizeCustomId(raw: String): String =
    raw.trim()
        .uppercase(Locale.US)
        .filter { it.isLetterOrDigit() || it == '-' || it == '_' }
        .take(24)

fun generateStandardPrefix(standardName: String): String {
    val letters = standardName.trim().filter { it.isLetter() }.take(2).uppercase(Locale.US)
    val digits = standardName.trim().filter { it.isDigit() }.take(2)
    val combined = (letters + digits).ifEmpty { "ST" }
    return combined
}

fun generateUniqueCustomId(
    standardName: String,
    rollOrder: Int,
    takenIdsUpper: Set<String>,
): String {
    val prefix = generateStandardPrefix(standardName)
    var num = rollOrder.coerceAtLeast(1)
    repeat(1000) {
        val candidate = String.format(Locale.US, "%s-%03d", prefix, num)
        if (candidate !in takenIdsUpper) return candidate
        num++
    }
    return "$prefix-${System.currentTimeMillis() % 100000}"
}

private val pinRandom = SecureRandom()

fun sanitizeParentPin(raw: String): String =
    raw.filter(Char::isDigit).take(6)

fun isValidParentPin(raw: String): Boolean {
    val clean = raw.trim()
    return clean.length in 4..6 && clean.all(Char::isDigit)
}

fun generateParentPin(): String =
    String.format(Locale.US, "%06d", pinRandom.nextInt(1_000_000))

fun computeParentAccessKey(rawCustomId: String, rawPin: String): String {
    val normId = normalizeCustomId(rawCustomId)
    val cleanPin = sanitizeParentPin(rawPin)
    if (normId.isBlank() || !isValidParentPin(cleanPin)) return ""
    val digest = MessageDigest.getInstance("SHA-256")
        .digest("$normId:$cleanPin".toByteArray(Charsets.UTF_8))
    return digest.joinToString("") { "%02x".format(it) }
}

@Immutable
data class AttendanceSheetItem(
    val id: String,
    val standardId: String,
    val title: String,
    val subjectName: String,
    val date: String,
    val records: Map<String, String>, // studentId -> "P" | "A"
    val updatedAtMillis: Long,
)

@Immutable
data class TestRecordItem(
    val id: String,
    val standardId: String,
    val className: String,
    val testName: String,
    val date: String,
    val subjectMaxMarks: Map<String, Int>,
    val marks: Map<String, String>, // "${subjectId}__${studentId}" -> value
    val updatedAtMillis: Long,
) {
    fun maxForSubject(subject: SubjectItem): Int =
        subjectMaxMarks[subject.id]?.takeIf { it > 0 } ?: subject.maxMarks

    fun rawMark(subjectId: String, studentId: String): String =
        marks[markKey(subjectId, studentId)].orEmpty()

    companion object {
        fun markKey(subjectId: String, studentId: String): String = "${subjectId}__${studentId}"
    }
}

// ---- Mark Parsing & Analytics ----

enum class MarkGrade {
    HIGH,    // >= 70%
    MEDIUM,  // 50–69.9%
    LOW,     // < 50%
    ABSENT,  // A / Abs
    EXAM,    // E
    EMPTY,
}

@Immutable
data class ParsedMark(
    val rawDisplay: String,
    val numericScore: Double?,
    val percent: Double?,
    val grade: MarkGrade,
    val exceedsMax: Boolean,
)

fun parseMark(raw: String, maxMarks: Int): ParsedMark {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) {
        return ParsedMark("—", null, null, MarkGrade.EMPTY, false)
    }
    val lower = trimmed.lowercase(Locale.US)
    if (lower == "a" || lower == "abs" || lower == "absent") {
        return ParsedMark("Abs", null, null, MarkGrade.ABSENT, false)
    }
    if (lower == "e" || lower == "exam" || lower == "ex") {
        return ParsedMark("Exam", null, null, MarkGrade.EXAM, false)
    }
    val number = trimmed.toDoubleOrNull()
    if (number == null || number < 0.0) {
        return ParsedMark(trimmed, null, null, MarkGrade.EMPTY, false)
    }
    val safeMax = maxMarks.coerceAtLeast(1)
    val exceeds = number > safeMax
    val pct = (number / safeMax.toDouble()) * 100.0
    val grade = when {
        pct >= 70.0 -> MarkGrade.HIGH
        pct >= 50.0 -> MarkGrade.MEDIUM
        else -> MarkGrade.LOW
    }
    val formatted = if (number % 1.0 == 0.0) number.toInt().toString() else String.format(Locale.US, "%.1f", number)
    return ParsedMark(formatted, number, pct, grade, exceeds)
}

@Immutable
data class SubjectStats(
    val studentCount: Int,
    val scoredCount: Int,
    val averageText: String,
    val highestText: String,
)

fun computeSubjectStats(
    students: List<StudentItem>,
    subject: SubjectItem,
    test: TestRecordItem,
): SubjectStats {
    val maxMarks = test.maxForSubject(subject)
    val scores = students.mapNotNull { student ->
        parseMark(test.rawMark(subject.id, student.id), maxMarks).numericScore
    }
    val avg = if (scores.isEmpty()) "—" else {
        val value = scores.average()
        if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)
    }
    val highest = if (scores.isEmpty()) "—" else {
        val value = scores.max()
        if (value % 1.0 == 0.0) value.toInt().toString() else String.format(Locale.US, "%.1f", value)
    }
    return SubjectStats(
        studentCount = students.size,
        scoredCount = scores.size,
        averageText = avg,
        highestText = highest,
    )
}

@Immutable
data class AttendanceStats(
    val total: Int,
    val present: Int,
    val absent: Int,
    val percent: Int,
)

fun computeAttendanceStats(
    students: List<StudentItem>,
    records: Map<String, String>,
): AttendanceStats {
    val total = students.size
    var present = 0
    var absent = 0
    for (s in students) {
        when (records[s.id]) {
            "P" -> present++
            "A" -> absent++
        }
    }
    val marked = present + absent
    val pct = if (marked == 0) 0 else ((present.toDouble() / marked.toDouble()) * 100.0).roundToInt()
    return AttendanceStats(total = total, present = present, absent = absent, percent = pct)
}

fun todayIsoDate(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

fun sanitizeFileSegment(input: String): String =
    input.trim()
        .replace(Regex("[^a-zA-Z0-9]+"), "_")
        .trim('_')
        .take(40)
        .ifEmpty { "Class" }

enum class MarkSortColumn { NO, NAME, MARKS }

data class BulkAddResult(
    val added: Int,
    val skippedDuplicates: Int,
    val skippedEmpty: Int,
)
