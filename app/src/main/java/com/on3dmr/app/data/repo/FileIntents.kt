package com.on3dmr.app.data.repo

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.on3dmr.app.data.db.DownloadTask
import com.on3dmr.app.util.mimeFor
import java.io.File

object FileIntents {

    fun uriFor(context: Context, task: DownloadTask): Uri? {
        task.mediaUri?.let { return Uri.parse(it) }
        val path = task.filePath ?: return null
        val file = File(path)
        if (!file.exists()) return null
        return runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }

    fun uriForFile(context: Context, file: File): Uri? = runCatching {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull()

    fun open(context: Context, uri: Uri, mime: String): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, mime)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(Intent.createChooser(intent, "Open with").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    fun share(context: Context, uri: Uri, mime: String, title: String): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_SEND)
            .setType(mime)
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_SUBJECT, title)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(Intent.createChooser(intent, title).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    }.getOrDefault(false)

    fun openTask(context: Context, task: DownloadTask): Boolean {
        val uri = uriFor(context, task) ?: return false
        return open(context, uri, task.mimeType ?: mimeFor(task.fileName))
    }

    fun shareTask(context: Context, task: DownloadTask): Boolean {
        val uri = uriFor(context, task) ?: return false
        return share(context, uri, task.mimeType ?: mimeFor(task.fileName), task.fileName)
    }

    fun openFile(context: Context, file: File): Boolean {
        val uri = uriForFile(context, file) ?: return false
        return open(context, uri, mimeFor(file.name))
    }

    fun shareFile(context: Context, file: File): Boolean {
        val uri = uriForFile(context, file) ?: return false
        return share(context, uri, mimeFor(file.name), file.name)
    }
}
