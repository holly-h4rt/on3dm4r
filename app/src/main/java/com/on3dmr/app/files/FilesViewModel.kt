package com.on3dmr.app.files

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.on3dmr.app.AppContainer
import com.on3dmr.app.data.repo.FileEntry
import com.on3dmr.app.data.repo.FileIntents
import com.on3dmr.app.data.repo.FileSort
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class FilesViewModel(app: Application, private val container: AppContainer) : AndroidViewModel(app) {

    private val repository = container.files

    var currentDir by mutableStateOf(repository.root())
        private set
    var entries by mutableStateOf<List<FileEntry>>(emptyList())
        private set
    var sort by mutableStateOf(FileSort.NAME)
        private set
    var message by mutableStateOf<String?>(null)

    init {
        refresh()
    }

    fun refresh() {
        val dir = currentDir
        val order = sort
        viewModelScope.launch(Dispatchers.IO) {
            val list = repository.list(dir, order)
            withContext(Dispatchers.Main) { entries = list }
        }
    }

    fun changeSort(value: FileSort) {
        sort = value
        refresh()
    }

    fun enter(dir: File) {
        currentDir = dir
        refresh()
    }

    fun up() {
        val root = repository.root()
        if (currentDir.canonicalPath == root.canonicalPath) return
        val parent = currentDir.parentFile ?: return
        if (parent.canonicalPath.startsWith(root.canonicalPath)) enter(parent)
    }

    fun canGoUp(): Boolean = currentDir.canonicalPath != repository.root().canonicalPath

    fun createFolder(name: String) {
        val created = repository.createFolder(currentDir, name)
        message = if (created.exists()) "Folder created" else "Could not create folder"
        refresh()
    }

    fun rename(file: File, newName: String) {
        val target = repository.rename(file, newName)
        message = if (target != null) "Renamed" else "Rename failed"
        refresh()
    }

    fun delete(file: File) {
        val ok = repository.delete(file)
        message = if (ok) "Deleted" else "Delete failed"
        refresh()
    }

    fun open(file: File) {
        if (!FileIntents.openFile(getApplication(), file)) message = "No app can open this file"
    }

    fun share(file: File) {
        if (!FileIntents.shareFile(getApplication(), file)) message = "Unable to share file"
    }

    fun consumeMessage() {
        message = null
    }
}
