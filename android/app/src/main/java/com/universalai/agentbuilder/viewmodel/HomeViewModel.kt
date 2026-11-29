package com.universalai.agentbuilder.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.universalai.agentbuilder.data.local.SessionStore
import com.universalai.agentbuilder.data.remote.dto.DashboardSummaryDto
import com.universalai.agentbuilder.data.repository.DashboardRepository
import com.universalai.agentbuilder.data.repository.DashboardResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HomeUiState(
    val loading: Boolean = true,
    val userName: String = "there",
    val live: DashboardSummaryDto? = null,
    val isStaleCache: Boolean = false,
    val error: String? = null,
)

class HomeViewModel(
    private val dashboardRepository: DashboardRepository,
    private val sessionStore: SessionStore,
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            sessionStore.userNameFlow.collect { name ->
                if (!name.isNullOrBlank()) _uiState.value = _uiState.value.copy(userName = name)
            }
        }
        refresh()
    }

    fun refresh() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(loading = true, error = null)
            dashboardRepository.summary().collect { result ->
                when (result) {
                    is DashboardResult.Cached -> _uiState.value = _uiState.value.copy(loading = false, live = result.summary, isStaleCache = true, error = null)
                    is DashboardResult.Live -> _uiState.value = _uiState.value.copy(loading = false, live = result.summary, isStaleCache = false, error = null)
                    is DashboardResult.Failure -> _uiState.value = _uiState.value.copy(loading = false, error = result.message, live = _uiState.value.live)
                }
            }
        }
    }
}
