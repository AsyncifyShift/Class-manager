package com.example.ui.standard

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.StudentItem
import com.example.data.SubjectItem
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.theme.extColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudentsTab(
    subjects: List<SubjectItem>,
    students: List<StudentItem>,
    onAddStudent: (String, List<String>, (String?) -> Unit) -> Unit,
    onBulkAddStudents: (String, List<String>) -> Unit,
    onUpdateStudent: (StudentItem, String, List<String>, (String?) -> Unit) -> Unit,
    onDeleteStudent: (StudentItem) -> Unit,
    onAddSubject: (String, Int, List<String>) -> Unit,
    onUpdateSubject: (SubjectItem, String, Int, Set<String>) -> Unit,
    onDeleteSubject: (SubjectItem) -> Unit,
) {
    var searchQuery by remember { mutableStateOf("") }
    var filterSubjectId by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var showBulkDialog by remember { mutableStateOf(false) }
    var showSubjectsDialog by remember { mutableStateOf(false) }
    var editingStudent by remember { mutableStateOf<StudentItem?>(null) }
    var deletingStudent by remember { mutableStateOf<StudentItem?>(null) }

    val subjectMap by remember(subjects) { derivedStateOf { subjects.associateBy { it.id } } }

    val filteredStudents by remember(students, searchQuery, filterSubjectId) {
        derivedStateOf {
            students.filter { stu ->
                val matchesName = searchQuery.isBlank() || stu.name.contains(searchQuery.trim(), ignoreCase = true)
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
        item(key = "controls") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search students…") },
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
                        val count = students.count { subject.id in it.subjectIds }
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
            item(key = "empty_students") {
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
            itemsIndexed(filteredStudents, key = { _, s -> s.id }) { idx, student ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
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
                                    text = "${idx + 1}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = student.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(onClick = { editingStudent = student }) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Edit ${student.name}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(onClick = { deletingStudent = student }) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove ${student.name}",
                                    tint = MaterialTheme.extColors.redText,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        if (student.subjectIds.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                student.subjectIds.mapNotNull { subjectMap[it] }.forEach { sub ->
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
        }
    }

    if (showAddDialog) {
        StudentEditorDialog(
            title = "Add Student",
            initialName = "",
            subjects = subjects,
            initialSubjectIds = subjects.map { it.id }.toSet(),
            onSave = { name, subs, setErr ->
                onAddStudent(name, subs.toList()) { err ->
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
            subjects = subjects,
            initialSubjectIds = target.subjectIds.toSet(),
            onSave = { name, subs, setErr ->
                onUpdateStudent(target, name, subs.toList()) { err ->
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
private fun StudentEditorDialog(
    title: String,
    initialName: String,
    subjects: List<SubjectItem>,
    initialSubjectIds: Set<String>,
    onSave: (String, Set<String>, (String?) -> Unit) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    var error by remember { mutableStateOf<String?>(null) }
    val selected = remember(initialSubjectIds) {
        mutableStateListOf<String>().apply { addAll(initialSubjectIds) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        error = null
                    },
                    label = { Text("Student full name") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { msg -> { Text(msg) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("student_name_input"),
                )
                if (subjects.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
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
                onClick = { onSave(name, selected.toSet()) { error = it } },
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
                    text = "Paste one student name per line. Blank lines and duplicate names are automatically skipped.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    placeholder = { Text("Aarav Patel\nAnanya Sharma\nRohan Mehta") },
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
