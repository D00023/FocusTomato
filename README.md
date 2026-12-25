# 番茄专注 · FocusTomato

一款纯本地、无广告的安卓番茄钟应用：用 25 分钟的专注，种出属于你的番茄。

| 项目 | 说明 |
| --- | --- |
| 应用名称 | 番茄专注（FocusTomato） |
| 版本 | 1.2.8（versionCode 11） |
| 包名 | `com.focus.tomato` |
| 支持系统 | Android 8.0 及以上（minSdk 26 / targetSdk 35 / compileSdk 35） |
| 数据存储 | 全部保存在本机，无网络权限、无需登录 |
| 技术栈 | Kotlin 2.1.0 + Jetpack Compose Material 3 + Navigation Compose + SQLite + DataStore |
| 构建工具 | Gradle 8.11.1 + Android Gradle Plugin 8.7.3 + JDK 17 |

---

## 1. 产品简介

番茄专注是一款遵循「番茄工作法」的专注计时应用。它把一段时间切分为「专注」与「休息」的循环：专注 25 分钟后自动进入 5 分钟短休息，每完成 4 个番茄进入 15 分钟长休息，帮助你在一段段可管理的专注区间里推进真正重要的事。

应用把三件事放在了一起：**计时器**、**任务清单**、**专注统计**。番茄不再只是倒计时，而是可以绑定到具体任务、沉淀为可观的数据。

### 卖点

- **专注不被打断**：前台服务 + 单调时钟计时，锁屏、切后台、旋转屏幕都不会让计时跑偏；即使应用进程被系统回收，重新打开也能把离线流逝的时间补算回来。
- **结束提醒更可靠**：阶段结束除了进程内提醒，还会注册系统闹钟兜底；即使应用长时间在后台、被系统回收或被省电策略冻结，到点也会用高优先级通知提醒你（需开启通知权限）。
- **统计可以追到每一笔**：近 7 天柱状图、近 30 天热力图、24 小时分布都可以点击，查看某一天/某一小时的专注明细：日期、专注分钟、番茄数，以及每一条记录的起止时间、时长、关联任务与完成状态。
- **漏记的专注可以补上，补错了也能改**：统计页右下角「手动添加」可以补记一段已经完成的专注——选日期、开始时间、时长（1–600 分钟）与可选的关联任务；保存后立即计入今日进度、连续天数与全部图表，并带「手动添加」徽章。手动记录还能点开修改，或二次确认后单独删除，统计与任务进度同步更新。
- **一切都在本机**：应用不申请网络权限，没有账号、没有广告、没有第三方统计 SDK；任务、番茄记录、设置只存在你自己的手机上。
- **开箱即用的专注闭环**：开始 → 完成 → 自动进入休息 → 自动开始下一个番茄，全流程可配置；今日目标让进度一目了然。
- **首页就能调节奏**：不用进设置，首页即可修改单次专注时长，并在「按番茄数」与「按专注时长（分钟）」两种每日目标之间切换，改完立即生效、自动保存。
- **看得见的成长**：统计页顶部用一张渐变主卡展示累计「总专注时长」（如 2 小时 9 分钟），下方是彩色今日概览、连续天数、近 7 天柱状图、近 30 天热力图与 24 小时专注分布，用数据告诉你时间花在了哪里。
- **温暖而清晰的新界面（v1.2.6）**：统计页主卡采用珊瑚橙到暖杏色渐变，图标色块与胶囊徽章统一了各图表卡片；背景加入柔和的双层光晕，底部导航选中项整项高亮。浅色、深色与动态取色下都保持一致的层次。
- **离开应用也能看到倒计时（v1.2.8）**：先在应用内开始计时（专注或休息），在「设置 → 浮窗」开启「常驻倒计时圆球」并授予「显示在其他应用上层」权限后，切到别的应用或回到桌面，屏幕边缘才会出现可拖动的番茄红橙圆球。圆球只在计时进行中（运行或已暂停）且应用退到后台时显示，**待机时不显示圆球，也不启动浮窗服务、不新增通知**；它并入计时前台服务，沿用唯一一条计时通知（id 1001），不新增浮窗通知。点开即可暂停 / 继续、跳过、停止或一键回到应用，松手自动贴边并记住位置；圆球按秒节流刷新（≤1 次/秒），关闭开关只会隐藏圆球，不中断计时，也不移除计时通知。
- **可插拔的专属版扩展（v1.2.7）**：新增 `EditionExtension` 扩展点与 `official`（默认）/ 按需配置的 `custom` product flavor——公共正式版保持原界面与数据；专属版由外部目录在构建期注入首页、统计页顶部插槽与外观，不随公共仓库分发，也不影响正式版的默认行为。
- **细节到位的体验**：4 种内置提示音与振动反馈、屏幕常亮开关、Material 3 番茄红主题（浅色/深色/跟随系统）、Android 12+ 动态取色、品牌自适应图标与启动页。

---

## 2. 功能清单

### 计时器

| 能力 | 说明 |
| --- | --- |
| 专注 / 短休息 / 长休息 | 三种阶段自动循环；每完成 N 个番茄进入长休息，N 可配置 |
| 开始 / 暂停 / 继续 | 计时基于系统单调时钟，暂停不丢失已计时长 |
| 跳过 | 跳过当前阶段，不推进番茄周期计数；也可仅跳过休息 |
| 重置 | 把当前阶段恢复为完整时长并回到待开始状态，保留周期进度与关联任务 |
| 结束本次 | 放弃当前计时、周期进度清零，本次专注不计入番茄数 |
| 自动开始 | 可分别配置「专注结束后自动开始休息」「休息结束后自动开始专注」 |
| 今日目标 | 支持「按番茄数」或「按专注时长（分钟）」两种目标，首页展示进度与达成提示；点目标卡即可修改 |
| 首页快捷设置 | 首页可直接修改单次专注时长（1–180 分钟，步长 5），以及每日目标（番茄数 1–48 / 专注时长 15–600 分钟） |
| 关联任务 | 计时页可绑定一个当前任务，完成番茄时自动为该任务累计进度 |
| 屏幕常亮 | 停留在番茄钟页面时可保持屏幕不熄灭 |

### 浮窗（v1.2.8）

| 能力 | 说明 |
| --- | --- |
| 按需显示（A 方案） | 只有「计时进行中（专注或休息，RUNNING 或 PAUSED）+ App 退到后台（桌面或其他应用）+ 开关开启 + 悬浮窗权限已授权」同时满足时才显示圆球；应用在前台不显示；**待机（IDLE）完全不显示圆球，也不启动浮窗服务、不新增通知**。先要在 App 内开始计时，再离开 App 才能看到圆球 |
| 收起态 | 约 88 dp 的番茄红橙圆球（球体 68 dp），带进度环与「专注 / 短休息 / 长休息 + 剩余 mm:ss」；仅运行或暂停中的计时会显示，待机不显示 |
| 拖动与吸附 | 按住圆球可拖动，松手自动吸附最近的左 / 右屏幕边缘；停靠位置（`anchor_x_px` / `anchor_y_px`）保存在本机 SharedPreferences `floating_orb.xml`，重启或再次显示时保持 |
| 展开面板 | 点圆球展开面板：阶段标签（专注为番茄红、短休息绿色、长休息紫色系）、大号倒计时、状态文字（专注中 / 已暂停 / 休息中 / 休息已暂停 等）、进度条、当前关联任务（未关联时显示「未关联任务」）、周期圆点，以及四个圆形按钮：主按钮（暂停 / 继续）、跳过、停止、打开应用；右上角 X 收起。面板内容、样式与 v1.2.7 相同 |
| 面板操作 | 主按钮随状态切换「暂停 / 继续」；「跳过」「停止」与首页计时控制等价（分别调用 `TimerManager` 的 `skip` / `stop`）；「打开应用」把应用带回前台并保持上次停留的页面，回到应用后圆球自动隐藏。`START` 动作仍保留在策略中，但 IDLE 不显示圆球，实际不会出现「开始」按钮 |
| 单服务单通知 | 圆球并入原有 `TimerService`：全应用只有一条前台服务 `com.focus.tomato/.core.TimerService`（foregroundId 1001）和一条计时通知（id 1001，频道 `timer_ongoing`）。圆球复用这条计时通知，标题随状态显示「专注中 · mm:ss」「休息一下 · mm:ss」「已暂停 · mm:ss」等，**不新增独立浮窗通知**；v1.2.7 的 `FloatingOrbService`（id 1002、频道 `floating_orb`）与 `FloatingOrbManager` 已删除，升级后旧 `floating_orb` 频道会被 `TimerService` 自动删除（`mDeleted=true`）。PAUSED 时 `TimerService` 仍存活（圆球可见、通知为已暂停）；仅 IDLE 时释放 wake lock 并 `stopSelf` |
| 开关语义 | 关闭「常驻倒计时圆球」只隐藏圆球，**不会中断进行中的计时，也不会移除正在进行的计时通知**；开启时若无悬浮窗权限，会提示并跳系统授权页，返回后若已授权自动开启；已有权限直接开启。空闲时本来就没有服务 / 通知。待机且开关关闭时没有前台服务，也没有计时通知 |
| 显示范围与限制 | 支持 Android 8.0（API 26）到 Android 15（API 35），窗口类型 `TYPE_APPLICATION_OVERLAY`；首次开启需在系统「显示在其他应用上层」页面手动授权。系统设置等极少数敏感系统页面会被 Android 强制隐藏非系统悬浮窗，属于系统行为 |
| 性能与节流 | `FloatingOrbPolicy.orbRenderKey(state)` 由 phase / status / ceil(remainingMs/1000) / activeTaskId / activeTaskTitle / cycleIndex / cycleLength / phaseTotalMs 组成 key，圆球只在 key 变化时 `setState`（≤1 次/秒）；通知沿用 `TimerService` 既有秒级签名（≤1 次/秒），前台时不因浮窗刷新通知。实测 FOCUS RUNNING + 收起圆球在桌面时 `dumpsys gfxinfo` 10.02 秒仅 10 帧（≈1 fps，无 60 fps 循环） |
| 恢复 | `TimerService` 保持原有 START_STICKY 行为；`TimerManager` 的 `syncForegroundService` / `initialize` 条件由「仅 RUNNING」放宽到「RUNNING 或 PAUSED」，保证暂停 / 恢复时前台服务与圆球不丢（Android 12+ 不允许从后台启动前台服务，恢复路径仍在应用回到前台时执行） |

### 任务

- 新建 / 编辑任务：名称、备注、预估番茄数（1 个番茄 ≈ 你的专注时长）。
- 标记完成、恢复为待办、删除任务（删除任务不影响历史专注记录）。
- 任务进度条：按「已完成番茄数 / 预估番茄数」展示。
- 设为当前专注任务，计时页同步显示任务标题。
- 任务列表支持空态引导与「已完成 N」分组计数。

### 统计

- **总专注时长主卡（v1.2.6）**：位于统计页顶部，把累计专注分钟折算为「X 小时 Y 分钟」（不足 1 小时显示「Y 分钟」，满整小时显示「X 小时」），下方给出「累计 N 分钟 · N 个番茄 · N 天有专注」；没有记录时显示「0 分钟」与引导文案。
- 今日概览：番茄数、专注分钟、完成任务数三块彩色指标，右上角显示日期；卡片底部显示日均专注分钟与最佳连续天数。
- 连续专注天数：当天至少完成 1 个番茄即视为有效，今天尚未开始不算断签。
- 近 7 天每日专注分钟数柱状图（柱顶直接显示分钟数，今天高亮）与「近 7 天 N 个番茄」徽章；近 30 天专注热力图（颜色越深专注越多，今天所在格带描边）与「近 30 天 N 个番茄」徽章。
- 24 小时分布：今天的专注时段分布与峰值时段（如「峰值 13:00」）。
- 各图表卡片采用统一的头部：图标色块 + 标题 + 右侧胶囊徽章；统计页、番茄钟、任务与设置共用带暖橙/金色光晕的背景，底部导航选中的标签整项显示在浅色胶囊中。
- 最近专注记录列表（已完成 / 未完成 / 未关联任务）。
- 点击近 7 天柱状图的柱子、近 30 天热力图的格子、24 小时分布的柱子，可弹出对应日期或小时的专注明细（日期、专注分钟、番茄数、逐条记录的时间与完成状态）。
- 累计专注分钟、累计番茄数、有专注的天数、最佳连续天数与日均专注分钟（随总专注时长主卡与今日概览展示）。
- **手动添加专注记录**：统计页右下角「手动添加」按钮（没有记录时也显示）→ 选择日期、开始时间、专注时长（1–600 分钟，预设 15/25/45/60/90）与可选的关联任务 → 保存后生成一条已完成的专注记录，在最近专注与明细弹层中带「手动添加」徽章。
- 手动记录与真实完成的番茄同等计入今日概览、连续天数、7/30 天图表、24 小时分布与累计数据；关联任务时同步为该任务已完成番茄数 +1（不会自动把任务标记为完成）。结束时间晚于当前时间时表单即时提示并禁用保存，日期选择器不允许选择未来日期。
- **编辑 / 删除手动记录（v1.2.5）**：在「最近专注」列表或图表明细里，点击带「手动添加」徽章的记录即可打开「编辑专注记录」表单——日期、开始时间、专注时长（1–600 分钟）与关联任务全部预填当前值，改完点「保存修改」立即生效；表单底部「删除这条记录」需在「删除这条专注记录？」弹窗中再次确认，取消则留在表单不删除。编辑后新的日期/时间/时长立即计入当日概览、连续天数、近 7/30 天与 24 小时分布；解除关联或删除记录时，原关联任务的已完成番茄数自动 −1，从任务 A 换到任务 B 时 A −1、B +1；从明细进入编辑时，保存或删除后自动回到该明细。自动计时产生的记录（显示「已完成 / 未完成」徽章）没有编辑入口，点击无反应。

### 设置

- 计时：专注时长、短休息时长、长休息时长、长休息周期。
- 浮窗：常驻倒计时圆球（默认关闭，开启前需授予「显示在其他应用上层」权限）、悬浮窗权限状态与入口。开关只控制圆球是否显示，不影响计时与计时通知。
- 提醒：提示音开关、4 种内置提示音（清脆铃声 / 柔和钟声 / 木质敲击 / 电子提示）与逐项试听、振动开关。
- 通用：屏幕常亮、每日目标（按番茄数 1–48，或按专注时长 15–600 分钟，与首页目标卡共用同一对话框）、主题模式（跟随系统 / 浅色 / 深色）、动态取色（Android 12+）。
- 数据：导出数据 / 导入数据（JSON 备份文件，用于换机、重装与版本回退，导入会覆盖本机现有数据）、清空统计数据（删除全部专注记录，任务与设置保留）。
- 关于：应用图标与版本号、隐私说明。

### 通知与后台

- 计时进行中以前台服务常驻通知展示当前阶段与剩余时间，通知内可直接控制计时：运行中提供「暂停 / 跳过 / 停止」，暂停时提供「继续 / 跳过 / 停止」（Android 13+ 需授予通知权限）。
- 切换到后台、锁屏、息屏后计时继续；回到应用时进度与通知状态保持一致。
- 进程被系统回收后重新打开，应用根据本地快照补算离线流逝时间；已结束的阶段会被补录进统计（最多丢失约 5 秒快照窗口内的进度）。
- **阶段结束兜底提醒**：阶段开始时会向系统 `AlarmManager` 注册到点闹钟（Android 12+ 有精确闹钟权限时用 `setExactAndAllowWhileIdle`，否则回退 `setAndAllowWhileIdle`，可能略有延迟）；到点由独立广播接收器发一条高优先级通知（渠道 `timer_complete`），不依赖应用进程里的 tick 是否还在运行。应用内正常处理完成事件时会取消闹钟并去重，避免重复提醒。
- 兜底提醒依赖通知权限；Android 13+ 未授予通知权限时不会弹出提醒（计时与统计仍正常）。
- 圆球不新增通知：圆球并入原有的 `TimerService` 前台服务，沿用唯一一条计时通知（id 1001，频道 `timer_ongoing`），不再有独立的浮窗通知或 `floating_orb` 频道（升级后旧频道会被自动删除）。关闭「常驻倒计时圆球」开关只隐藏圆球，进行中的计时与计时通知继续；待机时没有前台服务，也没有计时通知。Android 13+ 需通知权限才能看到计时通知。

### 数据

- 任务、专注会话记录：SQLite（`SQLiteOpenHelper`，无 Room / KSP）。
- 设置项：DataStore Preferences。
- 计时快照：SharedPreferences（仅用于崩溃/进程回收后恢复，不参与备份）。
- 备份文件：设置 → 数据 → 导出数据，把任务、专注记录与设置写成 JSON（`schemaVersion` 1）；导入时整体覆盖本机数据并保留原始 id，任务与历史记录关联不丢失。
- 手动补记：复用 `sessions` 表，以 `phase=FOCUS`、`completed=true`、`plannedMs=0` 作为「手动添加」标记；不新增表或列，数据库版本不变，旧版本仍可读取同一数据库。手动记录同样随 JSON 备份导出/导入并保留徽章。
- 编辑 / 删除守卫（v1.2.5）：`SessionRepository.updateManual` / `deleteManual` 的 SQL `WHERE` 同时限定 `id = ?`、`plannedMs <= 0` 且 `phase = FOCUS`，只有手动记录会被更新或删除；写入后在同一事务外立即发布 Flow，统计与明细随之刷新。关联任务的番茄数通过 `incrementCompletedPomodoros(±1)` 回退或转移。
- 总专注时长的展示（v1.2.6）：由纯函数 `FocusDurationFormat.split(totalMinutes)` 把累计分钟拆成小时与分钟，仅影响文案展示，不改变统计口径、数据库结构或备份格式。
- 浮窗设置与位置（v1.2.7 起，v1.2.8 沿用）：`AppSettings` 的 `floatingOrbEnabled`（默认 `false`）随设置持久化并随 JSON 备份导出 / 导入；备份根 `schemaVersion` 仍为 1，旧备份缺少该字段时按 `false`（关闭）处理，数据库结构不变（`DB_VERSION = 1`）。圆球停靠位置 `anchor_x_px` / `anchor_y_px` 仅保存在本机 SharedPreferences `floating_orb.xml`，不进入应用内 JSON 备份。v1.2.8 未改动上述字段、文件与 schema。

---

## 3. 技术栈

| 层次 | 选型 |
| --- | --- |
| 语言 | Kotlin 2.1.0（Java / Kotlin 目标版本 17） |
| UI | Jetpack Compose + Material 3（Compose BOM 2025.01.00）、Material Icons Extended |
| 导航 | Navigation Compose 2.8.5（4 个底部标签页） |
| 状态 | Kotlin 协程 + Flow / StateFlow，ViewModel 驱动 UI |
| 本地数据 | SQLiteOpenHelper（任务、专注会话）、DataStore Preferences（设置） |
| 构建 | Gradle 8.11.1 + AGP 8.7.3 + JDK 17 |
| 依赖策略 | 不引入 Hilt / Room / KSP / kapt，不新增第三方 SDK |

---

## 4. 架构与目录结构

应用按 `ui → core / data → domain` 分层，核心计时逻辑与统计逻辑都是不依赖 Android 的纯 Kotlin 代码，可被 JVM 单元测试直接覆盖。

```
pomodoro-android/
├── app/
│   ├── build.gradle.kts              # 模块配置、签名、R8、依赖
│   ├── proguard-rules.pro            # Release 混淆规则
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml   # 权限、MainActivity、唯一前台服务 TimerService、通知按钮接收器
│       │   ├── java/com/focus/tomato/
│       │   │   ├── TomatoApp.kt      # Application，初始化容器
│       │   │   ├── MainActivity.kt   # 单 Activity 入口
│       │   │   ├── AppContainer.kt   # 手工依赖装配
│       │   │   ├── core/             # 计时内核
│       │   │   │   ├── TimerEngine.kt        # 纯 Kotlin 计时状态机
│       │   │   │   ├── TimerManager.kt       # 计时编排：快照/落库/提示/服务
│       │   │   │   ├── TimerService.kt       # 唯一前台服务 + 计时通知；v1.2.8 起驱动圆球浮层
│       │   │   │   ├── TimerActionReceiver.kt# 通知按钮广播接收器
│       │   │   │   ├── TimerSnapshotStore.kt # 计时快照存取
│       │   │   │   └── SoundPlayer.kt        # 提示音播放（res/raw）
│       │   │   ├── data/             # 数据层
│       │   │   │   ├── db/                   # 建表、实体映射、数据库
│       │   │   │   ├── *RepositoryImpl.kt    # 任务 / 专注 / 设置仓库实现
│       │   │   │   ├── StatsCalculator.kt    # 纯函数统计聚合
│       │   │   │   └── SettingsClamp.kt      # 设置项范围校验
│       │   │   ├── domain/           # 契约层
│       │   │   │   ├── model/Models.kt       # Phase / TimerUiState / TaskItem / StatsSummary …
│       │   │   │   ├── repository/Repositories.kt
│       │   │   │   ├── Timer.kt
│       │   │   │   └── FloatingOrbPolicy.kt   # 浮窗显隐 / 服务存活的纯决策
│       │   │   ├── edition/          # 构建期可插拔扩展点（v1.2.7）
│       │   │   │   └── EditionExtension.kt    # EditionExtension / EditionAppChrome
│       │   │   ├── overlay/          # 常驻倒计时圆球（v1.2.7 起；v1.2.8 并入 TimerService）
│       │   │   │   ├── FloatingOrbOverlay.kt      # WindowManager 浮层：show / updateState / hide / release
│       │   │   │   ├── FloatingTimerOrbView.kt    # 自绘圆球与展开面板
│       │   │   │   └── FloatingOrbPositionStore.kt # 停靠位置（floating_orb.xml）
│       │   │   └── ui/               # Compose UI：导航、4 个页面、通用组件、主题
│       │   │       ├── FocusTomatoApp.kt     # 根导航 + 底部标签
│       │   │       ├── AppViewModel.kt       # 根级状态（主题、导航）
│       │   │       ├── timer/                # 番茄钟页面、进度环、计时 ViewModel
│       │   │       ├── tasks/                # 任务列表、任务编辑器、任务 ViewModel
│       │   │       ├── stats/                # 统计页面、图表组件、统计 ViewModel
│       │   │       ├── settings/             # 设置页面、数值选择器、设置 ViewModel
│       │   │       ├── components/           # 通用 UI 组件与提示音试听
│       │   │       ├── theme/                # 品牌配色、字体、形状、深浅色
│       │   │       └── util/                 # 通知权限等工具
│       │   └── res/
│       │       ├── drawable/                 # 矢量图标（前景 / 单色 / 通知小图标）
│       │       ├── mipmap-anydpi-v26/        # 自适应图标（Android 8+）
│       │       ├── mipmap-anydpi-v33/        # 自适应图标 + monochrome（Android 13+ 主题图标）
│       │       ├── raw/                      # 4 个内置提示音 bell/chime/wood/digital.wav
│       │       ├── values/                   # 品牌色、文案、主题
│       │       ├── values-v31/               # Android 12+ 启动页主题
│       │       └── xml/                      # 备份 / 数据提取规则
│       ├── official/                         # 正式版扩展钩子（v1.2.7）
│       │   └── java/com/focus/tomato/edition/EditionHooks.kt
│       └── test/java/com/focus/tomato/       # JVM 单元测试（含 FloatingOrbPolicyTest）
├── docs/
│   ├── ARCHITECTURE.md               # 架构与协作契约
│   ├── 用户手册.md                   # 面向用户的使用说明
│   └── launcher_icon_preview.png     # 图标预览（安全区 / 裁切 / 主题图标 / 启动画面）
├── tools/
│   ├── build.cmd                     # 构建入口（Windows 包装器）
│   ├── build.ps1                     # 构建脚本（环境变量、串行锁、edition 选择、Gradle 调用）
│   └── gen_sounds.py                 # 提示音生成与自检脚本（纯标准库，可复现）
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
└── README.md
```

### 核心设计要点

- **计时用目标时刻而非累减**：`TimerEngine` 记录当前阶段的「目标单调时刻」，每次 tick 由 `elapsedRealtime` 差值计算剩余时间，避免计时器精度误差累积，也不会被系统时间修改影响。
- **快照与补录**：计时状态周期性落本地快照，进程被回收后恢复时先补算离线流逝；若阶段在离线期间已结束，会补录会话记录并按去重规则避免重复统计。
- **纯逻辑可测试**：`TimerEngine` 与 `StatsCalculator` 不依赖 Android API，计时状态机、统计口径可直接用 JUnit 单测覆盖。
- **统计口径明确**：番茄数只统计自然完成的专注会话；跳过会留下一条「未完成」记录并计入专注分钟，停止 / 重置不产生记录；专注分钟按会话实际时长累计并向下取整到分钟。
- **离屏圆球按需显示、并入计时服务（v1.2.8，A 方案）**：浮窗显隐由纯逻辑 `FloatingOrbPolicy` 决策——`isSessionActive(status)` 只有 RUNNING / PAUSED 为真，`shouldShowOverlay(enabled, overlayGranted, appInForeground, status)` 要求「计时进行中 + 开关开启 + 悬浮窗已授权 + 应用在后台」，`shouldKeepServiceAlive(enabled, overlayGranted)` 决定是否续用前台服务。待机（IDLE）时不显示圆球、不启动浮窗服务、不新增通知。v1.2.7 的 `FloatingOrbService`（id 1002、频道 `floating_orb`）与 `FloatingOrbManager` 已删除，`AppContainer` 不再持有 `floatingOrbManager`，`AndroidManifest` 不再声明浮窗服务（仅保留 `.core.TimerService` 前台服务）；圆球改由唯一的 `TimerService`（`com.focus.tomato/.core.TimerService`，foregroundId 1001）持有 `FloatingOrbOverlay`（管理 `WindowManager` 窗口的 show / updateState / hide / release）并在 `onDestroy` 释放。`TimerService` 现在 combine(`timer.state`, `app.appInForeground`, `settingsRepository.settings`) 驱动圆球，`TomatoApp.appInForeground` 沿用；服务只保留一条计时通知（id 1001，频道 `timer_ongoing`），旧 `floating_orb` 频道在升级后由 `TimerService` 自动删除。`TimerManager` 的 `syncForegroundService` / `initialize` 条件由「仅 RUNNING」放宽为「RUNNING 或 PAUSED」，暂停期间服务仍存活（`PAUSED` 时不 `stopSelf`，仅 `IDLE` 释放 wake lock 并 `stopSelf`）。为避免高频刷新，`FloatingOrbPolicy.orbRenderKey(state)` 对 phase / status / ceil(remainingMs/1000) / activeTaskId / activeTaskTitle / cycleIndex / cycleLength / phaseTotalMs 组成 key，圆球只在 key 变化时 `setState`（≤1 次/秒）；通知沿用原有秒级签名（≤1 次/秒）。圆球与面板由自定义 View 直接绘制，触摸事件映射到 `TimerManager` 的 `pause` / `resume` / `skip` / `stop`（`START` 策略保留，但 IDLE 不显示圆球）。
- **构建期可插拔（v1.2.7）**：`EditionExtension` 定义 `HomeRoute`、`StatsHeaderSlot`（由 `statsHeaderEnabled` 控制，默认关闭）与 `AppChrome(route): EditionAppChrome?` 扩展点，`official` flavor 的 `EditionHooks` 全部采用默认实现，因此正式版界面与行为不变；公共代码只在 `FocusTomatoApp.kt` 与 `StatsScreen.kt` 调用这些扩展点。`custom` flavor 仅当 `-PcustomEditionDir=<dir>` 提供外部目录时才创建，外部源码 / 资源 / assets 不进入公共仓库。

---

## 5. 构建环境要求

| 项 | 要求 |
| --- | --- |
| 操作系统 | Windows 10/11（构建脚本为 PowerShell），其他系统可手动执行 Gradle 命令 |
| JDK | **JDK 17**（`JAVA_HOME` 指向其根目录） |
| Android SDK | **Platform 35**、Build-Tools、Platform-Tools（`adb`） |
| Gradle | 8.11.1（项目未附带 wrapper，`tools/build.ps1` 显式调用本机 Gradle 发行版） |
| 磁盘 / 内存 | 建议至少 8 GB 可用内存（`gradle.properties` 为 Gradle 进程分配 6 GB 堆） |

本仓库 `tools/build.ps1` 内置了当前开发机的绝对路径，其他机器构建前请按实际安装位置调整脚本顶部的环境变量：

```powershell
$env:JAVA_HOME    = "D:\AndroidDev\jdk17"
$env:ANDROID_HOME = "D:\AndroidDev\sdk"
$gradle = "D:\AndroidDev\gradle-8.11.1\bin\gradle.bat"
```

> 注意：工程所在路径包含中文时，AGP 默认会拒绝非 ASCII 路径。本仓库已在 `gradle.properties` 中通过 `android.overridePathCheck=true` 显式放行；若在其他含中文/空格的路径下构建，请保留该配置。

---

## 6. 构建命令

所有构建统一通过 `tools/build.cmd` 执行。它包装了 `build.ps1`，会设置环境变量、绕过 PowerShell 执行策略，并通过命名互斥锁把并发构建串行化（多人在同一台机器上并行开发时避免 Gradle 冲突）。

```bat
:: 编译 Debug Kotlin（默认任务，最快的编译检查）
tools\build.cmd -Task compileDebugKotlin

:: 运行 JVM 单元测试（计时状态机、统计聚合、设置校验、浮窗策略）
tools\build.cmd -Task testDebugUnitTest

:: 构建 Debug APK
tools\build.cmd -Task assembleDebug

:: 构建 Release APK（official 正式版；R8 混淆 + 资源压缩）
tools\build.cmd -Task assembleRelease

:: 构建私有专属版 Release（需由外部目录提供实现；公共仓库不含该目录）
tools\build.cmd -Task assembleRelease -Edition custom -ExtraArgs "-PcustomEditionDir=<dir>"

:: 静态检查
tools\build.cmd -Task lintDebug

:: 清理构建产物
tools\build.cmd -Task clean
```

任务可用值：`compileDebugKotlin`（默认）、`assembleDebug`、`assembleRelease`、`testDebugUnitTest`、`lintDebug`、`clean`；`-Edition` 可选 `official`（默认）/ `custom`，其他 Gradle 参数可通过 `-ExtraArgs` 传递。`tools/build.ps1` 会把短任务名映射到 flavor 限定任务（如 `assembleRelease` → `assembleOfficialRelease` / `assembleCustomRelease`）；`custom` flavor 仅在传入 `-PcustomEditionDir=<dir>` 时配置，`tools/build.cmd` 原样透传所有参数。两版使用同一 `applicationId`（`com.focus.tomato`）、同一签名、同一 `versionCode 11` / `versionName 1.2.8`，可覆盖升级并保留数据。正式版不传 `-PcustomEditionDir`，只编 `official`；公共仓库只包含 `official` 实现。

**产物路径**

| 构建类型 | 输出 |
| --- | --- |
| official Debug | `app/build/outputs/apk/official/debug/app-official-debug.apk` |
| official Release | `app/build/outputs/apk/official/release/app-official-release.apk` |
| custom Release（仅本地专属版构建） | `app/build/outputs/apk/custom/release/app-custom-release.apk` |

`dist/FocusTomato-v1.2.8.apk` 是 official Release 产物的交付副本。首次构建需要下载 Gradle/AGP/Compose 依赖，耗时较长；后续增量构建会快很多。

> 本机 PowerShell 执行策略会拦截未签名 `.ps1`，因此请始终使用 `tools\build.cmd`（等价于 `powershell -ExecutionPolicy Bypass -File tools\build.ps1`）。

---

## 7. 签名与发布

Release 构建默认开启 R8 代码混淆（`isMinifyEnabled = true`）与资源压缩（`isShrinkResources = true`）。签名配置由工程根目录下的 `keystore.properties` 驱动，**该文件存在时**才会创建 release 签名配置。

### 7.1 keystore.properties 格式

在工程根目录新建 `keystore.properties`（注意：不要提交到版本库）：

```properties
storeFile=release.keystore
storePassword=你的密钥库密码
keyAlias=focustomato
keyPassword=你的密钥密码
```

| 字段 | 说明 |
| --- | --- |
| `storeFile` | 密钥库文件路径，相对**工程根目录**（也可写绝对路径） |
| `storePassword` | 密钥库密码 |
| `keyAlias` | 密钥别名 |
| `keyPassword` | 密钥密码 |

### 7.2 生成密钥库

```bat
keytool -genkeypair -v -keystore release.keystore -alias focustomato ^
        -keyalg RSA -keysize 2048 -validity 10000
```

按提示设置密码与证书信息，并把密码填入 `keystore.properties`。

### 7.3 未提供密钥库时

若根目录没有 `keystore.properties`，Release 构建会**回退使用 debug 签名**，生成的 `app/build/outputs/apk/official/release/app-official-release.apk` 仍可安装体验，但不适合正式发布或覆盖升级（不同签名无法互相覆盖安装）。

### 7.4 发布提醒

- 正式发布请妥善备份 `.keystore`、别名与密码：同一应用后续升级必须使用同一签名，否则用户无法覆盖安装。
- Release 产物已开启 R8，提示音通过 `res/raw/keep.xml` 中的 `tools:keep="@raw/*"` 防止被资源压缩误删。

---

## 8. 安装与运行

### 8.1 通过 ADB 安装

```bat
:: 确认设备已连接并授权调试
adb devices

:: 安装 Debug 包（-r 覆盖安装并保留数据）
adb install -r app\build\outputs\apk\official\debug\app-official-debug.apk

:: 启动应用
adb shell am start -n com.focus.tomato/.MainActivity
```

### 8.2 直接在手机上安装

把 APK 复制到手机存储，用文件管理器打开并按提示安装；首次安装需在系统中允许「安装未知来源应用」。系统要求 Android 8.0（API 26）及以上。

### 8.3 首次启动

- 应用直接进入番茄钟页面，无需登录或注册。
- Android 13 及以上：未授予通知权限时，番茄钟页面顶部会出现「开启通知提醒」提示条，点「开启」发起请求；拒绝后按钮变为「去设置」，可跳转系统通知设置页，也可在「系统设置 → 应用 → 番茄专注 → 通知」中重新开启。
- 建议允许后台运行并关闭对该应用的电池优化，以保证锁屏后计时提醒可靠（详见用户手册）。

---

## 9. 隐私说明

- **不申请网络权限**：`AndroidManifest.xml` 中没有 `INTERNET` 权限，应用无法发起网络请求。
- **数据仅保存在本机**：任务、专注会话记录存于应用私有 SQLite 数据库；设置项存于 DataStore；计时快照存于 SharedPreferences。不会上传、不会共享、不做用户画像。
- **无账号、无广告、无统计 SDK**：不收集设备标识，不集成第三方分析/广告组件。
- **系统备份**：应用默认允许 Android 系统自动备份（任务、记录、设置）；计时快照通过备份规则显式排除。若不需要云端备份，可在系统设置中关闭该应用的备份。
- **可选权限**：`SYSTEM_ALERT_WINDOW`（显示在其他应用上层）仅用于计时进行中且 App 退到后台时的「常驻倒计时圆球」。该功能默认关闭，需你在设置中手动开启并在系统页面授权；可随时关闭浮窗开关或在系统设置收回权限。应用不申请网络权限，浮窗数据同样只留在本机。
- **清空数据**：应用内「设置 → 数据 → 清空统计数据」会永久删除全部专注记录（任务与设置保留）；卸载应用或在系统设置中「清除数据」会删除全部本地数据，且无法恢复。

---

## 10. 版本信息

| 版本 | versionCode | 说明 |
| --- | --- | --- |
| 1.0.0 | 1 | 首个正式版本：计时器、任务、统计、设置、通知与后台计时、4 种内置提示音、自适应应用图标与启动页 |
| 1.1.0 | 2 | 首页快捷设置：首页直接修改单次专注时长与每日目标，支持「按番茄数 / 按专注时长」两种目标 |
| 1.2.0 | 3 | 阶段结束兜底提醒（系统闹钟 + 高优先级通知，进程被回收也能提醒）；统计页支持点击查看某天/某小时的专注明细 |
| 1.2.1 | 4 | 修复统计明细弹层在横屏下无法上下滚动到底部；跨天暂停后完成的专注记录改为按真实专注时长显示（明细中展示完整跨天起止时间） |
| 1.2.2 | 5 | 修复「应用在后台但进程仍存活时，阶段结束没有任何系统提醒」的问题：后台完成会发出独立的「阶段结束」高优先级通知；新增「精确闹钟」权限引导（首页横幅 + 设置项），提升兜底提醒准时性 |
| 1.2.3 | 6 | 新增「导出数据 / 导入数据」：设置 → 数据可把任务、专注记录与设置导出为 JSON 备份文件，在重装、换机或回退版本后一键恢复；导入会覆盖本机数据并保留原始记录与任务关联 |
| 1.2.4 | 7 | 统计页新增「手动添加」：可补记一段已完成的专注（日期、开始时间、1–600 分钟时长、可选关联任务），保存后立即计入统计并带「手动添加」徽章；修复 v1.2.3 导入备份后未关联任务的记录标题显示为 `null` 的问题 |
| 1.2.5 | 8 | 手动添加的专注记录可编辑、可单独删除：最近专注与明细中带「手动添加」徽章的记录点击即可修改日期 / 开始时间 / 1–600 分钟时长 / 关联任务，或二次确认后删除；统计与关联任务的已完成番茄数同步刷新；自动计时记录不可编辑或删除 |
| 1.2.6 | 9 | 统计页 UI 升级：新增「总专注时长」渐变主卡（如 2 小时 9 分钟，副文案为累计分钟 / 番茄数 / 有专注天数）；今日概览改为三色指标块并显示日期、日均与最佳连续；近 7 天改柱顶带数值的柱状图、热力格与 24 小时分布细节升级；共享背景加入双层暖色光晕，底部导航选中项改为整项胶囊。仅界面与展示变化，统计口径、交互与数据格式不变 |
| 1.2.7 | 10 | 新增「常驻倒计时圆球」：设置 → 浮窗授权后，切到其他应用 / 桌面时显示可拖动的倒计时圆球，支持开始 / 暂停 / 继续、跳过、停止、打开应用与贴边位置记忆；备份设置新增 `floatingOrbEnabled`（旧备份默认 `false`），数据库结构不变。新增构建期可插拔的 `edition` flavor 与 `EditionExtension` 扩展点（`official` 默认 / `custom` 由外部目录注入），正式版界面与行为不变。注：v1.2.7 中「待机也显示圆球、独立浮窗前台服务与独立浮窗通知」的行为已被 v1.2.8 的 A 口径取代 |
| 1.2.8 | 11 | 圆球浮窗按 A 方案优化：仅在计时进行中（RUNNING / PAUSED）且 App 退到后台、开关开启且已授权时显示；待机（IDLE）不显示圆球、不启动浮窗服务、不新增通知。浮窗并入原有 `TimerService`，删除 `FloatingOrbService` 与 `FloatingOrbManager`，全应用只保留一条前台服务（foregroundId 1001）与一条计时通知（id 1001，频道 `timer_ongoing`），旧 `floating_orb` 频道自动清理。圆球按 render key 节流（≤1 次/秒），实测约 1 fps；关闭开关只隐藏圆球，不中断计时也不移除计时通知。版本 1.2.8 / versionCode 11，数据库与备份 schema 仍为 1；构建期可插拔扩展点保持不变 |

---

## 11. 相关文档与资源

- [用户手册](docs/用户手册.md)：面向普通用户的完整使用说明与常见问题。
- [架构与协作契约](docs/ARCHITECTURE.md)：模块划分、分层设计、质量要求与开发约定。
- [图标预览](docs/launcher_icon_preview.png)：安全区、圆形/方圆裁切、主题图标、启动画面与多尺寸可读性。
- 提示音资源：`app/src/main/res/raw/{bell,chime,wood,digital}.wav`（44.1 kHz / 16 bit / 单声道，峰值约 -3 dBFS）。
- 提示音生成脚本：`tools/gen_sounds.py`，纯 Python 标准库实现，可复现生成并自检：

  ```bat
  python tools\gen_sounds.py               :: 重新生成全部提示音
  python tools\gen_sounds.py --verify-only :: 仅对现有文件做规格自检
  ```
---

## 12. 验证与交付（v1.2.8）

本版本已完成构建、单元测试与 Android 运行时（模拟器）验收：

| 项目 | 结果 |
| --- | --- |
| 源码编译 `compileDebugKotlin` | 通过，0 error |
| JVM 单元测试 `testDebugUnitTest` | **98 / 98 通过**（TimerEngineTest 22、SettingsClampTest 9、StatsCalculatorTest 16、FocusDurationFormatTest 8、ManualFocusRulesTest 28、FloatingOrbPolicyTest 15），0 失败 0 error |
| Release 构建 `assembleRelease`（official） | 通过，`app/build/outputs/apk/official/release/app-official-release.apk` 2,322,679 字节（R8 + 资源压缩），SHA-256 `72E6109C047CF353872BF550E75910BD7918010555E43A769EBAF45FDB9C52E5`；`dist/FocusTomato-v1.2.8.apk` 为同一交付副本（同大小同 SHA） |
| 专属版回归构建 `assembleRelease -Edition custom -ExtraArgs "-PcustomEditionDir=<dir>"` | v1.2.8 回归构建成功（BUILD SUCCESSFUL；私有专属版实现不随公共仓库分发） |
| Debug 构建 `assembleDebug`（official） | 通过，`app/build/outputs/apk/official/debug/app-official-debug.apk` 18,489,184 字节，SHA-256 `D517D6E03B0198CDAEE84715F95AC83ABD73C3D9A25512B17F1BC47CCD1DA9D3` |
| 签名校验 `apksigner verify` | 通过（APK Signature Scheme v2）；debug 证书 DN `C=US, O=Android, CN=Android Debug`，证书 SHA-256 `72158d61d7ae35f1c3b256a46fc06025dfe788635078101a5e121fba6b8ea60b` |
| APK 元数据 `aapt2` | package `com.focus.tomato`，versionCode 11 / versionName 1.2.8，minSdk 26，targetSdk 35，compileSdk 35，label「番茄专注」 |
| Lint 检查 | 0 error / 47 warning（另 6 条 Information：AutoboxingStateCreation；lint XML 共 53 条 = UnusedResources 40、AutoboxingStateCreation 6 Info、MonochromeLauncherIcon 2、ObsoleteSdkInt 2、DiscouragedApi 2、ModifierParameter 1；无新增 error） |
| 运行时验收（Android 15 / API 35 模拟器） | v1.0.0 基线 **19 / 19**、v1.1.0 首页快捷设置 **6 / 6** 回归通过；v1.2.0 新增验证通过：统计明细（近 7 天柱 / 近 30 天热力图 / 24 小时柱点击弹层，含日期、专注分钟、番茄数与逐条记录；空时段显示无记录）、兜底提醒（阶段运行中注册系统闹钟、完成/停止后取消、接收器发送高优先级 `timer_complete` 通知、提前触发保护与去重）；v1.2.1 修复验收：横屏下统计明细弹层可上下滚动到底部（关闭按钮可达）、跨天暂停后完成的专注记录按真实专注时长显示（明细展示完整跨天起止时间）；v1.2.2 修复验收：应用在后台（进程存活）时阶段自然完成会发出独立高优先级「阶段结束」通知（渠道 `timer_complete`、id 2001、importance 4），前台完成仍只有应用内提醒；连续阶段按结束时刻去重、各自都能提醒；「精确闹钟」引导横幅与设置页入口可用，授权后自动重新调度闹钟；v1.2.3 新增验证：设置页「数据」组的导出/导入入口可用，导出的 JSON 含设置、任务与全部专注记录（示例 4,779 字节 / 17 条记录）；卸载重装（模拟换机与版本回退）后导入同一文件可恢复设置、今日目标（5/8）、统计页（5 番茄 / 29 分钟 / 连续 2 天 / 累计 83 分钟 / 近 7 天 9 个番茄）与任务列表；损坏 JSON 与其他应用的备份会让导入安全失败并保留原数据；**v1.2.4 新增验证**：统计页右下角「手动添加」FAB 打开补记表单（空数据时也显示）；默认 1 分钟直接保存成功（未关联任务；今日 1 番茄 / 1 专注分钟、连续 1 天、累计 84 分钟），记录带「手动添加」徽章；先选 25 分钟仍用 13:28 时出现「结束时间不能晚于当前时间」并禁用保存，日期选择器置灰未来日期；改到昨天 21:20 并关联任务 Focus QA Task 后保存成功，任务进度 0/1 → 1 / 1，统计 今日 1 / 1 / 0、连续 2 天、累计 109 分钟、日均 18 分钟、近 7 天 2 个、近 30 天 12 个，点 7 日柱「二」明细显示 25 分钟与「手动添加」徽章；返回键取消表单不写入（记录数仍 20、手动 2）；导出的 JSON 含 2 条 `plannedMs=0` 的手动记录（任务 `completedPomodoros=1`）；卸载重装（模拟换机/回退）后导入备份完整恢复：设置单次专注 1 分钟、今日 1 / 1 / 0、累计 109 分钟、日均 18 分钟、近 7 天 2 个、近 30 天 12 个、任务 Focus QA Task 1 / 1、近期两条手动记录带「手动添加」徽章且未关联任务显示正常（v1.2.3 曾显示为 `null`，已修复）；**v1.2.5 新增验证**：列表中带「手动添加」徽章的记录有编辑图标、点击打开预填当前值的「编辑专注记录」表单，自动记录点击无反应；把 25 分钟改为 45 分钟后保存提示「已更新专注记录」，数据库 `duration_ms` 2700000、`planned_ms=0`，统计累计 109→129 分钟、日均 18→21 分钟（今日 1 / 1 / 0、近 7 天 2、近 30 天 12 不变）；在 7 日柱明细中点击手动记录进入编辑并解除任务关联，保存后明细自动重新打开显示「未关联任务 / 21:20 – 22:05 · 45 分钟 / 手动添加」，任务 Focus QA Task 1 / 1→0 / 1；重新关联则回 1 / 1；新建 Second Task 后把记录从 Focus QA Task 改为 Second Task，任务计数变为 Second Task 1 / 1、Focus QA Task 0 / 1；删除弹窗点「取消」留在表单且数据不变（20 条 / 手动 2 条），确认删除后提示「已删除专注记录」，数据库剩 19 条 / 手动 1 条，Second Task 0 / 1，统计连续 2→1 天、累计 129→84 分钟、日均 21→16 分钟、近 7 天 2→1 个、近 30 天 12→11 个，昨日明细显示「这段时间没有专注记录」；编辑后的导出 JSON（5,773 字节）含 `plannedMs=0`、45 分钟、关联 Focus QA Task 的手动记录，删除后重新导入该备份可完整恢复（20 条 / 手动 2 条、任务 1 / 1、今日 1 / 1 / 0、连续 2 天、累计 129 分钟、日均 21 分钟、近 7 天 2 个）；**v1.2.6 新增验证**：升级安装（保留 v1.2.5 数据）后统计页顶部主卡显示「2 小时 9 分钟」与「累计 129 分钟 · 13 个番茄 · 6 天有专注」，页头保留「连续 2 天」徽章；今日概览三色指标块显示 番茄数 1 / 专注分钟 1 / 完成任务 0，底部「日均 21 分钟」「最佳连续 2 天」；近 7 天柱顶显示 45 与 1 且今天高亮、近 30 天徽章「12 个番茄」且今天格带描边、24 小时分布徽章「峰值 13:00」；点近 7 天柱「二」仍能打开明细（专注 45 分钟 · 完成 1 个番茄 / Focus QA Task / 21:20 – 22:05 · 45 分钟 / 手动添加），点手动记录仍打开预填的「编辑专注记录」表单；从「手动添加」FAB 保存 1 分钟记录后主卡即时变为「2 小时 10 分钟」与「累计 130 分钟 · 14 个番茄 · 6 天有专注」，删除该记录后回到「2 小时 9 分钟」与「累计 129 分钟 · 13 个番茄 · 6 天有专注」；浅色、深色（系统夜间模式）与空态（清除数据后显示「0 分钟」主卡 + 空态引导，FAB 仍在）均显示正常；重新导入 v1.2.5 备份后主卡与各卡片数字恢复一致，任务页 Focus QA Task 仍为 1 / 1；番茄钟页与任务页沿用新光晕背景与新底部导航胶囊，无布局破损；全程无崩溃/ANR；**v1.2.7 新增验证**：升级安装（保留 v1.2.5 以来的 20 条 session、2 条手动记录与任务 Focus QA Task 1 / 1）后，设置页新增「浮窗」分组，初始「悬浮窗权限」显示「未授权」；点权限行进入系统「显示在其他应用上层」页面允许后返回，状态变为「已授权」，开启「常驻倒计时圆球」开关后前台服务启动、通知栏显示常驻通知「番茄专注 · 倒计时圆球 / 待机中 · 点按打开番茄专注」（渠道 `floating_orb` 重要性 LOW、无声音振动），应用在前台时不显示圆球；按 HOME 后右侧出现收起态圆球 231×231 px（88 dp），显示「专注 01:00」与进度环；点圆球展开 819×861 px 面板且完整在屏内（阶段标签、01:00、准备开始、进度条、未关联任务、周期点、开始 / 跳过 / 停止 / 打开应用与 X）；点开始进入专注中（倒计时走动、主按钮变暂停、周期点第 1 个高亮）；暂停后显示「已暂停 00:35」且主按钮变「继续」，继续后恢复；跳过进入短休息 04:58「休息中」绿色主题，停止后回到专注 01:00「准备开始」，通知同步退出休息态、服务仍在；点「打开应用」回到 MainActivity 并保留上次停留页面，圆球自动隐藏，再按 HOME 圆球重新出现并恢复锚点；把圆球从右侧拖到左侧后吸附到左边缘（窗口 frame (0, 1539) 231×231，展开面板在屏内 (0, 1224) 819×861），返回应用再回桌面位置保持，`floating_orb.xml` 中 `anchor_x_px=0`、`anchor_y_px=1539`；打开时钟 App 时圆球正常悬浮显示，打开系统 Settings 时 Android 强制隐藏非系统悬浮窗（窗口 visibility false，系统行为）；关闭开关后前台服务停止、通知移除、回到桌面不再出现圆球，开关状态持久化，重装后数据保留且开关关闭时不出现圆球；前台首页 / 统计 / 任务 / 设置页面与手动补记入口回归正常，数据未丢失，`logcat` crash buffer / dropbox crash / ANR 均无 com.focus.tomato 记录 |
| 运行时验收（v1.2.8 新增，Android 15 / API 35 模拟器） | **v1.2.8 新增 10 项全部通过**（含历史累计场景 72 项；历史 62 项为此前版本的验收结果，v1.2.8 未逐项重跑。从已装 v1.2.7 / versionCode 10 覆盖升级到 v1.2.8 / versionCode 11，保留历史数据，今日 0/8、单次专注 1 分钟；详见 QA 报告场景 63–72）：① 升级后停在番茄钟 IDLE，回桌面无圆球，`dumpsys window` 无 FloatingOrbOverlay，无 ServiceRecord，无应用通知；② App 内开始 1 分钟专注后按 HOME → 左侧 231×231 px（88 dp）圆球，唯一 ServiceRecord 为 `.core.TimerService`（isForeground=true，foregroundId=1001），通知只有 id=1001、频道 `timer_ongoing`，旧 `floating_orb` 频道 `mDeleted=true`；③ 到点自动短休息 → 圆球切「短休息 04:xx」（绿环），通知 id=1001 标题「休息一下 · 04:xx」；④ 展开面板暂停 →「休息已暂停」、主按钮「继续」、通知「已暂停 · 04:10」，TimerService 仍 isForeground=true 且圆球窗口仍在，点继续恢复；⑤ 跳过回 IDLE：窗口 0、无 TimerService、id=1001 通知移除（仅剩原有阶段结束提醒 id=2001）；⑥ 拖动左侧→右侧松手吸附窗口 (849,987)(231×231)，`floating_orb.xml` 中 anchor_x_px=849 / anchor_y_px=987，展开面板 (261,672)(819×861)；⑦ 「打开应用」回前台圆球消失、TimerService 与 id=1001 通知仍在，再按 HOME 以右侧保存位置恢复，点停止后窗口 / 服务 / 计时通知清理并回 IDLE 01:00；⑧ 计时进行中关闭浮窗开关 → 桌面无圆球，但 TimerService 存活、通知 id=1001 仍「休息一下 · 04:14」，重新开启后圆球回到保存位置 (849,987)(231×231)；⑨ `dumpsys gfxinfo` 重置后约 10.02 秒共 10 帧（≈1 fps），通知标题采样约每秒一次（04:50→04:46）；⑩ `adb logcat -d -b crash` 无应用 FATAL/ANR 记录 |
| 兼容性验收（Android 8.0 / API 26 模拟器） | 沿用 v1.0.0 验收结论 **5 / 5 项通过**：安装、冷启动渲染、前台服务通知、统计页时间格式化、无崩溃（历史基线，v1.2.8 未重跑） |

> **口径说明（v1.2.8）**：上表中 v1.2.7 及更早版本的验证行保留了当时的验收记录；其中关于「待机也显示圆球 / 独立浮窗前台服务 / 独立倒计时圆球通知」的描述已被 v1.2.8 的 A 口径取代，当前行为以「运行时验收（v1.2.8 新增，…）」一行与 [QA 报告](docs/QA_REPORT.md) 场景 63–72 为准。

**可直接安装的产物**：`dist/FocusTomato-v1.2.8.apk`（official release 构建，2,322,679 字节，SHA-256 `72E6109C047CF353872BF550E75910BD7918010555E43A769EBAF45FDB9C52E5`；`dist/` 同时保留 v1.2.0–v1.2.7 历史版本）。

详细验收过程、截图证据、统计口径对照与未覆盖项见 [docs/QA_REPORT.md](docs/QA_REPORT.md)；基线截图位于 `docs/qa/`，v1.1.0 首页快捷设置截图位于 `docs/home-quick-settings/`，v1.2.0 统计明细与兜底提醒截图位于 `docs/qa/`（`stats_v120_*.png`、`alarm_fallback_notification.png`），v1.2.1 修复对比截图位于 `docs/qa/`（`stats_detail_landscape_before.png`、`stats_detail_landscape_after.png`、`stats_recent_crossday.png`、`stats_detail_crossday_portrait.png`）；v1.2.2 后台结束提醒证据截图位于 `docs/qa/`（`v122_bg_notification.png`、`v122_break_notification.png`）；v1.2.3 数据备份与迁移截图位于 `docs/qa/`（`v123_settings_data.png`、`v123_import_confirm.png`、`v123_restored_stats.png`）；v1.2.4 手动补记截图位于 `docs/qa/`（`v124_manual_sheet.png`、`v124_manual_validation.png`、`v124_manual_saved.png`、`v124_manual_task_picker.png`、`v124_stats_top.png`、`v124_task_progress.png`、`v124_detail_manual.png`、`v124_empty_state_fab.png`、`v124_import_restored_stats.png`、`v124_import_recent.png`）；v1.2.5 手动记录编辑与删除截图位于 `docs/qa/`（`v125_recent_list_edit_hint.png`、`v125_edit_sheet.png`、`v125_edited_saved.png`、`v125_detail_reopened_after_edit.png`、`v125_delete_confirm.png`、`v125_stats_after_delete.png`、`v125_transfer_task_counts.png`、`v125_import_restored.png`、`v125_import_restored_stats.png`）；v1.2.6 统计页 UI 升级截图位于 `docs/qa/`（`v126_stats_top.png`、`v126_stats_charts.png`、`v126_stats_recent.png`、`v126_stats_dark_top.png`、`v126_stats_dark_charts.png`、`v126_stats_empty.png`、`v126_detail_sheet.png`、`v126_after_add.png`、`v126_timer_nav.png`）；v1.2.7 常驻倒计时圆球与浮窗设置截图位于 `docs/qa/`（`v127_settings_floating.png`、`v127_orb_home.png`、`v127_orb_expanded.png`、`v127_orb_over_clock.png`，均为历史版本行为）；**v1.2.8 圆球浮窗按需显示截图位于 `docs/qa/`（`v128_idle_home.png`、`v128_running_home_orb.png`、`v128_expanded.png`、`v128_paused.png`、`v128_after_skip.png`、`v128_open_app.png`、`v128_dragged_right.png`、`v128_expanded_right.png`、`v128_settings_floating.png`、`v128_settings_off.png`、`v128_disabled_home.png`、`v128_stopped_home.png`、`v128_orb_reenabled.png`）**。

> **签名说明**：当前构建环境的密钥生成被安全策略禁止，因此 `dist/` 中的 APK 使用 Android **debug 证书**签名（可正常安装调试，**不可上架应用商店**）。正式发布时，在工程根目录放置 `keystore.properties`（`storeFile` / `storePassword` / `keyAlias` / `keyPassword`）后重新执行 `tools\build.cmd -Task assembleRelease` 即可自动使用正式签名，无需修改代码。
