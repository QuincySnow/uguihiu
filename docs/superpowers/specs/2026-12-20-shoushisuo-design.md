# 守时锁（ShouShiSuo）设计

## 目标

一个极简 Android 自控应用：用户设定每天的锁定开始/结束时间与白名单；到达开始时间后，白名单以外的应用、设置、卸载入口一律不能使用，直到结束时间自动解除。锁定期间**没有任何提前解锁、家长密码或跳过按钮**。

## 非目标

- 不做家长远程控制、云端同步、账号、统计、社交。
- 不限制白名单应用内部内容（如微信视频号、小程序）。
- 不做提前解锁；忘记时间只能等到结束。
- 不防止物理 Recovery / fastboot 刷机或清除数据。

## 约束与事实

- 普通 APK 无法单靠自身阻止卸载或安全模式；真正硬锁需要 Device Owner + Lock Task Mode（Android 5.0+，一次性 `adb` 激活，要求设备无账号或恢复出厂）。
- 硬锁模式限制：`DISALLOW_SAFE_BOOT`、`DISALLOW_FACTORY_RESET`、`DISALLOW_ADD_USER`、`DISALLOW_CONFIG_DATE_TIME`、`DISALLOW_APPS_CONTROL`、`DISALLOW_INSTALL_UNKNOWN_SOURCES`（及 API 29+ 的 `..._GLOBALLY`）、`DISALLOW_DEBUGGING_FEATURES`；`setLockTaskPackages` 只含本应用与白名单应用；`setLockTaskFeatures` 只开 HOME；用持久化默认 HOME 把桌面固定为本应用。
- 普通模式使用无障碍服务监听前台窗口；锁定期间对非白名单窗口盖全屏 `TYPE_ACCESSIBILITY_OVERLAY`，白名单应用正常显示。它可被安全模式、强行停止、卸载、撤销无障碍绕过，UI 中明确告知。
- 一个 APK 自动识别：`isDeviceOwnerApp` 为真即硬锁，否则普通模式。

## 方案选择

1. 仅普通无障碍拦截：门槛低，但无法满足“必然尝试绕过”的抗绕过要求。否。
2. 仅 Device Owner 硬锁：最抗绕过，但激活门槛高，未激活时完全不能用。否。
3. **两者都做、自动识别（已选）**：同一 APK，硬锁优先，普通模式兜底；核心逻辑与界面复用。

## 行为设计

- 周期：每天重复的 `[start, end)`，支持跨午夜（如 22:00–07:00）；`start == end` 非法，不允许启用。
- 在时段内启用会立即锁定；结束时间到后自动解除。锁定期间设置界面不可见，无法停止守护。
- 白名单固定四类，默认全选：微信（`com.tencent.mm`）、电话（默认拨号器）、联系人（联系人应用）、相机（系统相机）；未安装的应用在锁屏上置灰显示“未安装”。
- 时间比较使用设备本地时间；硬锁关闭改时间与 USB 调试，防止常见绕过。
- 前台服务每秒检查状态并维持通知；开机广播与 `MY_PACKAGE_REPLACED` 重启服务；硬锁期间默认 HOME 指向本应用，开机回到锁定界面并重新进入 Lock Task。
- 退出锁定时清除全部限制、清掉持久化 HOME 并启动原桌面。

## 界面

- 设置页（浅色、单页、圆角卡片、单一墨绿主色）：标题与状态徽标、锁定时段（两个系统时间选择器）、到点允许（四行带色块字形的应用开关）、当前模式与激活说明、主按钮“启用守护/停止守护”、底部“无网络权限 · 不收集数据”。
- 锁定页（深色全屏，设置页与无障碍遮罩共用同一布局）：顶部“守时锁 · 锁定中”，大号倒计时“HH:MM:SS”，副标题“距自动解锁 · 07:00 结束”，白名单应用大图块（点击直接打开），底部说明“到点自动解锁，期间不可提前退出”。
- 硬锁激活说明弹窗：恢复出厂/跳过账号 → 开 USB 调试 → 电脑执行 `adb shell dpm set-device-owner com.uguihiu.lock/.LockAdminReceiver` → 成功标志；附复制命令按钮与普通模式限制说明。

## 技术选型

- 纯 Java + Android Framework Views，无第三方依赖、无 AndroidX、无 INTERNET 权限。
- 最低 API 26，targetSdk 34，compileSdk 36；`aapt2` + `javac` + `d8` + `apksigner` 手工构建，输出 `dist/ShouShiSuo.apk`。
- 纯 Java 类 `Schedule` 用独立断言测试覆盖跨午夜、边界、倒计时终点；APK 用 aapt2/apksigner 与模拟器（如可用）验证。
