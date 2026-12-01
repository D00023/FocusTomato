# QA 验收报告 — 番茄专注 v1.1.0

> 本报告记录 2026-11-10 在真实 Android 运行时（模拟器）上的验收过程与证据；v1.1.0（首页快捷设置）于 2026-12-01 补充验收。
> 所有截图位于 `docs/qa/` 与 `docs/home-quick-settings/`，APK 位于 `dist/`。

## 1. 验收环境

| 项 | 值 |
| --- | --- |
| 构建主机 | Windows 10 x64，32 逻辑核 / 32 GB RAM |
| JDK | OpenJDK 17.0.2（`D:\AndroidDev\jdk17`） |
| Gradle / AGP / Kotlin | Gradle 8.11.1 / AGP 8.7.3 / Kotlin 2.1.0 |
| Android SDK | compileSdk 35，build-tools 35.0.0，platform-tools 37.0.1 |
| 运行设备 | Android Emulator（Pixel 6 规格，1080×2400，Android 15 / API 35，x86_64，google_apis） |
| 兼容性设备 | Android Emulator（1080×2400，Android 8.0 / API 26，x86_64，google_apis，3 键导航） |
| 安装包 | `dist/FocusTomato-v1.1.0.apk`（release，R8 混淆压缩，2,045,319 字节；SHA-256 `7D9BC46C5E05B7AFAC0B7DB4C508F5F4CD96B350ABCAD7D1821C0ABD6CA2F983`） |
| 签名 | APK Signature Scheme v2 校验通过；**使用 Android Debug 证书**（环境安全策略禁止生成发布密钥，详见第 6 节） |

## 2. 构建与自动化测试门禁

| 检查 | 命令 | 结果 |
| --- | --- | --- |
| 主源码编译 | `tools\build.cmd -Task compileDebugKotlin` | BUILD SUCCESSFUL，0 error |
| JVM 单元测试 | `tools\build.cmd -Task testDebugUnitTest` | BUILD SUCCESSFUL，**47 / 47 通过**（TimerEngineTest 22、StatsCalculatorTest 16、SettingsClampTest 9），0 失败 0 跳过 |
| Debug APK | `tools\build.cmd -Task assembleDebug` | BUILD SUCCESSFUL，`app-debug.apk` 18,251,265 B |
| Release APK | `tools\build.cmd -Task assembleRelease` | BUILD SUCCESSFUL，`app-release.apk` 2,045,319 B（R8 + resource shrink） |
| Lint | `tools\build.cmd -Task lintDebug` | BUILD SUCCESSFUL，**0 error / 44 warning**（未使用资源、getIdentifier 反射提示、Modifier 顺序等，均无运行时影响） |
| APK 签名校验 | `apksigner verify --print-certs` | Verifies；v2 scheme: true |
| APK 元数据 | `aapt2 dump badging` | package `com.focus.tomato`，versionCode 2 / versionName 1.1.0，minSdk 26，targetSdk 35，label「番茄专注」 |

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

结果：**API 35 上 22 / 22 场景通过**（v1.0.0 基线 19 项 + v1.1.0 首页快捷设置 3 项），另在 **API 26** 上完成 5 项兼容性冒烟（见下节）。未发现崩溃、ANR、明显布局破损或数据不一致。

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
- 后台：specialUse 前台服务 + 低优先级常驻通知 + 通知内 暂停/继续/跳过/停止 + PARTIAL_WAKE_LOCK + 快照恢复；划掉最近任务/进程被杀后计时连续、数据不丢。
- 深色模式、动态取色、无障碍内容描述（关键图标均有 contentDescription）、字符串全部资源化（无硬编码中文，`strings_ui.xml` / `strings_notify.xml`）。

## 5. 未覆盖 / 待真机复核项

| 项 | 说明 |
| --- | --- |
| 音频输出 | 无头模拟器未启用音频（`-no-audio`），提示音播放代码路径未报错但**未听感验证**；4 个 WAV 已做规格与波形自检（44.1kHz/16bit/mono、峰值 -3.1 dBFS、首尾淡出、无爆音）。 |
| 振动 | 模拟器无振动马达，代码路径已编译并尊重设置，真机需复核节奏。 |
| 锁屏/息屏长时挂机 | 已用 force-stop 验证快照恢复；建议真机做一次「锁屏 30 分钟 → 解锁」与「低电量模式」冒烟。 |
| 厂商 ROM 后台限制 | 小米/华为等需真机确认 FGS 与自启动白名单表现（Android 12+ 后台启动 FGS 受限时应用已 catch 降级，计时仍准确）。 |
| API 27–34 | 最低支持 API 26，本次已在 **API 26** 与 **API 35** 两端做运行时验收；中间版本分支（通知渠道、动态取色 API31+、FGS type API34+）为代码级保护，未逐版本实机验证。 |

## 6. 发布签名说明（重要）

当前环境的安全策略**禁止创建/保存 `.jks` 私钥文件**，因此无法生成正式发布密钥。为保证产物可安装，`app/build.gradle.kts` 的策略是：

1. 若项目根目录存在 `keystore.properties`（字段 `storeFile` / `storePassword` / `keyAlias` / `keyPassword`），自动使用正式 release 签名；
2. 否则回退到 Android 标准 **debug 签名**，保证 `assembleRelease` 产物可直接安装。

因此本次交付的 `dist/FocusTomato-v1.1.0.apk` 是 **debug 证书签名的 release 包**：功能与正式包一致（同样经过 R8），但**不能用于应用商店上架**。上架时只需在工程根目录放入自己的 `keystore.properties` 并重新执行 `tools\build.cmd -Task assembleRelease`，无需改代码。

## 7. 已知非阻塞问题

- `res/values/strings_notify.xml` 中 `notif_icon_desc` 当前未引用（核心模块已删除 `setContentDescription` 调用），仅 lint 提示，无运行时影响。
- `tools\build.cmd -Task lintDebug` 当前为 **0 error / 44 warning**：未使用资源（主题/字符串中的预留资源，保留以便后续扩展）、`DiscouragedApi`（`getIdentifier` 动态找 raw 资源，属刻意设计并以 `R.raw.*` 兜底）、`ModifierParameter` 顺序、`MonochromeLauncherIcon`（v33 目录已提供 monochrome 变体，lint 只检查基线目录）等，均无运行时影响。
- 已为两处刻意行为加注释与 lint 抑制：`TimerSnapshotStore` 的快照写入使用同步 `commit()`（进程随时可能被杀，必须同步落盘，`@SuppressLint("ApplySharedPref")`）；`TimerService.updateNotification` 在通知权限被拒时 `notify()` 只会静默丢弃（`@SuppressLint("MissingPermission")`，外层仍有 try-catch）。
- 资源目录按 lint 建议将 `mipmap-anydpi-v26` 合并为 `mipmap-anydpi`（minSdk 已为 26；`mipmap-anydpi-v33` 继续提供 Android 13+ 的 monochrome 主题图标）。
- `gradle.properties` 已移除 `-Dfile.encoding=UTF-8`：项目路径含中文（`VC成果`）时该参数会触发 Gradle 已知缺陷（gradle/gradle#30304），导致测试 worker classpath 乱码、所有单测 `ClassNotFoundException`；移除后 47 个单测稳定通过。**请勿在中文路径下重新加入该参数。**
- 工程路径非 ASCII，`gradle.properties` 中保留 `android.overridePathCheck=true`（AGP 8.7 需显式放行，环境已验证 UTF-8 路径处理正确）。

## 8. 复现步骤

```powershell
# 构建（自动使用 D:\AndroidDev 下的 JDK17 + SDK35 + Gradle 8.11.1）
cd pomodoro-android
tools\build.cmd -Task assembleRelease

# 产物
# app\build\outputs\apk\release\app-release.apk
# dist\FocusTomato-v1.1.0.apk（本次交付副本）

# 安装
adb install -r dist\FocusTomato-v1.1.0.apk

# 单测
tools\build.cmd -Task testDebugUnitTest
```