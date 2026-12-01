番茄专注 FocusTomato v1.1.0
===========================

包名        : com.focus.tomato
版本        : versionName 1.1.0 / versionCode 2
系统要求    : Android 8.0 (API 26) 及以上
文件        : FocusTomato-v1.1.0.apk
大小        : 2045319 字节
SHA-256     : 7D9BC46C5E05B7AFAC0B7DB4C508F5F4CD96B350ABCAD7D1821C0ABD6CA2F983
签名        : Android Debug 证书（可安装调试，不可上架；正式发布请配置 keystore.properties 后重打包）

安装
----
adb install -r FocusTomato-v1.1.0.apk
或在手机上直接打开 APK 安装（需允许安装未知来源应用）。

v1.1.0 更新内容
---------------
- 番茄钟首页可直接修改单次专注时长（1-180 分钟，步长 5，预设 15/25/45/60）。
- 每日目标支持「按番茄数」（1-48 个）与「按专注时长 / 时间目标」（15-600 分钟）两种计量方式。
- 首页目标卡可点击修改目标，时间目标按当天已完成专注分钟数累计进度。
- 设置页每日目标与首页共用同一对话框，避免两处口径不一致。
- 本次未新增权限，数据仍全部保存在本机。

验收
----
JVM 单元测试 47/47 通过；Lint 0 error / 44 warning；API 35 模拟器 22/22 场景、
API 26 兼容性 5/5。详见 docs/QA_REPORT.md 与 docs/用户手册.md。
