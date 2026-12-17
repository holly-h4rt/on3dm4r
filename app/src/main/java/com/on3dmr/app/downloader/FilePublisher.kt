package com.on3dmr.app.downloader

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

object FilePublisher {

    data class Result(val path: String, val mediaUri: String?)

    fun publish(
        context: Context,
        source: File,
        fileName: String,
        mimeType: String,
        category: String,
        destinationDir: File
    ): Result {
        destinationDir.mkdirs()
        val destination = File(destinationDir, fileName)
        source.copyTo(destination, overwrite = true)

        val mediaUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            publishToMediaStore(context, destination, fileName, mimeType, category)
        } else {
            null
        }
        return Result(destination.absolutePath, mediaUri?.toString())
    }

    private fun publishToMediaStore(
        context: Context,
        file: File,
        fileName: String,
        mimeType: String,
        category: String
    ): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        return runCatching {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/on3dmr/$category")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values) ?: return null
            try {
                resolver.openOutputStream(uri)?.use { output ->
                    file.inputStream().use { input -> input.copyTo(output) }
                } ?: throw IllegalStateException("Unable to open MediaStore output")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } catch (error: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                null
            }
        }.getOrNull()
    }
}
