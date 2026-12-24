package com.simplepdf.editor.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.simplepdf.editor.data.storage.RecentFilesRepository
import com.simplepdf.editor.domain.model.RecentFileItem
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = RecentFilesRepository(application.applicationContext)

    val recentFiles: StateFlow<List<RecentFileItem>> = repository.recentFiles
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList()
        )

    fun removeRecentFile(uriString: String) {
        viewModelScope.launch {
            repository.remove(uriString)
        }
    }
}
