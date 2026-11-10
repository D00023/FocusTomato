番茄专注 FocusTomato v1.1.0（Android）

文件：FocusTomato-v1.1.0.apk
大小：2035111 字节
SHA-256：83D3EB76EA4FD3EAE6F59D35986B4229AB70890AD5E69FD0728848C7EAE839D3
包名：com.focus.tomato
版本：versionCode 2 / versionName 1.1.0
支持：Android 8.0（API 26）及以上
构建：release（R8 + 资源压缩），无网络权限，数据仅存本机

安装：
  adb install -r FocusTomato-v1.1.0.apk
或在手机上直接点击 APK 安装（需允许"安装未知来源应用"）。

签名说明：
  当前构建环境的安全策略禁止创建 keystore，本包使用 Android Debug 证书签名，
  可正常安装与体验，但不能用于应用商店上架。正式发布请在工程根目录放置
  keystore.properties（storeFile/storePassword/keyAlias/keyPassword）后重新执行
  tools\build.cmd -Task assembleRelease，APK 会自动改用正式签名。

小米超级岛：
  本版本内置小米 HyperOS 焦点通知 / 超级岛适配（客户端本地实现，无需联网、
  不依赖 MiPush）。在 HyperOS 2/3 设备上，需应用在小米开放平台开通"小米超级岛"
  服务并配置 App Id（根目录 gradle.properties: xiaomiAppId=xxx），且用户已在
  系统设置中允许本应用的实况展示；未满足条件时自动降级为普通通知，计时不受影响。

详细说明见 README.md 第 2.7 / 7 节与 docs/QA_REPORT.md。
