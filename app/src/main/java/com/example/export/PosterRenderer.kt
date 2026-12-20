package com.example.export

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import com.example.data.AttendanceSheetItem
import com.example.data.MarkGrade
import com.example.data.StudentItem
import com.example.data.SubjectItem
import com.example.data.TestRecordItem
import com.example.data.computeAttendanceStats
import com.example.data.computeSubjectStats
import com.example.data.parseMark
import kotlin.math.max

/**
 * Renders crisp 2x high-resolution PNG posters with blue→purple gradient headers,
 * striped rows, color-coded status pills, and summary KPI bars.
 */
object PosterRenderer {

    private const val WIDTH = 1440 // ~2x crisp poster width
    private const val PADDING = 48f

    private val COLOR_BG = Color.parseColor("#F4F6FC")
    private val COLOR_CARD = Color.WHITE
    private val COLOR_STRIPE = Color.parseColor("#F8FAFF")
    private val COLOR_BORDER = Color.parseColor("#E2E8F0")
    private val COLOR_TEXT_DARK = Color.parseColor("#0F172A")
    private val COLOR_TEXT_MUTED = Color.parseColor("#475569")
    private val COLOR_BLUE = Color.parseColor("#2563EB")
    private val COLOR_INDIGO = Color.parseColor("#4F46E5")
    private val COLOR_PURPLE = Color.parseColor("#7C3AED")

    private val GREEN_BG = Color.parseColor("#DCFCE7")
    private val GREEN_TEXT = Color.parseColor("#15803D")
    private val YELLOW_BG = Color.parseColor("#FEF3C7")
    private val YELLOW_TEXT = Color.parseColor("#B45309")
    private val RED_BG = Color.parseColor("#FEE2E2")
    private val RED_TEXT = Color.parseColor("#B91C1C")
    private val GRAY_BG = Color.parseColor("#E2E8F0")
    private val GRAY_TEXT = Color.parseColor("#475569")

    fun renderAttendancePoster(
        schoolName: String,
        standardName: String,
        sheet: AttendanceSheetItem,
        students: List<StudentItem>,
    ): Bitmap {
        val stats = computeAttendanceStats(students, sheet.records)
        val headerHeight = 250f
        val kpiHeight = 132f
        val tableHeaderHeight = 68f
        val rowHeight = 68f
        val footerHeight = 96f
        val rowsCount = max(students.size, 1)
        val totalHeight = (PADDING + headerHeight + 28f + kpiHeight + 28f +
            tableHeaderHeight + (rowsCount * rowHeight) + 32f + footerHeight + PADDING).toInt()

        val bitmap = Bitmap.createBitmap(WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(COLOR_BG)

        val cardRect = RectF(PADDING, PADDING, WIDTH - PADDING, totalHeight - PADDING)
        drawRoundedCard(canvas, cardRect, 36f, COLOR_CARD)

        // Gradient Header
        val headerRect = RectF(PADDING, PADDING, WIDTH - PADDING, PADDING + headerHeight)
        drawGradientHeader(canvas, headerRect, 36f)

        val titlePaint = paint(Color.WHITE, 52f, true)
        val subtitlePaint = paint(Color.parseColor("#E0E7FF"), 30f, false)
        val badgeTextPaint = paint(Color.WHITE, 26f, true)

        val topY = PADDING + 64f
        canvas.drawText(
            if (schoolName.isNotBlank()) schoolName else "EDUCATE ACADEMY",
            PADDING + 48f,
            topY,
            subtitlePaint,
        )
        canvas.drawText(sheet.title.ifBlank { "Test Attendance Sheet" }, PADDING + 48f, topY + 68f, titlePaint)
        val subLine = buildString {
            append(standardName)
            if (sheet.subjectName.isNotBlank()) append("  •  ${sheet.subjectName}")
            append("  •  ${sheet.date}")
        }
        canvas.drawText(subLine, PADDING + 48f, topY + 122f, subtitlePaint)

        // Attendance pill on right of header
        drawPill(
            canvas,
            right = WIDTH - PADDING - 48f,
            centerY = PADDING + headerHeight / 2f,
            text = "${stats.percent}% Present",
            bgColor = Color.argb(60, 255, 255, 255),
            textPaint = badgeTextPaint,
            hPad = 28f,
            height = 58f,
        )

        // KPI Row
        var y = PADDING + headerHeight + 28f
        val kpiGap = 22f
        val innerW = WIDTH - (PADDING * 2) - 96f
        val kpiW = (innerW - kpiGap * 3) / 4f
        val kpiItems = listOf(
            Triple("STUDENTS", stats.total.toString(), COLOR_INDIGO),
            Triple("PRESENT", stats.present.toString(), GREEN_TEXT),
            Triple("ABSENT", stats.absent.toString(), RED_TEXT),
            Triple("ATTENDANCE", "${stats.percent}%", COLOR_PURPLE),
        )
        kpiItems.forEachIndexed { idx, (label, value, color) ->
            val left = PADDING + 48f + idx * (kpiW + kpiGap)
            val rect = RectF(left, y, left + kpiW, y + kpiHeight)
            val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = COLOR_STRIPE }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = COLOR_BORDER
                style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            canvas.drawRoundRect(rect, 22f, 22f, boxPaint)
            canvas.drawRoundRect(rect, 22f, 22f, strokePaint)
            val lPaint = paint(COLOR_TEXT_MUTED, 22f, true).apply { textAlign = Paint.Align.CENTER }
            val vPaint = paint(color, 46f, true).apply { textAlign = Paint.Align.CENTER }
            canvas.drawText(label, rect.centerX(), rect.top + 44f, lPaint)
            canvas.drawText(value, rect.centerX(), rect.top + 102f, vPaint)
        }

        // Table Header
        y += kpiHeight + 28f
        val tableLeft = PADDING + 48f
        val tableRight = WIDTH - PADDING - 48f
        val thRect = RectF(tableLeft, y, tableRight, y + tableHeaderHeight)
        val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EEF2FF") }
        canvas.drawRoundRect(thRect, 14f, 14f, thPaint)
        val thText = paint(COLOR_INDIGO, 26f, true)
        canvas.drawText("NO.", tableLeft + 28f, y + 43f, thText)
        canvas.drawText("STUDENT NAME", tableLeft + 140f, y + 43f, thText)
        val statusHeader = paint(COLOR_INDIGO, 26f, true).apply { textAlign = Paint.Align.RIGHT }
        canvas.drawText("STATUS", tableRight - 28f, y + 43f, statusHeader)

        y += tableHeaderHeight

        // Student Rows
        val rowNumPaint = paint(COLOR_TEXT_MUTED, 27f, true)
        val rowNamePaint = paint(COLOR_TEXT_DARK, 29f, false)
        if (students.isEmpty()) {
            val emptyPaint = paint(COLOR_TEXT_MUTED, 28f, false).apply { textAlign = Paint.Align.CENTER }
            canvas.drawText("No students in this sheet", (tableLeft + tableRight) / 2f, y + 44f, emptyPaint)
            y += rowHeight
        } else {
            students.forEachIndexed { idx, student ->
                val rowRect = RectF(tableLeft, y, tableRight, y + rowHeight)
                if (idx % 2 == 1) {
                    canvas.drawRect(rowRect, Paint().apply { color = COLOR_STRIPE })
                }
                canvas.drawLine(tableLeft, y + rowHeight, tableRight, y + rowHeight, Paint().apply {
                    color = COLOR_BORDER
                    strokeWidth = 1.5f
                })
                canvas.drawText("${idx + 1}", tableLeft + 28f, y + 44f, rowNumPaint)
                canvas.drawText(truncateText(student.name, 40), tableLeft + 140f, y + 44f, rowNamePaint)

                val rec = sheet.records[student.id]
                val (label, bg, fg) = when (rec) {
                    "P" -> Triple("PRESENT", GREEN_BG, GREEN_TEXT)
                    "A" -> Triple("ABSENT", RED_BG, RED_TEXT)
                    else -> Triple("UNMARKED", GRAY_BG, GRAY_TEXT)
                }
                drawPill(
                    canvas = canvas,
                    right = tableRight - 22f,
                    centerY = y + rowHeight / 2f,
                    text = label,
                    bgColor = bg,
                    textPaint = paint(fg, 23f, true),
                    hPad = 24f,
                    height = 44f,
                )
                y += rowHeight
            }
        }

        // Footer
        val footerPaint = paint(COLOR_TEXT_MUTED, 23f, false).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText(
            "Generated by Educate Academy  •  ${sheet.date}",
            WIDTH / 2f,
            totalHeight - PADDING - 38f,
            footerPaint,
        )

        return bitmap
    }

    fun renderMarksPoster(
        schoolName: String,
        test: TestRecordItem,
        subjectsToRender: List<SubjectItem>,
        allStudents: List<StudentItem>,
    ): Bitmap {
        data class SubjectSection(
            val subject: SubjectItem,
            val maxMarks: Int,
            val enrolled: List<StudentItem>,
            val height: Float,
        )

        val rowHeight = 68f
        val sectionHeaderHeight = 144f
        val tableHeaderHeight = 60f
        val sectionGap = 34f

        val sections = subjectsToRender.map { subject ->
            val enrolled = allStudents.filter { subject.id in it.subjectIds }
            val h = sectionHeaderHeight + tableHeaderHeight + (max(enrolled.size, 1) * rowHeight) + 22f
            SubjectSection(subject, test.maxForSubject(subject), enrolled, h)
        }

        val headerHeight = 250f
        val footerHeight = 90f
        val totalSectionsHeight = sections.sumOf { it.height.toDouble() }.toFloat() +
            max(0, sections.size - 1) * sectionGap
        val totalHeight = (PADDING + headerHeight + 32f + totalSectionsHeight + footerHeight + PADDING).toInt()
            .coerceAtLeast(600)

        val bitmap = Bitmap.createBitmap(WIDTH, totalHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(COLOR_BG)

        val cardRect = RectF(PADDING, PADDING, WIDTH - PADDING, totalHeight - PADDING)
        drawRoundedCard(canvas, cardRect, 36f, COLOR_CARD)

        // Header
        val headerRect = RectF(PADDING, PADDING, WIDTH - PADDING, PADDING + headerHeight)
        drawGradientHeader(canvas, headerRect, 36f)

        val titlePaint = paint(Color.WHITE, 52f, true)
        val subtitlePaint = paint(Color.parseColor("#E0E7FF"), 30f, false)

        val topY = PADDING + 64f
        canvas.drawText(
            if (schoolName.isNotBlank()) schoolName else "EDUCATE ACADEMY",
            PADDING + 48f,
            topY,
            subtitlePaint,
        )
        canvas.drawText(test.testName.ifBlank { "Test Results" }, PADDING + 48f, topY + 68f, titlePaint)
        val subLine = buildString {
            append(test.className.ifBlank { "Class" })
            if (subjectsToRender.size == 1) append("  •  ${subjectsToRender.first().name}")
            else append("  •  ${subjectsToRender.size} Subjects")
            if (test.date.isNotBlank()) append("  •  ${test.date}")
        }
        canvas.drawText(subLine, PADDING + 48f, topY + 122f, subtitlePaint)

        // Legend pills on right
        drawPill(canvas, WIDTH - PADDING - 48f, PADDING + 92f, "70%+  Green", GREEN_BG, paint(GREEN_TEXT, 20f, true), 18f, 38f)
        drawPill(canvas, WIDTH - PADDING - 48f, PADDING + 140f, "50–69% Yellow", YELLOW_BG, paint(YELLOW_TEXT, 20f, true), 18f, 38f)
        drawPill(canvas, WIDTH - PADDING - 48f, PADDING + 188f, "<50% Red", RED_BG, paint(RED_TEXT, 20f, true), 18f, 38f)

        var y = PADDING + headerHeight + 32f
        val left = PADDING + 48f
        val right = WIDTH - PADDING - 48f

        if (sections.isEmpty()) {
            val emptyPaint = paint(COLOR_TEXT_MUTED, 30f, false).apply { textAlign = Paint.Align.CENTER }
            canvas.drawText("No subjects configured for this poster.", WIDTH / 2f, y + 60f, emptyPaint)
        } else {
            sections.forEach { section ->
                val stats = computeSubjectStats(section.enrolled, section.subject, test)
                val secRect = RectF(left, y, right, y + section.height)
                drawRoundedOutline(canvas, secRect, 24f)

                // Section Title Bar
                val barRect = RectF(left, y, right, y + sectionHeaderHeight)
                val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#EEF2FF") }
                canvas.drawRoundRect(barRect, 24f, 24f, barPaint)
                canvas.drawRect(left, y + 40f, right, y + sectionHeaderHeight, barPaint)

                canvas.drawText(
                    section.subject.name,
                    left + 32f,
                    y + 56f,
                    paint(COLOR_INDIGO, 38f, true),
                )
                canvas.drawText(
                    "Max Marks: ${section.maxMarks}",
                    left + 32f,
                    y + 100f,
                    paint(COLOR_TEXT_MUTED, 25f, true),
                )

                // Inline KPI pills on right of section banner
                var pillRight = right - 24f
                pillRight -= drawPill(
                    canvas, pillRight, y + 72f,
                    "Highest: ${stats.highestText}",
                    GREEN_BG, paint(GREEN_TEXT, 22f, true), 20f, 46f
                ) + 14f
                pillRight -= drawPill(
                    canvas, pillRight, y + 72f,
                    "Avg: ${stats.averageText}",
                    Color.WHITE, paint(COLOR_INDIGO, 22f, true), 20f, 46f
                ) + 14f
                drawPill(
                    canvas, pillRight, y + 72f,
                    "Students: ${stats.studentCount}",
                    Color.WHITE, paint(COLOR_TEXT_DARK, 22f, true), 20f, 46f
                )

                y += sectionHeaderHeight

                // Table Columns
                val thPaint = paint(COLOR_TEXT_MUTED, 24f, true)
                canvas.drawText("NO.", left + 30f, y + 39f, thPaint)
                canvas.drawText("STUDENT NAME", left + 135f, y + 39f, thPaint)
                canvas.drawText(
                    "MARKS / MAX",
                    right - 30f,
                    y + 39f,
                    paint(COLOR_TEXT_MUTED, 24f, true).apply { textAlign = Paint.Align.RIGHT },
                )
                canvas.drawLine(left, y + tableHeaderHeight, right, y + tableHeaderHeight, Paint().apply {
                    color = COLOR_BORDER
                    strokeWidth = 2f
                })
                y += tableHeaderHeight

                if (section.enrolled.isEmpty()) {
                    val emptyPaint = paint(COLOR_TEXT_MUTED, 26f, false).apply { textAlign = Paint.Align.CENTER }
                    canvas.drawText("No students enrolled in ${section.subject.name}", WIDTH / 2f, y + 43f, emptyPaint)
                    y += rowHeight
                } else {
                    section.enrolled.forEachIndexed { idx, student ->
                        if (idx % 2 == 1) {
                            canvas.drawRect(left + 2f, y, right - 2f, y + rowHeight, Paint().apply { color = COLOR_STRIPE })
                        }
                        canvas.drawLine(left, y + rowHeight, right, y + rowHeight, Paint().apply {
                            color = COLOR_BORDER
                            strokeWidth = 1.5f
                        })
                        canvas.drawText("${idx + 1}", left + 30f, y + 44f, paint(COLOR_TEXT_MUTED, 26f, true))
                        canvas.drawText(truncateText(student.name, 38), left + 135f, y + 44f, paint(COLOR_TEXT_DARK, 28f, false))

                        val parsed = parseMark(test.rawMark(section.subject.id, student.id), section.maxMarks)
                        val (bg, fg) = when (parsed.grade) {
                            MarkGrade.HIGH -> GREEN_BG to GREEN_TEXT
                            MarkGrade.MEDIUM -> YELLOW_BG to YELLOW_TEXT
                            MarkGrade.LOW -> RED_BG to RED_TEXT
                            MarkGrade.ABSENT, MarkGrade.EXAM, MarkGrade.EMPTY -> GRAY_BG to GRAY_TEXT
                        }
                        val scoreLabel = buildString {
                            if (parsed.numericScore != null) {
                                append("${parsed.rawDisplay} / ${section.maxMarks}")
                                if (parsed.exceedsMax) append(" (Check)")
                            } else {
                                append(parsed.rawDisplay)
                            }
                        }
                        drawPill(
                            canvas,
                            right - 24f,
                            y + rowHeight / 2f,
                            scoreLabel,
                            bg,
                            paint(fg, 24f, true),
                            24f,
                            44f,
                        )
                        y += rowHeight
                    }
                }
                y += 22f + sectionGap
            }
        }

        // Footer
        val footerPaint = paint(COLOR_TEXT_MUTED, 23f, false).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText(
            "Generated by Educate Academy  •  ${test.className.ifBlank { "Marks Poster" }}",
            WIDTH / 2f,
            totalHeight - PADDING - 34f,
            footerPaint,
        )

        return bitmap
    }

    private fun drawRoundedCard(canvas: Canvas, rect: RectF, radius: Float, color: Int) {
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = Color.argb(22, 15, 23, 42)
        }
        canvas.drawRoundRect(RectF(rect.left, rect.top + 6f, rect.right, rect.bottom + 8f), radius, radius, shadow)
        canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    }

    private fun drawRoundedOutline(canvas: Canvas, rect: RectF, radius: Float) {
        canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE })
        canvas.drawRoundRect(rect, radius, radius, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = COLOR_BORDER
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        })
    }

    private fun drawGradientHeader(canvas: Canvas, rect: RectF, radius: Float) {
        val shader = LinearGradient(
            rect.left, rect.top, rect.right, rect.bottom,
            intArrayOf(COLOR_BLUE, COLOR_INDIGO, COLOR_PURPLE),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        canvas.drawRoundRect(rect, radius, radius, p)
        // Square off bottom corners of header
        canvas.drawRect(rect.left, rect.bottom - radius, rect.right, rect.bottom, p)
    }

    private fun drawPill(
        canvas: Canvas,
        right: Float,
        centerY: Float,
        text: String,
        bgColor: Int,
        textPaint: Paint,
        hPad: Float,
        height: Float,
    ): Float {
        val textWidth = textPaint.measureText(text)
        val pillW = textWidth + hPad * 2
        val rect = RectF(right - pillW, centerY - height / 2f, right, centerY + height / 2f)
        canvas.drawRoundRect(rect, height / 2f, height / 2f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bgColor })
        val fm = textPaint.fontMetrics
        val baseline = centerY - (fm.ascent + fm.descent) / 2f
        textPaint.textAlign = Paint.Align.CENTER
        canvas.drawText(text, rect.centerX(), baseline, textPaint)
        return pillW
    }

    private fun paint(color: Int, sizePx: Float, bold: Boolean): Paint =
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.textSize = sizePx
            this.typeface = if (bold) Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            else Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }

    private fun truncateText(text: String, maxChars: Int): String =
        if (text.length <= maxChars) text else text.take(maxChars - 1) + "…"
}
