# QA 验收报告 — 番茄专注 v1.2.6

> 本报告记录 2026-11-10 在真实 Android 运行时（模拟器）上的验收过程与证据；v1.1.0（首页快捷设置）于 2026-12-01 补充验收；v1.2.0（阶段结束兜底提醒、统计明细）于 2026-12-07 补充验收；v1.2.1（横屏统计明细滚动、跨天专注时长显示修复）于 2026-12-08 补充验收；v1.2.2（后台阶段结束提醒、精确闹钟引导）于 2026-12-08 补充验收；v1.2.3（数据导出/导入备份）于 2026-12-08 补充验收；v1.2.4（手动添加专注记录、导入标题修复）于 2026-12-23 补充验收；v1.2.5（手动记录可编辑 / 删除）于 2026-12-23 补充验收；v1.2.6（统计页 UI 升级与总专注时长主卡）于 2026-12-24 补充验收。
> 所有截图位于 `docs/qa/` 与 `docs/home-quick-settings/`；v1.2.0 新增截图见 `docs/qa/stats_v120_*.png`、`docs/qa/stats_day_detail_sheet.png`、`docs/qa/stats_heatmap_detail_sheet.png`、`docs/qa/stats_hour_detail_sheet.png`、`docs/qa/alarm_fallback_notification.png`；v1.2.1 修复对比见 `docs/qa/stats_detail_landscape_before.png`、`stats_detail_landscape_after.png`、`stats_recent_crossday.png`、`stats_detail_crossday_portrait.png`；v1.2.2 后台结束提醒证据见 `docs/qa/v122_bg_notification.png`、`docs/qa/v122_break_notification.png`；v1.2.3 数据备份与迁移证据见 `docs/qa/v123_settings_data.png`、`docs/qa/v123_import_confirm.png`、`docs/qa/v123_restored_stats.png`；v1.2.4 手动补记证据见 `docs/qa/v124_manual_sheet.png`、`v124_manual_validation.png`、`v124_manual_saved.png`、`v124_manual_task_picker.png`、`v124_stats_top.png`、`v124_task_progress.png`、`v124_detail_manual.png`、`v124_empty_state_fab.png`、`v124_import_restored_stats.png`、`v124_import_recent.png`；v1.2.5 手动记录编辑与删除证据见 `docs/qa/v125_recent_list_edit_hint.png`、`v125_edit_sheet.png`、`v125_edited_saved.png`、`v125_detail_reopened_after_edit.png`、`v125_delete_confirm.png`、`v125_stats_after_delete.png`、`v125_transfer_task_counts.png`、`v125_import_restored.png`、`v125_import_restored_stats.png`；v1.2.6 统计页 UI 升级证据见 `docs/qa/v126_stats_top.png`、`v126_stats_charts.png`、`v126_stats_recent.png`、`v126_stats_dark_top.png`、`v126_stats_dark_charts.png`、`v126_stats_empty.png`、`v126_detail_sheet.png`、`v126_after_add.png`、`v126_timer_nav.png`；APK 位于 `dist/`。

## 1. 验收环境

| 项 | 值 |
| --- | --- |
| 构建主机 | Windows 10 x64，32 逻辑核 / 32 GB RAM |
| JDK | OpenJDK 17.0.2（`D:\AndroidDev\jdk17`） |
| Gradle / AGP / Kotlin | Gradle 8.11.1 / AGP 8.7.3 / Kotlin 2.1.0 |
| Android SDK | compileSdk 35，build-tools 35.0.0，platform-tools 37.0.1 |
| 运行设备 | Android Emulator（Pixel 6 规格，1080×2400，Android 15 / API 35，x86_64，google_apis） |
| 兼容性设备 | Android Emulator（1080×2400，Android 8.0 / API 26，x86_64，google_apis，3 键导航） |
| 安装包 | `dist/FocusTomato-v1.2.6.apk`（release，R8 混淆压缩，2,302,859 字节；SHA-256 `A3F1D29A1700E1F60BD34C69F4F66F01EC3BE0D4F6942FB3DBF35BD154CCA6DC`） |
| 签名 | APK Signature Scheme v2 校验通过；**使用 Android Debug 证书**（环境安全策略禁止生成发布密钥，详见第 6 节） |

## 2. 构建与自动化测试门禁

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| 主源码编译 | `tools\build.cmd -Task compileDebugKotlin` | BUILD SUCCESSFUL，0 error |
| JVM 单元测试 | `tools\build.cmd -Task testDebugUnitTest` | BUILD SUCCESSFUL，**83 / 83 通过**（TimerEngineTest 22、StatsCalculatorTest 16、SettingsClampTest 9、ManualFocusRulesTest 28、FocusDurationFormatTest 8），0 失败 0 跳过 |
| Debug APK | `tools\build.cmd -Task assembleDebug` | BUILD SUCCESSFUL，`app-debug.apk` 19,002,331 B |
| Release APK | `tools\build.cmd -Task assembleRelease` | BUILD SUCCESSFUL，`app-release.apk` 2,302,859 B（R8 + resource shrink） |
| Lint | `tools\build.cmd -Task lintDebug` | BUILD SUCCESSFUL，**0 error / 47 warning**（另 6 条 Information：`ManualFocusSheet.kt` 的 AutoboxingStateCreation；未使用资源 40、getIdentifier 反射提示、Modifier 顺序等均无运行时影响；v1.2.6 已删除重写后不再引用的旧字符串 `ui_stats_total_focus`，警告总数仍为 47） |
| APK 签名校验 | `apksigner verify --print-certs` | Verifies；v2 scheme: true |
| APK 元数据 | `aapt2 dump badging` | package `com.focus.tomato`，versionCode 9 / versionName 1.2.6，minSdk 26，targetSdk 35，label「番茄专注」 |

依赖注入/架构检查（静态）：`AppContainer` 为唯一依赖入口，UI 仅通过 `container.*` 访问 data 与 Timer，未直接引用 `TimerEngine`；无 INTERNET 权限；数据全部存储在本机（SQLite + DataStore），无账号、无遥测。

## 3. 运行时验收清单（在 API 35 模拟器上逐项手工执行）

| # | 场景 | 操作 | 观察结果 | 截图 |
| --- | --- | --- | --- | --- |
| 1 | 冷启动 | `adb install` release APK 后启动 | 冷启动成功，无崩溃；首启展示「开启通知提醒」权限引导条 | `01_timer_idle.png` |
| 2 | 通知权限 | 授予 `POST_NOTIFICATIONS` 后重启 App | 引导条自动消失，布局正常回流 | `03_timer_running.png` |
| 3 | 开始专注 | 点「开始专注」 | 环形进度启动、大字倒计时递减（25:00 → 24:55）、出现暂停/跳过/停止三键；状态栏出现计时通知图标 | `03_timer_running.png` |
| 4 | 前台服务 | `dumpsys activity services` | `TimerService isForeground=true`，`foregroundId=1001`，`types=0x40000000`（specialUse）；通知渠道 `timer_ongoing` 重要性 LOW、常驻、进度条 | — |
| 5 | 暂停 | 点「暂停」 | 倒计时冻结，状态「已暂停」，出现「继续」；通知同步为暂停态及 继续/跳过/停止 动作 | `04_timer_paused.png` |
| 6 | 通知栏操作 | 下拉通知栏点「暂停」 | 跨进程动作生效：界面切为已暂停、剩余时间正确，说明 `TimerActionReceiver` 链路可用 | `11_notification_shade.png`、`12_paused_from_notif.png` |
| 7 | 恢复/跳过 | 「继续」→「跳过」休息 | 从短休息跳回专注 IDLE 且显示新时长 01:00（设置已改）、跳过不计入统计 | — |
| 8 | 设置生效 | 设置中把专注时长 25 → 1 分钟 | 设置页显示 1 分钟；停止本次计时后回到 01:00；运行中的计时不被追溯修改 | — |
| 9 | 番茄自然完成 | 1 分钟专注跑完 | 自动进入短休息（05:00 倒计时，`autoStartBreaks=true`）；今日目标 0/8 → **1/8**；无崩溃 | `06_after_focus_complete.png` |
| 10 | 任务闭环 | 新建任务 `ReadBook` → 番茄钟页关联 → 完成一轮 | 任务卡显示 **1/1** 番茄、标记「专注中」；专注记录关联任务名 | `05_tasks_list.png` |
| 11 | 统计 | 打开统计页 | 今日 1 番茄 / 1 专注分钟 / 0 完成任务，连续 1 天，累计 1 分钟；近 7 天柱状图今日高亮，近 30 天热力矩阵今日着色 | `07_stats.png` |
| 12 | 统计口径 | 对照 `StatsCalculator` KDoc | 番茄=完成的 FOCUS 会话数；分钟=Σ时长/60000；日期按本地时区归属；跳过不计、停止不计 | — |
| 13 | 进程被杀恢复 | 计时中 `am force-stop` 后重开 | 状态按墙钟恢复（短休息 04:49 → 03:15 区间），RUNNING 自动续跑并重新拉起 FGS 通知；今日计数保留 | `08_after_restart.png` |
| 14 | 数据持久化 | 改设置后 force-stop、冷启动 | 专注时长 1 分钟、深色主题、今日 1/8、当前任务 ReadBook 全部保留 | `13_persistence.png` |
| 15 | 深色主题 | 设置 → 主题模式 → 深色 | 立即全应用切换：深色背景、浅色文字、番茄红强调色、休息态绿色进度弧，对比度正常；状态栏图标自动反色 | `09_settings_dark.png`、`10_timer_dark.png` |
| 16 | 启动器图标 | 回到 Launcher | 自适应图标（奶油底 + 番茄）在 Dock 中清晰可辨 | `14_launcher.png` |
| 17 | 长休息周期 | 将长休息周期设为 2 个番茄后完成第 2 个番茄 | 自动进入**长休息**（15:00 倒计时），周期圆点显示 2 个已完成、今日 2/8，计时通知同步 | `16_long_break_triggered.png`、`17_long_break.png` |
| 18 | 长休息跳过 | 长休息中点「跳过当前阶段」 | 回到专注 IDLE 01:00，跳过不计入统计 | `18_after_skip_long_break.png` |
| 19 | 崩溃检查 | 全程采集 `adb logcat -b crash` | **空**（无 FATAL / 无 ANR） | — |
| 20 | 首页修改单次专注时长 | 番茄钟页点「单次专注：25 分钟」快捷行 → + 一次 → 确定 | 对话框值 25→30；首页快捷行更新为「单次专注：30 分钟」并弹 Toast；重启应用后仍为 30 分钟（DataStore 持久化） | `01_focus_duration_dialog.png` |
| 21 | 每日目标切换为时间目标 | 点「今日目标」卡 → 选「按专注时长」→ 预置 180 → 确定 → 再改为 120 | 目标卡显示 `0 / 180 分钟` 与「再专注 180 分钟达成目标」；改 120 后显示 `/ 120 分钟`；重开对话框正确回显「按专注时长 + 120」 | `02_goal_dialog_minutes.png` |
| 22 | 时间目标进度累计 | 将专注时长设为 1 分钟，跑完 1 个番茄 | 自动进入短休息；目标卡显示 `/ 120 分钟` 与「再专注 119 分钟达成目标」——时间目标按专注分钟真实累计（1/120）；切回「按番茄数 8」后显示 `/ 8 个` 与「再完成 7 个番茄达成目标」 | `05_home_minute_goal_progress.png`、`04_home_count_goal.png` |
| 23 | 统计明细：近 7 天柱状图 | 统计页点近 7 天柱状图「今天」柱 | 底部弹层「专注明细」：标题日期「12月7日 · 一」、汇总「专注 1 分钟 · 完成 1 个番茄」、逐条记录「未关联任务 / 14:16 – 14:17 · 1 分钟 / 已完成」、关闭按钮正常 | `stats_v120_top.png`、`stats_day_detail_sheet.png` |
| 24 | 统计明细：近 30 天热力图 | 点热力图今日格 | 弹出同一天（12月7日 · 一）的明细面板，内容与 7 天视图一致；图例「少/多」与「点击方块查看当天明细」提示正常 | `stats_v120_heatmap.png`、`stats_heatmap_detail_sheet.png` |
| 25 | 统计明细：24 小时分布 | 点 14 时柱、再点 13 时柱 | 14 时弹层「今天 14:00–15:00 / 专注 1 分钟 · 完成 1 个番茄 / 记录 14:16–14:17」；13 时弹层显示「专注 0 分钟 · 完成 0 个番茄」与空时段文案「这段时间没有专注记录」 | `stats_hour_detail_sheet.png` |
| 26 | 阶段结束兜底提醒（v1.2.0） | 计时运行中检查 AlarmManager；正常完成后检查通知与闹钟清理；root 下显式广播验证接收器 | `dumpsys alarm` 中存在 `RTC_WAKEUP` 闹钟、tag `*walarm*:com.focus.tomato.action.PHASE_ALARM`；完成后闹钟取消、无残留提醒；显式广播验证接收器发出独立高优先级通知（channel `timer_complete`、importance 4、category alarm、id 2001）；提前触发（>3 秒）时日志「阶段闹钟提前触发，跳过兜底提醒」并跳过 | `alarm_fallback_notification.png` |
| 27 | 统计明细横屏滚动 / 跨天时长显示（v1.2.1） | 注入「前一天 20:00 开始、次日 09:00 完成」的 25 分钟专注记录；打开近 7 天柱状图明细，旋转到横屏并上下滑动 | 修复前：横屏明细只显示前 3 条、底部「关闭」按钮在屏幕外且无法滚动；修复后：明细内容可上下滑动到底部，「关闭」按钮可见可点；跨天记录在「最近专注」显示「12月7日 20:00 · 25 分钟」、明细显示「12月7日 20:00 – 12月8日 09:00 · 25 分钟」，时长取真实专注时长而非墙钟跨度；release 包复测通过，无崩溃 | `stats_detail_landscape_before.png`、`stats_detail_landscape_after.png`、`stats_recent_crossday.png`、`stats_detail_crossday_portrait.png` |
| 28 | 后台阶段结束提醒（v1.2.2） | 设 1 分钟专注并开始 → 按 HOME 切后台 → 熄屏 → 等待 72 秒 → 唤醒查看通知栏；全程不复用前台页面 | 通知栏出现独立的「阶段结束」高优先级通知（渠道 `timer_complete`、id 2001、importance 4、CATEGORY_ALARM、AUTO_CANCEL），同时常驻通知切换为自动开始的短休息；`logcat` 输出 `PhaseCompletion: 阶段结束提醒已发送：phase=FOCUS task=null alert=true`；前台完成时只有应用内提醒、不额外弹系统通知 | `v122_bg_notification.png` |
| 29 | 精确闹钟权限引导（v1.2.2） | 在系统未授权「精确闹钟」时打开应用（`appops get com.focus.tomato SCHEDULE_EXACT_ALARM` 为 default）；再执行 `appops set com.focus.tomato SCHEDULE_EXACT_ALARM allow` 授权 | 未授权时番茄钟页显示「开启精确提醒」横幅、设置页「提醒」组显示「精确闹钟」行；授权后横幅消失、`logcat` 输出 `ExactAlarmPermission: 精确闹钟权限状态变化：granted=true`，当前阶段闹钟被重新调度（`dumpsys alarm` 显示新的 `RTC_WAKEUP` 条目） | v1.2.2 真机验证（屏幕录制/日志） |
| 30 | 前台/后台提醒不重复（v1.2.2） | ① 应用前台跑完 1 分钟专注（全程保持界面可见）；② 应用切后台并熄屏，等待短休息在后台结束 | ① 前台完成时只有应用内提醒，通知栏没有新的 `timer_complete` 通知（id 2001 不出现），`logcat` 输出 `PhaseAlarmReceiver: 应用在前台，跳过兜底提醒，由进程内完成流程提醒`；② 后台短休息结束仍会发出独立通知（同一渠道、id 2001，内容为「休息结束」），证明按结束时刻去重不会吞掉下一阶段提醒 | `v122_foreground_no_notification.png`、`v122_break_notification.png` |
| 31 | 数据导出（v1.2.3） | 设置 → 数据 → 点「导出数据」→ 系统文件选择器（默认 Downloads，文件名 `focus-tomato-backup-YYYYMMDD-HHmm.json`）→ 点 SAVE | 提示「数据已导出」；`/sdcard/Download/` 下生成 JSON（本次示例 4,779 字节）；内容包含 `app=focus_tomato`、`schemaVersion=1`、`appVersion=1.2.3`、`exportedAt`、完整 `settings`（聚焦/休息时长、目标、提示音、主题等）、`tasks` 与 `sessions`（本次 17 条，含 id/phase/startedAt/endedAt/durationMs/plannedMs/completed 等，原 id 保留） | `v123_settings_data.png` |
| 32 | 数据导入恢复（模拟换机/回退，v1.2.3） | 卸载应用（模拟回退/换机后空数据）→ 重新安装 v1.2.3 → 设置 → 数据 → 点「导入数据」→ 选择备份 JSON → 确认「导入并覆盖数据？」→ 点「导入」 | 提示「数据已导入」；设置恢复（单次专注 1 分钟）、今日目标恢复（再完成 3 个番茄 = 5/8）、统计页恢复（5 番茄 / 29 专注分钟 / 0 完成任务 / 连续 2 天 / 累计 83 分钟 / 日均 20 分钟 / 近 7 天 9 个番茄）、任务列表与备份一致（示例为空）；导入前确认弹层有「会覆盖本机数据、建议先导出」提示 | `v123_import_confirm.png`、`v123_restored_stats.png` |
| 33 | 非法备份文件容错（v1.2.3） | ① 选择内容损坏的 JSON；② 选择其他应用的 JSON（`app` 字段不匹配）；③ 选择合法备份后点「取消」 | ①② 均提示「导入失败：文件无效或不是本应用的备份」，本机数据保持 5/8 不变、无崩溃；③ 取消后不修改任何数据；确认导入是唯一写入入口（先解析校验、后事务写入） | v1.2.3 界面/日志验证 |
| 34 | 后台阶段结束提醒回归（v1.2.3） | 设 1 分钟专注 → 开始 → HOME → 熄屏 → 等待 75 秒 → 唤醒查看通知栏 | 通知栏出现独立高优先级通知（id 2001、channel `timer_complete`、importance 4、CATEGORY_ALARM、AUTO_CANCEL），常驻通知切换为自动开始的短休息；`logcat` 输出 `PhaseCompletion: 阶段结束提醒已发送：phase=FOCUS task=null alert=true`；v1.2.3 未改动提醒逻辑，回归通过 | `v122_bg_notification.png`（回归复用） |
| 35 | 手动添加专注记录：打开表单并保存默认记录（v1.2.4） | 统计页点右下角「手动添加」FAB → 表单默认值（日期 今天 · 12月23日、开始时间 13:25、时长 1 分钟、关联任务「不关联任务」、摘要「将记录：12月23日 13:25 – 13:26 · 1 分钟」）→ 直接点「保存记录」 | 弹出 snackbar「已添加专注记录」；统计页更新为 今日 1 番茄 / 1 专注分钟 / 0 完成任务、连续 1 天、累计专注 84 分钟、日均 16 分钟、近 7 天 1 个番茄；最近专注新增「未关联任务 / 13:25 · 1 分钟 / 手动添加」；数据库 sessions 新增 `id=22, task_title=NULL, task_id=NULL, phase=FOCUS, 13:25:00→13:26:00, duration_ms=60000, planned_ms=0, completed=1` | `v124_manual_sheet.png`、`v124_manual_saved.png` |
| 36 | 手动添加：字段校验与选择器（v1.2.4） | 表单时长行点开步进对话框，点预设 25 → 确定（此时默认开始时间 13:28，当前 13:28 之后）；再点日期行查看日期选择器；选 22 日；点开始时间行用 ± 把 13:28 调到 21:20 | 时长改 25 分钟后摘要「今天 13:28 – 13:53 · 25 分钟」并出现红字「结束时间不能晚于当前时间，请调整开始时间或时长」，保存按钮变淡禁用；日期选择器中 24–31 日置灰不可选；选昨天后日期显示「昨天 · 12月22日」，错误消失、按钮恢复；开始时间调到 21:20 后摘要「12月22日 21:20 – 21:45 · 25 分钟」；关联任务弹窗含「不关联任务」与「Focus QA Task 0 / 1」 | `v124_manual_validation.png`、`v124_manual_task_picker.png` |
| 37 | 手动添加：指定日期/时间/关联任务并保存（v1.2.4） | 上一步表单中关联任务选「Focus QA Task」→ 点「保存记录」；返回统计页顶部；任务页；点近 7 天柱「二」查看明细 | 保存成功：`id=23, task_title='Focus QA Task', task_id=1, FOCUS, 2026-12-22 21:20→21:45, duration_ms=1500000, planned_ms=0, completed=1`；任务进度由 0 / 1 变为 **1 / 1**（仍为待办，不自动标记完成），任务页显示「1 个进行中」；统计页 今日 1 / 1 / 0、连续 2 天、累计专注 109 分钟、日均 18 分钟、近 7 天 2 个番茄、近 30 天 12 个番茄；7 日柱「二」明细显示「专注明细 / 12月22日 · 二 / 专注 25 分钟 · 完成 1 个番茄 / Focus QA Task / 21:20 – 21:45 · 25 分钟 / 手动添加」 | `v124_manual_task_picker.png`、`v124_stats_top.png`、`v124_task_progress.png`、`v124_detail_manual.png` |
| 38 | 手动添加：取消/返回不写入（v1.2.4） | 统计页再次点「手动添加」打开表单 → 直接按系统返回键关闭 → 查数据库 | 表单关闭回到统计页；sessions 仍为 20 条，其中 `planned_ms=0` 的手动记录仍为 2 条——取消/返回不产生任何写入 | v1.2.4 数据库验证 |
| 39 | 手动记录随 JSON 备份导出/导入 + 未关联任务标题修复（v1.2.4） | ① 设置 → 数据 → 导出数据，检查 5,773 字节 JSON；② 卸载应用并重装（模拟换机/回退空数据）：统计页为空态但「手动添加」FAB 仍显示，点开表单后返回；③ 设置 → 导入数据 → 选备份 → 确认「导入并覆盖数据？」→ 导入；④ 查统计页、近期列表、任务页与数据库 | ① JSON 含 `app=focus_tomato`、`schemaVersion=1`、`appVersion=1.2.4`、tasks=1、sessions=20；两条手动记录 `plannedMs=0`、`completed=true`，其中一条 `taskTitle=null, taskId=null`、一条 `taskTitle="Focus QA Task", taskId=1`；任务 `completedPomodoros=1, isDone=false`；② 重装后空态 + FAB 正常；③ 导入后恢复：单次专注 1 分钟、今日 1 / 1 / 0、连续 2 天、累计 109 分钟、日均 18 分钟、近 7 天 2 个、近 30 天 12 个；任务页 Focus QA Task **1 / 1**；近期列表两条手动记录带「手动添加」徽章，未关联任务显示为「未关联任务」；④ 数据库 `sessions.task_title` 恢复为 SQL NULL（非字面量 "null"）——修复了 v1.2.3 的 `JSONObject.optString` 把 JSON null 读成字符串 `"null"` 的缺陷；界面同时对旧版本导入遗留的字面量 `"null"` 兜底显示为「未关联任务」 | `v124_import_restored_stats.png`、`v124_import_recent.png`、`v124_empty_state_fab.png`、`v124_import_confirm.png` |

| 40 | 手动记录：编辑入口与回填（v1.2.5） | 统计 → 滚到「最近专注」，查看提示与编辑图标；点「Focus QA Task / 21:20 · 25 分钟 / 手动添加」行 | 「最近专注」标题下显示「点击带「手动添加」徽章的记录可编辑或删除」；手动记录行尾带编辑图标（内容描述「编辑或删除这条手动记录」）；点击后弹出「编辑专注记录」表单，副标题「仅手动添加的记录可编辑或删除；保存后统计与任务番茄数会同步更新」，四字段预填当前值（昨天 · 12月22日 / 21:20 / 25 分钟 / Focus QA Task），摘要「修改为：12月22日 21:20 – 21:45 · 25 分钟」，底部有「保存修改」与「删除这条记录」 | `v125_recent_list_edit_hint.png`、`v125_edit_sheet.png` |
| 41 | 手动记录：修改时长并保存（v1.2.5） | 编辑表单点「专注时长」→ 预设 45 → 确定 → 点「保存修改」；回到统计页顶部查数据库 | 摘要变为「修改为：12月22日 21:20 – 22:05 · 45 分钟」；保存后 snackbar「已更新专注记录」；最近专注该行变为「Focus QA Task / 21:20 · 45 分钟 / 手动添加」；数据库 `id=23, duration_ms=2700000, ended_at=1797977100000, planned_ms=0, task_id=1`；任务进度仍 1 / 1；统计页 今日 1 / 1 / 0、连续 2 天、近 7 天 2 个、近 30 天 12 个不变，累计专注 109 → **129 分钟**、日均 18 → **21 分钟** | `v125_edited_saved.png` |
| 42 | 手动记录：明细内编辑并解除任务关联（v1.2.5） | 统计页点近 7 天柱「二」→ 明细中查看手动记录并点按 → 关联任务改为「不关联任务」→ 保存修改 | 明细显示「专注 45 分钟 · 完成 1 个番茄 / Focus QA Task / 21:20 – 22:05 · 45 分钟 / 手动添加」与编辑图标、编辑提示；点按手动记录后明细关闭并打开预填的编辑表单；保存后 snackbar + 明细**自动重新打开**，显示「未关联任务 / 21:20 – 22:05 · 45 分钟 / 手动添加」；数据库该行 `task_id=NULL、task_title=NULL、duration_ms=2700000、planned_ms=0`；任务页 Focus QA Task 由 1 / 1 变为 **0 / 1**（已完成番茄数 1 → 0） | `v125_detail_reopened_after_edit.png` |
| 43 | 手动记录：自动计时记录不可编辑（v1.2.5） | 在「最近专注」逐个点按自动记录（如「未关联任务 / 12:31 · 5 分钟 / 已完成」） | 自动记录带「已完成 / 未完成」徽章、没有编辑图标；点按无任何弹层或跳转，界面与数据不变；只有带「手动添加」徽章的记录才能进入编辑 / 删除表单 | v1.2.5 界面验证（同 `v125_recent_list_edit_hint.png`） |
| 44 | 手动记录：重新关联与跨任务转移（v1.2.5） | ① 把该记录（45 分钟）关联任务改回 Focus QA Task 并保存；② 任务页新建 Second Task；③ 把记录关联任务由 Focus QA Task 改为 Second Task 并保存；查数据库与任务页 | ① Focus QA Task 回到 **1 / 1**，数据库 `task_id=1, completed_pomodoros=1`；② 新任务 Second Task 0 / 1；③ 列表该行标题变为 Second Task，明细同步；数据库 `task_id=2, task_title='Second Task'`，Focus QA Task 已完成 1 → **0**、Second Task 0 → **1**；任务页 Second Task **1 / 1**、Focus QA Task **0 / 1**、2 个进行中 | `v125_transfer_task_counts.png` |
| 45 | 手动记录：删除二次确认、取消与确认（v1.2.5） | 点开手动记录 → 点「删除这条记录」→ 在确认弹窗点「取消」；再次删除并点「删除」；返回统计页顶部与昨日明细 | 确认弹窗标题「删除这条专注记录？」、正文「删除后，今日概览、连续天数与关联任务的番茄数会同步更新，且无法撤销。」、按钮「取消 / 删除」；点「取消」后回到编辑表单，数据库仍 20 条（手动 2 条）、该记录与任务计数不变；确认删除后 snackbar「已删除专注记录」，表单关闭，列表只剩「未关联任务 / 13:25 · 1 分钟 / 手动添加」，共 12 个番茄；数据库 19 条（手动 1 条）、`id=23` 已不存在，Second Task 已完成 1 → **0**；统计页 连续 2 → **1 天**、累计 129 → **84 分钟**、日均 21 → **16 分钟**、近 7 天 2 → **1 个**、近 30 天 12 → **11 个**，今日 1 / 1 / 0 不变；点近 7 天柱「二」明细显示「专注 0 分钟 · 完成 0 个番茄 / 这段时间没有专注记录」 | `v125_delete_confirm.png`、`v125_stats_after_delete.png` |
| 46 | 手动记录：编辑 / 删除后的导出导入往返（v1.2.5） | ① 把记录改为 45 分钟并关联 Focus QA Task 后导出数据，检查 JSON；② 删除该记录（再于转移后删除一次）；③ 设置 → 导入数据 → 选择 `focus-tomato-backup-20261223-1410.json` → 确认导入；查数据库、统计页、任务页 | ① 导出文件 5,773 字节，`app=focus_tomato`、`schemaVersion=1`、`appVersion=1.2.5`、tasks=1、sessions=20；手动记录 `id=23`：`taskId=1, taskTitle="Focus QA Task", startedAt=1797974400000, endedAt=1797977100000, durationMs=2700000, plannedMs=0, completed=true`；任务 `completedPomodoros=1, isDone=false`；② 删除后数据库 19 条（手动 1 条）、两个任务已完成数均为 0；③ 导入提示「数据已导入」，数据库恢复 20 条（手动 2 条）、`id=23` 恢复为 `task_id=1, task_title='Focus QA Task', duration_ms=2700000, planned_ms=0`，任务 Focus QA Task 恢复 1 / 1（第二个任务 Second Task 被备份整体覆盖后不存在）；统计页恢复 今日 1 / 1 / 0、连续 2 天、累计专注 129 分钟、日均 21 分钟、近 7 天 2 个、近 30 天 12 个 | `v125_import_restored.png`、`v125_import_restored_stats.png` |

| 47 | 统计页顶部主卡与整体视觉（v1.2.6） | 在 v1.2.5 的数据基础上升级安装 v1.2.6 release（保留 20 条记录 / 2 条手动）→ 打开「统计」tab | 页头为「统计」+「每一份专注都有迹可循」+ 右上角带火焰图标的「连续 2 天」浅橙胶囊；顶部主卡为珊瑚橙→暖杏渐变，装饰圆与圆环清晰、白字对比度正常：左上沙漏图标块 +「总专注时长」+ 右侧「全部时间」胶囊，中间大号白字「2 小时 9 分钟」，下方「累计 129 分钟 · 13 个番茄 · 6 天有专注」；页面背景顶部有暖橙光晕、底部有暖金光晕；底部悬浮导航中选中的「统计」整项为浅色胶囊 + 橙色图标与文字，其余标签中性色 | `v126_stats_top.png` |
| 48 | 今日概览三色指标块（v1.2.6） | 同屏查看「今日概览」卡片 | 标题左侧日历图标色块，右上角显示「12月23日 · 三」；三块等宽彩色指标：番茄数 **1**（暖橙底 + 番茄计时图标）、专注分钟 **1**（琥珀黄底 + 时钟图标）、完成任务 **0**（薄荷绿底 + 对勾图标）；卡片底部左「日均 21 分钟」、右「最佳连续 2 天」；不再在卡片内重复连续徽章或「累计专注」文字 | `v126_stats_top.png` |
| 49 | 图表卡片升级：近 7 天 / 近 30 天 / 24 小时（v1.2.6） | 上滑查看近 7 天与近 30 天，再查看 24 小时分布 | 近 7 天：柱状图图标色块 + 标题 +「2 个番茄」胶囊；副标题「每天专注的分钟数」；7 根柱顶分别显示 0、0、0、0、0、45、1，今天「1」为橙色、星期「三」橙色加粗，45 与 1 柱为橙红渐变填充，其余为浅色轨道 + 底部小圆点；下方周一至周日标签与「点击柱子查看当天专注明细」提示。近 30 天：琥珀日历图标块 +「12 个番茄」胶囊 +「颜色越深，专注越多」；30 个圆角方格 3 行 × 10 列，今天（右下角）带橙色描边，图例「少 ●●●●● 多」与「30 天前 — 今天」正常。24 小时：绿色时钟图标块 +「峰值 13:00」胶囊 + 副标题 + 24 根小柱，底部有「累计 13 个番茄」 | `v126_stats_charts.png` |
| 50 | 最近专注列表与手动记录入口（v1.2.6） | 继续上滑到「最近专注」 | 标题左侧时钟图标色块；手动记录两条——「未关联任务 / 13:25 · 1 分钟 / 手动添加」与「Focus QA Task / 21:20 · 45 分钟 / 手动添加」：左侧为暖橙底计时图标圆角方形，右侧「手动添加」徽章 + 铅笔编辑图标（内容描述「编辑或删除这条手动记录」）；下方提示「点击带「手动添加」徽章的记录可编辑或删除」完整显示，不再被右下角 FAB 遮挡（已预留右侧间距）；自动记录为绿色底咖啡杯图标 +「已完成」徽章，没有铅笔图标、不可点按；右下角「＋ 手动添加」FAB 与底栏显示正常 | `v126_stats_recent.png` |
| 51 | 统计页交互回归 + 主卡随增删实时刷新（v1.2.6） | ① 点近 7 天柱「二」；② 在明细中点手动记录；③ 点 FAB 手动添加默认 1 分钟记录；④ 在新记录上编辑并删除 | ① 明细弹层正常打开：「专注明细 / 12月22日 · 二 / 专注 45 分钟 · 完成 1 个番茄 / Focus QA Task / 21:20 – 22:05 · 45 分钟 / 手动添加 / 关闭」；② 打开预填的「编辑专注记录」表单（21:20、45 分钟、Focus QA Task）；③ 保存 1 分钟记录后 snackbar「已添加专注记录」，主卡立即变为「2 小时 10 分钟」与「累计 130 分钟 · 14 个番茄 · 6 天有专注」；④ 编辑表单点「删除这条记录」→ 确认删除 → snackbar「已删除专注记录」后，主卡立即回到「2 小时 9 分钟」与「累计 129 分钟 · 13 个番茄 · 6 天有专注」 | `v126_detail_sheet.png`、`v126_after_add.png` |
| 52 | 深色模式下的新统计页（v1.2.6） | `adb shell cmd uimode night yes` 后重新打开统计页、上滑查看图表与列表；随后 `night no` 恢复 | 深色背景为深棕并带暖色光晕；主卡仍为暖橙渐变 + 白字；三色指标块以深色容器（深橙 / 深琥珀 / 深绿）配亮色数字；卡片为深色表面 + 细描边；柱状图轨道、渐变柱、热力色阶、徽章与底部导航胶囊在深色下层次清晰，无文字不可读或布局破损 | `v126_stats_dark_top.png`、`v126_stats_dark_charts.png` |
| 53 | 空态、旧备份导入恢复与跨页回归（v1.2.6） | `pm clear com.focus.tomato` 后启动 → 统计 tab；设置 → 数据 → 导入 `focus-tomato-backup-20261223-1410.json`；查看统计 / 任务 / 番茄钟页；检查 crash 缓冲 | 空态：顶部仍显示主卡「总专注时长 / 全部时间 / 0 分钟 / 完成第一个番茄，开始积累你的总专注时长」，下方空状态卡「还没有专注记录…开始第一个番茄」，右下「手动添加」FAB 仍在；设置页「关于」显示「版本 1.2.6 · 数据仅存本机」；导入提示「数据已导入」后主卡恢复「2 小时 9 分钟」「累计 129 分钟 · 13 个番茄 · 6 天有专注」，今日 1 / 1 / 0、连续 2 天、近 7 天 2 个、近 30 天 12 个均与 v1.2.5 一致；任务页 Focus QA Task 1 / 1；番茄钟页显示「01:00」「单次专注：1 分钟」，新光晕背景与胶囊底栏正常；`adb logcat -b crash -d` 无本应用记录 | `v126_stats_empty.png`、`v126_timer_nav.png` |

结果：**API 35 上 53 / 53 场景通过**（v1.0.0 基线 19 项 + v1.1.0 首页快捷设置 3 项 + v1.2.0 统计明细 3 项与兜底提醒 1 项 + v1.2.1 横屏明细滚动与跨天时长 1 项 + v1.2.2 后台提醒 2 项与精确闹钟引导 1 项 + v1.2.3 数据导出/导入/非法备份容错 3 项与提醒回归 1 项 + v1.2.4 手动补记 5 项 + v1.2.5 手动记录编辑 / 删除 7 项 + v1.2.6 统计页 UI 升级 7 项），另在 **API 26** 上完成 5 项兼容性冒烟（见下节）。未发现崩溃、ANR、明显布局破损或数据不一致。

### 3.1 API 26（Android 8.0）兼容性冒烟

| # | 场景 | 结果 | 截图 |
| --- | --- | --- | --- |
| 1 | 安装 release APK | `adb install` Success；`aapt2` 元数据 minSdk 26 正常 | — |
| 2 | 冷启动与首屏渲染 | 正常渲染浅色主题首页（无通知权限引导条，符合 API<33 预期），无崩溃 | `19_api26_launch.png` |
| 3 | 计时与前台服务 | 开始专注后 `TimerService isForeground=true foregroundId=1001`，通知渠道 `timer_ongoing`、3 个动作、`ic_notification` 图标均正常 | `21_api26_running.png` |
| 4 | 统计页与时间格式化 | 注入一条 1 分钟专注记录后打开统计页：今日 1 番茄 / 1 专注分钟、「最近专注」正确显示 `API26 smoke · 08:44 · 1 分钟 · 已完成`（验证 `java.time` 兼容路径无崩溃） | `20_api26_stats.png` |
| 5 | 崩溃检查 | `adb logcat -b crash` 无本应用崩溃记录 | — |

> 说明：API 26 验证过程中发现并修复了一个真实兼容性缺陷——`ContextUtils.formatTimeLabel` 原用 `LocalTime.ofInstant`（API 31+），在 Android 8.0 上会 `NoSuchMethodError`；已改为 `Instant.atZone(zone).toLocalTime()` 并在 API 26 模拟器上实测通过。

## 4. 已实现的用户可见能力（验收覆盖范围）

- 计时：专注 / 短休息 / 长休息三阶段，25/5/15 分钟默认可调，长休息周期默认 4 个番茄，自动开始休息开关，开始/暂停/继续/跳过/停止/重置，环形进度 + 大字倒计时 + 周期圆点。
- 任务：新建/编辑/预估番茄数/备注/完成/恢复/删除/设为当前任务，番茄数与任务绑定计数，未完成在前已完成在后的排序。
- 统计：今日概览、近 7 天柱状图、近 30 天热力图、24 小时分布、最近记录、连续天数与最佳连续、累计与日均。
- 设置：时长/周期/每日目标步进对话框（含预设）、提示音 4 选 + 试听、振动、屏幕常亮、自动开始开关、主题三态、动态取色（Android 12+）、清空统计数据、关于/版本/隐私说明。
- 首页快捷设置（v1.1.0）：番茄钟页可直接修改单次专注时长（1–180 分钟、步长 5、预设 15/25/45/60），点「今日目标」卡可在「按番茄数（1–48）」与「按专注时长（15–600 分钟）」两种目标间切换；时间目标按当日已完成专注的分钟数累计进度，设置页与首页共用同一目标对话框，改完立即保存。
- 统计明细（v1.2.0）：近 7 天柱状图、近 30 天热力图、24 小时分布三类图表均可点击，弹出底部明细面板，展示该日/该时段的专注分钟、番茄数以及逐条专注记录（起止时间、时长、关联任务、完成状态）；无记录时给出明确空时段文案。
- 统计明细横屏适配与跨天时长（v1.2.1）：明细底部弹层面板内容整体可滚动，横屏等窄高度场景下也能滑到底部并点击「关闭」（设置页提示音选择弹层同步加了滚动容器）；「最近专注」与明细中的时长统一取真实专注时长 `durationMs`（不含中途暂停），跨天完成时起始/结束时间显示为「M月d日 HH:mm」完整格式。
- 阶段结束兜底提醒（v1.2.0）：计时运行中由 `AlarmManager` 登记到点闹钟（精确闹钟不可用时回退非精确），即使应用进程被系统回收或冻结，也会通过独立的高优先级通知渠道 `timer_complete` 发出阶段结束提醒；进程内正常完成时取消闹钟并对「完成处理」与「兜底提醒」分别做已发生标记去重；接收器还会跳过已取消或提前超过 3 秒触发的残留广播。
- 后台阶段结束通知（v1.2.2）：进程存活但界面在后台时，阶段自然完成也会通过同一高优先级渠道发出独立通知（id 2001），前台完成则只播放应用内提醒；应用内提醒与系统通知按「阶段结束时刻」对每个阶段分别去重，专注结束后的短休息结束仍会再次提醒。
- 前台提醒保护（v1.2.2）：精确闹钟可能与进程内 tick 同时到达，`PhaseAlarmReceiver` 检测到应用在前台时会跳过系统通知，由进程内流程播放应用内提醒，避免前台用户同时收到通知与应用内声音。
- 精确闹钟引导（v1.2.2）：`SCHEDULE_EXACT_ALARM` 未授权时，番茄钟页显示「开启精确提醒」横幅、设置页「提醒」组显示「精确闹钟」行，点击可跳转系统授权页；授权后 App 通过权限变更广播与 `MainActivity.onResume` 自动重新调度当前阶段闹钟，并在日志中记录授权状态。
- 后台：specialUse 前台服务 + 低优先级常驻通知 + 通知内 暂停/继续/跳过/停止 + PARTIAL_WAKE_LOCK + 快照恢复；划掉最近任务/进程被杀后计时连续、数据不丢。
- 深色模式、动态取色、无障碍内容描述（关键图标均有 contentDescription）、字符串全部资源化（无硬编码中文，`strings_ui.xml` / `strings_notify.xml`）。

- 数据备份与迁移（v1.2.3）：设置 → 数据提供「导出数据 / 导入数据」。导出把全部任务、全部专注记录与设置写成带版本号的 JSON（`schemaVersion=1`，通过系统文件选择器保存，无需存储权限）；导入先校验应用标识与格式版本，再在 SQLite 事务内整体替换任务与会话（保留原始 id，任务与历史记录的关联、任务番茄计数、统计口径均可完整复现），随后写回设置并刷新界面；非法/损坏/其他应用的文件会安全失败且不改动原数据。
- 手动添加专注记录（v1.2.4）：统计页右下角「手动添加」FAB（空数据时同样显示）打开底部表单，可选择日期（不可选未来日期）、开始时间（± 小时/分钟步进）、专注时长（1–600 分钟，预设 15/25/45/60/90）、可选关联任务（不关联任务或当前未完成任务）。结束时间晚于当前时间时即时提示「结束时间不能晚于当前时间，请调整开始时间或时长」并禁用保存；保存后写入一条 `phase=FOCUS`、`completed=true`、`plannedMs=0`、`durationMs=时长×60000` 的会话（不新增表/列，数据库版本不变），计入今日概览、连续天数、7 天/30 天图表、24 小时分布与累计/日均数据；关联任务时该任务已完成番茄数 +1（不会自动标记任务完成）；最近专注与明细弹层中显示「手动添加」徽章；记录可随 JSON 备份导出/导入。
- 导入标题修复（v1.2.4）：`BackupManager` 解析可空字符串（`taskTitle`、`note`、`soundId` 等）时改用「缺失/JSON null/空串 → null」的辅助函数，避免 Android `org.json` 的 `optString` 把 JSON null 变成字面量 `"null"`；v1.2.3 导出后导入的「未关联任务」记录不再显示为 `null`。界面同时对旧版导入已写入数据库的字面量 `"null"` 标题按「未关联任务」展示。
- 手动记录编辑与删除（v1.2.5）：统计页「最近专注」与图表明细中，带「手动添加」徽章的记录（`FocusSession.isManual`，即 `phase=FOCUS && plannedMs<=0`）可点按打开「编辑专注记录」表单；日期、开始时间、专注时长（1–600 分钟）与可选关联任务全部预填当前值，校验沿用添加表单（不可为未来日期、结束不得晚于当前时刻、时长 1–600 分钟），保存写回原 `id` 并保持 `plannedMs=0、completed=true`。表单底部「删除这条记录」经 `ConfirmDialog` 二次确认后按 `id` 删除会话。编辑与删除只作用于手动记录：`SessionRepository.updateManual / deleteManual` 的 SQL 条件同时限定 `id`、`plannedMs<=0` 且 `phase='FOCUS'`，成功后立即 `publish` 刷新最近专注、统计与今日目标；`StatsViewModel.submitManualEdit / deleteManualRecord` 在任务关联变化时回退 / 转移任务的已完成番茄数（旧任务 −1、新任务 +1；删除时关联任务 −1；`incrementCompletedPomodoros` 用 `MAX(0, …)` 防负）。从明细进入编辑时先收起明细，保存 / 删除完成或取消后自动回到该明细；提示文案「已更新专注记录 / 已删除专注记录」，失败时「更新失败，请重试 / 删除失败，请重试」。数据库版本与备份格式不变。
- 数据安全守卫（v1.2.5）：非手动记录即使被传入 `updateManual / deleteManual` 也会被规则层与 SQL 条件双重拒绝（无效 id 或自动计时记录返回 false，不写库）；编辑后的 `taskId` 若在任务表中不存在则按未关联任务写入（与 `insert` 一致）。
- 统计页 UI 升级与总专注时长主卡（v1.2.6）：统计页最上方新增渐变色「总专注时长」主卡，把 `StatsSummary.totalFocusMinutes` 经纯函数 `FocusDurationFormat.split` 拆成小时与分钟展示（如 129 分钟 → 「2 小时 9 分钟」；不足 1 小时显示「N 分钟」，整小时显示「N 小时」，0 显示「0 分钟」并给出引导语），副文案为「累计 N 分钟 · N 个番茄 · N 天有专注」；页头连续徽章带火焰图标；今日概览改为日历图标 + 日期 + 三色指标块（番茄数 / 专注分钟 / 完成任务）+ 底部「日均 N 分钟」「最佳连续 N 天」；近 7 天、近 30 天、24 小时分布统一为「图标色块 + 标题 + 右侧胶囊徽章」的卡片头部；近 7 天改为 Compose 柱状图（柱顶分钟数、今天高亮、0 值小圆点、整列可点）；近 30 天今天格描边、徽章简化为「N 个番茄」；24 小时徽章改为「峰值 HH:00」或「今日暂无专注」；最近专注采用圆角方形图标色块并保留手动记录的铅笔编辑入口与提示文案。
- 视觉系统（v1.2.6）：`FocusTomatoColors` 新增 `heroGradientStart/Mid/End`、`onHero`、`amber`、`amberContainer`、`ambientGlowWarm/Gold` 等语义色（浅色与深色各一套）；共享 `FocusScreenBackground` 改用 `drawBehind` 绘制渐变底 + 右上暖橙、左下暖金两层径向光晕（统计 / 番茄钟 / 任务 / 设置四页共用）；底部导航 `FocusNavItem` 的选中态改为整项浅色胶囊 + 主色图标文字。新增 `domain/FocusDurationFormat.kt` 与 `FocusDurationFormatTest`（8 例：0 分钟、不足 1 小时、整小时、小时+分钟、差 1 分钟进位、Int.MAX_VALUE 不溢出、负数按 0、0..100000 全部往返一致）。统计口径、ViewModel 交互逻辑、数据库（仍为 `DB_VERSION=1`）与备份格式均未改动。

## 5. 未覆盖 / 待真机复核项

| 项 | 说明 |
| --- | --- |
| 音频输出 | 无头模拟器未启用音频（`-no-audio`），提示音播放代码路径未报错但**未听感验证**；4 个 WAV 已做规格与波形自检（44.1kHz/16bit/mono、峰值 -3.1 dBFS、首尾淡出、无爆音）。 |
| 振动 | 模拟器无振动马达，代码路径已编译并尊重设置，真机需复核节奏。 |
| 锁屏/息屏长时挂机 | 已用 force-stop 验证快照恢复；建议真机做一次「锁屏 30 分钟 → 解锁」与「低电量模式」冒烟。 |
| 厂商 ROM 后台限制 | 小米/华为等需真机确认 FGS 与自启动白名单表现（Android 12+ 后台启动 FGS 受限时应用已 catch 降级，计时仍准确）。 |
| API 27–34 | 最低支持 API 26，本次已在 **API 26** 与 **API 35** 两端做运行时验收；中间版本分支（通知渠道、动态取色 API31+、FGS type API34+）为代码级保护，未逐版本实机验证。 |
| 阶段结束提醒（真机复核） | v1.2.2 已在模拟器验证「进程存活、应用在后台」场景会发出独立高优先级通知；但模拟器上前台服务会被系统自动重启，仍难以稳定复现「进程长期不存在」场景，建议真机在省电模式/自启动限制下复测。另：若用户在系统设置中关闭「精确闹钟」权限，应用会回退到非精确闹钟，提醒可能延迟数分钟（v1.2.2 已加首页横幅与设置项引导授权）；系统通知权限被关闭时提醒同样不可见。 |

## 6. 发布签名说明（重要）

当前环境的安全策略**禁止创建/保存 `.jks` 私钥文件**，因此无法生成正式发布密钥。为保证产物可安装，`app/build.gradle.kts` 的策略是：

1. 若项目根目录存在 `keystore.properties`（字段 `storeFile` / `storePassword` / `keyAlias` / `keyPassword`），自动使用正式 release 签名；
2. 否则回退到 Android 标准 **debug 签名**，保证 `assembleRelease` 产物可直接安装。

因此本次交付的 `dist/FocusTomato-v1.2.6.apk` 是 **debug 证书签名的 release 包**：功能与正式包一致（同样经过 R8），但**不能用于应用商店上架**。上架时只需在工程根目录放入自己的 `keystore.properties` 并重新执行 `tools\build.cmd -Task assembleRelease`，无需改代码。

## 7. 已知非阻塞问题

- `res/values/strings_notify.xml` 中 `notif_icon_desc` 当前未引用（核心模块已删除 `setContentDescription` 调用），仅 lint 提示，无运行时影响。
- `tools\build.cmd -Task lintDebug` 当前为 **0 error / 47 warning**（另有 6 条 Information：新代码 `ManualFocusSheet.kt` 中 6 处 `mutableStateOf` 可改用 `mutableLongStateOf` / `mutableIntStateOf` 的自动装箱提示，不影响功能）：未使用资源（主题/字符串中的预留资源，保留以便后续扩展）、`DiscouragedApi`（`getIdentifier` 动态找 raw 资源，属刻意设计并以 `R.raw.*` 兜底）、`ModifierParameter` 顺序、`MonochromeLauncherIcon`（v33 目录已提供 monochrome 变体，lint 只检查基线目录）等，均无运行时影响。
- 已为两处刻意行为加注释与 lint 抑制：`TimerSnapshotStore` 的快照写入使用同步 `commit()`（进程随时可能被杀，必须同步落盘，`@SuppressLint("ApplySharedPref")`）；`TimerService.updateNotification` 在通知权限被拒时 `notify()` 只会静默丢弃（`@SuppressLint("MissingPermission")`，外层仍有 try-catch）。
- 资源目录按 lint 建议将 `mipmap-anydpi-v26` 合并为 `mipmap-anydpi`（minSdk 已为 26；`mipmap-anydpi-v33` 继续提供 Android 13+ 的 monochrome 主题图标）。
- `gradle.properties` 已移除 `-Dfile.encoding=UTF-8`：项目路径含中文（`VC成果`）时该参数会触发 Gradle 已知缺陷（gradle/gradle#30304），导致测试 worker classpath 乱码、所有单测 `ClassNotFoundException`；移除后 83 个单测稳定通过。**请勿在中文路径下重新加入该参数。**
- 工程路径非 ASCII，`gradle.properties` 中保留 `android.overridePathCheck=true`（AGP 8.7 需显式放行，环境已验证 UTF-8 路径处理正确）。
- 精确闹钟能力（v1.2.0 起，v1.2.2 增加引导）：Manifest 声明 `SCHEDULE_EXACT_ALARM`（Android 12+ 特殊权限，默认未授予且用户可在系统设置中关闭），代码在无法精确调度时自动回退 `setAndAllowWhileIdle`；未申请 `USE_EXACT_ALARM`（上架政策限制），因此部分设备上提醒时间可能有分钟级偏差。v1.2.2 起未授权时首页显示「开启精确提醒」横幅、设置页「提醒」组提供「精确闹钟」入口；授权后通过 `ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED` 广播与 `MainActivity.onResume` 自动重新调度当前阶段闹钟。验证命令：`adb shell appops get com.focus.tomato SCHEDULE_EXACT_ALARM`、`adb shell appops set com.focus.tomato SCHEDULE_EXACT_ALARM allow`。
- 跨天暂停、次日继续完成的专注按**开始日期**归属统计（与「按开始时间归属」的统计口径一致），因此不会计入完成当天；v1.2.1 起明细面板与「最近专注」会显示完整跨天起止时间与真实专注时长，避免被误认为「没有统计」。
- 备份文件兼容性（v1.2.3）：备份格式带 `schemaVersion=1`，当前版本只接受该版本；未来若升级格式，会保证旧备份可导入。v1.2.2 及更早版本没有导入入口，回退到旧版后无法把备份写回，需重新升级后再导入（详见用户手册 Q13）。
- 手动补记的口径与边界（v1.2.4）：手动记录固定记为已完成的专注（`completed=true`），因此**始终计为 1 个番茄**并累加其全部时长（分钟数取整）；日期归属按所选日期（开始时间所在的本地日期）计算，24 小时分布按所选开始时间的小时归属；不参与计时器周期（`cycleIndex`）与今日目标以外的自动流程。允许补记的最早日期不限（日期选择器可选任意过去日期），时长 1–600 分钟，结束时间不得晚于保存时刻；开始时间+时长跨过午夜时仍按开始日期归属（与自动完成的跨天记录口径一致）。v1.2.5 起，手动记录可在最近专注 / 明细中点按编辑或删除：编辑保留原 `id` 并重新校验（1–600 分钟、不得为未来日期、结束不得晚于当前时刻）；删除为物理删除且不可撤销，「清空统计数据」与导入备份覆盖仍可用；关联任务随编辑 / 删除联动（旧任务 −1、新任务 +1），任务番茄计数不会小于 0。
- v1.2.3 导入备份时的标题问题（v1.2.4 已修复）：v1.2.3 的 `BackupManager.parseSessions` 用 `optString(KEY_TASK_TITLE, "")` 读取任务名，Android 的 `org.json` 会把 JSON `null` 转成字符串 `"null"`，导致导入后未关联任务的记录标题显示为 `null`。v1.2.4 已改为对 null 安全的读取方式；若此前已用 v1.2.3 导入过并产生字面量 `"null"` 标题，v1.2.4 的最近专注与明细会将其显示为「未关联任务」。旧版 v1.2.3 导出的备份仍可在 v1.2.4 中导入，无需修改文件。
- 统计页展示变化（v1.2.6）：本次只调整统计页布局与共享外观，未改动 `StatsCalculator` 口径、`StatsViewModel` 逻辑、数据库（仍为 `DB_VERSION=1`）与备份格式；「总专注时长」主卡上的「X 小时 Y 分钟」由 `FocusDurationFormat.split` 计算（负数按 0、整小时省略分钟、不足 1 小时只显示分钟），仅用于展示，原始「累计 N 分钟」仍同步显示在主卡副文案中；24 小时分布徽章文案由「最专注时段 HH:00 / 今天还没有专注记录」改为「峰值 HH:00 / 今日暂无专注」，近 7 天 / 近 30 天徽章简化为「N 个番茄」。旧版（v1.2.3–v1.2.5）导出的备份在新版导入后，主卡与各卡片数字与旧版统计一致；v1.2.6 导出的备份仍为 `schemaVersion=1`，可在旧版本中导入。截图证据见 `docs/qa/v126_*.png`。

## 8. 复现步骤

```powershell
# 构建（自动使用 D:\AndroidDev 下的 JDK17 + SDK35 + Gradle 8.11.1）
cd pomodoro-android
tools\build.cmd -Task assembleRelease

# 产物
# app\build\outputs\apk\release\app-release.apk
# dist\FocusTomato-v1.2.6.apk（本次交付副本）

# 安装
adb install -r dist\FocusTomato-v1.2.6.apk

# 单测
tools\build.cmd -Task testDebugUnitTest
```
