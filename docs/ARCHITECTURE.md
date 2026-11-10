# 番茄专注 FocusTomato — 团队架构与协作约定

> 本文件是全体成员的共同契约。开始写代码前必读；如有需要修改契约，先联系 Lead，禁止单方面修改。

## 1. 项目概况

- 产品：一款成熟、可上架的安卓番茄钟 App，中文界面，最终交付签名 APK。
- 工程根目录：`C:\Users\34125\Desktop\subjects\VC成果\DSH\pomodoro-android`
- 包名 / applicationId：`com.focus.tomato`；App 名称：番茄专注（FocusTomato）
- minSdk 26（Android 8.0），targetSdk 35（Android 15），compileSdk 35，versionName 1.0.0
- 技术栈：Kotlin 2.1.0 + Jetpack Compose（Material 3）+ Navigation Compose + SQLite（SQLiteOpenHelper，无 Room/KSP）+ DataStore Preferences + 协程/Flow。无 Hilt，手写 `AppContainer`。
- 构建：Gradle 8.11.1 + AGP 8.7.3 + JDK 17。**统一通过 `tools/build.ps1` 构建（内含跨进程互斥锁，串行执行）**，禁止直接调用 gradle，避免并发构建互相破坏。

## 2. 目录与归属

```
app/src/main/java/com/focus/tomato/
├── TomatoApp.kt            # Lead：Application，持有 AppContainer
├── MainActivity.kt         # Lead：入口 Activity，调用 ui.FocusTomatoApp(container)
├── AppContainer.kt         # Lead：手写依赖容器（构造器签名=集成契约）
├── domain/
│   ├── model/Models.kt     # Lead：所有共享数据模型（不要改）
│   ├── repository/Repositories.kt  # Lead：仓库接口（不要改）
│   └── Timer.kt            # Lead：计时器接口（不要改）
├── data/                   # OWNER=android-data
├── core/                   # OWNER=android-core
└── ui/                     # OWNER=android-ui

app/src/main/res/
├── values/strings.xml          # Lead：仅 app_name
├── values/brand_colors.xml     # OWNER=brand-assets
├── values/themes.xml           # Lead
├── values-v31/themes.xml       # Lead
├── values/strings_ui.xml       # OWNER=android-ui（字符串名不得以 notif_ 开头）
├── values/strings_notify.xml   # OWNER=android-core（所有字符串以 notif_ 开头）
├── drawable/ic_launcher_*.xml  # OWNER=brand-assets
├── drawable/ic_notification.xml# OWNER=android-core
├── drawable/ui_*.xml           # OWNER=android-ui（自绘矢量图标用 ui_ 前缀）
├── mipmap-anydpi-v26/**        # OWNER=brand-assets
├── mipmap-anydpi-v33/**        # OWNER=brand-assets
├── raw/*.wav                   # OWNER=brand-assets（bell/chime/wood/digital）
└── raw/keep.xml                # Lead：防 R8 删除 raw 资源

app/src/test/java/com/focus/tomato/   # 单元测试，各自模块目录下
tools/build.ps1               # Lead：唯一构建入口
docs/                         # OWNER=brand-assets / Lead：文档
```

**写入范围规则**：只改自己 OWNER 的目录/文件；不要动别人的文件、Gradle 配置、Manifest。跨模块需要新文件时，先发消息给 Lead。

## 3. 核心契约（Lead 已定义，编译期强制）

### domain/model/Models.kt
- `enum Phase { FOCUS, SHORT_BREAK, LONG_BREAK }`
- `enum TimerStatus { IDLE, RUNNING, PAUSED }`
- `data class TimerUiState(phase, status, remainingMs, phaseTotalMs, cycleIndex, cycleLength, completedPomodorosToday, activeTaskId, activeTaskTitle, phaseStartedAt, activeElapsedMs)`
- `data class AppSettings(...)`（时长/自动开始/声音/振动/主题/目标等，含 `durationMsFor(phase)`）
- `data class TaskItem(id, title, note, estimatedPomodoros, completedPomodoros, isDone, createdAt, completedAt)`
- `data class FocusSession(id, taskId, taskTitle, phase, startedAt, endedAt, durationMs, plannedMs, completed)`
- `data class DayStat(date: LocalDate, focusMinutes, pomodoros)`
- `data class HourStat(hour, focusMinutes)`
- `data class StatsSummary(...)`（today/week/total/连续天数/近 7 天/近 30 天/24 小时分布）
- `fun formatClock(totalMs: Long): String` → "24:59"

### domain/repository/Repositories.kt
- `SettingsRepository { val settings: Flow<AppSettings>; suspend current(); suspend update(transform); suspend save(); suspend resetToDefaults() }`
- `TaskRepository { val tasks: Flow<List<TaskItem>>; add/update/delete/setDone/incrementCompletedPomodoros/get }`
- `SessionRepository { val recentSessions: Flow<List<FocusSession>>; val stats: Flow<StatsSummary>; insert/todayPomodoroCount/clearAll }`

### domain/Timer.kt
- `interface Timer { val state: StateFlow<TimerUiState>; start/pause/resume/toggle/skip/stop/resetPhase/setActiveTask }`
- 行为语义见接口 KDoc（各阶段完成/跳过/周期/自动开始规则）。

### AppContainer 构造器契约（实现方必须匹配）
```kotlin
FocusDatabase(context: Context)
SettingsRepositoryImpl(context: Context)
TaskRepositoryImpl(database: FocusDatabase)
SessionRepositoryImpl(database: FocusDatabase)
TimerManager(context: Context, settingsRepository, taskRepository, sessionRepository)
```
UI 入口契约：`@Composable fun FocusTomatoApp(container: AppContainer)`（位于 `ui/FocusTomatoApp.kt`）。

## 4. 构建与自检

> ⚠️ 本机 PowerShell 执行策略会拦截未签名 `.ps1`。**统一使用 `tools/build.cmd` 包装器**（内部以 `-ExecutionPolicy Bypass` 调用 `build.ps1`，同样带全局构建锁）。

```powershell
# 编译检查（推荐最频繁使用）
& "C:\Users\34125\Desktop\subjects\VC成果\DSH\pomodoro-android\tools\build.cmd" -Task compileDebugKotlin

# 单元测试
& "...\tools\build.cmd" -Task testDebugUnitTest

# 打 debug 包
& "...\tools\build.cmd" -Task assembleDebug
```
- 注意：脚本会等待构建锁，首次构建需下载依赖，可能较慢；命令超时会转后台 job，用 job_output 等待即可。
- 编码前先 `read` 相关契约文件与已有骨架。完成后必须自己跑通 `compileDebugKotlin`（以及自己负责的单元测试）再汇报。
- 汇报内容：完成的功能点、文件清单、构建/测试结果、遗留问题与需要 Lead 配合的事项。

## 5. 质量要求（成熟 App 标准）

1. 全中文 UI；所有用户可见文本走 string 资源（通知/核心模块允许少量常量字符串但优先资源）。
2. 无崩溃路径：空数据、权限拒绝、进程重建、旋转、快速连点、后台切换都要有防御。
3. 计时精度：使用 `SystemClock.elapsedRealtime()`（单调时钟），恢复/补算不能受系统时间改动影响；后台/锁屏场景由前台服务保证存活。
4. 代码风格：Kotlin 官方风格，KDoc 中文注释解释「为什么」；禁止保留 TODO/FIXME/占位实现；不留未使用 import。
5. 动效/视觉：Material 3 体系，番茄红品牌色，深色模式完整，动画克制流畅。
6. 单元测试覆盖关键纯逻辑（计时状态机、统计聚合）。
7. 不新增第三方依赖；不引入 KSP/kapt；不修改 Gradle 配置（确需时找 Lead）。

## 6. 集成时间线（Lead 调度）

1. Lead 完成工具链与骨架基线构建（绿色）。
2. 各成员并行开发，自测编译/单测，向 Lead 汇报。
3. Lead 集成、修复边界问题，跑通 debug + release 构建，签名出 APK。
4. QA 成员做静态审查 + APK 检查，Lead 修复后交付。