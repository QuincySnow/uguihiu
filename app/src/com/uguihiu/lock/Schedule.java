package com.uguihiu.lock;

import java.util.Calendar;
import java.util.Locale;

/** Pure-Java daily window math. Minutes are local minutes since midnight, window is [start, end). */
public final class Schedule {
    private Schedule() {}

    public static boolean inWindow(int nowMinute, int startMinute, int endMinute) {
        if (nowMinute < 0 || nowMinute >= 1440) return false;
        if (startMinute < 0 || startMinute >= 1440 || endMinute < 0 || endMinute >= 1440) return false;
        if (startMinute == endMinute) return false;
        if (startMinute < endMinute) return nowMinute >= startMinute && nowMinute < endMinute;
        return nowMinute >= startMinute || nowMinute < endMinute;
    }

    public static int minuteOfDay(long epochMillis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(epochMillis);
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE);
    }

    /** End of the window containing nowMillis. For a window that has not started it returns the next end. */
    public static long endEpochMillis(long nowMillis, int startMinute, int endMinute) {
        Calendar now = Calendar.getInstance();
        now.setTimeInMillis(nowMillis);
        Calendar end = (Calendar) now.clone();
        end.set(Calendar.HOUR_OF_DAY, endMinute / 60);
        end.set(Calendar.MINUTE, endMinute % 60);
        end.set(Calendar.SECOND, 0);
        end.set(Calendar.MILLISECOND, 0);
        if (!end.after(now)) end.add(Calendar.DAY_OF_YEAR, 1);
        return end.getTimeInMillis();
    }

    public static int parseMinutes(String hhmm) {
        if (hhmm == null) return -1;
        String[] parts = hhmm.trim().split(":");
        if (parts.length != 2) return -1;
        try {
            int h = Integer.parseInt(parts[0]);
            int m = Integer.parseInt(parts[1]);
            if (h < 0 || h > 23 || m < 0 || m > 59) return -1;
            return h * 60 + m;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    public static String formatMinutes(int minute) {
        return String.format(Locale.US, "%02d:%02d", minute / 60, minute % 60);
    }
}
