package com.example.export

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.data.AttendanceSheetItem
import com.example.data.StudentItem
import com.example.data.formatFeeAmount
import java.net.URLEncoder

enum class MessageChannel(val label: String) {
    WHATSAPP("WhatsApp"),
    SMS("SMS"),
}

data class ParentMessageItem(
    val studentId: String,
    val studentName: String,
    val parentPhone: String,
    val message: String,
    val badgeText: String = "",
)

object ParentMessenger {

    /**
     * Normalizes a mobile number to digits only for wa.me links.
     * Prepends India country code 91 for standard 10-digit numbers without country code.
     */
    fun normalizeWhatsAppPhone(raw: String): String {
        val trimmed = raw.trim()
        val hasPlus = trimmed.startsWith("+")
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        return when {
            hasPlus -> digits
            digits.length == 10 -> "91$digits"
            digits.length == 11 && digits.startsWith("0") -> "91${digits.drop(1)}"
            else -> digits
        }
    }

    /**
     * Formats phone for SMS smsto: URI, preserving + prefix if present.
     */
    fun normalizeSmsPhone(raw: String): String {
        val trimmed = raw.trim()
        val digits = trimmed.filter { it.isDigit() }
        if (digits.isEmpty()) return ""
        return if (trimmed.startsWith("+")) "+$digits" else digits
    }

    fun hasValidPhone(raw: String): Boolean = raw.count { it.isDigit() } >= 6

    fun buildAbsentMessage(
        studentName: String,
        standardName: String,
        sheet: AttendanceSheetItem,
        schoolName: String,
    ): String {
        val subjectPart = if (sheet.subjectName.isNotBlank()) " (${sheet.subjectName})" else ""
        val signOff = if (schoolName.isNotBlank()) "\n— $schoolName" else ""
        return "Dear Parent, your ward $studentName was marked ABSENT on ${sheet.date} for ${sheet.title}$subjectPart - $standardName.$signOff"
    }

    fun buildFeeReminderMessage(
        student: StudentItem,
        standardName: String,
        schoolName: String,
    ): String {
        val duePart = if (student.feeDueDate.isNotBlank()) " Due date: ${student.feeDueDate}." else ""
        val signOff = if (schoolName.isNotBlank()) "\n— $schoolName" else ""
        return "Dear Parent, this is a friendly reminder that fees of ${formatFeeAmount(student.pendingFees)} are pending for ${student.name} ($standardName). Total: ${formatFeeAmount(student.totalFees)}, Paid: ${formatFeeAmount(student.paidFees)}.$duePart Please pay at your earliest convenience. Thank you.$signOff"
    }

    /**
     * Opens WhatsApp or SMS app addressed to ONE specific parent mobile number with their personal message.
     * Requires zero dangerous permissions (Play Store compliant).
     */
    fun sendDirectMessage(
        context: Context,
        phoneRaw: String,
        message: String,
        channel: MessageChannel,
    ): Result<Unit> = runCatching {
        if (!hasValidPhone(phoneRaw)) {
            error("No valid parent mobile number saved.")
        }
        when (channel) {
            MessageChannel.WHATSAPP -> {
                val waPhone = normalizeWhatsAppPhone(phoneRaw)
                val encoded = URLEncoder.encode(message, "UTF-8")
                val uri = Uri.parse("https://wa.me/$waPhone?text=$encoded")
                val waIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    setPackage("com.whatsapp")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                if (waIntent.resolveActivity(context.packageManager) != null) {
                    context.startActivity(waIntent)
                } else {
                    val waBizIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                        setPackage("com.whatsapp.w4b")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (waBizIntent.resolveActivity(context.packageManager) != null) {
                        context.startActivity(waBizIntent)
                    } else {
                        // Browser fallback or WhatsApp chooser
                        val fallback = Intent(Intent.ACTION_VIEW, uri).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        context.startActivity(fallback)
                    }
                }
            }

            MessageChannel.SMS -> {
                val smsPhone = normalizeSmsPhone(phoneRaw)
                val uri = Uri.parse("smsto:$smsPhone")
                val smsIntent = Intent(Intent.ACTION_SENDTO, uri).apply {
                    putExtra("sms_body", message)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(smsIntent)
            }
        }
    }
}
