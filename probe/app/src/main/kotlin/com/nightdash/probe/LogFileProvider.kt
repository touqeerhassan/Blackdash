package com.nightdash.probe

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Minimal read-only ContentProvider that exposes only probe-log.txt without
 * adding AndroidX FileProvider as a dependency.
 */
class LogFileProvider : ContentProvider() {

    companion object {
        const val AUTHORITY = "com.nightdash.probe.logs"
        const val LOG_FILE_NAME = "probe-log.txt"

        fun logFile(filesDir: File): File = File(filesDir, LOG_FILE_NAME)

        fun logUri(): Uri = Uri.parse("content://$AUTHORITY/$LOG_FILE_NAME")
    }

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? {
        return if (isAllowed(uri)) "text/plain" else null
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        if (!isAllowed(uri)) return null
        val ctx = context ?: return null
        val file = logFile(ctx.filesDir)
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val row = Array<Any?>(cols.size) { index ->
            when (cols[index]) {
                OpenableColumns.DISPLAY_NAME -> LOG_FILE_NAME
                OpenableColumns.SIZE -> if (file.exists()) file.length() else 0L
                else -> null
            }
        }
        return MatrixCursor(cols, 1).apply { addRow(row) }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (!isAllowed(uri)) {
            throw FileNotFoundException("Disallowed URI: $uri")
        }
        if (mode != "r") {
            throw SecurityException("Only read-only access is permitted")
        }
        val ctx = context ?: throw FileNotFoundException("No context")
        val file = logFile(ctx.filesDir)
        if (!file.exists()) {
            file.createNewFile()
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    private fun isAllowed(uri: Uri): Boolean {
        return uri.authority == AUTHORITY &&
            uri.pathSegments.size == 1 &&
            uri.lastPathSegment == LOG_FILE_NAME
    }
}
