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
            date(2024,3,19,"29 Esfand 1402");
            date(2024,3,20,"1 Farvardin 1403");
            date(2025,3,20,"30 Esfand 1403");
            date(2025,3,21,"1 Farvardin 1404");
            date(2026,3,20,"29 Esfand 1404");
            date(2026,3,21,"1 Farvardin 1405");
            date(2026,12,7,"16 Azar 1405");
            date(2026,9,22,"31 Shahrivar 1405");
            date(2026,9,23,"1 Mehr 1405");
            date(2026,12,31,"10 Dey 1405");
            date(2027,1,30,"10 Bahman 1405");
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
            assertEquals("29 Esfand 1404", ClassicPresentation.persianDate(instant, Locale.US));
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Tehran"));
            assertEquals("1 Farvardin 1405", ClassicPresentation.persianDate(instant, Locale.US));
        } finally {
            TimeZone.setDefault(old);
        }
    }

    @Test
    public void compactCountsAndLocale() {
        assertEquals("999", ClassicPresentation.compactCount(999, Locale.US));
        assertEquals("1k", ClassicPresentation.compactCount(1000, Locale.US));
        assertEquals("9.3k", ClassicPresentation.compactCount(9350, Locale.US));
        assertEquals("10k", ClassicPresentation.compactCount(10000, Locale.US));
        assertEquals("999.9k", ClassicPresentation.compactCount(999999, Locale.US));
        assertEquals("1M", ClassicPresentation.compactCount(1000000, Locale.US));
        assertEquals("2.1B", ClassicPresentation.compactCount(Integer.MAX_VALUE, Locale.US));
        assertEquals("9,3k", ClassicPresentation.compactCount(9350, Locale.GERMANY));
    }
}
