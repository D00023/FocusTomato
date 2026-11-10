# 番茄专注 · FocusTomato

一款纯本地、无广告的安卓番茄钟应用：用 25 分钟的专注，种出属于你的番茄。

| 项目 | 说明 |
| --- | --- |
| 应用名称 | 番茄专注（FocusTomato） |
| 版本 | 1.0.0（versionCode 1） |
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
- **一切都在本机**：应用不申请网络权限，没有账号、没有广告、没有第三方统计 SDK；任务、番茄记录、设置只存在你自己的手机上。
- **开箱即用的专注闭环**：开始 → 完成 → 自动进入休息 → 自动开始下一个番茄，全流程可配置；今日目标让进度一目了然。
- **看得见的成长**：今日概览、连续天数、近 7 天柱状图、近 30 天热力图、24 小时专注分布，用数据告诉你时间花在了哪里。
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
| 今日目标 | 设置每日番茄数目标，首页展示「已完成 / 目标」进度与达成提示 |
| 关联任务 | 计时页可绑定一个当前任务，完成番茄时自动为该任务累计进度 |
| 屏幕常亮 | 停留在番茄钟页面时可保持屏幕不熄灭 |

### 任务

- 新建 / 编辑任务：名称、备注、预估番茄数（1 个番茄 ≈ 你的专注时长）。
- 标记完成、恢复为待办、删除任务（删除任务不影响历史专注记录）。
- 任务进度条：按「已完成番茄数 / 预估番茄数」展示。
- 设为当前专注任务，计时页同步显示任务标题。
- 任务列表支持空态引导与「已完成 N」分组计数。

### 统计

- 今日概览：番茄数、专注分钟、完成任务数。
- 连续专注天数：当天至少完成 1 个番茄即视为有效，今天尚未开始不算断签。
- 近 7 天每日专注分钟数柱状图；近 30 天专注热力图（颜色越深专注越多）。
- 24 小时分布：今天的专注时段分布与「最专注时段」。
- 最近专注记录列表（已完成 / 未完成 / 未关联任务）。
- 累计专注分钟、累计番茄数与日均专注分钟（随今日概览、24 小时分布卡片展示）。

### 设置

- 计时：专注时长、短休息时长、长休息时长、长休息周期。
- 提醒：提示音开关、4 种内置提示音（清脆铃声 / 柔和钟声 / 木质敲击 / 电子提示）与逐项试听、振动开关。
- 通用：屏幕常亮、每日目标（1–48）、主题模式（跟随系统 / 浅色 / 深色）、动态取色（Android 12+）。
- 数据：清空统计数据（删除全部专注记录，任务与设置保留）。
- 关于：应用图标与版本号、隐私说明。

### 通知与后台

- 计时进行中以前台服务常驻通知展示当前阶段与剩余时间，通知内可直接控制计时：运行中提供「暂停 / 跳过 / 停止」，暂停时提供「继续 / 跳过 / 停止」（Android 13+ 需授予通知权限）。
- 切换到后台、锁屏、息屏后计时继续；回到应用时进度与通知状态保持一致。
- 进程被系统回收后重新打开，应用根据本地快照补算离线流逝时间；已结束的阶段会被补录进统计（最多丢失约 5 秒快照窗口内的进度）。

### 小米超级岛 / 焦点通知（HyperOS 2/3）

- 在小米 HyperOS 2（焦点通知）与 HyperOS 3（超级岛）上，计时进行中会把阶段、剩余时间、当前任务与暂停状态同步到状态栏胶囊和通知卡片的实况区域；暂停时倒计时冻结，结束/停止后自动收起。
- 采用官方「客户端本地实现」：只给普通通知附加 `miui.focus.param` 参数（可选附带图标 Bundle 与动作 Bundle），**不依赖小米推送 SDK、不需要联网、不新增权限**。
- 应用启动时自动探测系统能力（焦点通知协议版本、岛特性开关、焦点通知权限），日志 tag 为 `XiaomiIsland`；非小米设备、旧版系统或用户未授权时**静默降级为普通常驻通知**，计时与统计行为完全一致。
- 真机展示前置条件：在小米开放平台开通「小米超级岛」服务并配置 App Id（配置方法见 [7.5 节](#75-小米超级岛hyperos配置)）、设备系统为 HyperOS 2 或 3、用户已允许本应用的实况展示。

### 数据

- 任务、专注会话记录：SQLite（`SQLiteOpenHelper`，无 Room / KSP）。
- 设置项：DataStore Preferences。
- 计时快照：SharedPreferences（仅用于崩溃/进程回收后恢复，不参与备份）。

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
| 小米适配 | HyperOS 焦点通知 / 超级岛：原生通知 extras（`miui.focus.param` / `miui.focus.pics` / `miui.focus.actions`）+ SystemProperties/System 能力探测与降级，无第三方 SDK、无网络 |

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
│       │   ├── AndroidManifest.xml   # 权限、MainActivity、前台服务、通知按钮接收器
│       │   ├── java/com/focus/tomato/
│       │   │   ├── TomatoApp.kt      # Application，初始化容器
│       │   │   ├── MainActivity.kt   # 单 Activity 入口
│       │   │   ├── AppContainer.kt   # 手工依赖装配
│       │   │   ├── core/             # 计时内核
│       │   │   │   ├── TimerEngine.kt        # 纯 Kotlin 计时状态机
│       │   │   │   ├── TimerManager.kt       # 计时编排：快照/落库/提示/服务
│       │   │   │   ├── TimerService.kt       # 前台服务 + 常驻通知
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
│       │   │   │   └── Timer.kt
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
│       └── test/java/com/focus/tomato/       # JVM 单元测试
├── docs/
│   ├── ARCHITECTURE.md               # 架构与协作契约
│   ├── 用户手册.md                   # 面向用户的使用说明
│   └── launcher_icon_preview.png     # 图标预览（安全区 / 裁切 / 主题图标 / 启动画面）
├── tools/
│   ├── build.cmd                     # 构建入口（Windows 包装器）
│   ├── build.ps1                     # 构建脚本（环境变量、串行锁、Gradle 调用）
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

:: 运行 JVM 单元测试（计时状态机、统计聚合、设置校验）
tools\build.cmd -Task testDebugUnitTest

:: 构建 Debug APK
tools\build.cmd -Task assembleDebug

:: 构建 Release APK（R8 混淆 + 资源压缩）
tools\build.cmd -Task assembleRelease

:: 静态检查
tools\build.cmd -Task lintDebug

:: 清理构建产物
tools\build.cmd -Task clean
```

任务可用值：`compileDebugKotlin`（默认）、`assembleDebug`、`assembleRelease`、`testDebugUnitTest`、`lintDebug`、`clean`。其他 Gradle 参数可通过 `-ExtraArgs` 传递。

**产物路径**

| 构建类型 | 输出 |
| --- | --- |
| Debug | `app/build/outputs/apk/debug/app-debug.apk` |
| Release | `app/build/outputs/apk/release/app-release.apk` |

输出文件名以 Gradle 实际配置为准。首次构建需要下载 Gradle/AGP/Compose 依赖，耗时较长；后续增量构建会快很多。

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

若根目录没有 `keystore.properties`，Release 构建会**回退使用 debug 签名**，生成的 `app-release.apk` 仍可安装体验，但不适合正式发布或覆盖升级（不同签名无法互相覆盖安装）。

### 7.4 发布提醒

- 正式发布请妥善备份 `.keystore`、别名与密码：同一应用后续升级必须使用同一签名，否则用户无法覆盖安装。
- Release 产物已开启 R8，提示音通过 `res/raw/keep.xml` 中的 `tools:keep="@raw/*"` 防止被资源压缩误删。

### 7.5 小米超级岛（HyperOS）配置

应用已内置小米 HyperOS 2「焦点通知」与 HyperOS 3「超级岛」的客户端适配，采用官方**客户端本地实现**，不需要集成 MiPush、也不需要联网：

- 构建时通过 `manifestPlaceholders` 注入 `com.xiaomi.xms.APP_ID` 与 `com.xiaomi.xms.BUILD_TYPE_DEBUG`（debug 构建为 `true`、release 为 `false`）。
- 如需在真机展示实况，请在小米开放平台完成：企业开发者认证、应用在架、开通「小米超级岛」服务、提交场景方案并通过审核，然后把生成的 App Id 配置到工程根目录 `gradle.properties`：

  ```properties
  xiaomiAppId=你的小米AppId
  ```

  未配置时占位符为空串：普通设备毫无影响，小米设备自动降级为普通通知。
- 设备侧需在「设置 → 通知与状态栏 → 实况通知 / 超级岛」中允许本应用的展示；HyperOS 2 显示为焦点通知，HyperOS 3 显示为超级岛。
- 开发阶段可用小米开放平台提供的按 OAID 设备白名单（最多 10 台、有效期 30 天）在审核通过前验证真机效果。

---

## 8. 安装与运行

### 8.1 通过 ADB 安装

```bat
:: 确认设备已连接并授权调试
adb devices

:: 安装 Debug 包（-r 覆盖安装并保留数据）
adb install -r app\build\outputs\apk\debug\app-debug.apk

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
- **清空数据**：应用内「设置 → 数据 → 清空统计数据」会永久删除全部专注记录（任务与设置保留）；卸载应用或在系统设置中「清除数据」会删除全部本地数据，且无法恢复。

---

## 10. 版本信息

| 版本 | versionCode | 说明 |
| --- | --- | --- |
| 1.0.0 | 1 | 首个正式版本：计时器、任务、统计、设置、通知与后台计时、4 种内置提示音、自适应应用图标与启动页 |
| 1.1.0 | 2 | 新增小米 HyperOS 焦点通知 / 超级岛适配（客户端本地实现、无网络、自动降级），其余功能与 1.0.0 一致 |

---

## 11. 相关文档与资源

- [用户手册](docs/用户手册.md)：面向普通用户的完整使用说明与常见问题。
- [小米应用商店上架操作清单](docs/小米应用商店上架操作清单.md)：企业主体、软著、正式签名、备案口径与小米超级岛开通流程。
- [架构与协作契约](docs/ARCHITECTURE.md)：模块划分、分层设计、质量要求与开发约定。
- [图标预览](docs/launcher_icon_preview.png)：安全区、圆形/方圆裁切、主题图标、启动画面与多尺寸可读性。
- 提示音资源：`app/src/main/res/raw/{bell,chime,wood,digital}.wav`（44.1 kHz / 16 bit / 单声道，峰值约 -3 dBFS）。
- 提示音生成脚本：`tools/gen_sounds.py`，纯 Python 标准库实现，可复现生成并自检：

  ```bat
  python tools\gen_sounds.py               :: 重新生成全部提示音
  python tools\gen_sounds.py --verify-only :: 仅对现有文件做规格自检
  ```
---

## 12. 验证与交付（v1.1.0）

本版本已完成构建、单元测试与 Android 运行时（模拟器）验收：

| 项目 | 结果 |
| --- | --- |
| 源码编译 `compileDebugKotlin` | 通过，0 error |
| JVM 单元测试 `testDebugUnitTest` | **52 / 52 通过**（计时状态机 22、统计 16、设置范围 7、小米超级岛参数 7） |
| Release 构建 `assembleRelease` | 通过，`app-release.apk` 2,035,111 字节（R8 + 资源压缩） |
| Debug 构建 `assembleDebug` | 通过，`app-debug.apk` 18,232,667 字节 |
| 签名校验 `apksigner verify` | 通过（APK Signature Scheme v2） |
| Lint 检查 | 0 error / 44 warning（未使用资源与刻意设计的反射/同步写盘提示） |
| 运行时验收（Android 15 / API 35 模拟器） | **19 / 19 场景通过**（回归执行）：启动、计时、暂停、通知栏动作、长短休息、任务、统计、进程被杀恢复、持久化、深色主题 |
| 小米超级岛降级验证（API 35 模拟器） | 通过：能力探测输出 `Capability(protocolVersion=0, islandSupported=false, focusPermissionGranted=false)`，附加逻辑自动跳过；通知、暂停等原有能力无回归、无崩溃 |
| 兼容性验收（Android 8.0 / API 26 模拟器） | 5 / 5 项通过：安装、冷启动渲染、前台服务通知、统计页时间格式化、无崩溃 |

**可直接安装的产物**：`dist/FocusTomato-v1.1.0.apk`（release 构建，SHA-256 `83D3EB76EA4FD3EAE6F59D35986B4229AB70890AD5E69FD0728848C7EAE839D3`）。

小米超级岛证据与限制：参数构建逻辑由 7 个 JVM 单测覆盖（OS2/OS3 结构差异、JSON 转义、3072 字节上限、暂停文案、能力判定组合）；运行时在非小米模拟器上验证了「自动降级、不崩溃」。本机没有小米 HyperOS 真机、也未在小米开放平台开通服务，**超级岛的真机视觉效果尚未实机验证**，需在满足第 7.5 节条件的小米设备上复核（验证截图位于 `docs/xiaomi_qa/`）。

详细验收过程、截图证据、统计口径与未覆盖项见 [docs/QA_REPORT.md](docs/QA_REPORT.md)。

> **签名说明**：当前构建环境的密钥生成被安全策略禁止，因此 `dist/` 中的 APK 使用 Android **debug 证书**签名（可正常安装调试，**不可上架应用商店**）。正式发布时，在工程根目录放置 `keystore.properties`（`storeFile` / `storePassword` / `keyAlias` / `keyPassword`）后重新执行 `tools\build.cmd -Task assembleRelease` 即可自动使用正式签名，无需修改代码。
