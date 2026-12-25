@file:OptIn(ExperimentalMaterial3Api::class)

package com.focus.tomato.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.focus.tomato.AppContainer
import com.focus.tomato.R
import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.edition.EditionAppChrome
import com.focus.tomato.edition.EditionHooks

import com.focus.tomato.ui.settings.SettingsRoute
import com.focus.tomato.ui.stats.StatsRoute
import com.focus.tomato.ui.tasks.TasksRoute
import com.focus.tomato.ui.theme.FocusTheme
import com.focus.tomato.ui.theme.FocusTomatoTheme
import com.focus.tomato.ui.util.viewModelFactory

/** 底部导航路由。 */
object Routes {
    const val TIMER = "timer"
    const val TASKS = "tasks"
    const val STATS = "stats"
    const val SETTINGS = "settings"
}

private data class NavItem(
    val route: String,
    val labelRes: Int,
    val icon: ImageVector,
)

private val navItems = listOf(
    NavItem(Routes.TIMER, R.string.ui_tab_timer, Icons.Rounded.Timer),
    NavItem(Routes.TASKS, R.string.ui_tab_tasks, Icons.Rounded.TaskAlt),
    NavItem(Routes.STATS, R.string.ui_tab_stats, Icons.Rounded.BarChart),
    NavItem(Routes.SETTINGS, R.string.ui_tab_settings, Icons.Rounded.Settings),
)

/** 应用根：主题跟随 [AppSettings]，底部导航 + 四个页面。 */
@Composable
fun FocusTomatoApp(container: AppContainer) {
    val appViewModel: AppViewModel = viewModel(
        factory = viewModelFactory { AppViewModel(container.settingsRepository) },
    )
    val settings by appViewModel.settings.collectAsStateWithLifecycle()

    FocusTomatoTheme(
        themeMode = settings.themeMode,
        dynamicColor = settings.dynamicColor,
    ) {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route ?: Routes.TIMER
        val editionChrome = EditionHooks.AppChrome(currentRoute)

        Scaffold(
            containerColor = editionChrome?.scaffoldContainerColor ?: MaterialTheme.colorScheme.background,
            contentWindowInsets = if (editionChrome?.fullBleedContent == true) {
                WindowInsets(0, 0, 0, 0)
            } else {
                ScaffoldDefaults.contentWindowInsets
            },
            bottomBar = {
                FocusBottomBar(
                    currentRoute = currentRoute,
                    onNavigate = { route -> navController.navigateToTab(route) },
                    chrome = editionChrome,
                )
            },
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Routes.TIMER,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                composable(Routes.TIMER) {
                    EditionHooks.HomeRoute(
                        container = container,
                        onOpenSettings = { navController.navigateToTab(Routes.SETTINGS) },
                    )
                }
                composable(Routes.TASKS) {
                    TasksRoute(container = container)
                }
                composable(Routes.STATS) {
                    StatsRoute(
                        container = container,
                        onStartFocus = { navController.navigateToTab(Routes.TIMER) },
                    )
                }
                composable(Routes.SETTINGS) {
                    SettingsRoute(container = container)
                }
            }
        }
    }
}

/** 切换 tab：单实例 + 保存/恢复各页状态，返回键行为符合预期。 */
private fun NavHostController.navigateToTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun FocusBottomBar(
    currentRoute: String,
    onNavigate: (String) -> Unit,
    chrome: EditionAppChrome? = null,
) {
    val colors = FocusTheme.colors
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 6.dp, bottom = 10.dp),
            shape = RoundedCornerShape(26.dp),
            color = chrome?.bottomBarColor
                ?: if (colors.isDark) MaterialTheme.colorScheme.surfaceContainer else colors.card,
            border = BorderStroke(1.dp, chrome?.bottomBarBorderColor ?: colors.cardBorder),
            shadowElevation = chrome?.bottomBarElevation ?: if (colors.isDark) 0.dp else 8.dp,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                navItems.forEach { item ->
                    FocusNavItem(
                        item = item,
                        selected = currentRoute == item.route,
                        onClick = { onNavigate(item.route) },
                        modifier = Modifier.weight(1f),
                        chrome = chrome,
                    )
                }
            }
        }
    }
}

@Composable
private fun FocusNavItem(
    item: NavItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    chrome: EditionAppChrome? = null,
) {
    val colors = FocusTheme.colors
    val contentColor = when {
        selected -> chrome?.navSelectedContentColor ?: MaterialTheme.colorScheme.primary
        else -> chrome?.navUnselectedContentColor ?: MaterialTheme.colorScheme.onSurfaceVariant
    }
    val navShape = RoundedCornerShape(18.dp)
    val selectedBrush: Brush? = if (selected) chrome?.navSelectedBrush else null
    val itemModifier = modifier
        .padding(horizontal = 2.dp)
        .clip(navShape)
        .then(
            if (selectedBrush != null) {
                Modifier.background(brush = selectedBrush, shape = navShape)
            } else {
                Modifier.background(if (selected) colors.tintSurface else Color.Transparent)
            },
        )
        .clickable(onClick = onClick)
        .padding(vertical = 6.dp)
    Column(
        modifier = itemModifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = stringResource(item.labelRes),
            tint = contentColor,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = stringResource(item.labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = contentColor,
            fontWeight = if (selected) androidx.compose.ui.text.font.FontWeight.SemiBold else null,
        )
    }
}
