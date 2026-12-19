package com.example.ui.standard

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import com.example.data.FeeStatus
import com.example.data.StudentItem
import com.example.data.computeFeeStats
import com.example.data.formatFeeAmount
import com.example.export.ParentMessageItem
import com.example.export.ParentMessenger
import com.example.ui.components.AddFeePaymentDialog
import com.example.ui.components.BulkSetFeesDialog
import com.example.ui.components.EditStudentFeesDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MessageQueueDialog
import com.example.ui.components.StatTile
import com.example.ui.theme.extColors

private enum class FeeFilter(val label: String) {
    ALL("All"),
    PENDING("Pending"),
    PAID("Paid"),
    NOT_SET("Not set"),
}

@Composable
fun FeesTab(
    schoolName: String,
    standardName: String,
    students: List<StudentItem>,
    onUpdateStudentFees: (StudentItem, String, Double, Double, String) -> Unit,
    onAddFeePayment: (StudentItem, Double, String?) -> Unit,
    onBulkSetFees: (Double, String, Boolean) -> Unit,
    onMessage: (String) -> Unit,
) {
    var activeFilter by remember { mutableStateOf(FeeFilter.ALL) }
    var editingStudent by remember { mutableStateOf<StudentItem?>(null) }
    var payingStudent by remember { mutableStateOf<StudentItem?>(null) }
    var showBulkDialog by remember { mutableStateOf(false) }
    var reminderItems by remember { mutableStateOf<List<ParentMessageItem>?>(null) }

    val stats by remember(students) { derivedStateOf { computeFeeStats(students) } }
    val unsetCount by remember(students) {
        derivedStateOf { students.count { it.feeStatus == FeeStatus.NOT_SET } }
    }

    val pendingStudents by remember(students) {
        derivedStateOf {
            students.filter { it.totalFees > 0.0 && it.pendingFees > 0.0 }
        }
    }

    val filteredStudents by remember(students, activeFilter) {
        derivedStateOf {
            when (activeFilter) {
                FeeFilter.ALL -> students
                FeeFilter.PENDING -> students.filter { it.feeStatus == FeeStatus.UNPAID || it.feeStatus == FeeStatus.PARTIAL }
                FeeFilter.PAID -> students.filter { it.feeStatus == FeeStatus.PAID }
                FeeFilter.NOT_SET -> students.filter { it.feeStatus == FeeStatus.NOT_SET }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "fees_kpi") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatTile("Total", formatFeeAmount(stats.totalExpected), MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                    StatTile("Paid", formatFeeAmount(stats.totalCollected), MaterialTheme.extColors.greenText, MaterialTheme.extColors.greenBg, Modifier.weight(1f))
                    StatTile("Due", formatFeeAmount(stats.totalPending), MaterialTheme.extColors.redText, MaterialTheme.extColors.redBg, Modifier.weight(1f))
                }
            }

            item(key = "fees_actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Button(
                        onClick = {
                            if (pendingStudents.isEmpty()) {
                                onMessage("No students have pending fees.")
                            } else {
                                reminderItems = pendingStudents.map { stu ->
                                    ParentMessageItem(
                                        studentId = stu.id,
                                        studentName = stu.name,
                                        parentPhone = stu.parentPhone,
                                        message = ParentMessenger.buildFeeReminderMessage(stu, standardName, schoolName),
                                        badgeText = "${formatFeeAmount(stu.pendingFees)} due",
                                    )
                                }
                            }
                        },
                        enabled = pendingStudents.isNotEmpty(),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(1.05f)
                            .heightIn(min = 48.dp)
                            .testTag("send_fee_reminders_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Remind Due (${pendingStudents.size})",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            if (students.isEmpty()) {
                                onMessage("Add students first before setting fees.")
                            } else {
                                showBulkDialog = true
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp),
                        modifier = Modifier
                            .weight(0.95f)
                            .heightIn(min = 48.dp)
                            .testTag("bulk_set_fees_button"),
                    ) {
                        Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Set / Update",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            item(key = "fees_filters") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FeeFilter.entries.forEach { filter ->
                        val count = when (filter) {
                            FeeFilter.ALL -> students.size
                            FeeFilter.PENDING -> pendingStudents.size
                            FeeFilter.PAID -> stats.paidCount
                            FeeFilter.NOT_SET -> unsetCount
                        }
                        FilterChip(
                            selected = activeFilter == filter,
                            onClick = { activeFilter = filter },
                            label = { Text("${filter.label} ($count)") },
                        )
                    }
                }
            }

            if (filteredStudents.isEmpty()) {
                item(key = "empty_fees") {
                    EmptyStateCard(
                        icon = Icons.Rounded.AccountBalanceWallet,
                        title = if (students.isEmpty()) "No students yet" else "No students in this filter",
                        subtitle = if (students.isEmpty()) {
                            "Add students in the Students tab first, then track their fees and send parent reminders here."
                        } else {
                            "Try another filter or tap Set / Update to assign fees."
                        },
                    )
                }
            } else {
                itemsIndexed(filteredStudents, key = { _, s -> s.id }) { idx, student ->
                    val (badgeBg, badgeFg, badgeText) = when (student.feeStatus) {
                        FeeStatus.PAID -> Triple(
                            MaterialTheme.extColors.greenBg,
                            MaterialTheme.extColors.greenText,
                            "Paid • ${formatFeeAmount(student.totalFees)}",
                        )
                        FeeStatus.PARTIAL -> Triple(
                            MaterialTheme.extColors.yellowBg,
                            MaterialTheme.extColors.yellowText,
                            "Due ${formatFeeAmount(student.pendingFees)}",
                        )
                        FeeStatus.UNPAID -> Triple(
                            MaterialTheme.extColors.redBg,
                            MaterialTheme.extColors.redText,
                            "Unpaid • ${formatFeeAmount(student.pendingFees)}",
                        )
                        FeeStatus.NOT_SET -> Triple(
                            MaterialTheme.extColors.grayBg,
                            MaterialTheme.extColors.grayText,
                            "Fee not set",
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(16.dp))
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { editingStudent = student },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "${idx + 1}.",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(30.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = student.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Phone,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(12.dp),
                                        )
                                        Text(
                                            text = student.parentPhone.ifBlank { "Tap to add parent number" },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (student.parentPhone.isNotBlank()) {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            } else {
                                                MaterialTheme.extColors.yellowText
                                            },
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                IconButton(onClick = { editingStudent = student }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Update fees for ${student.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                if (student.pendingFees > 0.0 && student.totalFees > 0.0) {
                                    IconButton(
                                        onClick = {
                                            reminderItems = listOf(
                                                ParentMessageItem(
                                                    studentId = student.id,
                                                    studentName = student.name,
                                                    parentPhone = student.parentPhone,
                                                    message = ParentMessenger.buildFeeReminderMessage(student, standardName, schoolName),
                                                    badgeText = "${formatFeeAmount(student.pendingFees)} due",
                                                )
                                            )
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.Send,
                                            contentDescription = "Send fee reminder to ${student.name}'s parent",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = badgeBg,
                                ) {
                                    Text(
                                        text = badgeText,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = badgeFg,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    )
                                }
                                if (student.feeDueDate.isNotBlank() && student.feeStatus == FeeStatus.PAID) {
                                    Text(
                                        text = "Paid (${student.feeDueDate})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                } else if (student.feeStatus == FeeStatus.PARTIAL || student.feeStatus == FeeStatus.UNPAID) {
                                    Text(
                                        text = "Paid ${formatFeeAmount(student.paidFees)} / ${formatFeeAmount(student.totalFees)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))

                            when {
                                student.feeStatus == FeeStatus.NOT_SET -> {
                                    OutlinedButton(
                                        onClick = { editingStudent = student },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Add Fee", maxLines = 1)
                                    }
                                }
                                student.pendingFees > 0.0 -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Button(
                                            onClick = { payingStudent = student },
                                            shape = RoundedCornerShape(10.dp),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp),
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Add Payment", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                onUpdateStudentFees(
                                                    student,
                                                    student.parentPhone,
                                                    student.totalFees,
                                                    student.totalFees,
                                                    student.feeDueDate,
                                                )
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.extColors.greenText),
                                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .heightIn(min = 48.dp),
                                        ) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text("Mark Paid", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                                else -> {
                                    OutlinedButton(
                                        onClick = { editingStudent = student },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 48.dp),
                                    ) {
                                        Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Update Fee Details", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        Spacer(modifier = Modifier.navigationBarsPadding())
    }

    editingStudent?.let { target ->
        EditStudentFeesDialog(
            student = target,
            onSave = { phone, total, paid, dueDate ->
                onUpdateStudentFees(target, phone, total, paid, dueDate)
                editingStudent = null
            },
            onDismiss = { editingStudent = null },
        )
    }

    payingStudent?.let { target ->
        AddFeePaymentDialog(
            student = target,
            onAddPayment = { amount, note ->
                onAddFeePayment(target, amount, note)
                payingStudent = null
            },
            onDismiss = { payingStudent = null },
        )
    }

    if (showBulkDialog) {
        BulkSetFeesDialog(
            standardName = standardName,
            totalStudentCount = students.size,
            unsetStudentCount = unsetCount,
            onApply = { total, dueDate, onlyUnset ->
                onBulkSetFees(total, dueDate, onlyUnset)
                showBulkDialog = false
            },
            onDismiss = { showBulkDialog = false },
        )
    }

    reminderItems?.let { list ->
        MessageQueueDialog(
            title = "Fee Reminders",
            subtitle = "${list.size} pending student${if (list.size == 1) "" else "s"}",
            items = list,
            onMessage = onMessage,
            onDismiss = { reminderItems = null },
        )
    }
}
