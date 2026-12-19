package com.example.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromRaw(raw: String?): ThemeMode =
            entries.firstOrNull { it.name == raw } ?: SYSTEM
    }
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

// ---- Clean Domain UI Models ----

data class TeacherProfileItem(
    val userId: String,
    val displayName: String,
    val schoolName: String,
    val email: String,
    val themeMode: ThemeMode,
    val starterSeeded: Boolean,
)

data class StandardItem(
    val id: String,
    val name: String,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
)

data class SubjectItem(
    val id: String,
    val standardId: String,
    val name: String,
    val maxMarks: Int,
    val sortOrder: Int,
)

data class StudentItem(
    val id: String,
    val standardId: String,
    val name: String,
    val subjectIds: List<String>,
    val rollOrder: Int,
)

data class AttendanceSheetItem(
    val id: String,
    val standardId: String,
    val title: String,
    val subjectName: String,
    val date: String,
    val records: Map<String, String>, // studentId -> "P" | "A"
    val updatedAtMillis: Long,
)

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
