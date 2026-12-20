# 守时锁（ShouShiSuo）

一个极简 Android 自控应用：设定每天的锁定开始/结束时间，到点后只允许白名单应用（微信、电话、联系人、相机，可逐项取消），其余应用、设置、卸载入口全部拦下，直到结束时间自动解除。**锁定期间没有任何提前解锁、密码或跳过按钮。**

当前 APK：`dist/ShouShiSuo.apk`（包名 `com.uguihiu.lock`，minSdk 26 / targetSdk 34，约 54 KB，纯 Java + Android Framework，无第三方依赖、无网络权限）。

## 使用

1. 安装：`adb install -r dist/ShouShiSuo.apk`，或把 APK 传到手机允许未知来源安装。
2. 打开应用，设定“开始/结束”时间（每天重复，支持跨午夜，如 22:00–07:00；开始与结束不能相同），按需取消白名单里的某一项。
3. 点底部“启用守护”。若当前已在时段内，会立即锁定。
4. 锁定页显示倒计时和可用应用，点图块直接打开；按 Home/Back/最近任务都无法离开，设置和卸载入口被遮住。结束时间到后自动解除并回到桌面。
5. 不在锁定时段时，可在设置页底部点“停止守护”关闭。

## 两种模式（自动识别）

应用启动后自动检测自己是否为 Device Owner：

### 普通模式（未激活硬锁）

- 通过无障碍服务监听前台窗口，对非白名单应用盖一层全屏锁定遮罩。
- 首次启用前需要手动开启“守时锁”的无障碍服务；在时段外点“启用守护”时才会申请通知权限（拒绝也不影响拦截）。
- **可被绕过**：安全模式、强行停止、卸载、撤销无障碍、清除数据都可能解除。应用内已明确标注。

### 硬锁模式（Device Owner）

一次性激活（通常需要备用机，或先恢复出厂并跳过所有账号登录）：

1. 备份数据并恢复出厂；开机时跳过 Wi‑Fi 与所有账号登录。
2. 设置里连续点“版本号”开启开发者选项，打开 USB 调试。
3. 数据线连电脑并执行：

   ```bash
   adb shell dpm set-device-owner com.uguihiu.lock/.LockAdminReceiver
   ```

4. 看到 `Success` 后打开“守时锁”，顶部显示“硬锁已激活”即可。

锁定期间生效的全部限制：

- Lock Task 只允许本应用与白名单应用；HOME 键固定回锁定页，关闭最近任务、通知栏、控制中心/关机菜单与键盘锁。
- 用户限制：禁止安全模式、恢复出厂、添加用户、修改日期时间、应用管理（卸载/强行停止/清除数据）、安装未知来源、USB 调试。
- 白名单解析：官方微信 `com.tencent.mm`、系统默认拨号器（`ACTION_DIAL`）、系统联系人（`ACTION_VIEW` + MIME `vnd.android.cursor.dir/contact`，优先 contacts 包，避免落到 IntentResolver）、系统相机（`STILL_IMAGE_CAMERA`）；另允许运行权限弹窗（permissioncontroller）以及在勾选电话时的系统电话/来电/紧急呼叫界面，避免白名单应用首次授权或来电被遮罩挡住。
- 部分 OEM（如 vivo/iQOO）把“电话”和“联系人”合并在同一个包 `com.android.contacts` 里：两者会显示为两个入口并分别启动拨号盘和联系人，但白名单按包放行，**勾选其中任意一个就会同时放行该包的电话与联系人**。在已连接的 vivo V2352A 上实测：电话=`com.android.contacts/com.android.dialer.BBKTwelveKeyDialer`，联系人=`com.android.contacts/.activity.PeopleActivity`，相机=`com.android.camera/.GoogleAppTransitCameraActivity`，微信=`com.tencent.mm`。
- 结束时清除上述全部限制，把默认桌面重新固定回原来的桌面并返回。

注意事项与无法防止的情况：

- **USB 调试在首次锁定后被关闭；解锁后如仍需 adb，要在开发者选项中手动重新打开。**
- 硬锁仍无法防止：物理按键进入 Recovery/fastboot 刷机或清除数据。
- 白名单应用内部内容（微信视频号、小程序、朋友圈等）不做限制；微信分身/双开包名不识别。
- 移除硬锁（结束锁定后）：`adb shell dpm remove-active-admin com.uguihiu.lock/.LockAdminReceiver`
- 若结束锁定后没有回到原桌面或状态异常，重启一次即可触发应用自检（会清理残留限制并恢复桌面）。

## 构建与测试

依赖：JDK 17+（已在 JDK 27 验证）、Android SDK `platforms/android-36` 与 `build-tools/36.0.0`（`ANDROID_SDK_ROOT` 指向 SDK）。

```bash
./test.sh    # 纯 JVM 断言：Schedule 21 项，覆盖跨午夜、边界、非法输入
./build.sh   # aapt2 compile/link → javac → d8 → zipalign → apksigner
```

产物：`dist/ShouShiSuo.apk`；签名密钥首次构建时生成在 `keystore/signing.jks`（自用签名，默认密码 `shoushisuo`，可用环境变量 `KS_PASS` 覆盖；不要用于应用商店发布）。

## 代码结构

- `app/src/com/uguihiu/lock/Schedule.java`：纯 Java 的每日时段计算（`[start, end)`，支持跨午夜）。
- `Prefs.java`：SharedPreferences 封装（启用、时段、白名单、原桌面、硬锁标记）。
- `AllowedApps.java`：四类白名单解析、缓存与启动。
- `LockController.java`：锁定判定、硬锁限制的施加/释放、原桌面恢复、无障碍开关检测。
- `LockService.java`：前台服务，每秒同步状态与通知；`BootReceiver.java` 开机/更新后重启。
- `BlockAccessibilityService.java`：普通模式的全屏遮罩（配置变化时重建）。
- `MainActivity.java`：单 Activity 两态——设置页 / 锁定页；edge-to-edge 与 insets、预测性返回（API 33+ 仅在锁定页拦截 Back）。
- `LockUi.java`：锁定页构建（设置页与遮罩共用；`fontScale >= 1.3` 时自动切单列，标签不截断）。
- `res/values/` 与 `res/values-night/`：浅色/深色两套配色与主题。
- `tools/TestCore.java`：时段逻辑断言。

## 隐私与权限

- 无 `INTERNET` 权限，不收集、不上传任何数据。
- 权限仅用于功能：`RECEIVE_BOOT_COMPLETED`（到点自动恢复守护）、`FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE`（常驻调度与状态通知）、`POST_NOTIFICATIONS`（状态通知，可选）、无障碍与 Device Admin（分别用于普通/硬锁模式）。
- 全部设置只保存在应用私有 SharedPreferences。

## 验证记录（Android 16 AVD，Pixel 5 配置）

- `./test.sh`：21/21 通过。
- 普通模式：启用时要求无障碍；到点自动锁定并盖住桌面/设置；白名单“电话”可从锁定页打开；Home/Back 无法离开；到点自动解除。
- 硬锁模式：`dpm set-device-owner` 成功；到点自动进入 Lock Task 锁定页（倒计时正常，ADB 因 USB 调试关闭而断开）；结束时间到后自动解除并回到原桌面（Launcher3）。
- 首次启动不再弹通知权限框，状态栏正常；深色模式、200% 字体、快捷操作吸底按钮均截图核对。
- 未完成：物理真机验证、硬锁“锁定中重启”场景的真机端到端验证、TalkBack 实机走查、性能剖析。
