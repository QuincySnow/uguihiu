import com.uguihiu.lock.Schedule;
import java.util.Calendar;

/** Pure-JVM checks for the schedule rules. Run: java -cp build/test TestCore */
public final class TestCore {
    private static int checks = 0;

    private static void check(boolean ok, String name) {
        checks++;
        if (!ok) throw new AssertionError(name);
    }

    private static long localMillis(int year, int month, int day, int hour, int minute) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(year, month, day, hour, minute, 0);
        return c.getTimeInMillis();
    }

    public static void main(String[] args) {
        // Overnight window 22:00-07:00
        check(Schedule.inWindow(23 * 60, 22 * 60, 7 * 60), "23:00 is inside 22:00-07:00");
        check(Schedule.inWindow(2 * 60, 22 * 60, 7 * 60), "02:00 is inside 22:00-07:00");
        check(Schedule.inWindow(22 * 60, 22 * 60, 7 * 60), "22:00 is inside 22:00-07:00");
        check(!Schedule.inWindow(7 * 60, 22 * 60, 7 * 60), "07:00 is outside 22:00-07:00");
        check(!Schedule.inWindow(12 * 60, 22 * 60, 7 * 60), "12:00 is outside 22:00-07:00");

        // Same-day window 08:00-09:00
        check(Schedule.inWindow(8 * 60, 8 * 60, 9 * 60), "08:00 is inside 08:00-09:00");
        check(Schedule.inWindow(8 * 60 + 59, 8 * 60, 9 * 60), "08:59 is inside 08:00-09:00");
        check(!Schedule.inWindow(9 * 60, 8 * 60, 9 * 60), "09:00 is outside 08:00-09:00");
        check(!Schedule.inWindow(7 * 60 + 59, 8 * 60, 9 * 60), "07:59 is outside 08:00-09:00");

        // Equal start/end is never a valid window
        check(!Schedule.inWindow(12 * 60, 12 * 60, 12 * 60), "equal start/end is never active");

        // Countdown end for overnight window
        long night = localMillis(2026, Calendar.JANUARY, 15, 23, 30);
        Calendar end = Calendar.getInstance();
        end.setTimeInMillis(Schedule.endEpochMillis(night, 22 * 60, 7 * 60));
        check(end.get(Calendar.DAY_OF_MONTH) == 16, "23:30 window ends next day");
        check(end.get(Calendar.HOUR_OF_DAY) == 7 && end.get(Calendar.MINUTE) == 0, "overnight end is 07:00");

        long afterMidnight = localMillis(2026, Calendar.JANUARY, 16, 2, 0);
        end.setTimeInMillis(Schedule.endEpochMillis(afterMidnight, 22 * 60, 7 * 60));
        check(end.get(Calendar.DAY_OF_MONTH) == 16, "02:00 window ends same day");
        check(end.get(Calendar.HOUR_OF_DAY) == 7, "02:00 window ends at 07:00");

        long morning = localMillis(2026, Calendar.JANUARY, 15, 8, 10);
        end.setTimeInMillis(Schedule.endEpochMillis(morning, 8 * 60, 9 * 60));
        check(end.get(Calendar.DAY_OF_MONTH) == 15, "same-day window ends today");
        check(end.get(Calendar.HOUR_OF_DAY) == 9 && end.get(Calendar.MINUTE) == 0, "same-day end is 09:00");

        // Parsing / formatting
        check(Schedule.parseMinutes("07:05") == 7 * 60 + 5, "parse 07:05");
        check(Schedule.parseMinutes("22:00") == 22 * 60, "parse 22:00");
        check(Schedule.parseMinutes("bad") == -1, "parse rejects bad input");
        check(Schedule.formatMinutes(7 * 60 + 5).equals("07:05"), "format 07:05");
        check(Schedule.formatMinutes(22 * 60).equals("22:00"), "format 22:00");

        System.out.println("TestCore: " + checks + " checks passed");
    }
}
