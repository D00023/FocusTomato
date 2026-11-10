package com.focus.tomato.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.focus.tomato.AppContainer
import com.focus.tomato.domain.model.formatClock
import com.focus.tomato.ui.theme.FocusTomatoTheme

/**
 * 临时占位实现（Lead 骨架）。OWNER=ui：替换整个 ui 包，实现完整的
 * 计时页 / 任务页 / 统计页 / 设置页、底部导航、主题与权限申请。
 *
 * 入口契约（MainActivity 依赖）：`fun FocusTomatoApp(container: AppContainer)`。
 */
@Composable
fun FocusTomatoApp(container: AppContainer) {
    FocusTomatoTheme {
        val state by container.timer.state.collectAsStateWithLifecycle()
        Scaffold { padding ->
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("番茄专注", style = MaterialTheme.typography.headlineMedium)
                    Spacer(Modifier.height(16.dp))
                    Text(formatClock(state.remainingMs), style = MaterialTheme.typography.displayLarge)
                    Spacer(Modifier.height(8.dp))
                    Text("${state.phase.label} · ${state.status.name}")
                }
            }
        }
    }
}