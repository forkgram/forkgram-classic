package org.telegram.messenger.forkgram;

import java.text.NumberFormat;
import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;

public final class ClassicPresentation {
    private ClassicPresentation() {}

    // [classic] #161: compact positive counts, with localized digits and decimal separator.
    public static String compactCount(int count, Locale locale) {
        int divisor = count >= 1_000_000_000 ? 1_000_000_000 : count >= 1_000_000 ? 1_000_000 : 1000;
        if (count < 1000) return String.format(locale, "%d", count);
        String suffix = divisor == 1_000_000_000 ? "B" : divisor == 1_000_000 ? "M" : "k";
        NumberFormat number = NumberFormat.getNumberInstance(locale);
        number.setGroupingUsed(false);
        number.setMaximumFractionDigits(1);
        double value = ((long) count * 10 / divisor) / 10.0;
        return number.format(value) + suffix;
    }

    private static final String[] PERSIAN_MONTHS = {
        "Farvardin", "Ordibehesht", "Khordad", "Tir", "Mordad", "Shahrivar",
        "Mehr", "Aban", "Azar", "Dey", "Bahman", "Esfand"
    };

    // [classic] #161: civil Solar Hijri date from local Gregorian day, available on API 23.
    // The Persian calendar starts on Julian day 1948320; leap years follow the 33-year cycle.
    public static String persianDate(long timestamp, Locale locale) {
        if (locale == null) locale = Locale.getDefault();
        Calendar date = new GregorianCalendar();
        date.setTimeInMillis(timestamp * 1000);
        int y = date.get(Calendar.YEAR);
        int m = date.get(Calendar.MONTH) + 1;
        int d = date.get(Calendar.DAY_OF_MONTH);
        int a = (14 - m) / 12;
        int yy = y + 4800 - a;
        int mm = m + 12 * a - 3;
        int julianDay = d + (153 * mm + 2) / 5 + 365 * yy + yy / 4 - yy / 100 + yy / 400 - 32045;
        int year = y - 621;
        if (julianDay < persianYearStart(year)) year--;
        int dayOfYear = julianDay - persianYearStart(year);
        int month = dayOfYear < 186 ? dayOfYear / 31 + 1 : (dayOfYear - 186) / 30 + 7;
        int day = dayOfYear < 186 ? dayOfYear % 31 + 1 : (dayOfYear - 186) % 30 + 1;
        return String.format(locale, "%d %s %d", day, PERSIAN_MONTHS[month - 1], year);
    }

    private static int persianYearStart(int year) {
        return 1948320 + 365 * (year - 1) + (8 * year + 21) / 33;
    }
}
