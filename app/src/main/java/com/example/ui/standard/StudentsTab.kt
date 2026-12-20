package com.example.ui.standard

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.FeeStatus
import com.example.data.StudentItem
import com.example.data.SubjectItem
import com.example.data.formatFeeAmount
import com.example.data.generateParentPin
import com.example.data.generateUniqueCustomId
import com.example.data.isValidParentPin
import com.example.data.normalizeCustomId
import com.example.data.sanitizeParentPin
import com.example.data.sanitizePhoneInput
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.theme.extColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudentsTab(
    standardName: String,
    subjects: List<SubjectItem>,
    students: List<StudentItem>,
    allTakenIdsUpper: Set<String>,
    onAddStudent: (String, List<String>, String, Double, Double, String, String, String, String, (String?) -> Unit) -> Unit,
    onBulkAddStudents: (String, List<String>) -> Unit,
    onUpdateStudent: (StudentItem, String, List<String>, String, Double, Double, String, String, String, String, (String?) -> Unit) -> Unit,
    onDeleteStudent: (StudentItem) -> Unit,
    onAddSubject: (String, Int, List<String>) -> Unit,
    onUpdateSubject: (SubjectItem, String, Int, Set<String>) -> Unit,
    onDeleteSubject: (SubjectItem) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var searchQuery by remember { mutableStateOf("") }
    var filterSubjectId by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showBulkDialog by remember { mutableStateOf(false) }
    var showSubjectsDialog by remember { mutableStateOf(false) }
    var editingStudent by remember { mutableStateOf<StudentItem?>(null) }
    var deletingStudent by remember { mutableStateOf<StudentItem?>(null) }

    val subjectMap by remember(subjects) { derivedStateOf { subjects.associateBy { it.id } } }

    val subjectCounts by remember(students, subjects) {
        derivedStateOf {
            val counts = HashMap<String, Int>(subjects.size)
            for (stu in students) {
                for (subId in stu.subjectIds) {
                    counts[subId] = (counts[subId] ?: 0) + 1
                }
            }
            counts
        }
    }

    val filteredStudents by remember(students, searchQuery, filterSubjectId) {
        derivedStateOf {
            val q = searchQuery.trim()
            students.filter { stu ->
                val matchesName = q.isEmpty() ||
                    stu.name.contains(q, ignoreCase = true) ||
                    stu.parentPhone.contains(q, ignoreCase = true) ||
                    stu.customId.contains(q, ignoreCase = true)
                val matchesSub = filterSubjectId == null || filterSubjectId in stu.subjectIds
                matchesName && matchesSub
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(key = "controls", contentType = "controls") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search name, Student ID, or mobile…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("student_search_input"),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = { showAddDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("add_student_button"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Student", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { showBulkDialog = true },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("bulk_add_button"),
                    ) {
                        Icon(Icons.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Bulk Add", maxLines = 1)
                    }
                }

                // Filter by subject chips + Manage Subjects shortcut
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(
                        selected = filterSubjectId == null,
                        onClick = { filterSubjectId = null },
                        label = { Text("All (${students.size})") },
                    )
                    subjects.forEach { subject ->
                        val count = subjectCounts[subject.id] ?: 0
                        FilterChip(
                            selected = filterSubjectId == subject.id,
                            onClick = {
                                filterSubjectId = if (filterSubjectId == subject.id) null else subject.id
                            },
                            label = { Text("${subject.name} ($count)") },
                        )
                    }
                    OutlinedButton(
                        onClick = { showSubjectsDialog = true },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Rounded.Book, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Subjects")
                    }
                }
            }
        }

        if (filteredStudents.isEmpty()) {
            item(key = "empty_students", contentType = "empty") {
                EmptyStateCard(
                    icon = Icons.Rounded.Groups,
                    title = if (students.isEmpty()) "No students added yet" else "No matching students",
                    subtitle = if (students.isEmpty()) {
                        "Add students one by one or paste a whole class list using Bulk Add."
                    } else {
                        "Try clearing your search or subject filter."
                    },
                    actionLabel = if (students.isEmpty()) "Add Student" else null,
                    onAction = if (students.isEmpty()) ({ showAddDialog = true }) else null,
                )
            }
        } else {
            itemsIndexed(
                items = filteredStudents,
                key = { _, s -> s.id },
                contentType = { _, _ -> "student_card" },
            ) { idx, student ->
                StudentRowCard(
                    index = idx + 1,
                    student = student,
                    subjectMap = subjectMap,
                    onCopyId = {
                        if (student.customId.isNotBlank()) {
                            val clipText = if (student.parentPin.isNotBlank()) {
                                "${student.customId} (PIN: ${student.parentPin})"
                            } else {
                                student.customId
                            }
                            clipboard.setText(AnnotatedString(clipText))
                            onMessage("Copied: $clipText")
                        }
                    },
                    onShareId = {
                        if (student.customId.isNotBlank()) {
                            val pinLine = if (student.parentPin.isNotBlank()) {
                                "\nAccess PIN: ${student.parentPin}"
                            } else ""
                            val shareText = "Parent Portal Login for ${student.name} ($standardName)\nStudent ID: ${student.customId}$pinLine\nUse this ID & PIN in the Parent Login tab to view live attendance, marks, fees, and teacher remarks."
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, shareText)
                            }
                            runCatching {
                                context.startActivity(Intent.createChooser(intent, "Share Parent Login ID & PIN"))
                            }.onFailure {
                                onMessage("Could not open share menu.")
                            }
                        }
                    },
                    onEdit = { editingStudent = student },
                    onDelete = { deletingStudent = student },
                    modifier = Modifier.animateItem(fadeInSpec = tween(160), fadeOutSpec = tween(130)),
                )
            }
        }
    }

    if (showAddDialog) {
        val suggestedId = remember(standardName, students, allTakenIdsUpper) {
            val nextRoll = (students.maxOfOrNull { it.rollOrder } ?: 0) + 1
            generateUniqueCustomId(standardName, nextRoll, allTakenIdsUpper)
        }
        val suggestedPin = remember { generateParentPin() }
        StudentEditorDialog(
            title = "Add Student",
            initialName = "",
            initialCustomId = suggestedId,
            initialParentPin = suggestedPin,
            initialRemarks = "",
            initialPhone = "",
            initialTotalFees = 0.0,
            initialPaidFees = 0.0,
            initialDueDate = "",
            subjects = subjects,
            initialSubjectIds = subjects.map { it.id }.toSet(),
            onGenerateId = {
                val nextRoll = (students.maxOfOrNull { it.rollOrder } ?: 0) + 1
                generateUniqueCustomId(standardName, nextRoll, allTakenIdsUpper)
            },
            onSave = { name, customId, pin, remarks, subs, phone, total, paid, due, setErr ->
                onAddStudent(name, subs.toList(), phone, total, paid, due, customId, pin, remarks) { err ->
                    if (err != null) setErr(err) else showAddDialog = false
                }
            },
            onDismiss = { showAddDialog = false },
        )
    }

    editingStudent?.let { target ->
        StudentEditorDialog(
            title = "Edit Student",
            initialName = target.name,
            initialCustomId = target.customId,
            initialParentPin = target.parentPin.ifBlank { generateParentPin() },
            initialRemarks = target.teacherRemarks,
            initialPhone = target.parentPhone,
            initialTotalFees = target.totalFees,
            initialPaidFees = target.paidFees,
            initialDueDate = target.feeDueDate,
            subjects = subjects,
            initialSubjectIds = target.subjectIds.toSet(),
            onGenerateId = {
                val others = allTakenIdsUpper - normalizeCustomId(target.customId)
                generateUniqueCustomId(standardName, target.rollOrder, others)
            },
            onSave = { name, customId, pin, remarks, subs, phone, total, paid, due, setErr ->
                onUpdateStudent(target, name, subs.toList(), phone, total, paid, due, customId, pin, remarks) { err ->
                    if (err != null) setErr(err) else editingStudent = null
                }
            },
            onDismiss = { editingStudent = null },
        )
    }

    if (showBulkDialog) {
        BulkAddDialog(
            subjects = subjects,
            onConfirm = { raw, subs ->
                onBulkAddStudents(raw, subs)
                showBulkDialog = false
            },
            onDismiss = { showBulkDialog = false },
        )
    }

    deletingStudent?.let { target ->
        ConfirmDeleteDialog(
            title = "Remove \"${target.name}\"?",
            message = "This removes the student and deletes their entries from attendance sheets and marks posters in this standard.",
            confirmLabel = "Remove",
            onConfirm = {
                onDeleteStudent(target)
                deletingStudent = null
            },
            onDismiss = { deletingStudent = null },
        )
    }

    if (showSubjectsDialog) {
        ManageSubjectsDialog(
            subjects = subjects,
            students = students,
            onAddSubject = onAddSubject,
            onUpdateSubject = onUpdateSubject,
            onDeleteSubject = onDeleteSubject,
            onDismiss = { showSubjectsDialog = false },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudentRowCard(
    index: Int,
    student: StudentItem,
    subjectMap: Map<String, SubjectItem>,
    onCopyId: () -> Unit,
    onShareId: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val resolvedSubjects = remember(student.subjectIds, subjectMap) {
        student.subjectIds.mapNotNull { subjectMap[it] }
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(18.dp)),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "$index",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = student.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (student.customId.isNotBlank()) {
                        Spacer(modifier = Modifier.height(3.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onCopyId),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Badge,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = if (student.parentPin.isNotBlank()) {
                                            "${student.customId} • PIN ${student.parentPin}"
                                        } else {
                                            student.customId
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy ID and PIN for ${student.name}",
                                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                                        modifier = Modifier.size(11.dp),
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(onClick = onShareId),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Share,
                                        contentDescription = "Share Parent ID and PIN for ${student.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(11.dp),
                                    )
                                    Text(
                                        text = "Share",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    if (student.parentPhone.isNotBlank() || student.feeStatus != FeeStatus.NOT_SET) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (student.parentPhone.isNotBlank()) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Phone,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = student.parentPhone,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                            }
                            if (student.feeStatus != FeeStatus.NOT_SET) {
                                val feeColor = when (student.feeStatus) {
                                    FeeStatus.PAID -> MaterialTheme.extColors.greenText
                                    FeeStatus.PARTIAL -> MaterialTheme.extColors.yellowText
                                    FeeStatus.UNPAID -> MaterialTheme.extColors.redText
                                    FeeStatus.NOT_SET -> MaterialTheme.extColors.grayText
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.AccountBalanceWallet,
                                        contentDescription = null,
                                        tint = feeColor,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = if (student.pendingFees > 0.0) {
                                            "Due ${formatFeeAmount(student.pendingFees)}"
                                        } else {
                                            "Paid"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = feeColor,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit ${student.name}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove ${student.name}",
                        tint = MaterialTheme.extColors.redText,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (student.teacherRemarks.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Notes,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(13.dp),
                    )
                    Text(
                        text = student.teacherRemarks,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (resolvedSubjects.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    resolvedSubjects.forEach { sub ->
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                        ) {
                            Text(
                                text = sub.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudentEditorDialog(
    title: String,
    initialName: String,
    initialCustomId: String,
    initialParentPin: String,
    initialRemarks: String,
    initialPhone: String,
    initialTotalFees: Double,
    initialPaidFees: Double,
    initialDueDate: String,
    subjects: List<SubjectItem>,
    initialSubjectIds: Set<String>,
    onGenerateId: () -> String,
    onSave: (String, String, String, String, Set<String>, String, Double, Double, String, (String?) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var customId by remember(initialCustomId) { mutableStateOf(initialCustomId) }
    var parentPin by remember(initialParentPin) { mutableStateOf(initialParentPin) }
    var pinVisible by remember { mutableStateOf(true) }
    var teacherRemarks by remember(initialRemarks) { mutableStateOf(initialRemarks) }
    var phone by remember(initialPhone) { mutableStateOf(initialPhone) }
    var totalText by remember(initialTotalFees) {
        mutableStateOf(if (initialTotalFees > 0.0) formatFeeNum(initialTotalFees) else "")
    }
    var paidText by remember(initialPaidFees) {
        mutableStateOf(if (initialPaidFees > 0.0) formatFeeNum(initialPaidFees) else "")
    }
    var dueDate by remember(initialDueDate) { mutableStateOf(initialDueDate) }
    var error by remember { mutableStateOf<String?>(null) }
    val selected = remember(initialSubjectIds) {
        mutableStateListOf<String>().apply { addAll(initialSubjectIds) }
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
                    onValueChange = {
                        name = it
                        error = null
                    },
                    label = { Text("Student full name") },
                    singleLine = true,
                    isError = error != null && !error.orEmpty().contains("ID", ignoreCase = true),
                    supportingText = error?.takeUnless { it.contains("ID", ignoreCase = true) }?.let { msg -> { Text(msg) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("student_name_input"),
                )
                OutlinedTextField(
                    value = customId,
                    onValueChange = {
                        customId = normalizeCustomId(it)
                        error = null
                    },
                    label = { Text("Parent Login ID (unique)") },
                    placeholder = { Text("e.g. SC12-001") },
                    leadingIcon = { Icon(Icons.Rounded.Badge, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = {
                            customId = onGenerateId()
                            error = null
                        }) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = "Auto-generate ID")
                        }
                    },
                    singleLine = true,
                    isError = error != null && error.orEmpty().contains("ID", ignoreCase = true),
                    supportingText = error?.takeIf { it.contains("ID", ignoreCase = true) }?.let { msg -> { Text(msg) } }
                        ?: { Text("Share this ID + PIN with parents for live access.") },
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("student_custom_id_input"),
                )
                OutlinedTextField(
                    value = parentPin,
                    onValueChange = {
                        parentPin = sanitizeParentPin(it)
                        error = null
                    },
                    label = { Text("Parent Access PIN (4–6 digits)") },
                    placeholder = { Text("e.g. 482910") },
                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                    trailingIcon = {
                        Row {
                            IconButton(onClick = { pinVisible = !pinVisible }) {
                                Icon(
                                    imageVector = if (pinVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (pinVisible) "Hide PIN" else "Show PIN",
                                )
                            }
                            IconButton(onClick = {
                                parentPin = generateParentPin()
                                error = null
                            }) {
                                Icon(Icons.Rounded.AutoFixHigh, contentDescription = "Auto-generate PIN")
                            }
                        }
                    },
                    singleLine = true,
                    isError = error != null && error.orEmpty().contains("PIN", ignoreCase = true),
                    supportingText = error?.takeIf { it.contains("PIN", ignoreCase = true) }?.let { msg -> { Text(msg) } }
                        ?: { Text("Required with Student ID to unlock Parent Portal.") },
                    visualTransformation = if (pinVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("student_parent_pin_input"),
                )
                OutlinedTextField(
                    value = teacherRemarks,
                    onValueChange = { teacherRemarks = it.take(500) },
                    label = { Text("Teacher Remarks / Performance Notes") },
                    placeholder = { Text("e.g. Very attentive in class. Focus on Chapter 4.") },
                    leadingIcon = { Icon(Icons.Rounded.Notes, contentDescription = null) },
                    minLines = 2,
                    maxLines = 4,
                    supportingText = { Text("Visible live to parents in the Parent Portal.") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("student_remarks_input"),
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = sanitizePhoneInput(it) },
                    label = { Text("Parent mobile number (optional)") },
                    placeholder = { Text("e.g. 9876543210") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("student_phone_input"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = totalText,
                        onValueChange = { totalText = filterStudentFeeDecimal(it) },
                        label = { Text("Total fees") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("student_total_fees_input"),
                    )
                    OutlinedTextField(
                        value = paidText,
                        onValueChange = { paidText = filterStudentFeeDecimal(it) },
                        label = { Text("Fees paid") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("student_paid_fees_input"),
                    )
                }
                OutlinedTextField(
                    value = dueDate,
                    onValueChange = { dueDate = it.take(30) },
                    label = { Text("Fee due date / note (optional)") },
                    placeholder = { Text("e.g. 31 Dec 2026") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (subjects.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Assigned Subjects", style = MaterialTheme.typography.labelLarge)
                        TextButton(onClick = {
                            if (selected.size == subjects.size) selected.clear()
                            else {
                                selected.clear()
                                selected.addAll(subjects.map { it.id })
                            }
                        }) {
                            Text(if (selected.size == subjects.size) "None" else "All")
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        subjects.forEach { subject ->
                            val isChecked = subject.id in selected
                            FilterChip(
                                selected = isChecked,
                                onClick = {
                                    if (isChecked) selected.remove(subject.id)
                                    else selected.add(subject.id)
                                },
                                label = { Text(subject.name) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val total = totalText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                    val paid = paidText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
                    val cleanPin = sanitizeParentPin(parentPin)
                    if (!isValidParentPin(cleanPin)) {
                        error = "Parent Access PIN must be 4 to 6 digits."
                        return@Button
                    }
                    onSave(name, customId, cleanPin, teacherRemarks, selected.toSet(), phone, total, paid, dueDate) { error = it }
                },
                modifier = Modifier.testTag("save_student_button"),
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BulkAddDialog(
    subjects: List<SubjectItem>,
    onConfirm: (String, List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    var rawText by remember { mutableStateOf("") }
    val selected = remember(subjects) {
        mutableStateListOf<String>().apply { addAll(subjects.map { it.id }) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Bulk Add Students", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = "Paste one student per line. Optional format: Name, Phone, CustomID. Missing IDs are auto-generated for Parent Login.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    placeholder = { Text("Aarav Patel, 9876543210, SC12-001\nAnanya Sharma, 9123456780\nRohan Mehta") },
                    minLines = 5,
                    maxLines = 9,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("bulk_students_input"),
                )
                if (subjects.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Assign default subjects:", style = MaterialTheme.typography.labelLarge)
                    Spacer(modifier = Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        subjects.forEach { subject ->
                            val isChecked = subject.id in selected
                            FilterChip(
                                selected = isChecked,
                                onClick = {
                                    if (isChecked) selected.remove(subject.id)
                                    else selected.add(subject.id)
                                },
                                label = { Text(subject.name) },
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(rawText, selected.toList()) },
                enabled = rawText.isNotBlank(),
                modifier = Modifier.testTag("confirm_bulk_add_button"),
            ) {
                Text("Add List")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

private fun filterStudentFeeDecimal(raw: String): String {
    var dotSeen = false
    return raw.filter { ch ->
        when {
            ch.isDigit() -> true
            ch == '.' && !dotSeen -> { dotSeen = true; true }
            else -> false
        }
    }.take(10)
}

private fun formatFeeNum(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
