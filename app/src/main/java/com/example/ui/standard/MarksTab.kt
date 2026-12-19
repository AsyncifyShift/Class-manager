package com.example.ui.standard

import android.graphics.Bitmap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import com.example.data.MarkGrade
import com.example.data.MarkSortColumn
import com.example.data.StudentItem
import com.example.data.SubjectItem
import com.example.data.TestRecordItem
import com.example.data.computeSubjectStats
import com.example.data.parseMark
import com.example.data.sanitizeFileSegment
import com.example.data.todayIsoDate
import com.example.export.PosterRenderer
import com.example.export.PosterSharer
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PosterPreviewDialog
import com.example.ui.components.StatTile
import com.example.ui.theme.extColors

@Composable
fun MarksTab(
    schoolName: String,
    standardName: String,
    subjects: List<SubjectItem>,
    students: List<StudentItem>,
    tests: List<TestRecordItem>,
    onAddSubject: (String, Int, List<String>) -> Unit,
    onUpdateSubject: (SubjectItem, String, Int, Set<String>) -> Unit,
    onDeleteSubject: (SubjectItem) -> Unit,
    onCreateTest: (String, String, String, (String) -> Unit) -> Unit,
    onSaveTest: (TestRecordItem) -> Unit,
    onDeleteTest: (String) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var activeTestId by remember { mutableStateOf(tests.firstOrNull()?.id) }
    var activeSubjectId by remember { mutableStateOf(subjects.firstOrNull()?.id) }
    var sortColumn by remember { mutableStateOf(MarkSortColumn.NO) }
    var sortAscending by remember { mutableStateOf(true) }

    LaunchedEffect(tests) {
        if (activeTestId == null || tests.none { it.id == activeTestId }) {
            activeTestId = tests.firstOrNull()?.id
        }
    }
    LaunchedEffect(subjects) {
        if (activeSubjectId == null || subjects.none { it.id == activeSubjectId }) {
            activeSubjectId = subjects.firstOrNull()?.id
        }
    }

    val activeTest = remember(tests, activeTestId) { tests.firstOrNull { it.id == activeTestId } }
    val activeSubject = remember(subjects, activeSubjectId) { subjects.firstOrNull { it.id == activeSubjectId } }

    var showTestHistory by remember { mutableStateOf(false) }
    var showNewTestDialog by remember { mutableStateOf(false) }
    var showManageSubjects by remember { mutableStateOf(false) }
    var showShareScopeDialog by remember { mutableStateOf(false) }
    var editingMarkStudent by remember { mutableStateOf<StudentItem?>(null) }
    var deletingTest by remember { mutableStateOf<TestRecordItem?>(null) }
    var previewPoster by remember { mutableStateOf<Pair<Bitmap, String>?>(null) }

    val maxMarks = if (activeTest != null && activeSubject != null) activeTest.maxForSubject(activeSubject) else 100

    val enrolledStudents by remember(students, activeSubject) {
        derivedStateOf {
            if (activeSubject == null) emptyList()
            else students.filter { activeSubject.id in it.subjectIds }
        }
    }

    val sortedStudents by remember(enrolledStudents, sortColumn, sortAscending, activeTest, activeSubject, maxMarks) {
        derivedStateOf {
            val base = when (sortColumn) {
                MarkSortColumn.NO -> enrolledStudents.sortedBy { it.rollOrder }
                MarkSortColumn.NAME -> enrolledStudents.sortedBy { it.name.lowercase() }
                MarkSortColumn.MARKS -> enrolledStudents.sortedBy { stu ->
                    val raw = if (activeTest != null && activeSubject != null) activeTest.rawMark(activeSubject.id, stu.id) else ""
                    parseMark(raw, maxMarks).numericScore ?: -1.0
                }
            }
            if (sortAscending) base else base.reversed()
        }
    }

    val stats by remember(enrolledStudents, activeSubject, activeTest) {
        derivedStateOf {
            if (activeSubject == null || activeTest == null) null
            else computeSubjectStats(enrolledStudents, activeSubject, activeTest)
        }
    }

    var localClassName by remember(activeTest?.id) { mutableStateOf(activeTest?.className.orEmpty()) }
    var localTestName by remember(activeTest?.id) { mutableStateOf(activeTest?.testName.orEmpty()) }

    LaunchedEffect(activeTest?.id, activeTest?.className) {
        val remote = activeTest?.className.orEmpty()
        if (remote != localClassName) localClassName = remote
    }
    LaunchedEffect(activeTest?.id, activeTest?.testName) {
        val remote = activeTest?.testName.orEmpty()
        if (remote != localTestName) localTestName = remote
    }
    LaunchedEffect(activeTest?.id, localClassName, localTestName) {
        val test = activeTest ?: return@LaunchedEffect
        if (localClassName == test.className && localTestName == test.testName) return@LaunchedEffect
        delay(320L)
        onSaveTest(test.copy(className = localClassName, testName = localTestName))
    }

    if (activeTest == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            EmptyStateCard(
                icon = Icons.Rounded.Assessment,
                title = "No tests saved yet",
                subtitle = "Create a test like \"Unit Test 1\" to record marks, view averages, and share posters.",
                actionLabel = "Create First Test",
                onAction = { showNewTestDialog = true },
            )
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Test Controls Card
                item(key = "test_controls", contentType = "header") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(20.dp)),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { showTestHistory = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("test_history_button"),
                                ) {
                                    Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Tests (${tests.size})", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = { showManageSubjects = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("manage_subjects_button"),
                                ) {
                                    Icon(Icons.Rounded.Book, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Subjects")
                                }
                                Button(
                                    onClick = { showNewTestDialog = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("new_test_button"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = localClassName,
                                    onValueChange = { localClassName = it },
                                    label = { Text("Class name") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedTextField(
                                    value = localTestName,
                                    onValueChange = { localTestName = it },
                                    label = { Text("Test name") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                            }

                            // Subject Selector Chips
                            if (subjects.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    subjects.forEach { subject ->
                                        FilterChip(
                                            selected = subject.id == activeSubjectId,
                                            onClick = { activeSubjectId = subject.id },
                                            label = { Text(subject.name) },
                                        )
                                    }
                                }
                            }

                            // Per-subject Max Marks editor
                            if (activeSubject != null) {
                                var maxText by remember(activeTest.id, activeSubject.id, maxMarks) {
                                    mutableStateOf(maxMarks.toString())
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(
                                        text = "${activeSubject.name} Max Marks:",
                                        style = MaterialTheme.typography.titleSmall,
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedTextField(
                                        value = maxText,
                                        onValueChange = { raw ->
                                            val digits = raw.filter { it.isDigit() }.take(5)
                                            maxText = digits
                                            val parsed = digits.toIntOrNull()
                                            if (parsed != null && parsed in 1..10000) {
                                                val updated = activeTest.subjectMaxMarks.toMutableMap()
                                                updated[activeSubject.id] = parsed
                                                onSaveTest(activeTest.copy(subjectMaxMarks = updated))
                                            }
                                        },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.width(110.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // KPI Summary Strip
                if (stats != null) {
                    item(key = "marks_kpi", contentType = "kpi") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            StatTile("Students", stats!!.studentCount.toString(), MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                            StatTile("Class Avg", stats!!.averageText, MaterialTheme.colorScheme.secondary, modifier = Modifier.weight(1f))
                            StatTile("Highest", stats!!.highestText, MaterialTheme.extColors.greenText, MaterialTheme.extColors.greenBg, Modifier.weight(1f))
                        }
                    }
                }

                // Sortable Table Header
                if (activeSubject != null) {
                    item(key = "sort_header", contentType = "sort_header") {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                SortHeaderButton(
                                    label = "No.",
                                    active = sortColumn == MarkSortColumn.NO,
                                    ascending = sortAscending,
                                    onClick = {
                                        if (sortColumn == MarkSortColumn.NO) sortAscending = !sortAscending
                                        else { sortColumn = MarkSortColumn.NO; sortAscending = true }
                                    },
                                    modifier = Modifier.width(64.dp),
                                )
                                SortHeaderButton(
                                    label = "Name",
                                    active = sortColumn == MarkSortColumn.NAME,
                                    ascending = sortAscending,
                                    onClick = {
                                        if (sortColumn == MarkSortColumn.NAME) sortAscending = !sortAscending
                                        else { sortColumn = MarkSortColumn.NAME; sortAscending = true }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                SortHeaderButton(
                                    label = "Marks / $maxMarks",
                                    active = sortColumn == MarkSortColumn.MARKS,
                                    ascending = sortAscending,
                                    onClick = {
                                        if (sortColumn == MarkSortColumn.MARKS) sortAscending = !sortAscending
                                        else { sortColumn = MarkSortColumn.MARKS; sortAscending = false }
                                    },
                                )
                            }
                        }
                    }
                }

                // Student Marks Rows
                if (activeSubject == null) {
                    item(key = "no_subjects", contentType = "empty") {
                        EmptyStateCard(
                            icon = Icons.Rounded.Book,
                            title = "No subjects yet",
                            subtitle = "Add subjects and assign enrolled students to enter marks.",
                            actionLabel = "Manage Subjects",
                            onAction = { showManageSubjects = true },
                        )
                    }
                } else if (sortedStudents.isEmpty()) {
                    item(key = "no_enrolled", contentType = "empty") {
                        EmptyStateCard(
                            icon = Icons.Rounded.Assessment,
                            title = "No students enrolled in ${activeSubject.name}",
                            subtitle = "Tap Subjects to assign students to ${activeSubject.name}.",
                            actionLabel = "Assign Students",
                            onAction = { showManageSubjects = true },
                        )
                    }
                } else {
                    itemsIndexed(
                        items = sortedStudents,
                        key = { _, s -> s.id },
                        contentType = { _, _ -> "mark_row" },
                    ) { idx, student ->
                        val raw = activeTest.rawMark(activeSubject.id, student.id)
                        MarkStudentRow(
                            index = idx + 1,
                            student = student,
                            rawMark = raw,
                            maxMarks = maxMarks,
                            onClick = { editingMarkStudent = student },
                            modifier = Modifier.animateItem(fadeInSpec = tween(150), fadeOutSpec = tween(120)),
                        )
                    }
                }
            }

            // Sticky Share / Save Poster Bar
            Surface(
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            val listToRender = if (activeSubject != null) listOf(activeSubject) else subjects
                            val bmp = PosterRenderer.renderMarksPoster(
                                schoolName = schoolName,
                                test = activeTest,
                                subjectsToRender = listToRender,
                                allStudents = students,
                            )
                            val fileName = "${sanitizeFileSegment(activeTest.className.ifBlank { standardName })}_${sanitizeFileSegment(activeTest.testName)}_${sanitizeFileSegment(activeSubject?.name ?: "Marks")}"
                            PosterSharer.savePosterToGallery(context, bmp, fileName)
                                .onSuccess { onMessage("Saved ✔ to Pictures/ClassManagement") }
                                .onFailure { previewPoster = bmp to fileName }
                        },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(0.9f)
                            .heightIn(min = 48.dp)
                            .testTag("marks_save_png_button"),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Save PNG", maxLines = 1, softWrap = false)
                    }
                    Button(
                        onClick = { showShareScopeDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1.1f)
                            .heightIn(min = 48.dp)
                            .testTag("marks_share_button"),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Share Poster", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }

    // Share Scope Choice: This Subject Only vs All Subjects Poster
    if (showShareScopeDialog && activeTest != null) {
        AlertDialog(
            onDismissRequest = { showShareScopeDialog = false },
            title = { Text("Choose Poster Layout", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Text("Export only the currently selected subject table, or combine every subject into one full marks poster.")
            },
            confirmButton = {
                Button(onClick = {
                    showShareScopeDialog = false
                    val bmp = PosterRenderer.renderMarksPoster(schoolName, activeTest, subjects, students)
                    val name = "${sanitizeFileSegment(activeTest.className.ifBlank { standardName })}_${sanitizeFileSegment(activeTest.testName)}_AllSubjects"
                    previewPoster = bmp to name
                }) {
                    Text("All Subjects")
                }
            },
            dismissButton = {
                OutlinedButton(
                    enabled = activeSubject != null,
                    onClick = {
                        showShareScopeDialog = false
                        val sub = activeSubject ?: return@OutlinedButton
                        val bmp = PosterRenderer.renderMarksPoster(schoolName, activeTest, listOf(sub), students)
                        val name = "${sanitizeFileSegment(activeTest.className.ifBlank { standardName })}_${sanitizeFileSegment(activeTest.testName)}_${sanitizeFileSegment(sub.name)}"
                        previewPoster = bmp to name
                    },
                ) {
                    Text(activeSubject?.name ?: "This Subject")
                }
            },
        )
    }

    // Edit Single Mark Dialog
    if (editingMarkStudent != null && activeTest != null && activeSubject != null) {
        val stu = editingMarkStudent!!
        val key = TestRecordItem.markKey(activeSubject.id, stu.id)
        MarkEntryDialog(
            studentName = stu.name,
            subjectName = activeSubject.name,
            maxMarks = maxMarks,
            initialValue = activeTest.rawMark(activeSubject.id, stu.id),
            onSave = { value ->
                val updated = activeTest.marks.toMutableMap()
                if (value.isBlank()) updated.remove(key) else updated[key] = value.trim()
                onSaveTest(activeTest.copy(marks = updated))
                editingMarkStudent = null
            },
            onDismiss = { editingMarkStudent = null },
        )
    }

    // Test History Dialog
    if (showTestHistory) {
        AlertDialog(
            onDismissRequest = { showTestHistory = false },
            title = { Text("Saved Tests", style = MaterialTheme.typography.headlineSmall) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    tests.forEach { test ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (test.id == activeTestId) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    activeTestId = test.id
                                    showTestHistory = false
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(test.testName, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${test.className} • ${test.date}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(onClick = { deletingTest = test }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete ${test.testName}",
                                        tint = MaterialTheme.extColors.redText,
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTestHistory = false }) { Text("Close") }
            },
        )
    }

    if (showNewTestDialog) {
        NewTestDialog(
            defaultClassName = standardName,
            onCreate = { cls, name ->
                onCreateTest(cls, name, todayIsoDate()) { id -> activeTestId = id }
                showNewTestDialog = false
            },
            onDismiss = { showNewTestDialog = false },
        )
    }

    if (showManageSubjects) {
        ManageSubjectsDialog(
            subjects = subjects,
            students = students,
            onAddSubject = onAddSubject,
            onUpdateSubject = onUpdateSubject,
            onDeleteSubject = onDeleteSubject,
            onDismiss = { showManageSubjects = false },
        )
    }

    deletingTest?.let { target ->
        ConfirmDeleteDialog(
            title = "Delete \"${target.testName}\"?",
            message = "All entered marks for this test will be permanently removed.",
            onConfirm = {
                onDeleteTest(target.id)
                deletingTest = null
            },
            onDismiss = { deletingTest = null },
        )
    }

    previewPoster?.let { (bmp, fileName) ->
        PosterPreviewDialog(
            title = activeTest?.testName ?: "Marks Poster",
            bitmap = bmp,
            fileNameNoExt = fileName,
            onMessage = onMessage,
            onDismiss = { previewPoster = null },
        )
    }
}

@Composable
private fun MarkStudentRow(
    index: Int,
    student: StudentItem,
    rawMark: String,
    maxMarks: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val parsed = remember(rawMark, maxMarks) { parseMark(rawMark, maxMarks) }
    val displayText = remember(parsed, maxMarks) {
        if (parsed.numericScore != null) {
            if (parsed.exceedsMax) "${parsed.rawDisplay} / $maxMarks (Check)"
            else "${parsed.rawDisplay} / $maxMarks"
        } else {
            parsed.rawDisplay
        }
    }
    val (bg, fg) = when (parsed.grade) {
        MarkGrade.HIGH -> MaterialTheme.extColors.greenBg to MaterialTheme.extColors.greenText
        MarkGrade.MEDIUM -> MaterialTheme.extColors.yellowBg to MaterialTheme.extColors.yellowText
        MarkGrade.LOW -> MaterialTheme.extColors.redBg to MaterialTheme.extColors.redText
        MarkGrade.ABSENT, MarkGrade.EXAM, MarkGrade.EMPTY -> MaterialTheme.extColors.grayBg to MaterialTheme.extColors.grayText
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(16.dp))
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$index.",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(34.dp),
            )
            Text(
                text = student.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(50),
                color = bg,
            ) {
                Text(
                    text = displayText,
                    style = MaterialTheme.typography.labelLarge,
                    color = fg,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun SortHeaderButton(
    label: String,
    active: Boolean,
    ascending: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TextButton(
        onClick = onClick,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
        modifier = modifier.height(48.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
        )
        if (active) {
            Spacer(modifier = Modifier.width(2.dp))
            Icon(
                imageVector = if (ascending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                contentDescription = if (ascending) "Ascending" else "Descending",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

@Composable
private fun MarkEntryDialog(
    studentName: String,
    subjectName: String,
    maxMarks: Int,
    initialValue: String,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var value by remember(initialValue) { mutableStateOf(initialValue) }
    val preview = parseMark(value, maxMarks)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(studentName, style = MaterialTheme.typography.headlineSmall)
                Text("$subjectName • Max $maxMarks", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it.take(10) },
                    label = { Text("Marks, A/Abs, or E") },
                    singleLine = true,
                    supportingText = if (preview.exceedsMax) {
                        { Text("Above maximum marks ($maxMarks) — will display (Check)", color = MaterialTheme.extColors.redText) }
                    } else null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("mark_value_input"),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedButton(onClick = { value = "A" }, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Absent")
                    }
                    OutlinedButton(onClick = { value = "E" }, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Exam")
                    }
                    OutlinedButton(onClick = { value = "" }, modifier = Modifier.weight(1f).height(48.dp)) {
                        Text("Clear")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSave(value) }, modifier = Modifier.testTag("save_mark_button")) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
private fun NewTestDialog(
    defaultClassName: String,
    onCreate: (String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var className by remember { mutableStateOf(defaultClassName) }
    var testName by remember { mutableStateOf("Unit Test") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create New Test", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = className,
                    onValueChange = { className = it },
                    label = { Text("Class / Standard label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = testName,
                    onValueChange = { testName = it },
                    label = { Text("Test name (e.g. Unit Test 2)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(onClick = { onCreate(className, testName.ifBlank { "Unit Test" }) }) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun ManageSubjectsDialog(
    subjects: List<SubjectItem>,
    students: List<StudentItem>,
    onAddSubject: (String, Int, List<String>) -> Unit,
    onUpdateSubject: (SubjectItem, String, Int, Set<String>) -> Unit,
    onDeleteSubject: (SubjectItem) -> Unit,
    onDismiss: () -> Unit,
) {
    var editingSubject by remember { mutableStateOf<SubjectItem?>(null) }
    var addingSubject by remember { mutableStateOf(false) }
    var deletingSubject by remember { mutableStateOf<SubjectItem?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Manage Subjects", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { addingSubject = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Subject")
                }
                subjects.forEach { subject ->
                    val count = students.count { subject.id in it.subjectIds }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(subject.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Max ${subject.maxMarks} • $count students",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            IconButton(onClick = { editingSubject = subject }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit ${subject.name}", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { deletingSubject = subject }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete ${subject.name}", tint = MaterialTheme.extColors.redText, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        },
    )

    if (addingSubject) {
        SubjectEditorDialog(
            title = "Add Subject",
            initialName = "",
            initialMax = 100,
            students = students,
            initialAssigned = students.map { it.id }.toSet(),
            onSave = { name, max, assigned ->
                onAddSubject(name, max, assigned.toList())
                addingSubject = false
            },
            onDismiss = { addingSubject = false },
        )
    }

    editingSubject?.let { target ->
        SubjectEditorDialog(
            title = "Edit Subject",
            initialName = target.name,
            initialMax = target.maxMarks,
            students = students,
            initialAssigned = students.filter { target.id in it.subjectIds }.map { it.id }.toSet(),
            onSave = { name, max, assigned ->
                onUpdateSubject(target, name, max, assigned)
                editingSubject = null
            },
            onDismiss = { editingSubject = null },
        )
    }

    deletingSubject?.let { target ->
        ConfirmDeleteDialog(
            title = "Delete \"${target.name}\"?",
            message = "This removes the subject from this standard and unassigns it from all students.",
            onConfirm = {
                onDeleteSubject(target)
                deletingSubject = null
            },
            onDismiss = { deletingSubject = null },
        )
    }
}

@Composable
private fun SubjectEditorDialog(
    title: String,
    initialName: String,
    initialMax: Int,
    students: List<StudentItem>,
    initialAssigned: Set<String>,
    onSave: (String, Int, Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var maxText by remember(initialMax) { mutableStateOf(initialMax.toString()) }
    val assigned = remember(initialAssigned) {
        mutableStateListOf<String>().apply { addAll(initialAssigned) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Subject name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = maxText,
                    onValueChange = { maxText = it.filter { ch -> ch.isDigit() }.take(5) },
                    label = { Text("Default max marks") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (students.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Enrolled Students (${assigned.size})", style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = {
                            if (assigned.size == students.size) assigned.clear()
                            else { assigned.clear(); assigned.addAll(students.map { it.id }) }
                        }) {
                            Text(if (assigned.size == students.size) "None" else "All")
                        }
                    }
                    students.forEach { stu ->
                        val checked = stu.id in assigned
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    if (checked) assigned.remove(stu.id) else assigned.add(stu.id)
                                }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { want ->
                                    if (want && !checked) assigned.add(stu.id)
                                    else if (!want) assigned.remove(stu.id)
                                },
                            )
                            Text(stu.name, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = { onSave(name.trim(), maxText.toIntOrNull()?.coerceIn(1, 10000) ?: 100, assigned.toSet()) },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
