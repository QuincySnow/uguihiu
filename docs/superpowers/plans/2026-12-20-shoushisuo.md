# 守时锁 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 交付 `dist/ShouShiSuo.apk`：到达每日设定时段后只允许微信/电话/联系人/相机，支持 Device Owner 硬锁与普通无障碍两种模式。

**Architecture:** 单 Activity（设置页/锁定页按状态切换）+ 前台服务调度 + 无障碍服务全屏遮罩；Device Owner 时改用 Lock Task、持久化 HOME 与用户限制。两者共用 `Schedule`、`Prefs`、`LockUi`。

**Tech Stack:** Java 11 source, Android SDK framework views, `aapt2`/`javac`/`d8`/`apksigner`, no third-party libs.

**Spec:** `docs/superpowers/specs/2026-12-20-shoushisuo-design.md`

## Global Constraints

- 锁定期间无任何提前解锁入口、无 PIN、无跳过按钮。
- 默认白名单四类全选；未安装时显示“未安装”。
- `start == end` 不允许启用；窗口为 `[start, end)`，支持跨午夜。
- 硬锁限制列表与 Spec 完全一致；解除时全部清除。
- 无 INTERNET 权限，无第三方依赖；minSdk 26, targetSdk 34, compileSdk 36。
- 包名 `com.uguihiu.lock`，应用名“守时锁”。

## Review Focus

- 跨午夜窗口及恰好处于 end 分钟的边界 → `Schedule` 断言覆盖。
- 时段内启用 → 立即进入锁定页，不显示可停止的设置页。
- 硬锁下 HOME/Back/Recents/设置/改时间/安全模式/卸载 → Lock Task + 限制 + 持久化 HOME 覆盖。
- 标准模式白名单应用打开（如键盘弹出）不应被遮罩误盖 → 只监听 `TYPE_WINDOW_STATE_CHANGED`，忽略本应用包名。
- 服务被杀/重启/开机 → 前台服务 START_STICKY + BootReceiver 重新进入锁定。

---

### Task 1: 核心逻辑与测试

**Files:** Create `app/src/com/uguihiu/lock/Schedule.java`, `app/src/com/uguihiu/lock/Prefs.java`, `tools/TestCore.java`.

**Interfaces:** `Schedule.inWindow(int,int,int):boolean`, `Schedule.endEpochMillis(long,int,int):long`, `Schedule.minuteOfDay(long):int`, `Schedule.parseMinutes(String):int`, `Schedule.formatMinutes(int):String`.

- [ ] 写 `TestCore`：22:00–07:00 在 23:00/02:00 内，07:00/12:00 外；08:00–09:00 在 08:00 内、09:00 外；`start==end` 为 false；endEpoch 跨午夜落在次日 07:00。
- [ ] 用纯 Java 运行 `TestCore`，先失败后通过。
- [ ] `Prefs` 用 SharedPreferences 保存开关、起止分钟、四个白名单布尔值（默认全 true）。

### Task 2: 资源与界面

**Files:** `AndroidManifest.xml`, `res/values/*`, `res/drawable/*`, `res/layout/activity_main.xml`, `view_lock.xml`, `item_allow_row.xml`, `item_lock_tile.xml`, `res/xml/*`.

- [ ] 浅色设置页控件 id：`mode_badge/mode_title/mode_desc/start_time/end_time/allow_list/btn_accessibility/btn_mode_help/btn_toggle/settings_scroll/lock_container`。
- [ ] `LockUi` 提供 `static LockUi attach(Context, FrameLayout, List<AppType>)`、`update(long endEpoch)`，与 `AppType`（WECHAT/PHONE/CONTACTS/CAMERA）的色块字形、启动 Intent 解析。
- [ ] 锁定页深色全屏、倒计时大字、应用图块、底部“到点自动解锁，期间不可提前退出”。

### Task 3: 锁定控制、服务与无障碍

**Files:** `LockController.java`, `LockService.java`, `BootReceiver.java`, `LockAdminReceiver.java`, `BlockAccessibilityService.java`, `MainActivity.java`.

- [ ] `LockController`: `isLockedNow`, `isDeviceOwner`, `applyHardLock`, `exitLock`, `allowedPackages`, `sync`；播发 `ACTION_REFRESH` 给无障碍服务。
- [ ] `MainActivity`: onResume/onNewIntent 决定显示设置或锁定；锁定页每秒刷新，到点 `exitLock` 并回桌面；锁定页忽略 Back。
- [ ] `LockService`: 前台服务每秒 sync、更新通知；START_STICKY；开机/更新后重启。
- [ ] `BlockAccessibilityService`: 仅标准模式且锁定时，对非白名单前台包显示全屏 overlay；白名单/本应用/keyguard 不显示；结束自动移除。

### Task 4: 构建、签名与验证

**Files:** `build.sh`, `keystore/`, `README.md`, `dist/ShouShiSuo.apk`.

- [ ] `build.sh` 编译资源、生成 R.java、javac、d8、zipalign、apksigner。
- [ ] `apksigner verify` 通过；`aapt2 dump badging` 确认包名、版本、权限、min/target SDK。
- [ ] 运行 `TestCore` 全部断言通过。
- [ ] 如模拟器可得：安装、授予无障碍后验证标准模式锁定与结束解锁；`dpm set-device-owner` 后验证硬锁 Lock Task、限制与恢复。
- [ ] README 写清安装、普通/硬锁激活步骤、绕过边界、卸载方法。
