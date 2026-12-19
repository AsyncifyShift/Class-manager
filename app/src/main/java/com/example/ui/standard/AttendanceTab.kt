package com.example.ui.standard

import android.app.DatePickerDialog
import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ClearAll
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import com.example.data.AttendanceSheetItem
import com.example.data.StudentItem
import com.example.data.SubjectItem
import com.example.data.computeAttendanceStats
import com.example.data.sanitizeFileSegment
import com.example.data.todayIsoDate
import com.example.export.ParentMessageItem
import com.example.export.ParentMessenger
import com.example.export.PosterRenderer
import com.example.export.PosterSharer
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MessageQueueDialog
import com.example.ui.components.PosterPreviewDialog
import com.example.ui.components.StatTile
import com.example.ui.theme.extColors
import java.util.Calendar
import java.util.Locale

@Composable
fun AttendanceTab(
    schoolName: String,
    standardName: String,
    subjects: List<SubjectItem>,
    students: List<StudentItem>,
    sheets: List<AttendanceSheetItem>,
    onCreateSheet: (String, String, String, (String) -> Unit) -> Unit,
    onSaveSheet: (AttendanceSheetItem) -> Unit,
    onDeleteSheet: (String) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    var activeSheetId by remember { mutableStateOf(sheets.firstOrNull()?.id) }

    LaunchedEffect(sheets) {
        if (activeSheetId == null || sheets.none { it.id == activeSheetId }) {
            activeSheetId = sheets.firstOrNull()?.id
        }
    }

    val activeSheet = remember(sheets, activeSheetId) {
        sheets.firstOrNull { it.id == activeSheetId }
    }

    var showHistoryDialog by remember { mutableStateOf(false) }
    var showNewSheetDialog by remember { mutableStateOf(false) }
    var deletingSheet by remember { mutableStateOf<AttendanceSheetItem?>(null) }
    var previewPoster by remember { mutableStateOf<Pair<Bitmap, String>?>(null) }
    var absentMessageQueue by remember { mutableStateOf<List<ParentMessageItem>?>(null) }

    // Filter students if sheet's subjectName matches a subject in this standard
    val visibleStudents by remember(students, subjects, activeSheet?.subjectName) {
        derivedStateOf {
            val subName = activeSheet?.subjectName.orEmpty().trim()
            val matchedSub = if (subName.isEmpty()) null else subjects.firstOrNull {
                it.name.equals(subName, ignoreCase = true)
            }
            if (matchedSub != null) students.filter { matchedSub.id in it.subjectIds }
            else students
        }
    }

    val stats by remember(visibleStudents, activeSheet?.records) {
        derivedStateOf {
            computeAttendanceStats(visibleStudents, activeSheet?.records ?: emptyMap())
        }
    }

    val absentStudents by remember(visibleStudents, activeSheet?.records) {
        derivedStateOf {
            val records = activeSheet?.records ?: return@derivedStateOf emptyList()
            visibleStudents.filter { records[it.id] == "A" }
        }
    }

    var localTitle by remember(activeSheet?.id) { mutableStateOf(activeSheet?.title.orEmpty()) }
    var localSubject by remember(activeSheet?.id) { mutableStateOf(activeSheet?.subjectName.orEmpty()) }

    LaunchedEffect(activeSheet?.id, activeSheet?.title) {
        val remote = activeSheet?.title.orEmpty()
        if (remote != localTitle) localTitle = remote
    }
    LaunchedEffect(activeSheet?.id, activeSheet?.subjectName) {
        val remote = activeSheet?.subjectName.orEmpty()
        if (remote != localSubject) localSubject = remote
    }

    LaunchedEffect(activeSheet?.id, localTitle, localSubject) {
        val sheet = activeSheet ?: return@LaunchedEffect
        if (localTitle == sheet.title && localSubject == sheet.subjectName) return@LaunchedEffect
        delay(320L)
        onSaveSheet(sheet.copy(title = localTitle, subjectName = localSubject))
    }

    if (activeSheet == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            contentAlignment = Alignment.TopCenter,
        ) {
            EmptyStateCard(
                icon = Icons.Rounded.FactCheck,
                title = "No attendance sheets yet",
                subtitle = "Create a dated attendance sheet to mark Present/Absent and share a crisp PNG poster.",
                actionLabel = "New Attendance Sheet",
                onAction = { showNewSheetDialog = true },
            )
        }
    } else {
        Column(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "sheet_header_card", contentType = "header") {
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
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                OutlinedButton(
                                    onClick = { showHistoryDialog = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("attendance_history_button"),
                                ) {
                                    Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("History (${sheets.size})", maxLines = 1)
                                }
                                Button(
                                    onClick = { showNewSheetDialog = true },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("new_attendance_sheet_button"),
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("New")
                                }
                            }

                            OutlinedTextField(
                                value = localTitle,
                                onValueChange = { localTitle = it },
                                label = { Text("Sheet title") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.Bottom,
                            ) {
                                OutlinedTextField(
                                    value = localSubject,
                                    onValueChange = { localSubject = it },
                                    label = { Text("Subject (optional)") },
                                    placeholder = { Text("All") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(
                                    onClick = {
                                        val cal = Calendar.getInstance()
                                        DatePickerDialog(
                                            context,
                                            { _, y, m, d ->
                                                val formatted = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d)
                                                onSaveSheet(activeSheet.copy(date = formatted))
                                            },
                                            cal.get(Calendar.YEAR),
                                            cal.get(Calendar.MONTH),
                                            cal.get(Calendar.DAY_OF_MONTH),
                                        ).show()
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    modifier = Modifier
                                        .height(56.dp)
                                        .testTag("attendance_date_button"),
                                ) {
                                    Icon(Icons.Rounded.CalendarMonth, contentDescription = "Pick date", modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(activeSheet.date, maxLines = 1, softWrap = false)
                                }
                            }

                            // Quick subject selector chips
                            if (subjects.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    FilterChip(
                                        selected = localSubject.isBlank(),
                                        onClick = {
                                            localSubject = ""
                                            onSaveSheet(activeSheet.copy(title = localTitle, subjectName = ""))
                                        },
                                        label = { Text("All Students") },
                                    )
                                    subjects.forEach { subject ->
                                        FilterChip(
                                            selected = localSubject.equals(subject.name, ignoreCase = true),
                                            onClick = {
                                                localSubject = subject.name
                                                onSaveSheet(activeSheet.copy(title = localTitle, subjectName = subject.name))
                                            },
                                            label = { Text(subject.name) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Live KPI Counters
                item(key = "kpi_strip", contentType = "kpi") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StatTile("Students", stats.total.toString(), MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                        StatTile("Present", stats.present.toString(), MaterialTheme.extColors.greenText, MaterialTheme.extColors.greenBg, Modifier.weight(1f))
                        StatTile("Absent", stats.absent.toString(), MaterialTheme.extColors.redText, MaterialTheme.extColors.redBg, Modifier.weight(1f))
                        StatTile("Rate", "${stats.percent}%", MaterialTheme.colorScheme.secondary, modifier = Modifier.weight(1f))
                    }
                }

                // Mark All Present / Clear All
                item(key = "bulk_actions", contentType = "actions") {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Button(
                                onClick = {
                                    val updated = activeSheet.records.toMutableMap()
                                    visibleStudents.forEach { updated[it.id] = "P" }
                                    onSaveSheet(activeSheet.copy(records = updated))
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.extColors.greenBg,
                                    contentColor = MaterialTheme.extColors.greenText,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("mark_all_present_button"),
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Mark All Present", maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = {
                                    val updated = activeSheet.records.toMutableMap()
                                    visibleStudents.forEach { updated.remove(it.id) }
                                    onSaveSheet(activeSheet.copy(records = updated))
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("clear_all_attendance_button"),
                            ) {
                                Icon(Icons.Rounded.ClearAll, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Clear", maxLines = 1, softWrap = false)
                            }
                        }

                        // Automated Absent Parent Alert Queue
                        AnimatedVisibility(
                            visible = absentStudents.isNotEmpty(),
                            enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                            exit = fadeOut(tween(150)) + shrinkVertically(tween(180)),
                        ) {
                            Button(
                                onClick = {
                                    absentMessageQueue = absentStudents.map { stu ->
                                        ParentMessageItem(
                                            studentId = stu.id,
                                            studentName = stu.name,
                                            parentPhone = stu.parentPhone,
                                            message = ParentMessenger.buildAbsentMessage(
                                                studentName = stu.name,
                                                standardName = standardName,
                                                sheet = activeSheet,
                                                schoolName = schoolName,
                                            ),
                                            badgeText = "Absent",
                                        )
                                    }
                                },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.extColors.redBg,
                                    contentColor = MaterialTheme.extColors.redText,
                                ),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("notify_absent_button"),
                            ) {
                                Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Notify Absent Parents (${absentStudents.size})",
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                        }
                    }
                }

                // Student P/A Rows
                if (visibleStudents.isEmpty()) {
                    item(key = "no_students_att", contentType = "empty") {
                        EmptyStateCard(
                            icon = Icons.Rounded.FactCheck,
                            title = "No students match this sheet",
                            subtitle = "Switch subject filter to All Students or add students in the Students tab.",
                        )
                    }
                } else {
                    itemsIndexed(
                        items = visibleStudents,
                        key = { _, s -> s.id },
                        contentType = { _, _ -> "attendance_row" },
                    ) { idx, student ->
                        val status = activeSheet.records[student.id]
                        AttendanceStudentRow(
                            index = idx + 1,
                            student = student,
                            status = status,
                            onToggle = { targetStatus ->
                                val updated = activeSheet.records.toMutableMap()
                                if (status == targetStatus) updated.remove(student.id) else updated[student.id] = targetStatus
                                onSaveSheet(activeSheet.copy(records = updated))
                            },
                            onNotifyAbsent = {
                                absentMessageQueue = listOf(
                                    ParentMessageItem(
                                        studentId = student.id,
                                        studentName = student.name,
                                        parentPhone = student.parentPhone,
                                        message = ParentMessenger.buildAbsentMessage(
                                            studentName = student.name,
                                            standardName = standardName,
                                            sheet = activeSheet,
                                            schoolName = schoolName,
                                        ),
                                        badgeText = "Absent",
                                    )
                                )
                            },
                        )
                    }
                }
            }

            // Sticky Bottom Share & Save Bar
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
                            val bmp = PosterRenderer.renderAttendancePoster(
                                schoolName = schoolName,
                                standardName = standardName,
                                sheet = activeSheet,
                                students = visibleStudents,
                            )
                            val fileName = "${sanitizeFileSegment(standardName)}_Attendance_${sanitizeFileSegment(activeSheet.date)}"
                            PosterSharer.savePosterToGallery(context, bmp, fileName)
                                .onSuccess { onMessage("Saved ✔ to Pictures/ClassManagement") }
                                .onFailure { previewPoster = bmp to fileName }
                        },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(0.85f)
                            .heightIn(min = 48.dp)
                            .testTag("attendance_save_png_button"),
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Save PNG",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Button(
                        onClick = {
                            val bmp = PosterRenderer.renderAttendancePoster(
                                schoolName = schoolName,
                                standardName = standardName,
                                sheet = activeSheet,
                                students = visibleStudents,
                            )
                            val fileName = "${sanitizeFileSegment(standardName)}_Attendance_${sanitizeFileSegment(activeSheet.date)}"
                            previewPoster = bmp to fileName
                        },
                        shape = RoundedCornerShape(14.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1.15f)
                            .heightIn(min = 48.dp)
                            .testTag("attendance_share_button"),
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Preview & Share",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }

    if (showHistoryDialog) {
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = { Text("Attendance History", style = MaterialTheme.typography.headlineSmall) },
            text = {
                if (sheets.isEmpty()) {
                    Text("No saved sheets yet.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        sheets.forEach { sheet ->
                            val isSelected = sheet.id == activeSheetId
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        activeSheetId = sheet.id
                                        showHistoryDialog = false
                                    },
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = sheet.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${sheet.date}${if (sheet.subjectName.isNotBlank()) " • ${sheet.subjectName}" else ""}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    IconButton(onClick = { deletingSheet = sheet }) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteOutline,
                                            contentDescription = "Delete ${sheet.title}",
                                            tint = MaterialTheme.extColors.redText,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showHistoryDialog = false }) { Text("Close") }
            },
        )
    }

    if (showNewSheetDialog) {
        NewAttendanceSheetDialog(
            onCreate = { title, sub, date ->
                onCreateSheet(title, sub, date) { id ->
                    activeSheetId = id
                }
                showNewSheetDialog = false
            },
            onDismiss = { showNewSheetDialog = false },
        )
    }

    deletingSheet?.let { target ->
        ConfirmDeleteDialog(
            title = "Delete \"${target.title}\"?",
            message = "This attendance record for ${target.date} will be permanently deleted.",
            onConfirm = {
                onDeleteSheet(target.id)
                deletingSheet = null
            },
            onDismiss = { deletingSheet = null },
        )
    }

    previewPoster?.let { (bmp, fileName) ->
        PosterPreviewDialog(
            title = activeSheet?.title ?: "Attendance Poster",
            bitmap = bmp,
            fileNameNoExt = fileName,
            onMessage = onMessage,
            onDismiss = { previewPoster = null },
        )
    }

    absentMessageQueue?.let { list ->
        MessageQueueDialog(
            title = "Absent Alerts",
            subtitle = "${list.size} absent student${if (list.size == 1) "" else "s"}",
            items = list,
            onMessage = onMessage,
            onDismiss = { absentMessageQueue = null },
        )
    }
}

@Composable
private fun AttendanceStudentRow(
    index: Int,
    student: StudentItem,
    status: String?,
    onToggle: (String) -> Unit,
    onNotifyAbsent: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(16.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "$index.",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(32.dp),
            )
            Text(
                text = student.name,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (status == "A") {
                IconButton(onClick = onNotifyAbsent) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = "Notify ${student.name}'s parent",
                        tint = MaterialTheme.extColors.redText,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            StatusToggleButton(
                label = "P",
                selected = status == "P",
                selectedBg = MaterialTheme.extColors.greenBg,
                selectedText = MaterialTheme.extColors.greenText,
                onClick = { onToggle("P") },
            )
            Spacer(modifier = Modifier.width(8.dp))
            StatusToggleButton(
                label = "A",
                selected = status == "A",
                selectedBg = MaterialTheme.extColors.redBg,
                selectedText = MaterialTheme.extColors.redText,
                onClick = { onToggle("A") },
            )
        }
    }
}

@Composable
private fun StatusToggleButton(
    label: String,
    selected: Boolean,
    selectedBg: Color,
    selectedText: Color,
    onClick: () -> Unit,
) {
    val bgColor by animateColorAsState(
        targetValue = if (selected) selectedBg else MaterialTheme.colorScheme.surfaceVariant,
        animationSpec = tween(durationMillis = 160),
        label = "att_btn_bg",
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) selectedText else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(durationMillis = 160),
        label = "att_btn_fg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) selectedText else MaterialTheme.extColors.cardBorder,
        animationSpec = tween(durationMillis = 160),
        label = "att_btn_border",
    )
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.04f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "att_btn_scale",
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(12.dp),
            ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = textColor,
            )
        }
    }
}

@Composable
private fun NewAttendanceSheetDialog(
    onCreate: (String, String, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf("Test Attendance") }
    var subject by remember { mutableStateOf("") }
    val date = remember { todayIsoDate() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Attendance Sheet", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Sheet title") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it },
                    label = { Text("Subject (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Date: $date (editable after creating)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Button(onClick = { onCreate(title.ifBlank { "Test Attendance" }, subject, date) }) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
