package com.on3dmr.app.data.repo

import android.content.Context
import android.os.Environment
import java.io.File

object DownloadDirs {
    fun root(context: Context, subdir: String = ""): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: File(context.filesDir, "downloads")
        val root = if (subdir.isBlank()) base else File(base, subdir)
        root.mkdirs()
        return root
    }
}
