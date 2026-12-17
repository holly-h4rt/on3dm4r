package com.on3dmr.app.util

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider

class VMFactory<VM : ViewModel>(private val create: () -> VM) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
}
