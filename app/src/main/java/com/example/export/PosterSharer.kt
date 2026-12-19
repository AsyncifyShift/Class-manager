package com.example.export

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

object PosterSharer {

    private const val FOLDER_NAME = "ClassManagement"

    /**
     * Saves a PNG bitmap to Pictures/ClassManagement (API 29+ zero-permission MediaStore)
     * or legacy external Pictures directory on API 24-28.
     */
    fun savePosterToGallery(
        context: Context,
        bitmap: Bitmap,
        fileNameNoExt: String,
    ): Result<Uri> = runCatching {
        val fileName = "${fileNameNoExt.ifBlank { "ClassPoster" }}.png"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(
                    MediaStore.Images.Media.RELATIVE_PATH,
                    "${Environment.DIRECTORY_PICTURES}/$FOLDER_NAME",
                )
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create MediaStore entry")
            resolver.openOutputStream(uri)?.use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    "Failed to encode PNG"
                }
            } ?: error("Could not open output stream")
            values.clear()
            values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            uri
        } else {
            @Suppress("DEPRECATION")
            val baseDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
            val folder = File(baseDir, FOLDER_NAME).apply { mkdirs() }
            val outFile = File(folder, fileName)
            FileOutputStream(outFile).use { stream ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                    "Failed to encode PNG"
                }
            }
            Uri.fromFile(outFile)
        }
    }

    /**
     * Writes PNG into app cache and exposes via FileProvider for Android Share Sheet / WhatsApp / Instagram.
     */
    fun sharePoster(
        context: Context,
        bitmap: Bitmap,
        fileNameNoExt: String,
        targetPackage: String? = null,
        chooserTitle: String = "Share Poster",
    ): Result<Unit> = runCatching {
        val cacheDir = File(context.cacheDir, "posters").apply { mkdirs() }
        // Clean stale temp posters to keep cache lean
        cacheDir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 3600_000L }
            ?.forEach { it.delete() }
        val file = File(cacheDir, "${fileNameNoExt.ifBlank { "ClassPoster" }}.png")
        FileOutputStream(file).use { stream ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                "Failed to encode PNG"
            }
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )

        val baseIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        if (!targetPackage.isNullOrBlank()) {
            val targeted = Intent(baseIntent).apply { setPackage(targetPackage) }
            if (targeted.resolveActivity(context.packageManager) != null) {
                context.startActivity(targeted)
                return@runCatching
            }
        }
        val chooser = Intent.createChooser(baseIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
    }
}
