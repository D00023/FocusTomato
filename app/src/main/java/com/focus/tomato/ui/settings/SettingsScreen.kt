@file:OptIn(ExperimentalMaterial3Api::class)

package com.focus.tomato.ui.settings

import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.focus.tomato.AppContainer
import com.focus.tomato.R
import com.focus.tomato.domain.model.AppSettings
import com.focus.tomato.domain.model.DailyGoalMode
import com.focus.tomato.domain.model.ThemeMode
import com.focus.tomato.ui.components.BrandCard
import com.focus.tomato.ui.components.ConfirmDialog
import com.focus.tomato.ui.components.FocusScreenBackground
import com.focus.tomato.ui.components.GoalSettingsDialog
import com.focus.tomato.ui.components.NumberStepperDialog
import com.focus.tomato.ui.components.ScreenTitle
import com.focus.tomato.ui.components.SectionHeader
import com.focus.tomato.ui.components.SingleSelectDialog
import com.focus.tomato.ui.components.SoundPlayer
import com.focus.tomato.ui.components.rememberSoundPlayer
import com.focus.tomato.ui.components.soundLabelRes
import com.focus.tomato.ui.theme.FocusTheme
import com.focus.tomato.ui.theme.SheetShape
import com.focus.tomato.ui.util.appVersionName
import com.focus.tomato.ui.util.canScheduleExactAlarms
import com.focus.tomato.ui.util.hasOverlayPermission
import com.focus.tomato.ui.util.openExactAlarmSettings
import com.focus.tomato.ui.util.openOverlaySettings
import com.focus.tomato.ui.util.viewModelFactory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SettingsRoute(container: AppContainer) {
    val viewModel: SettingsViewModel = viewModel(
        factory = viewModelFactory {
            SettingsViewModel(
                settingsRepository = container.settingsRepository,
                sessionRepository = container.sessionRepository,
                backupManager = container.backupManager,
            )
        },
    )
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val messageRes by viewModel.messageRes.collectAsStateWithLifecycle()
    val soundPlayer = rememberSoundPlayer()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(messageRes) {
        val res = messageRes ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(context.getString(res))
        viewModel.consumeMessage()
    }

    SettingsScreen(
        settings = settings,
        viewModel = viewModel,
        soundPlayer = soundPlayer,
        versionName = remember { context.appVersionName() },
        snackbarHostState = snackbarHostState,
    )
}

@Composable
private fun SettingsScreen(
    settings: AppSettings,
    viewModel: SettingsViewModel,
    soundPlayer: SoundPlayer,
    versionName: String,
    snackbarHostState: SnackbarHostState,
) {
    val context = LocalContext.current
    var picker by rememberSaveable { mutableStateOf("") }
    var showThemeDialog by rememberSaveable { mutableStateOf(false) }
    var showSoundSheet by rememberSaveable { mutableStateOf(false) }
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }
    var showGoalDialog by rememberSaveable { mutableStateOf(false) }
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    // 常驻倒计时圆球：开关状态持久化在 AppSettings；悬浮窗权限由系统设置页授予。
    var hasOverlayPermission by remember { mutableStateOf(context.hasOverlayPermission()) }
    var pendingEnableFloatingOrb by rememberSaveable { mutableStateOf(false) }
    val overlayLifecycleOwner = LocalLifecycleOwner.current

    // 从系统「显示在其他应用上层」授权页返回时重新检查权限，并完成挂起的开启动作。
    DisposableEffect(overlayLifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = context.hasOverlayPermission()
                hasOverlayPermission = granted
                if (pendingEnableFloatingOrb) {
                    pendingEnableFloatingOrb = false
                    if (granted) {
                        viewModel.setFloatingOrbEnabled(true)
                    } else {
                        viewModel.showFloatingPermissionNeeded()
                    }
                }
            }
        }
        overlayLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { overlayLifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 导出：系统文件选择器（CreateDocument）先让用户选保存位置，回调里再写入 JSON。
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri: Uri? ->
        if (uri != null) viewModel.exportTo(context.contentResolver, uri)
    }
    // 导入：先选文件，再弹出覆盖确认，确认后才真正写库。
    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) pendingImportUri = uri
    }

    FocusScreenBackground(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 22.dp, end = 22.dp, top = 20.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            item {
                ScreenTitle(
                    title = stringResource(R.string.ui_settings_title),
                    subtitle = stringResource(R.string.ui_settings_subtitle),
                )
            }
            item {
                SettingGroup(title = stringResource(R.string.ui_settings_group_timer)) {
                    ValueRow(
                        title = stringResource(R.string.ui_settings_focus_minutes),
                        value = stringResource(R.string.ui_settings_value_minutes, settings.focusMinutes),
                        onClick = { picker = PICKER_FOCUS },
                    )
                    SettingDivider()
                    ValueRow(
                        title = stringResource(R.string.ui_settings_short_break_minutes),
                        value = stringResource(R.string.ui_settings_value_minutes, settings.shortBreakMinutes),
                        onClick = { picker = PICKER_SHORT_BREAK },
                    )
                    SettingDivider()
                    ValueRow(
                        title = stringResource(R.string.ui_settings_long_break_minutes),
                        value = stringResource(R.string.ui_settings_value_minutes, settings.longBreakMinutes),
                        onClick = { picker = PICKER_LONG_BREAK },
                    )
                    SettingDivider()
                    ValueRow(
                        title = stringResource(R.string.ui_settings_cycles),
                        value = stringResource(R.string.ui_settings_cycles_value, settings.cyclesBeforeLongBreak),
                        onClick = { picker = PICKER_CYCLES },
                    )
                    SettingDivider()
                    SwitchRow(
                        title = stringResource(R.string.ui_settings_auto_start_break),
                        description = stringResource(R.string.ui_settings_auto_start_break_desc),
                        checked = settings.autoStartBreaks,
                        onCheckedChange = viewModel::setAutoStartBreaks,
                    )
                    SettingDivider()
                    SwitchRow(
                        title = stringResource(R.string.ui_settings_auto_start_focus),
                        description = stringResource(R.string.ui_settings_auto_start_focus_desc),
                        checked = settings.autoStartFocus,
                        onCheckedChange = viewModel::setAutoStartFocus,
                    )
                }
            }
            item {
                SettingGroup(title = stringResource(R.string.timing_group)) {
                    SwitchRow(
                        title = stringResource(R.string.timing_continuous),
                        description = stringResource(R.string.timing_continuous_desc),
                        checked = settings.continuousFocus,
                        onCheckedChange = viewModel::setContinuousFocus,
                    )
                    if (settings.continuousFocus) {
                        SettingDivider()
                        SwitchRow(
                            title = stringResource(R.string.timing_milestone),
                            description = stringResource(R.string.timing_milestone_desc),
                            checked = settings.milestoneAlert,
                            onCheckedChange = viewModel::setMilestoneAlert,
                        )
                    }
                    SettingDivider()
                    SwitchRow(
                        title = stringResource(R.string.timing_proportional),
                        description = stringResource(R.string.timing_proportional_desc),
                        checked = settings.proportionalBreak,
                        onCheckedChange = viewModel::setProportionalBreak,
                    )
                    if (settings.proportionalBreak) {
                        SettingDivider()
                        ValueRow(
                            title = stringResource(R.string.timing_limit),
                            value = stringResource(R.string.ui_settings_value_minutes, settings.breakLimitMinutes),
                            onClick = { picker = PICKER_LIMIT },
                        )
                    }
                    SettingDivider()
                    SwitchRow(
                        title = stringResource(R.string.timing_warning),
                        description = stringResource(R.string.timing_warning_desc),
                        checked = settings.breakWarningSeconds > 0,
                        onCheckedChange = { viewModel.setBreakWarningSeconds(if (it) 30 else 0) },
                    )
                    if (settings.breakWarningSeconds > 0) {
                        SettingDivider()
                        ValueRow(
                            title = stringResource(R.string.timing_lead),
                            value = stringResource(R.string.timing_lead_value, settings.breakWarningSeconds),
                            onClick = { picker = PICKER_LEAD },
                        )
                    }
                }
            }
            item {
                SettingGroup(title = stringResource(R.string.ui_settings_group_floating)) {
                    SwitchRow(
                        title = stringResource(R.string.ui_settings_floating_orb),
                        description = stringResource(R.string.ui_settings_floating_orb_desc),
                        checked = settings.floatingOrbEnabled && hasOverlayPermission,
                        onCheckedChange = { checked ->
                            if (checked) {
                                if (context.hasOverlayPermission()) {
                                    hasOverlayPermission = true
                                    viewModel.setFloatingOrbEnabled(true)
                                } else {
                                    // 第一次开启：先带用户去系统授权页；授权成功返回后自动打开开关。
                                    pendingEnableFloatingOrb = true
                                    context.openOverlaySettings()
                                }
                            } else {
                                pendingEnableFloatingOrb = false
                                viewModel.setFloatingOrbEnabled(false)
                            }
                        },
                    )
                    SettingDivider()
                    ValueRow(
                        title = stringResource(R.string.ui_settings_floating_permission_title),
                        value = stringResource(
                            if (hasOverlayPermission) {
                                R.string.ui_settings_floating_permission_on
                            } else {
                                R.string.ui_settings_floating_permission_off
                            },
                        ),
                        onClick = { context.openOverlaySettings() },
                    )
                }
            }
            item {
                SettingGroup(title = stringResource(R.string.ui_settings_group_reminder)) {
                    SwitchRow(
                        title = stringResource(R.string.ui_settings_sound),
                        description = stringResource(R.string.ui_settings_sound_desc),
                        checked = settings.soundEnabled,
                        onCheckedChange = viewModel::setSoundEnabled,
                    )
                    SettingDivider()
                    ValueRow(
                        title = stringResource(R.string.ui_settings_sound_choose),
                        value = stringResource(soundLabelRes(settings.soundId)),
                        enabled = settings.soundEnabled,
                        onClick = { showSoundSheet = true },
                    )
                    SettingDivider()
                    SwitchRow(
                        title = stringResource(R.string.ui_settings_vibration),
                        description = stringResource(R.string.ui_settings_vibration_desc),
                        checked = settings.vibrationEnabled,
                        onCheckedChange = viewModel::setVibrationEnabled,
                    )
                    SettingDivider()
                    ExactAlarmRow()
                }
            }
            item {
                SettingGroup(title = stringResource(R.string.ui_settings_group_general)) {
                    SwitchRow(
                        title = stringResource(R.string.ui_settings_keep_screen),
                        description = stringResource(R.string.ui_settings_keep_screen_desc),
                        checked = settings.keepScreenOn,
                        onCheckedChange = viewModel::setKeepScreenOn,
                    )
                    SettingDivider()
                    ValueRow(
                        title = stringResource(R.string.ui_settings_daily_goal),
                        value = stringResource(
                            if (settings.goalMode == DailyGoalMode.FOCUS_MINUTES) {
                                R.string.ui_settings_daily_goal_minutes_value
                            } else {
                                R.string.ui_settings_daily_goal_value
                            },
                            if (settings.goalMode == DailyGoalMode.FOCUS_MINUTES) {
                                settings.dailyGoalMinutes
                            } else {
                                settings.dailyGoalPomodoros
                            },
                        ),
                        onClick = { showGoalDialog = true },
                    )
                    SettingDivider()
                    ValueRow(
                        title = stringResource(R.string.ui_settings_theme),
                        value = themeLabel(settings.themeMode),
                        onClick = { showThemeDialog = true },
                    )
                    SettingDivider()
                    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                    SwitchRow(
                        title = stringResource(R.string.ui_settings_dynamic_color),
                        description = stringResource(
                            if (dynamicSupported) {
                                R.string.ui_settings_dynamic_color_desc
                            } else {
                                R.string.ui_settings_dynamic_color_unsupported
                            },
                        ),
                        checked = settings.dynamicColor,
                        enabled = dynamicSupported,
                        onCheckedChange = viewModel::setDynamicColor,
                    )
                }
            }
            item {
                SettingGroup(title = stringResource(R.string.ui_settings_group_data)) {
                    val colors = FocusTheme.colors
                    DataActionRow(
                        icon = Icons.Rounded.FileDownload,
                        title = stringResource(R.string.ui_settings_export_data),
                        description = stringResource(R.string.ui_settings_export_data_desc),
                        onClick = { exportLauncher.launch(defaultBackupFileName()) },
                    )
                    SettingDivider()
                    DataActionRow(
                        icon = Icons.Rounded.FileUpload,
                        title = stringResource(R.string.ui_settings_import_data),
                        description = stringResource(R.string.ui_settings_import_data_desc),
                        onClick = {
                            importLauncher.launch(
                                arrayOf(
                                    "application/json",
                                    "text/plain",
                                    "application/octet-stream",
                                ),
                            )
                        },
                    )
                    SettingDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { showClearConfirm = true }
                            .padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.ui_settings_clear_data),
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.error,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(R.string.ui_settings_clear_data_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
            item {
                SettingGroup(title = stringResource(R.string.ui_settings_group_about)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(R.drawable.ui_tomato),
                            contentDescription = stringResource(R.string.ui_cd_app_logo),
                            modifier = Modifier.size(52.dp),
                        )
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.ui_app_name),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = stringResource(R.string.ui_settings_about_desc, versionName),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = stringResource(R.string.ui_settings_about_privacy_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.ui_settings_about_privacy),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))
                    Text(
                        text = stringResource(R.string.ui_settings_about_slogan),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 16.dp),
        )
    }

    if (picker == PICKER_LEAD || picker == PICKER_LIMIT) {
        val lead = picker == PICKER_LEAD
        NumberStepperDialog(
            title = stringResource(if (lead) R.string.timing_lead else R.string.timing_limit),
            value = if (lead) settings.breakWarningSeconds else settings.breakLimitMinutes,
            range = if (lead) 1..600 else 1..120,
            step = 1,
            unit = stringResource(if (lead) R.string.timing_seconds else R.string.ui_picker_minutes_unit),
            presets = if (lead) listOf(15, 30, 60, 120) else listOf(10, 15, 30, 60),
            onConfirm = {
                picker = ""
                if (lead) viewModel.setBreakWarningSeconds(it) else viewModel.setBreakLimitMinutes(it)
            },
            onDismiss = { picker = "" },
        )
    }
    if (picker == PICKER_FOCUS) {
        NumberStepperDialog(
            title = stringResource(R.string.ui_picker_title_focus),
            value = settings.focusMinutes,
            range = 1..180,
            step = 5,
            unit = stringResource(R.string.ui_picker_minutes_unit),
            presets = listOf(15, 25, 45, 60),
            onConfirm = { picker = ""; viewModel.setFocusMinutes(it) },
            onDismiss = { picker = "" },
        )
    }
    if (picker == PICKER_SHORT_BREAK) {
        NumberStepperDialog(
            title = stringResource(R.string.ui_picker_title_short_break),
            value = settings.shortBreakMinutes,
            range = 1..60,
            step = 1,
            unit = stringResource(R.string.ui_picker_minutes_unit),
            presets = listOf(3, 5, 10, 15),
            onConfirm = { picker = ""; viewModel.setShortBreakMinutes(it) },
            onDismiss = { picker = "" },
        )
    }
    if (picker == PICKER_LONG_BREAK) {
        NumberStepperDialog(
            title = stringResource(R.string.ui_picker_title_long_break),
            value = settings.longBreakMinutes,
            range = 1..120,
            step = 5,
            unit = stringResource(R.string.ui_picker_minutes_unit),
            presets = listOf(10, 15, 20, 30),
            onConfirm = { picker = ""; viewModel.setLongBreakMinutes(it) },
            onDismiss = { picker = "" },
        )
    }
    if (picker == PICKER_CYCLES) {
        NumberStepperDialog(
            title = stringResource(R.string.ui_picker_title_cycles),
            value = settings.cyclesBeforeLongBreak,
            range = 2..12,
            step = 1,
            unit = stringResource(R.string.ui_picker_cycles_unit),
            presets = listOf(2, 4, 6),
            onConfirm = { picker = ""; viewModel.setCyclesBeforeLongBreak(it) },
            onDismiss = { picker = "" },
        )
    }
    if (showGoalDialog) {
        GoalSettingsDialog(
            mode = settings.goalMode,
            pomodoros = settings.dailyGoalPomodoros,
            minutes = settings.dailyGoalMinutes,
            onConfirm = { mode, pomodoros, minutes ->
                showGoalDialog = false
                viewModel.setGoal(mode, pomodoros, minutes)
            },
            onDismiss = { showGoalDialog = false },
        )
    }

    if (showThemeDialog) {
        SingleSelectDialog(
            title = stringResource(R.string.ui_theme_dialog_title),
            options = listOf(
                stringResource(R.string.ui_settings_theme_system),
                stringResource(R.string.ui_settings_theme_light),
                stringResource(R.string.ui_settings_theme_dark),
            ),
            selectedIndex = settings.themeMode.ordinal,
            onSelect = { index ->
                showThemeDialog = false
                ThemeMode.entries.getOrNull(index)?.let(viewModel::setThemeMode)
            },
            onDismiss = { showThemeDialog = false },
        )
    }

    if (pendingImportUri != null) {
        ConfirmDialog(
            title = stringResource(R.string.ui_settings_import_title),
            message = stringResource(R.string.ui_settings_import_message),
            confirmText = stringResource(R.string.ui_settings_import_confirm),
            onConfirm = {
                val uri = pendingImportUri
                pendingImportUri = null
                if (uri != null) viewModel.importFrom(context.contentResolver, uri)
            },
            onDismiss = { pendingImportUri = null },
        )
    }

    if (showClearConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.ui_settings_clear_title),
            message = stringResource(R.string.ui_settings_clear_message),
            confirmText = stringResource(R.string.ui_settings_clear_confirm),
            onConfirm = {
                showClearConfirm = false
                viewModel.clearStats()
            },
            onDismiss = { showClearConfirm = false },
        )
    }

    if (showSoundSheet) {
        SoundPickerSheet(
            currentSoundId = settings.soundId,
            soundPlayer = soundPlayer,
            onSelect = { soundId ->
                showSoundSheet = false
                viewModel.setSoundId(soundId)
            },
            onDismiss = { showSoundSheet = false },
        )
    }
}

private const val PICKER_FOCUS = "focus"
private const val PICKER_SHORT_BREAK = "short_break"
private const val PICKER_LONG_BREAK = "long_break"
private const val PICKER_LEAD = "lead"
private const val PICKER_LIMIT = "break_limit"
private const val PICKER_CYCLES = "cycles"

@Composable
private fun SettingGroup(
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxWidth()) {
        SectionHeader(title = title)
        Spacer(Modifier.height(10.dp))
        BrandCard(
            modifier = Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun SettingDivider() {
    HorizontalDivider(
        thickness = 1.dp,
        color = FocusTheme.colors.cardBorder,
    )
}

/** 「数据」分组里的操作行（导出/导入）：图标 + 标题 + 说明 + 右箭头。 */
@Composable
private fun DataActionRow(
    icon: ImageVector,
    title: String,
    description: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
    }
}

/** 导出文件默认名：focus-tomato-backup-20261208-2130.json（用户可在文件选择器里改名）。 */
private fun defaultBackupFileName(): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
    return "focus-tomato-backup-$stamp.json"
}

/**
 * 「精确提醒」入口：Android 12+ 需用户手动授权精确闹钟，
 * 未授权时后台结束提醒可能被系统推迟；点击直达系统授权页。
 */
@Composable
private fun ExactAlarmRow() {
    val context = LocalContext.current
    var canScheduleExact by remember { mutableStateOf(context.canScheduleExactAlarms()) }
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canScheduleExact = context.canScheduleExactAlarms()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    ValueRow(
        title = stringResource(R.string.ui_settings_exact_alarm_title),
        value = stringResource(
            if (canScheduleExact) {
                R.string.ui_settings_exact_alarm_on
            } else {
                R.string.ui_settings_exact_alarm_off
            },
        ),
        onClick = { context.openExactAlarmSettings() },
    )
}

@Composable
private fun ValueRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = FocusTheme.colors
    val onSurface = MaterialTheme.colorScheme.onSurface
    val titleColor = if (enabled) onSurface else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = titleColor,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.5f),
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SwitchRow(
    title: String,
    description: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    val colors = FocusTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (description != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
        )
    }
}

@Composable
private fun SoundPickerSheet(
    currentSoundId: String,
    soundPlayer: SoundPlayer,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val colors = FocusTheme.colors
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 横屏时弹层高度有限，内容超出时可滚动查看。
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp)
                .padding(bottom = 28.dp),
        ) {
            Text(
                text = stringResource(R.string.ui_settings_sound_choose),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.ui_settings_sound_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(14.dp))
            AppSettings.SOUND_IDS.forEach { soundId ->
                val selected = soundId == currentSoundId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelect(soundId) }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        imageVector = if (selected) {
                            Icons.Rounded.CheckCircle
                        } else {
                            Icons.Rounded.RadioButtonUnchecked
                        },
                        contentDescription = null,
                        tint = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(21.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = stringResource(soundLabelRes(soundId)),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { soundPlayer.play(soundId) }) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = stringResource(R.string.ui_cd_pick_sound),
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun themeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.SYSTEM -> R.string.ui_settings_theme_system
        ThemeMode.LIGHT -> R.string.ui_settings_theme_light
        ThemeMode.DARK -> R.string.ui_settings_theme_dark
    },
)
