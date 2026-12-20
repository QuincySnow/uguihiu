package com.uguihiu.lock;

import android.content.Context;
import android.content.res.Resources;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Builds the dark lock screen. Used full-screen by MainActivity and as the accessibility overlay. */
public final class LockUi {
    private final Context context;
    public final LinearLayout root;
    private final TextView countdown;
    private final TextView subtitle;

    private LockUi(Context context, LinearLayout root, TextView countdown, TextView subtitle) {
        this.context = context;
        this.root = root;
        this.countdown = countdown;
        this.subtitle = subtitle;
    }

    public static LockUi build(Context c, boolean overlay) {
        LayoutInflater inflater = LayoutInflater.from(c);
        LinearLayout root = (LinearLayout) inflater.inflate(R.layout.view_lock, null);
        if (overlay) {
            // The accessibility overlay can draw under the cutout and transient bars; keep content clear of both.
            int top = systemDimen(c, "status_bar_height") + Ui.dp(c, 20);
            int bottom = systemDimen(c, "navigation_bar_height") + Ui.dp(c, 12);
            root.setPadding(Ui.dp(c, 24), top, Ui.dp(c, 24), bottom);
        }
        TextView countdown = root.findViewById(R.id.lock_countdown);
        TextView subtitle = root.findViewById(R.id.lock_subtitle);
        GridLayout tiles = root.findViewById(R.id.lock_tiles);
        TextView empty = root.findViewById(R.id.lock_empty);
        // Keep tiles readable at large font sizes: one column gives each label the full width.
        boolean largeText = c.getResources().getConfiguration().fontScale >= 1.3f;
        tiles.setColumnCount(largeText ? 1 : 2);

        int tileCount = 0;
        for (AppType type : AppType.values()) {
            if (!Prefs.isAllowed(c, type)) continue;
            tileCount++;
            AllowedApps.Target target = AllowedApps.resolve(c, type);
            View tile = inflater.inflate(R.layout.item_lock_tile, tiles, false);
            TextView glyph = tile.findViewById(R.id.tile_glyph);
            TextView label = tile.findViewById(R.id.tile_label);
            Ui.applyGlyph(c, glyph, type, 44, 20);
            String name = c.getString(type.labelRes);
            if (target == null) {
                label.setText(R.string.not_installed);
                tile.setAlpha(0.6f);
                tile.setClickable(false);
                tile.setFocusable(false);
                tile.setContentDescription(c.getString(R.string.tile_missing, name));
            } else {
                label.setText(name);
                tile.setContentDescription(c.getString(R.string.tile_open, name));
                final AppType clickType = type;
                tile.setOnClickListener(v -> AllowedApps.launch(c, clickType));
            }
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.width = 0;
            lp.height = GridLayout.LayoutParams.WRAP_CONTENT;
            lp.columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f);
            lp.setMargins(Ui.dp(c, 6), Ui.dp(c, 6), Ui.dp(c, 6), Ui.dp(c, 6));
            tiles.addView(tile, lp);
        }
        if (tileCount == 0) empty.setVisibility(View.VISIBLE);

        return new LockUi(c, root, countdown, subtitle);
    }

    private static int systemDimen(Context c, String name) {
        Resources res = c.getResources();
        int id = res.getIdentifier(name, "dimen", "android");
        return id > 0 ? res.getDimensionPixelSize(id) : 0;
    }

    public void update(long endEpochMillis) {
        countdown.setText(Ui.formatRemaining(endEpochMillis - System.currentTimeMillis()));
        subtitle.setText(context.getString(R.string.lock_subtitle, Schedule.formatMinutes(Prefs.getEndMinute(context))));
    }
}
