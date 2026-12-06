package com.arena.pdfcreator.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.arena.pdfcreator.datastore.AppSettings
import com.arena.pdfcreator.datastore.AppTheme
import com.arena.pdfcreator.datastore.SettingsRepository
import com.arena.pdfcreator.database.DocumentEntity
import com.arena.pdfcreator.database.FavoriteEntity
import com.arena.pdfcreator.domain.DocumentRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class AppUiState(
    val settings: AppSettings = AppSettings(),
    val favorites: List<String> = emptyList(),
    val recentDocuments: List<DocumentEntity> = emptyList(),
    val allDocuments: List<DocumentEntity> = emptyList(),
    val favoriteDocuments: List<DocumentEntity> = emptyList()
) {
    fun isFavorite(toolId: String): Boolean = favorites.contains(toolId)
}

@HiltViewModel
class AppViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    private val documentRepository: DocumentRepository
) : ViewModel() {

    val state: StateFlow<AppUiState> = combine(
        settingsRepository.settings,
        documentRepository.observeFavoriteTools(),
        documentRepository.observeRecent(60),
        documentRepository.observeAll(),
        documentRepository.observeFavorites()
    ) { settings, favs, recent, all, favDocs ->
        AppUiState(
            settings = settings,
            favorites = favs.map(FavoriteEntity::toolId),
            recentDocuments = recent,
            allDocuments = all,
            favoriteDocuments = favDocs
        )
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AppUiState())

    fun toggleToolFavorite(toolId: String) {
        viewModelScope.launch {
            documentRepository.toggleToolFavorite(toolId, !state.value.isFavorite(toolId))
        }
    }

    fun setLanguage(code: String) = viewModelScope.launch { settingsRepository.setLanguage(code) }
    fun setTheme(theme: AppTheme) = viewModelScope.launch { settingsRepository.setTheme(theme) }
    fun setPageSize(label: String) = viewModelScope.launch { settingsRepository.setPageSize(label) }
    fun setDpi(dpi: Int) = viewModelScope.launch { settingsRepository.setDpi(dpi) }
    fun setMargin(mm: Int) = viewModelScope.launch { settingsRepository.setMargin(mm) }
    fun setKeepHistory(enabled: Boolean) = viewModelScope.launch { settingsRepository.setKeepHistory(enabled) }
    fun setOriginalQuality(enabled: Boolean) = viewModelScope.launch { settingsRepository.setOriginalQualityEnabled(enabled) }

    fun toggleDocumentFavorite(id: Long, favorite: Boolean) = viewModelScope.launch {
        documentRepository.toggleDocumentFavorite(id, favorite)
    }

    fun deleteDocuments(ids: List<Long>) = viewModelScope.launch { documentRepository.delete(ids) }

    fun renameDocument(id: Long, name: String) = viewModelScope.launch { documentRepository.rename(id, name) }

    fun reconcile() = viewModelScope.launch { documentRepository.reconcileDisk() }
}
