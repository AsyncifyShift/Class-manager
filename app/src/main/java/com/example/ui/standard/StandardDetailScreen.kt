package com.example.ui.standard

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.AttendanceSheetItem
import com.example.data.StandardItem
import com.example.data.StudentItem
import com.example.data.SubjectItem
import com.example.data.TestRecordItem
import com.example.ui.theme.extColors

private enum class StandardTab(val label: String, val icon: ImageVector) {
    STUDENTS("Students", Icons.Rounded.Groups),
    ATTENDANCE("Attendance", Icons.Rounded.FactCheck),
    MARKS("Marks", Icons.Rounded.Assessment),
    FEES("Fees", Icons.Rounded.AccountBalanceWallet),
}

@Composable
fun StandardDetailScreen(
    schoolName: String,
    standard: StandardItem,
    subjects: List<SubjectItem>,
    students: List<StudentItem>,
    allTakenIdsUpper: Set<String>,
    attendanceSheets: List<AttendanceSheetItem>,
    tests: List<TestRecordItem>,
    onBack: () -> Unit,
    onAddStudent: (String, List<String>, String, Double, Double, String, String, String, String, (String?) -> Unit) -> Unit,
    onBulkAddStudents: (String, List<String>) -> Unit,
    onUpdateStudent: (StudentItem, String, List<String>, String, Double, Double, String, String, String, String, (String?) -> Unit) -> Unit,
    onUpdateStudentFees: (StudentItem, String, Double, Double, String) -> Unit,
    onAddFeePayment: (StudentItem, Double, String?) -> Unit,
    onBulkSetFees: (Double, String, Boolean) -> Unit,
    onDeleteStudent: (StudentItem) -> Unit,
    onAddSubject: (String, Int, List<String>) -> Unit,
    onUpdateSubject: (SubjectItem, String, Int, Set<String>) -> Unit,
    onDeleteSubject: (SubjectItem) -> Unit,
    onCreateAttendanceSheet: (String, String, String, (String) -> Unit) -> Unit,
    onSaveAttendanceSheet: (AttendanceSheetItem) -> Unit,
    onDeleteAttendanceSheet: (String) -> Unit,
    onCreateTest: (String, String, String, (String) -> Unit) -> Unit,
    onSaveTest: (TestRecordItem) -> Unit,
    onDeleteTest: (String) -> Unit,
    onMessage: (String) -> Unit,
    initialTab: Int = 0,
) {
    BackHandler(onBack = onBack)

    var selectedTab by rememberSaveable(standard.id, initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 3)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // Blue → Purple Gradient Top Bar
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.extColors.headerGradient)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 8.dp, vertical = 10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
                    .align(Alignment.Center),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("standard_back_button"),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back to standards",
                        tint = Color.White,
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = standard.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${students.size} students • ${subjects.size} subjects",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFE0E7FF),
                    )
                }
            }
        }

        // Stacked Icon + Label Tabs: Students | Attendance | Marks | Fees (never clips on compact screens)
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
                        .widthIn(max = 840.dp),
                ) {
                    StandardTab.entries.forEachIndexed { index, tab ->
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
                                .testTag("tab_${tab.name.lowercase()}"),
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
                label = "standard_tab_transition",
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 840.dp),
            ) { tab ->
                when (tab) {
                    0 -> StudentsTab(
                        standardName = standard.name,
                        subjects = subjects,
                        students = students,
                        allTakenIdsUpper = allTakenIdsUpper,
                        onAddStudent = onAddStudent,
                        onBulkAddStudents = onBulkAddStudents,
                        onUpdateStudent = onUpdateStudent,
                        onDeleteStudent = onDeleteStudent,
                        onAddSubject = onAddSubject,
                        onUpdateSubject = onUpdateSubject,
                        onDeleteSubject = onDeleteSubject,
                        onMessage = onMessage,
                    )
                    1 -> AttendanceTab(
                        schoolName = schoolName,
                        standardName = standard.name,
                        subjects = subjects,
                        students = students,
                        sheets = attendanceSheets,
                        onCreateSheet = onCreateAttendanceSheet,
                        onSaveSheet = onSaveAttendanceSheet,
                        onDeleteSheet = onDeleteAttendanceSheet,
                        onMessage = onMessage,
                    )
                    2 -> MarksTab(
                        schoolName = schoolName,
                        standardName = standard.name,
                        subjects = subjects,
                        students = students,
                        tests = tests,
                        onAddSubject = onAddSubject,
                        onUpdateSubject = onUpdateSubject,
                        onDeleteSubject = onDeleteSubject,
                        onCreateTest = onCreateTest,
                        onSaveTest = onSaveTest,
                        onDeleteTest = onDeleteTest,
                        onMessage = onMessage,
                    )
                    3 -> FeesTab(
                        schoolName = schoolName,
                        standardName = standard.name,
                        students = students,
                        onUpdateStudentFees = onUpdateStudentFees,
                        onAddFeePayment = onAddFeePayment,
                        onBulkSetFees = onBulkSetFees,
                        onMessage = onMessage,
                    )
                }
            }
        }
    }
}
