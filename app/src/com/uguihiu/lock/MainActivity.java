package com.uguihiu.lock;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Insets;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;

/**
 * One screen, two states. Outside an active window it is the settings UI; inside an active
 * window (while guarding is enabled) it becomes the full-screen lock screen with no exit controls.
 */
public class MainActivity extends Activity {
    private static final String TAG = "ShouShiSuo";
    private static final int REQ_NOTIFICATIONS = 101;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<View> allowRows = new ArrayList<>();

    private View rootView;
    private View bottomBar;
    private ScrollView settingsScroll;
    private FrameLayout lockContainer;
    private TextView modeBadge;
    private TextView startTime;
    private TextView endTime;
    private TextView modeTitle;
    private TextView modeDesc;
    private Button btnAccessibility;
    private Button btnModeHelp;
    private Button btnToggle;
    private LockUi lockUi;
    private boolean lockShown = false;
    private boolean pendingEnable = false;
    private Object backCallback; // android.window.OnBackInvokedCallback on API 33+
    private int insetLeft;
    private int insetTop;
    private int insetRight;
    private int insetBottom;

    private final Runnable lockTick = new Runnable() {
        @Override
        public void run() {
            if (!lockShown) return;
            if (!LockController.isLockedNow(MainActivity.this)) {
                finishLock();
                return;
            }
            if (lockUi != null) lockUi.update(LockController.lockEndMillis(MainActivity.this));
            handler.postDelayed(this, 500L);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        setContentView(R.layout.activity_main);

        rootView = findViewById(R.id.root);
        bottomBar = findViewById(R.id.bottom_bar);
        settingsScroll = findViewById(R.id.settings_scroll);
        lockContainer = findViewById(R.id.lock_container);
        modeBadge = findViewById(R.id.mode_badge);
        startTime = findViewById(R.id.start_time);
        endTime = findViewById(R.id.end_time);
        modeTitle = findViewById(R.id.mode_title);
        modeDesc = findViewById(R.id.mode_desc);
        btnAccessibility = findViewById(R.id.btn_accessibility);
        btnModeHelp = findViewById(R.id.btn_mode_help);
        btnToggle = findViewById(R.id.btn_toggle);

        setupEdgeToEdge();
        applySettingsSystemBars();

        buildAllowRows();

        findViewById(R.id.row_start).setOnClickListener(v -> pickTime(true));
        findViewById(R.id.row_end).setOnClickListener(v -> pickTime(false));
        btnAccessibility.setOnClickListener(v -> openAccessibilitySettings());
        btnModeHelp.setOnClickListener(v -> showModeDialog());
        btnToggle.setOnClickListener(v -> onToggle());
    }

    /** API 30+: draw behind the bars and pad content from real insets; older versions keep the classic layout. */
    private void setupEdgeToEdge() {
        if (Build.VERSION.SDK_INT < 30) return;
        bottomBar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> applyScrollInsets());
        rootView.setOnApplyWindowInsetsListener((v, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            insetLeft = bars.left;
            insetTop = bars.top;
            insetRight = bars.right;
            insetBottom = bars.bottom;
            bottomBar.setPadding(insetLeft + Ui.dp(this, 20), Ui.dp(this, 10),
                    insetRight + Ui.dp(this, 20), Ui.dp(this, 10) + insetBottom);
            applyScrollInsets();
            if (lockShown) applyLockInsets();
            return insets;
        });
        rootView.requestApplyInsets();
    }

    private void applyScrollInsets() {
        if (Build.VERSION.SDK_INT < 30) return;
        int barHeight = Math.max(bottomBar.getHeight(), Ui.dp(this, 76));
        settingsScroll.setPadding(insetLeft, insetTop, insetRight, barHeight + Ui.dp(this, 12));
    }

    private void applyLockInsets() {
        if (lockUi == null || Build.VERSION.SDK_INT < 30) return;
        lockUi.root.setPadding(insetLeft + Ui.dp(this, 24), insetTop + Ui.dp(this, 28),
                insetRight + Ui.dp(this, 24), insetBottom + Ui.dp(this, 20));
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        render();
    }

    @Override
    public void onBackPressed() {
        // API 26-32 fallback; API 33+ uses the predictive-back callback registered only on the lock screen.
        if (lockShown) return;
        super.onBackPressed();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIFICATIONS && pendingEnable) enableGuard();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(lockTick);
        unregisterBackGuard();
        if (lockShown && LockController.isLockedNow(this)) {
            // Killed while locked: let the foreground service bring the lock screen back.
            LockController.markLockScreenGone();
        }
        super.onDestroy();
    }

    private void registerBackGuard() {
        if (Build.VERSION.SDK_INT < 33 || backCallback != null) return;
        OnBackInvokedCallback callback = () -> {
            // Back never leaves the lock screen; use a whitelisted tile instead.
        };
        backCallback = callback;
        getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
    }

    private void unregisterBackGuard() {
        if (Build.VERSION.SDK_INT >= 33 && backCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback((OnBackInvokedCallback) backCallback);
            backCallback = null;
        }
    }

    private void buildAllowRows() {
        LinearLayout list = findViewById(R.id.allow_list);
        LayoutInflater inflater = LayoutInflater.from(this);
        AppType[] types = AppType.values();
        for (int i = 0; i < types.length; i++) {
            final AppType type = types[i];
            View row = inflater.inflate(R.layout.item_allow_row, list, false);
            TextView glyph = row.findViewById(R.id.allow_glyph);
            Ui.applyGlyph(this, glyph, type, 40, 18);
            TextView label = row.findViewById(R.id.allow_label);
            label.setText(type.labelRes);
            CheckBox check = row.findViewById(R.id.allow_check);
            check.setChecked(Prefs.isAllowed(this, type));
            row.setOnClickListener(v -> {
                boolean next = !check.isChecked();
                check.setChecked(next);
                Prefs.setAllowed(this, type, next);
                updateAllowRow(row, type);
            });
            updateAllowRow(row, type);
            allowRows.add(row);
            list.addView(row);
            if (i < types.length - 1) {
                View divider = new View(this);
                divider.setBackgroundColor(getColor(R.color.divider));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 1));
                lp.setMarginStart(Ui.dp(this, 70));
                lp.setMarginEnd(Ui.dp(this, 16));
                divider.setLayoutParams(lp);
                list.addView(divider);
            }
        }
    }

    private void updateAllowRow(View row, AppType type) {
        CheckBox check = row.findViewById(R.id.allow_check);
        String state = getString(check.isChecked() ? R.string.allow_row_state_on : R.string.allow_row_state_off);
        row.setContentDescription(getString(type.labelRes) + "，" + state);
    }

    private void pickTime(boolean isStart) {
        int current = isStart ? Prefs.getStartMinute(this) : Prefs.getEndMinute(this);
        TimePickerDialog dialog = new TimePickerDialog(this, (view, hour, minute) -> {
            int s = Prefs.getStartMinute(this);
            int e = Prefs.getEndMinute(this);
            if (isStart) s = hour * 60 + minute;
            else e = hour * 60 + minute;
            if (s == e) {
                Toast.makeText(this, R.string.same_time_error, Toast.LENGTH_SHORT).show();
                return;
            }
            Prefs.setWindow(this, s, e);
            if (Prefs.isEnabled(this) && LockController.isLockedNow(this)) render();
            else refreshSettings();
        }, current / 60, current % 60, true);
        dialog.show();
    }

    private void onToggle() {
        if (Prefs.isEnabled(this)) {
            Prefs.setEnabled(this, false);
            LockService.stop(this);
            LockController.onDisabled(this);
            refreshSettings();
            Toast.makeText(this, R.string.stopped_toast, Toast.LENGTH_SHORT).show();
            return;
        }
        int start = Prefs.getStartMinute(this);
        int end = Prefs.getEndMinute(this);
        if (start == end) {
            Toast.makeText(this, R.string.same_time_error, Toast.LENGTH_SHORT).show();
            return;
        }
        boolean hard = LockController.isDeviceOwner(this);
        if (!hard && !LockController.isAccessibilityEnabled(this)) {
            showAccessibilityDialog();
            return;
        }
        // Ask for the status notification when the user acts, and never on top of an already-active window.
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                && !LockController.isLockedNow(this)) {
            pendingEnable = true;
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFICATIONS);
            return;
        }
        enableGuard();
    }

    private void enableGuard() {
        pendingEnable = false;
        if (Prefs.isEnabled(this)) return;
        Prefs.setEnabled(this, true);
        LockService.start(this);
        render();
    }

    private void render() {
        boolean locked = Prefs.isEnabled(this) && LockController.isLockedNow(this);
        if (!locked && LockController.isInLockTask(this)) {
            // The window ended while this activity was still in lock task; leave before drawing settings.
            handler.removeCallbacks(lockTick);
            LockController.exitLock(this, this);
            finish();
            return;
        }
        if (locked) showLock();
        else showSettings();
    }

    private void showLock() {
        if (!lockShown) {
            lockShown = true;
            if (lockUi == null) {
                lockUi = LockUi.build(this, false);
                lockContainer.addView(lockUi.root,
                        new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT,
                                FrameLayout.LayoutParams.MATCH_PARENT));
            }
            settingsScroll.setVisibility(View.GONE);
            bottomBar.setVisibility(View.GONE);
            lockContainer.setVisibility(View.VISIBLE);
            applyLockSystemBars();
            applyLockInsets();
            registerBackGuard();
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        lockUi.update(LockController.lockEndMillis(this));
        handler.removeCallbacks(lockTick);
        handler.post(lockTick);

        if (LockController.isDeviceOwner(this)) {
            LockController.applyHardLock(this);
            LockController.markLockScreenShown();
            if (!LockController.isInLockTask(this)) {
                try {
                    startLockTask();
                } catch (Exception e) {
                    Log.w(TAG, "startLockTask failed", e);
                }
            }
        }
    }

    private void showSettings() {
        if (lockShown) {
            lockShown = false;
            handler.removeCallbacks(lockTick);
            unregisterBackGuard();
            lockContainer.setVisibility(View.GONE);
            if (lockUi != null) {
                lockContainer.removeAllViews();
                lockUi = null;
            }
            settingsScroll.setVisibility(View.VISIBLE);
            bottomBar.setVisibility(View.VISIBLE);
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
        applySettingsSystemBars();
        refreshSettings();
    }

    private void applySettingsSystemBars() {
        boolean lightIcons = !Ui.isNight(this);
        int flags = lightIcons
                ? (View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR)
                : 0;
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarColor(Color.TRANSPARENT);
        } else {
            getWindow().setStatusBarColor(getColor(R.color.bg));
            getWindow().setNavigationBarColor(getColor(R.color.bg));
        }
        rootView.setBackgroundColor(getColor(R.color.bg));
        getWindow().getDecorView().setSystemUiVisibility(flags);
    }

    private void applyLockSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setStatusBarColor(Color.TRANSPARENT);
            getWindow().setNavigationBarColor(Color.TRANSPARENT);
        } else {
            getWindow().setStatusBarColor(getColor(R.color.lock_bg));
            getWindow().setNavigationBarColor(getColor(R.color.lock_bg));
        }
        rootView.setBackgroundColor(getColor(R.color.lock_bg));
        getWindow().getDecorView().setSystemUiVisibility(0);
    }

    /** Reached only when the window ended or guarding was disabled; there is no early-unlock call. */
    private void finishLock() {
        if (!lockShown) return;
        lockShown = false;
        handler.removeCallbacks(lockTick);
        unregisterBackGuard();
        LockController.exitLock(this, this);
        lockContainer.setVisibility(View.GONE);
        if (lockUi != null) {
            lockContainer.removeAllViews();
            lockUi = null;
        }
        bottomBar.setVisibility(View.GONE);
        if (!isFinishing()) finish();
    }

    private void refreshSettings() {
        startTime.setText(Schedule.formatMinutes(Prefs.getStartMinute(this)));
        endTime.setText(Schedule.formatMinutes(Prefs.getEndMinute(this)));

        AppType[] types = AppType.values();
        for (int i = 0; i < allowRows.size() && i < types.length; i++) {
            View row = allowRows.get(i);
            CheckBox check = row.findViewById(R.id.allow_check);
            check.setChecked(Prefs.isAllowed(this, types[i]));
            updateAllowRow(row, types[i]);
        }

        boolean hard = LockController.isDeviceOwner(this);
        boolean enabled = Prefs.isEnabled(this);
        if (hard) {
            modeBadge.setText(R.string.badge_hard);
            modeBadge.setBackgroundResource(R.drawable.bg_chip_ok);
            modeBadge.setTextColor(getColor(R.color.chip_ok_text));
            modeTitle.setText(R.string.mode_hard_title);
            modeDesc.setText(R.string.mode_hard_desc);
            btnModeHelp.setText(R.string.btn_hard_info);
        } else {
            modeBadge.setText(R.string.badge_soft);
            modeBadge.setBackgroundResource(R.drawable.bg_chip_warn);
            modeBadge.setTextColor(getColor(R.color.chip_warn_text));
            modeTitle.setText(R.string.mode_soft_title);
            modeDesc.setText(R.string.mode_soft_desc);
            btnModeHelp.setText(R.string.btn_hard_help);
        }
        boolean accessibility = LockController.isAccessibilityEnabled(this);
        btnAccessibility.setVisibility(!hard && !accessibility ? View.VISIBLE : View.GONE);

        if (enabled) {
            btnToggle.setText(R.string.btn_disable);
            btnToggle.setBackgroundResource(R.drawable.bg_button_secondary);
            btnToggle.setTextColor(getColor(R.color.text_primary));
        } else {
            btnToggle.setText(R.string.btn_enable);
            btnToggle.setBackgroundResource(R.drawable.bg_button_primary);
            btnToggle.setTextColor(getColor(R.color.on_primary));
        }
    }

    private void showAccessibilityDialog() {
        new AlertDialog.Builder(this)
                .setTitle(R.string.dlg_need_accessibility_title)
                .setMessage(R.string.dlg_need_accessibility_msg)
                .setPositiveButton(R.string.dlg_go_enable, (d, w) -> openAccessibilitySettings())
                .setNegativeButton(R.string.dlg_cancel, null)
                .show();
    }

    private void openAccessibilitySettings() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
        } catch (Exception e) {
            Toast.makeText(this, "无法打开无障碍设置", Toast.LENGTH_SHORT).show();
        }
    }

    private void showModeDialog() {
        boolean hard = LockController.isDeviceOwner(this);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle(hard ? R.string.dlg_hard_title : R.string.dlg_hard_soft_title)
                .setMessage(hard ? R.string.dlg_hard_msg : R.string.dlg_hard_soft_msg)
                .setPositiveButton(R.string.dlg_ok, null)
                .create();
        if (!hard) {
            dialog.setButton(AlertDialog.BUTTON_NEUTRAL, getString(R.string.dlg_copy_cmd),
                    (d, w) -> copyAdbCommand());
        }
        dialog.show();
        TextView message = dialog.findViewById(android.R.id.message);
        if (message != null) message.setTextIsSelectable(true);
    }

    private void copyAdbCommand() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm == null) {
            Toast.makeText(this, R.string.cmd_copy_failed, Toast.LENGTH_SHORT).show();
            return;
        }
        try {
            cm.setPrimaryClip(ClipData.newPlainText("adb", getString(R.string.adb_command)));
            Toast.makeText(this, R.string.cmd_copied, Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            Toast.makeText(this, R.string.cmd_copy_failed, Toast.LENGTH_SHORT).show();
        }
    }
}
