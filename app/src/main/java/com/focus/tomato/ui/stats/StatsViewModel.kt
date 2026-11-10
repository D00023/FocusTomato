package com.focus.tomato.ui.stats

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.focus.tomato.domain.model.FocusSession
import com.focus.tomato.domain.model.StatsSummary
import com.focus.tomato.domain.repository.SessionRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

/** 统计页状态。 */
class StatsViewModel(sessionRepository: SessionRepository) : ViewModel() {

    val stats: StateFlow<StatsSummary> = sessionRepository.stats.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = StatsSummary(),
    )

    val recentSessions: StateFlow<List<FocusSession>> = sessionRepository.recentSessions.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )
}