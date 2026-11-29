package com.example.data.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

enum class CsvExportDestination {
    GOOGLE_DRIVE,
    DEVICE_STORAGE_SAF,
    SHARE_SHEET
}

object CsvExportHelper {

    const val GOOGLE_DRIVE_PACKAGE = "com.google.android.apps.docs"
    private const val EXPORT_SUBDIR = "exports"
    private const val MIME_CSV = "text/csv"

    fun sanitizeExportFileName(rawName: String): String {
        val base = rawName.trim().ifBlank { "gps_log.csv" }
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return if (base.endsWith(".csv", ignoreCase = true)) base else "$base.csv"
    }

    fun isGoogleDriveAppInstalled(context: Context): Boolean {
        val probe = Intent(Intent.ACTION_SEND).apply {
            type = MIME_CSV
            setPackage(GOOGLE_DRIVE_PACKAGE)
        }
        return runCatching {
            context.packageManager.resolveActivity(probe, 0) != null
        }.getOrDefault(false)
    }

    fun writeCsvToShareableUri(context: Context, fileName: String, csvContent: String): Uri {
        val safeName = sanitizeExportFileName(fileName)
        val exportDir = File(context.cacheDir, EXPORT_SUBDIR).apply {
            if (!exists()) mkdirs()
        }
        // Clean stale temporary exports older than 12 hours to keep cache minimal
        val cutoff = System.currentTimeMillis() - 12L * 60L * 60L * 1000L
        exportDir.listFiles()?.forEach { old ->
            if (old.isFile && old.lastModified() < cutoff) {
                runCatching { old.delete() }
            }
        }
        val outFile = File(exportDir, safeName)
        outFile.writeBytes(csvContent.toByteArray(Charsets.UTF_8))
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
    }

    fun createGoogleDriveUploadIntent(uri: Uri, fileName: String): Intent {
        val safeName = sanitizeExportFileName(fileName)
        return Intent(Intent.ACTION_SEND).apply {
            type = MIME_CSV
            setPackage(GOOGLE_DRIVE_PACKAGE)
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, safeName)
            putExtra(Intent.EXTRA_TITLE, safeName)
            clipData = ClipData.newUri(null, safeName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun createSystemShareIntent(uri: Uri, fileName: String, chooserTitle: String): Intent {
        val safeName = sanitizeExportFileName(fileName)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = MIME_CSV
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, safeName)
            putExtra(Intent.EXTRA_TITLE, safeName)
            clipData = ClipData.newUri(null, safeName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, chooserTitle).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }
}
