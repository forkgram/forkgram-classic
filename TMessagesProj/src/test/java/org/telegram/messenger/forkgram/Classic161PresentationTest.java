package org.telegram.messenger.forkgram;

import static org.junit.Assert.assertEquals;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.TimeZone;
import org.junit.Test;

// [classic] #161: date boundaries, local time zones and compact count formatting.
public class Classic161PresentationTest {
    private void date(int y, int m, int d, String expected) {
        long seconds = LocalDate.of(y,m,d).atStartOfDay(ZoneOffset.UTC).toEpochSecond();
        assertEquals(expected, ClassicPresentation.persianDate(seconds, Locale.US));
    }
    @Test
    public void solarHijriLeapYearsAndMonthBoundary() {
        TimeZone old = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            date(2024,3,19,"1402/12/29");
            date(2024,3,20,"1403/01/01");
            date(2025,3,20,"1403/12/30");
            date(2025,3,21,"1404/01/01");
            date(2026,3,20,"1404/12/29");
            date(2026,3,21,"1405/01/01");
            date(2026,12,7,"1405/09/16");
            date(2026,9,22,"1405/06/31");
            date(2026,9,23,"1405/07/01");
        } finally {
            TimeZone.setDefault(old);
        }
    }

    @Test
    public void solarHijriUsesLocalDay() {
        TimeZone old = TimeZone.getDefault();
        try {
            long instant = Instant.parse("2026-03-20T21:00:00Z").getEpochSecond();
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            assertEquals("1404/12/29", ClassicPresentation.persianDate(instant, Locale.US));
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tehran"));
            assertEquals("1405/01/01", ClassicPresentation.persianDate(instant, Locale.US));
        } finally {
            TimeZone.setDefault(old);
        }
    }

    @Test
    public void compactCountsAndLocale() {
        assertEquals("999", ClassicPresentation.compactCount(999, Locale.US));
        assertEquals("1K", ClassicPresentation.compactCount(1000, Locale.US));
        assertEquals("9.3K", ClassicPresentation.compactCount(9350, Locale.US));
        assertEquals("10K", ClassicPresentation.compactCount(10000, Locale.US));
        assertEquals("999.9K", ClassicPresentation.compactCount(999999, Locale.US));
        assertEquals("1M", ClassicPresentation.compactCount(1000000, Locale.US));
        assertEquals("2.1B", ClassicPresentation.compactCount(Integer.MAX_VALUE, Locale.US));
        assertEquals("9,3K", ClassicPresentation.compactCount(9350, Locale.GERMANY));
    }
}
