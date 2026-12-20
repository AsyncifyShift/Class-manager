package com.example.ui.parent

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AttendanceSheetItem
import com.example.data.CloudParentReport
import com.example.data.DEFAULT_CLASS_NAME
import com.example.data.FeeStatus
import com.example.data.MarkGrade
import com.example.data.StudentItem
import com.example.data.SubjectItem
import com.example.data.TestRecordItem
import com.example.data.ThemeMode
import com.example.data.formatFeeAmount
import com.example.data.parseMark
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatTile
import com.example.ui.theme.extColors
import java.util.Locale
import kotlin.math.roundToInt

private enum class ParentTab(val label: String, val icon: ImageVector) {
    ATTENDANCE("Attendance", Icons.Rounded.FactCheck),
    MARKS("Marks", Icons.Rounded.Assessment),
    FEES("Fees", Icons.Rounded.AccountBalanceWallet),
}

@Immutable
private data class ParentAttendanceEntry(
    val sheetId: String,
    val title: String,
    val subjectName: String,
    val date: String,
    val status: String, // "P" | "A" | ""
)

@Immutable
private data class ParentSubjectMarkRow(
    val subjectName: String,
    val displayScore: String,
    val maxMarks: Int,
    val percent: Double?,
    val grade: MarkGrade,
)

@Immutable
private data class ParentTestCardData(
    val testId: String,
    val testName: String,
    val date: String,
    val scoredCount: Int,
    val totalObtained: Double,
    val totalMax: Int,
    val rows: List<ParentSubjectMarkRow>,
)

@Composable
fun ParentPortalScreen(
    schoolName: String,
    standardName: String,
    student: StudentItem,
    subjects: List<SubjectItem>,
    attendanceSheets: List<AttendanceSheetItem>,
    tests: List<TestRecordItem>,
    currentThemeMode: ThemeMode,
    isDarkNow: Boolean,
    onToggleTheme: () -> Unit,
    onLogout: () -> Unit,
) {
    val attendanceEntries = remember(attendanceSheets, student.id) {
        attendanceSheets
            .sortedWith(compareByDescending<AttendanceSheetItem> { it.date }.thenByDescending { it.updatedAtMillis })
            .map { sheet ->
                ParentAttendanceEntry(
                    sheetId = sheet.id,
                    title = sheet.title,
                    subjectName = sheet.subjectName,
                    date = sheet.date,
                    status = sheet.records[student.id].orEmpty(),
                )
            }
    }

    val testCards = remember(tests, subjects, student.id, student.subjectIds) {
        val enrolledIds = student.subjectIds.toSet()
        tests
            .sortedWith(compareByDescending<TestRecordItem> { it.date }.thenByDescending { it.updatedAtMillis })
            .mapNotNull { test ->
                val rows = subjects
                    .filter { sub ->
                        val hasEntry = test.rawMark(sub.id, student.id).isNotBlank()
                        hasEntry || enrolledIds.isEmpty() || sub.id in enrolledIds
                    }
                    .mapNotNull { sub ->
                        val raw = test.rawMark(sub.id, student.id)
                        if (raw.isBlank()) return@mapNotNull null
                        val maxM = test.maxForSubject(sub)
                        val parsed = parseMark(raw, maxM)
                        ParentSubjectMarkRow(
                            subjectName = sub.name,
                            displayScore = parsed.rawDisplay,
                            maxMarks = maxM,
                            percent = parsed.percent,
                            grade = parsed.grade,
                        )
                    }
                if (rows.isEmpty()) return@mapNotNull null
                var obtained = 0.0
                var maxSum = 0
                var scored = 0
                for (r in rows) {
                    val num = r.displayScore.toDoubleOrNull()
                    if (num != null) {
                        obtained += num
                        maxSum += r.maxMarks
                        scored++
                    }
                }
                ParentTestCardData(
                    testId = test.id,
                    testName = test.testName,
                    date = test.date,
                    scoredCount = scored,
                    totalObtained = obtained,
                    totalMax = maxSum,
                    rows = rows,
                )
            }
    }

    ParentPortalContent(
        sessionKey = student.id,
        schoolName = schoolName.ifBlank { DEFAULT_CLASS_NAME },
        standardName = standardName,
        studentName = student.name,
        customId = student.customId,
        teacherRemarks = student.teacherRemarks,
        isCloudSource = false,
        liveStatusMessage = null,
        totalFees = student.totalFees,
        paidFees = student.paidFees,
        feeDueDate = student.feeDueDate,
        attendanceEntries = attendanceEntries,
        testCards = testCards,
        currentThemeMode = currentThemeMode,
        isDarkNow = isDarkNow,
        onToggleTheme = onToggleTheme,
        onLogout = onLogout,
    )
}

@Composable
fun ParentPortalScreen(
    report: CloudParentReport,
    liveStatusMessage: String? = null,
    currentThemeMode: ThemeMode,
    isDarkNow: Boolean,
    onToggleTheme: () -> Unit,
    onLogout: () -> Unit,
) {
    val attendanceEntries = remember(report.attendanceEntries) {
        report.attendanceEntries.mapIndexed { idx, entry ->
            ParentAttendanceEntry(
                sheetId = "cloud_att_${idx}_${entry.date}_${entry.title}",
                title = entry.title.ifBlank { "Attendance" },
                subjectName = entry.subjectName,
                date = entry.date,
                status = entry.status,
            )
        }
    }
    val testCards = remember(report.testEntries) {
        report.testEntries.mapIndexed { idx, test ->
            val rows = test.rows.map { r ->
                val grade = MarkGrade.entries.firstOrNull { it.name == r.gradeName } ?: MarkGrade.EMPTY
                ParentSubjectMarkRow(
                    subjectName = r.subjectName,
                    displayScore = r.displayScore,
                    maxMarks = r.maxMarks,
                    percent = r.percent,
                    grade = grade,
                )
            }
            val scored = rows.count { it.displayScore.toDoubleOrNull() != null }
            ParentTestCardData(
                testId = "cloud_test_${idx}_${test.date}_${test.testName}",
                testName = test.testName.ifBlank { "Test" },
                date = test.date,
                scoredCount = scored,
                totalObtained = test.totalObtained,
                totalMax = test.totalMax,
                rows = rows,
            )
        }
    }

    ParentPortalContent(
        sessionKey = "cloud_${report.customId}",
        schoolName = report.schoolName.ifBlank { DEFAULT_CLASS_NAME },
        standardName = report.standardName,
        studentName = report.studentName,
        customId = report.customId,
        teacherRemarks = report.teacherRemarks,
        isCloudSource = true,
        liveStatusMessage = liveStatusMessage,
        totalFees = report.totalFees,
        paidFees = report.paidFees,
        feeDueDate = report.feeDueDate,
        attendanceEntries = attendanceEntries,
        testCards = testCards,
        currentThemeMode = currentThemeMode,
        isDarkNow = isDarkNow,
        onToggleTheme = onToggleTheme,
        onLogout = onLogout,
    )
}

@Composable
private fun ParentPortalContent(
    sessionKey: String,
    schoolName: String,
    standardName: String,
    studentName: String,
    customId: String,
    teacherRemarks: String,
    isCloudSource: Boolean,
    liveStatusMessage: String?,
    totalFees: Double,
    paidFees: Double,
    feeDueDate: String,
    attendanceEntries: List<ParentAttendanceEntry>,
    testCards: List<ParentTestCardData>,
    currentThemeMode: ThemeMode,
    isDarkNow: Boolean,
    onToggleTheme: () -> Unit,
    onLogout: () -> Unit,
) {
    var selectedTab by rememberSaveable(sessionKey) { mutableIntStateOf(0) }
    var showLogoutDialog by remember { mutableStateOf(false) }

    BackHandler { showLogoutDialog = true }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Gradient Header (Read-only Student Badge)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.extColors.headerGradient)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 760.dp)
                    .align(Alignment.Center),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${schoolName.ifBlank { DEFAULT_CLASS_NAME }} • Parent View",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFFE0E7FF),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = studentName,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = onToggleTheme,
                        modifier = Modifier.testTag("parent_theme_toggle"),
                    ) {
                        Icon(
                            imageVector = if (isDarkNow) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            contentDescription = "Toggle theme (${currentThemeMode.label})",
                            tint = Color.White,
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = Color.White.copy(alpha = 0.22f),
                        onClick = { showLogoutDialog = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("parent_logout_button"),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Logout,
                                contentDescription = "Log out of Parent Portal",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (standardName.isNotBlank()) {
                        HeaderPill(icon = null, text = standardName)
                    }
                    if (customId.isNotBlank()) {
                        HeaderPill(icon = Icons.Rounded.Badge, text = "ID: $customId")
                    }
                    HeaderPill(
                        icon = if (isCloudSource && liveStatusMessage == null) Icons.Rounded.Sync else Icons.Rounded.Lock,
                        text = when {
                            isCloudSource && liveStatusMessage != null -> "Cached • Offline"
                            isCloudSource -> "Live Sync • Read Only"
                            else -> "Read Only"
                        },
                    )
                }
            }
        }

        if (!liveStatusMessage.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.extColors.yellowBg,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WifiOff,
                        contentDescription = null,
                        tint = MaterialTheme.extColors.yellowText,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = liveStatusMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.extColors.yellowText,
                    )
                }
            }
        }

        // Tabs: Attendance | Marks | Fees
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                PrimaryTabRow(
                    selectedTabIndex = selectedTab,
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 760.dp),
                ) {
                    ParentTab.entries.forEachIndexed { index, tab ->
                        Tab(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = {
                                Icon(
                                    imageVector = tab.icon,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            text = {
                                Text(
                                    text = tab.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            },
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .testTag("parent_tab_${tab.name.lowercase()}"),
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    val forward = targetState > initialState
                    (slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { if (forward) it / 5 else -it / 5 } +
                        fadeIn(tween(180))) togetherWith
                        (slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { if (forward) -it / 6 else it / 6 } +
                            fadeOut(tween(150)))
                },
                label = "parent_tab_transition",
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 760.dp),
            ) { tab ->
                when (tab) {
                    0 -> ParentAttendanceTab(entries = attendanceEntries, teacherRemarks = teacherRemarks)
                    1 -> ParentMarksTab(testCards = testCards, teacherRemarks = teacherRemarks)
                    2 -> ParentFeesTab(totalFees = totalFees, paidFees = paidFees, feeDueDate = feeDueDate)
                }
            }
        }
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            title = { Text("Log out?", style = MaterialTheme.typography.headlineSmall) },
            text = { Text("Return to the login screen to switch accounts.") },
            confirmButton = {
                Button(
                    onClick = {
                        showLogoutDialog = false
                        onLogout()
                    },
                    modifier = Modifier.testTag("confirm_parent_logout_button"),
                ) {
                    Text("Log Out")
                }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("Cancel") }
            },
        )
    }
}

@Composable
private fun HeaderPill(icon: ImageVector?, text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color.White.copy(alpha = 0.18f),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(13.dp),
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ParentAttendanceTab(
    entries: List<ParentAttendanceEntry>,
    teacherRemarks: String,
) {
    val present = remember(entries) { entries.count { it.status == "P" } }
    val absent = remember(entries) { entries.count { it.status == "A" } }
    val unmarked = remember(entries) { entries.count { it.status.isEmpty() } }
    val marked = present + absent
    val percent = if (marked == 0) 0 else ((present.toDouble() / marked.toDouble()) * 100.0).roundToInt()
    val progressTarget = if (marked == 0) 0f else (present.toFloat() / marked.toFloat()).coerceIn(0f, 1f)
    val animatedProgress by animateFloatAsState(
        targetValue = progressTarget,
        animationSpec = tween(520, easing = FastOutSlowInEasing),
        label = "parent_attendance_progress",
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "att_summary", contentType = "summary") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatTile(
                        label = "Rate",
                        value = if (marked == 0) "—" else "$percent%",
                        valueColor = if (percent >= 75) MaterialTheme.extColors.greenText else MaterialTheme.extColors.redText,
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = "Present",
                        value = present.toString(),
                        valueColor = MaterialTheme.extColors.greenText,
                        bgColor = MaterialTheme.extColors.greenBg,
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = "Absent",
                        value = absent.toString(),
                        valueColor = MaterialTheme.extColors.redText,
                        bgColor = MaterialTheme.extColors.redBg,
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = "Unmarked",
                        value = unmarked.toString(),
                        valueColor = MaterialTheme.extColors.grayText,
                        modifier = Modifier.weight(1f),
                    )
                }

                if (marked > 0) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(18.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "Attendance Progress",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "$present / $marked sessions",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { animatedProgress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(50)),
                                color = if (percent >= 75) MaterialTheme.extColors.greenText else MaterialTheme.extColors.redText,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                strokeCap = StrokeCap.Round,
                            )
                        }
                    }
                }
                if (teacherRemarks.isNotBlank()) {
                    TeacherRemarksCard(remarks = teacherRemarks)
                }
            }
        }

        if (entries.isEmpty()) {
            item(key = "att_empty", contentType = "empty") {
                EmptyStateCard(
                    icon = Icons.Rounded.FactCheck,
                    title = "No attendance records yet",
                    subtitle = "Once the teacher marks attendance, your child's history will appear here.",
                )
            }
        } else {
            item(key = "att_heading", contentType = "heading") {
                Text(
                    text = "Session History (${entries.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
            items(
                items = entries,
                key = { it.sheetId },
                contentType = { "attendance_row" },
            ) { entry ->
                AttendanceHistoryRow(entry = entry)
            }
        }
    }
}

@Composable
private fun AttendanceHistoryRow(entry: ParentAttendanceEntry) {
    val (label, bg, fg, icon) = when (entry.status) {
        "P" -> Quadruple("Present", MaterialTheme.extColors.greenBg, MaterialTheme.extColors.greenText, Icons.Rounded.CheckCircle)
        "A" -> Quadruple("Absent", MaterialTheme.extColors.redBg, MaterialTheme.extColors.redText, Icons.Rounded.EventBusy)
        else -> Quadruple("Unmarked", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.extColors.grayText, Icons.Rounded.Schedule)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(16.dp)),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CalendarToday,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = entry.date,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (entry.subjectName.isNotBlank()) {
                        Text(
                            text = "• ${entry.subjectName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(shape = RoundedCornerShape(50), color = bg) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = fg,
                        modifier = Modifier.size(14.dp),
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = fg,
                    )
                }
            }
        }
    }
}

@Composable
private fun ParentMarksTab(
    testCards: List<ParentTestCardData>,
    teacherRemarks: String,
) {
    val allSubjectPercents = remember(testCards) {
        testCards.flatMap { card -> card.rows.mapNotNull { it.percent } }
    }
    val avgText = if (allSubjectPercents.isEmpty()) "—" else "${allSubjectPercents.average().roundToInt()}%"
    val highText = if (allSubjectPercents.isEmpty()) "—" else "${allSubjectPercents.max().roundToInt()}%"

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "marks_summary", contentType = "summary") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatTile(
                        label = "Tests",
                        value = testCards.size.toString(),
                        valueColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = "Average",
                        value = avgText,
                        valueColor = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = "Highest",
                        value = highText,
                        valueColor = MaterialTheme.extColors.greenText,
                        modifier = Modifier.weight(1f),
                    )
                }
                if (teacherRemarks.isNotBlank()) {
                    TeacherRemarksCard(remarks = teacherRemarks)
                }
            }
        }

        if (testCards.isEmpty()) {
            item(key = "marks_empty", contentType = "empty") {
                EmptyStateCard(
                    icon = Icons.Rounded.Assessment,
                    title = "No test marks yet",
                    subtitle = "Once the teacher enters marks for your child, each test report will show here.",
                )
            }
        } else {
            items(
                items = testCards,
                key = { it.testId },
                contentType = { "test_card" },
            ) { card ->
                ParentTestCard(card = card)
            }
        }
    }
}

@Composable
private fun ParentTestCard(card: ParentTestCardData) {
    val overallPct = if (card.totalMax > 0) {
        ((card.totalObtained / card.totalMax.toDouble()) * 100.0).roundToInt()
    } else null

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(20.dp)),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.testName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = card.date,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (overallPct != null) {
                    val bg = when {
                        overallPct >= 70 -> MaterialTheme.extColors.greenBg
                        overallPct >= 50 -> MaterialTheme.extColors.yellowBg
                        else -> MaterialTheme.extColors.redBg
                    }
                    val fg = when {
                        overallPct >= 70 -> MaterialTheme.extColors.greenText
                        overallPct >= 50 -> MaterialTheme.extColors.yellowText
                        else -> MaterialTheme.extColors.redText
                    }
                    Surface(shape = RoundedCornerShape(50), color = bg) {
                        Text(
                            text = "${formatScore(card.totalObtained)}/${card.totalMax} ($overallPct%)",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = fg,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.extColors.cardBorder)
            Spacer(modifier = Modifier.height(6.dp))

            card.rows.forEachIndexed { idx, row ->
                val (bg, fg) = when (row.grade) {
                    MarkGrade.HIGH -> MaterialTheme.extColors.greenBg to MaterialTheme.extColors.greenText
                    MarkGrade.MEDIUM -> MaterialTheme.extColors.yellowBg to MaterialTheme.extColors.yellowText
                    MarkGrade.LOW, MarkGrade.ABSENT -> MaterialTheme.extColors.redBg to MaterialTheme.extColors.redText
                    MarkGrade.EXAM, MarkGrade.EMPTY -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.extColors.grayText
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = row.subjectName,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Surface(shape = RoundedCornerShape(10.dp), color = bg) {
                        Text(
                            text = if (row.percent != null) {
                                "${row.displayScore} / ${row.maxMarks}"
                            } else {
                                row.displayScore
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = fg,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                if (idx < card.rows.lastIndex) {
                    HorizontalDivider(color = MaterialTheme.extColors.cardBorder.copy(alpha = 0.5f))
                }
            }
        }
    }
}

@Composable
private fun ParentFeesTab(
    totalFees: Double,
    paidFees: Double,
    feeDueDate: String,
) {
    val hasFees = totalFees > 0.0
    val pending = (totalFees - paidFees).coerceAtLeast(0.0)
    val paid = paidFees.coerceAtLeast(0.0)
    val targetFraction = if (!hasFees) 0f else (paid / totalFees).toFloat().coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "parent_fees_progress",
    )
    val pct = (targetFraction * 100f).roundToInt()

    val feeStatus = when {
        totalFees <= 0.0 -> FeeStatus.NOT_SET
        pending <= 0.0 -> FeeStatus.PAID
        paid > 0.0 -> FeeStatus.PARTIAL
        else -> FeeStatus.UNPAID
    }

    val (statusTitle, statusSub, statusBg, statusFg) = when (feeStatus) {
        FeeStatus.PAID -> Quadruple(
            "All Fees Paid",
            "Thank you! There is no remaining balance.",
            MaterialTheme.extColors.greenBg,
            MaterialTheme.extColors.greenText,
        )
        FeeStatus.PARTIAL -> Quadruple(
            "Remaining: ${formatFeeAmount(pending)}",
            "Partial payment received so far.",
            MaterialTheme.extColors.yellowBg,
            MaterialTheme.extColors.yellowText,
        )
        FeeStatus.UNPAID -> Quadruple(
            "Remaining: ${formatFeeAmount(pending)}",
            "Fees are pending payment.",
            MaterialTheme.extColors.redBg,
            MaterialTheme.extColors.redText,
        )
        FeeStatus.NOT_SET -> Quadruple(
            "Fees Not Set Yet",
            "The teacher has not entered a fee structure for this student yet.",
            MaterialTheme.colorScheme.surfaceVariant,
            MaterialTheme.extColors.grayText,
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "fees_status_card", contentType = "fees_status") {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = statusBg,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, statusFg.copy(alpha = 0.25f), RoundedCornerShape(22.dp)),
            ) {
                Row(
                    modifier = Modifier.padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.55f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AccountBalanceWallet,
                            contentDescription = null,
                            tint = statusFg,
                            modifier = Modifier.size(26.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = statusTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = statusFg,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = statusSub,
                            style = MaterialTheme.typography.bodySmall,
                            color = statusFg.copy(alpha = 0.85f),
                        )
                    }
                }
            }
        }

        if (hasFees) {
            item(key = "fees_tiles", contentType = "fees_tiles") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    StatTile(
                        label = "Total Fees",
                        value = formatFeeAmount(totalFees),
                        valueColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = "Paid",
                        value = formatFeeAmount(paid),
                        valueColor = MaterialTheme.extColors.greenText,
                        modifier = Modifier.weight(1f),
                    )
                    StatTile(
                        label = "Remaining",
                        value = formatFeeAmount(pending),
                        valueColor = if (pending > 0.0) MaterialTheme.extColors.redText else MaterialTheme.extColors.greenText,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            item(key = "fees_progress", contentType = "fees_progress") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(18.dp)),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Payment Progress",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = statusFg,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { animatedFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(10.dp)
                                .clip(RoundedCornerShape(50)),
                            color = if (pending <= 0.0) MaterialTheme.extColors.greenText else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            strokeCap = StrokeCap.Round,
                        )
                        if (feeDueDate.isNotBlank()) {
                            Text(
                                text = "Due date / note: $feeDueDate",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TeacherRemarksCard(remarks: String) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
            .testTag("parent_teacher_remarks_card"),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Notes,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Teacher Remarks",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = remarks,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)

private fun formatScore(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else String.format(Locale.US, "%.1f", value)
