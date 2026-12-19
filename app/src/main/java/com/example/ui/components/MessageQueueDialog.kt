package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PhoneDisabled
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.export.MessageChannel
import com.example.export.ParentMessageItem
import com.example.export.ParentMessenger
import com.example.ui.theme.extColors

/**
 * Step-by-step automated queue dialog that opens WhatsApp or SMS pre-addressed
 * to each parent's individual mobile number with their student's personalized message.
 */
@Composable
fun MessageQueueDialog(
    title: String,
    subtitle: String,
    items: List<ParentMessageItem>,
    onMessage: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var channel by remember { mutableStateOf(MessageChannel.WHATSAPP) }
    val sentIds = remember(items) { mutableStateListOf<String>() }

    val sendableItems = remember(items) { items.filter { ParentMessenger.hasValidPhone(it.parentPhone) } }
    val missingPhoneCount = items.size - sendableItems.size
    val nextUnsent = sendableItems.firstOrNull { it.studentId !in sentIds }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$subtitle • ${sentIds.size}/${sendableItems.size} sent",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Channel Selector: WhatsApp / SMS
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MessageChannel.entries.forEach { option ->
                        FilterChip(
                            selected = channel == option,
                            onClick = { channel = option },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (option == MessageChannel.WHATSAPP) {
                                        Icons.AutoMirrored.Rounded.Send
                                    } else {
                                        Icons.Rounded.Sms
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                            },
                            label = { Text(option.label) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (missingPhoneCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.extColors.yellowBg,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PhoneDisabled,
                                contentDescription = null,
                                tint = MaterialTheme.extColors.yellowText,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "$missingPhoneCount student${if (missingPhoneCount == 1) " has" else "s have"} no parent mobile number saved. Edit them in Students tab to add numbers.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.extColors.yellowText,
                            )
                        }
                    }
                }

                items.forEach { item ->
                    val hasPhone = ParentMessenger.hasValidPhone(item.parentPhone)
                    val isSent = item.studentId in sentIds
                    val isNext = nextUnsent?.studentId == item.studentId

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = when {
                            isSent -> MaterialTheme.extColors.greenBg.copy(alpha = 0.5f)
                            isNext -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                width = if (isNext) 1.5.dp else 1.dp,
                                color = if (isNext) MaterialTheme.colorScheme.primary else MaterialTheme.extColors.cardBorder,
                                shape = RoundedCornerShape(14.dp),
                            ),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.studentName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = buildString {
                                            if (hasPhone) append(item.parentPhone) else append("No mobile number")
                                            if (item.badgeText.isNotBlank()) append(" • ${item.badgeText}")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (hasPhone) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.extColors.redText,
                                    )
                                }
                                if (isSent) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Sent",
                                        tint = MaterialTheme.extColors.greenText,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                }
                                if (hasPhone) {
                                    OutlinedButton(
                                        onClick = {
                                            ParentMessenger.sendDirectMessage(
                                                context = context,
                                                phoneRaw = item.parentPhone,
                                                message = item.message,
                                                channel = channel,
                                            ).onSuccess {
                                                if (item.studentId !in sentIds) sentIds.add(item.studentId)
                                            }.onFailure {
                                                onMessage(it.localizedMessage ?: "Could not open ${channel.label}")
                                            }
                                        },
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                        modifier = Modifier.heightIn(min = 38.dp),
                                    ) {
                                        Text(if (isSent) "Resend" else "Send", maxLines = 1)
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = item.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                                        shape = RoundedCornerShape(8.dp),
                                    )
                                    .padding(8.dp),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (nextUnsent != null) {
                Button(
                    onClick = {
                        ParentMessenger.sendDirectMessage(
                            context = context,
                            phoneRaw = nextUnsent.parentPhone,
                            message = nextUnsent.message,
                            channel = channel,
                        ).onSuccess {
                            if (nextUnsent.studentId !in sentIds) sentIds.add(nextUnsent.studentId)
                        }.onFailure {
                            onMessage(it.localizedMessage ?: "Could not open ${channel.label}")
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier.testTag("send_next_parent_button"),
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Send Next (${sentIds.size + 1}/${sendableItems.size})", maxLines = 1)
                }
            } else {
                Button(onClick = onDismiss) {
                    Text(if (sendableItems.isEmpty()) "Close" else "All Done ✔")
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
    )
}
