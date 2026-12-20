package com.uguihiu.lock;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.Locale;

/** Tiny view helpers shared by settings rows and lock tiles. */
public final class Ui {
    private Ui() {}

    public static int dp(Context c, int value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    public static boolean isNight(Context c) {
        int mode = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return mode == Configuration.UI_MODE_NIGHT_YES;
    }

    /** Styles a TextView as the rounded colored glyph badge used everywhere an AppType appears. */
    public static void applyGlyph(Context c, TextView v, AppType type, int sizeDp, int textSizeSp) {
        v.setText(type.glyph);
        v.setTextColor(Color.WHITE);
        v.setTextSize(textSizeSp);
        v.setGravity(Gravity.CENTER);
        v.setIncludeFontPadding(false);
        v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        GradientDrawable bg = new GradientDrawable();
        bg.setShape(GradientDrawable.RECTANGLE);
        bg.setCornerRadius(dp(c, 12));
        bg.setColor(type.color);
        v.setBackground(bg);
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        if (lp != null) {
            lp.width = dp(c, sizeDp);
            lp.height = dp(c, sizeDp);
            v.setLayoutParams(lp);
        }
    }

    public static String formatRemaining(long millis) {
        long total = Math.max(0L, millis / 1000L);
        return String.format(Locale.US, "%02d:%02d:%02d", total / 3600L, (total % 3600L) / 60L, total % 60L);
    }
}
