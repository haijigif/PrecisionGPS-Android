package com.example.data.export

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

enum class CsvExportDestination {
    GOOGLE_DRIVE,
    DEVICE_STORAGE_SAF,
    SHARE_SHEET
}

object CsvExportHelper {

    const val GOOGLE_DRIVE_PACKAGE = "com.google.android.apps.docs"
    private const val EXPORT_SUBDIR = "exports"
    const val MIME_CSV = "text/csv"
    const val MIME_ZIP = "application/zip"

    fun sanitizeExportFileName(rawName: String): String {
        val base = rawName.trim().ifBlank { "gps_log.csv" }
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return if (base.endsWith(".csv", ignoreCase = true)) base else "$base.csv"
    }

    fun sanitizeZipFileName(rawName: String): String {
        val base = rawName.trim().ifBlank { "gps_logs.zip" }
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
        return if (base.endsWith(".zip", ignoreCase = true)) base else "$base.zip"
    }

    /**
     * 通常ログCSVと異常時・全衛星CSVを1つの標準ZIPバイト列にまとめる純粋関数。
     * anomalyCsvContent が null の場合は通常ログCSVのみを同梱する。
     */
    fun buildSessionZipBytes(
        mainFileName: String,
        mainCsvContent: String,
        anomalyFileName: String? = null,
        anomalyCsvContent: String? = null
    ): ByteArray {
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            val safeMain = sanitizeExportFileName(mainFileName)
            zos.putNextEntry(ZipEntry(safeMain))
            zos.write(mainCsvContent.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            if (!anomalyCsvContent.isNullOrEmpty() && !anomalyFileName.isNullOrBlank()) {
                val safeAnomaly = sanitizeExportFileName(anomalyFileName)
                zos.putNextEntry(ZipEntry(safeAnomaly))
                zos.write(anomalyCsvContent.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    fun isGoogleDriveAppInstalled(context: Context): Boolean {
        val probe = Intent(Intent.ACTION_SEND).apply {
            type = MIME_CSV
            setPackage(GOOGLE_DRIVE_PACKAGE)
        }
        return runCatching {
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.resolveActivity(
                    probe,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)
            }
            resolved != null
        }.getOrDefault(false)
    }

    fun writeCsvToShareableUri(context: Context, fileName: String, csvContent: String): Uri {
        return writeBytesToShareableUri(
            context = context,
            fileName = sanitizeExportFileName(fileName),
            bytes = csvContent.toByteArray(Charsets.UTF_8)
        )
    }

    fun writeBytesToShareableUri(context: Context, fileName: String, bytes: ByteArray): Uri {
        val safeName = fileName.trim().ifBlank { "gps_log.csv" }
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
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
        outFile.writeBytes(bytes)
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
    }

    fun createGoogleDriveUploadIntent(
        context: Context,
        uri: Uri,
        fileName: String,
        mimeType: String = MIME_CSV
    ): Intent {
        val safeName = if (mimeType == MIME_ZIP) sanitizeZipFileName(fileName) else sanitizeExportFileName(fileName)
        runCatching {
            context.grantUriPermission(
                GOOGLE_DRIVE_PACKAGE,
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            setPackage(GOOGLE_DRIVE_PACKAGE)
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, safeName)
            putExtra(Intent.EXTRA_TITLE, safeName)
            clipData = ClipData.newUri(context.contentResolver, safeName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun createSystemShareIntent(
        context: Context,
        uri: Uri,
        fileName: String,
        chooserTitle: String,
        mimeType: String = MIME_CSV
    ): Intent {
        val safeName = if (mimeType == MIME_ZIP) sanitizeZipFileName(fileName) else sanitizeExportFileName(fileName)
        val shareClip = ClipData.newUri(context.contentResolver, safeName, uri)
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, safeName)
            putExtra(Intent.EXTRA_TITLE, safeName)
            clipData = shareClip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(sendIntent, chooserTitle).apply {
            clipData = shareClip
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}
