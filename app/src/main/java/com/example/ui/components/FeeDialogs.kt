package com.example.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.FeeStatus
import com.example.data.StandardItem
import com.example.data.StudentItem
import com.example.data.formatFeeAmount
import com.example.data.sanitizePhoneInput
import com.example.ui.theme.extColors

@Composable
fun EditStudentFeesDialog(
    student: StudentItem,
    onSave: (String, Double, Double, String) -> Unit,
    onDismiss: () -> Unit,
) {
    var phone by remember(student.id) { mutableStateOf(student.parentPhone) }
    var totalText by remember(student.id) {
        mutableStateOf(if (student.totalFees > 0.0) formatNumberInput(student.totalFees) else "")
    }
    var paidText by remember(student.id) {
        mutableStateOf(if (student.paidFees > 0.0) formatNumberInput(student.paidFees) else "")
    }
    var dueDate by remember(student.id) { mutableStateOf(student.feeDueDate) }

    val parsedTotal = totalText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val parsedPaid = paidText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val previewDue = (parsedTotal - parsedPaid).coerceAtLeast(0.0)
    val isAdding = student.totalFees <= 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(
                    text = if (isAdding) "Add Fees" else "Update Fees",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = student.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = sanitizePhoneInput(it) },
                    label = { Text("Parent mobile number") },
                    placeholder = { Text("e.g. 9876543210") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth().testTag("fee_parent_phone_input"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = totalText,
                        onValueChange = { totalText = filterFeeDecimal(it) },
                        label = { Text("Total fees (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).testTag("fee_total_input"),
                    )
                    OutlinedTextField(
                        value = paidText,
                        onValueChange = { paidText = filterFeeDecimal(it) },
                        label = { Text("Paid (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f).testTag("fee_paid_input"),
                    )
                }

                if (parsedTotal > 0.0) {
                    val (bg, fg, label) = if (previewDue <= 0.0) {
                        Triple(
                            MaterialTheme.extColors.greenBg,
                            MaterialTheme.extColors.greenText,
                            "Fully paid • ${formatFeeAmount(parsedPaid)}",
                        )
                    } else {
                        Triple(
                            MaterialTheme.extColors.yellowBg,
                            MaterialTheme.extColors.yellowText,
                            "Remaining due: ${formatFeeAmount(previewDue)}",
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Surface(shape = RoundedCornerShape(50), color = bg) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = fg,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        if (previewDue > 0.0) {
                            TextButton(
                                onClick = { paidText = formatNumberInput(parsedTotal) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Fill paid", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = dueDate,
                    onValueChange = { dueDate = it.take(30) },
                    label = { Text("Due date / note (optional)") },
                    placeholder = { Text("e.g. 31 Dec 2026") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(phone, parsedTotal, parsedPaid, dueDate) },
                modifier = Modifier.testTag("save_fee_button"),
            ) {
                Text(if (isAdding) "Add Fee" else "Update Fee")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun AddFeePaymentDialog(
    student: StudentItem,
    onAddPayment: (Double, String?) -> Unit,
    onDismiss: () -> Unit,
) {
    var amountText by remember(student.id) { mutableStateOf("") }
    var note by remember(student.id) { mutableStateOf(student.feeDueDate) }

    val addedAmount = amountText.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val newPaid = student.paidFees + addedAmount
    val newRemaining = (student.totalFees - newPaid).coerceAtLeast(0.0)
    val currentDue = student.pendingFees

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text("Add Fee Payment", style = MaterialTheme.typography.headlineSmall)
                Text(
                    text = student.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column {
                            Text("Total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatFeeAmount(student.totalFees), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("Paid", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatFeeAmount(student.paidFees), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.extColors.greenText)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Due", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatFeeAmount(currentDue), style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.extColors.redText)
                        }
                    }
                }

                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = filterFeeDecimal(it) },
                    label = { Text("Payment received now (₹)") },
                    placeholder = { Text("e.g. 1000") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("fee_payment_amount_input"),
                )

                if (currentDue > 0.0) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AssistChip(
                            onClick = { amountText = formatNumberInput(currentDue) },
                            label = { Text("Full due (${formatFeeAmount(currentDue)})") },
                        )
                        val half = (currentDue / 2.0)
                        if (half >= 1.0 && half < currentDue) {
                            AssistChip(
                                onClick = { amountText = formatNumberInput(kotlin.math.round(half)) },
                                label = { Text("Half (${formatFeeAmount(kotlin.math.round(half))})") },
                            )
                        }
                    }
                }

                if (addedAmount > 0.0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (newRemaining <= 0.0) MaterialTheme.extColors.greenBg else MaterialTheme.extColors.yellowBg,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = if (newRemaining <= 0.0) {
                                "New paid: ${formatFeeAmount(newPaid)} • Cleared in full!"
                            } else {
                                "New paid: ${formatFeeAmount(newPaid)} • Remaining: ${formatFeeAmount(newRemaining)}"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (newRemaining <= 0.0) MaterialTheme.extColors.greenText else MaterialTheme.extColors.yellowText,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        )
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it.take(30) },
                    label = { Text("Due date / note (optional)") },
                    placeholder = { Text("e.g. Paid via UPI") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = addedAmount > 0.0,
                onClick = { onAddPayment(addedAmount, note) },
                modifier = Modifier.testTag("confirm_add_payment_button"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Payment")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun BulkSetFeesDialog(
    title: String = "Set / Update Class Fees",
    standardName: String? = null,
    totalStudentCount: Int,
    unsetStudentCount: Int,
    onApply: (Double, String, Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var totalText by remember { mutableStateOf("") }
    var dueDate by remember { mutableStateOf("") }
    var onlyUnset by remember { mutableStateOf(unsetStudentCount in 1 until totalStudentCount) }

    val targetCount = if (onlyUnset) unsetStudentCount else totalStudentCount

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                if (!standardName.isNullOrBlank()) {
                    Text(
                        text = standardName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (unsetStudentCount in 1 until totalStudentCount) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !onlyUnset,
                            onClick = { onlyUnset = false },
                            label = { Text("All ($totalStudentCount)") },
                        )
                        FilterChip(
                            selected = onlyUnset,
                            onClick = { onlyUnset = true },
                            label = { Text("Only unset ($unsetStudentCount)") },
                        )
                    }
                }
                Text(
                    text = if (onlyUnset) {
                        "Adds this total fee to $targetCount student${if (targetCount == 1) "" else "s"} without fees yet."
                    } else {
                        "Sets this total fee for all $targetCount student${if (targetCount == 1) "" else "s"} while keeping each student's paid amount."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = totalText,
                    onValueChange = { totalText = filterFeeDecimal(it) },
                    label = { Text("Total fee per student (₹)") },
                    placeholder = { Text("e.g. 5000") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("bulk_fee_total_input"),
                )
                OutlinedTextField(
                    value = dueDate,
                    onValueChange = { dueDate = it.take(30) },
                    label = { Text("Due date / month (optional)") },
                    placeholder = { Text("e.g. 5 Jan 2027") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                enabled = (totalText.toDoubleOrNull() ?: 0.0) > 0.0 && targetCount > 0,
                onClick = { onApply(totalText.toDoubleOrNull() ?: 0.0, dueDate, onlyUnset) },
                modifier = Modifier.testTag("apply_bulk_fee_button"),
            ) {
                Text("Apply to $targetCount")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

@Composable
fun QuickAddUpdateFeePickerDialog(
    standards: List<StandardItem>,
    students: List<StudentItem>,
    onPickBulkForStandard: (StandardItem) -> Unit,
    onPickAddPayment: (StudentItem) -> Unit,
    onPickEditStudentFee: (StudentItem) -> Unit,
    onDismiss: () -> Unit,
) {
    var selectedStandardId by remember(standards) { mutableStateOf(standards.firstOrNull()?.id) }
    var search by remember { mutableStateOf("") }

    val selectedStandard = standards.firstOrNull { it.id == selectedStandardId }
    val classStudents = remember(students, selectedStandardId, search) {
        students.filter { stu ->
            stu.standardId == selectedStandardId &&
                (search.isBlank() || stu.name.contains(search, ignoreCase = true) || stu.parentPhone.contains(search))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Add / Update Fees", style = MaterialTheme.typography.headlineSmall)
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (standards.isEmpty()) {
                    Text(
                        text = "Add a class on the Home screen first to manage fees.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        standards.forEach { std ->
                            FilterChip(
                                selected = std.id == selectedStandardId,
                                onClick = {
                                    selectedStandardId = std.id
                                    search = ""
                                },
                                label = { Text(std.name, maxLines = 1) },
                            )
                        }
                    }

                    selectedStandard?.let { std ->
                        val hasStudents = students.any { it.standardId == std.id }
                        OutlinedButton(
                            onClick = { onPickBulkForStandard(std) },
                            enabled = hasStudents,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp),
                        ) {
                            Icon(Icons.Rounded.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Set / Update Entire Class Fee", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }

                        if (hasStudents) {
                            OutlinedTextField(
                                value = search,
                                onValueChange = { search = it },
                                placeholder = { Text("Search student...") },
                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            if (classStudents.isEmpty()) {
                                Text(
                                    text = "No matching students found.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp),
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 260.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    items(classStudents, key = { it.id }) { stu ->
                                        val isNotSet = stu.feeStatus == FeeStatus.NOT_SET
                                        val hasDue = stu.totalFees > 0.0 && stu.pendingFees > 0.0
                                        val statusText = when (stu.feeStatus) {
                                            FeeStatus.NOT_SET -> "Fee not set"
                                            FeeStatus.PAID -> "Paid • ${formatFeeAmount(stu.totalFees)}"
                                            FeeStatus.PARTIAL -> "Due ${formatFeeAmount(stu.pendingFees)}"
                                            FeeStatus.UNPAID -> "Unpaid • ${formatFeeAmount(stu.pendingFees)}"
                                        }
                                        val statusColor = when (stu.feeStatus) {
                                            FeeStatus.PAID -> MaterialTheme.extColors.greenText
                                            FeeStatus.PARTIAL -> MaterialTheme.extColors.yellowText
                                            FeeStatus.UNPAID -> MaterialTheme.extColors.redText
                                            FeeStatus.NOT_SET -> MaterialTheme.colorScheme.onSurfaceVariant
                                        }

                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surface,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(1.dp, MaterialTheme.extColors.cardBorder, RoundedCornerShape(12.dp))
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    if (hasDue) onPickAddPayment(stu) else onPickEditStudentFee(stu)
                                                },
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = stu.name,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = statusText,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = statusColor,
                                                        maxLines = 1,
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(6.dp))
                                                TextButton(
                                                    onClick = {
                                                        if (hasDue) onPickAddPayment(stu) else onPickEditStudentFee(stu)
                                                    },
                                                    contentPadding = PaddingValues(horizontal = 10.dp),
                                                ) {
                                                    Icon(
                                                        imageVector = if (isNotSet || hasDue) Icons.Rounded.Add else Icons.Rounded.Edit,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text(
                                                        text = when {
                                                            hasDue -> "Pay"
                                                            isNotSet -> "Add"
                                                            else -> "Edit"
                                                        },
                                                        maxLines = 1,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "No students in ${std.name} yet.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}

internal fun filterFeeDecimal(raw: String): String {
    var dotSeen = false
    return raw.filter { ch ->
        when {
            ch.isDigit() -> true
            ch == '.' && !dotSeen -> { dotSeen = true; true }
            else -> false
        }
    }.take(10)
}

internal fun formatNumberInput(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
