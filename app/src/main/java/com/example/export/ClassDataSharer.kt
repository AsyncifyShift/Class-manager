package com.example.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.sanitizeFileSegment
import com.example.data.todayIsoDate
import java.io.File

object ClassDataSharer {

    /**
     * Writes class/backup JSON to app cache and opens the Android share sheet
     * so teachers can send it to another phone via WhatsApp, Quick Share, Bluetooth, Gmail, etc.
     */
    fun shareJsonData(
        context: Context,
        jsonContent: String,
        label: String,
    ): Result<Unit> = runCatching {
        val shareDir = File(context.cacheDir, "shared_data").apply { mkdirs() }
        // Clean temporary files older than 1 hour
        shareDir.listFiles()
            ?.filter { System.currentTimeMillis() - it.lastModified() > 3600_000L }
            ?.forEach { it.delete() }

        val safeLabel = sanitizeFileSegment(label)
        val fileName = "ClassManagement_${safeLabel}_${todayIsoDate()}.json"
        val file = File(shareDir, fileName)
        file.writeText(jsonContent, Charsets.UTF_8)

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "application/json"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Class Management Data — $label")
            putExtra(
                Intent.EXTRA_TEXT,
                "Class data file for \"$label\". Save this file on the other phone, then open Class Management → Settings → Import JSON.",
            )
            clipData = ClipData.newRawUri(fileName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        val chooser = Intent.createChooser(shareIntent, "Share $label to Another Phone").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }
}
