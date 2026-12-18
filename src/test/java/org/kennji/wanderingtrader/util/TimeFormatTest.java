package org.kennji.wanderingtrader.util;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TimeFormatTest {
    @Test
    void countdownFormatsPermanentAndRemaining() {
        assertEquals("Permanent", TimeFormat.countdown(0L, 1_000L));
        assertEquals("Never", TimeFormat.countdown(-1L, 1_000L, "Never"));
        assertEquals("1m 30s", TimeFormat.countdown(91_000L, 1_000L));
        assertEquals("2h 5m", TimeFormat.countdown(7_500_000L, 0L));
        assertEquals("1d 1h", TimeFormat.countdown(90_000_000L, 0L));
    }

    @Test
    void parseDurationAndDailyTimeHandleValidAndInvalidInputs() {
        assertEquals(Duration.ofSeconds(45), TimeFormat.parseDuration("45s", Duration.ZERO));
        assertEquals(Duration.ofMinutes(15), TimeFormat.parseDuration("15m", Duration.ZERO));
        assertEquals(Duration.ofHours(3), TimeFormat.parseDuration("3h", Duration.ZERO));
        assertEquals(Duration.ofDays(2), TimeFormat.parseDuration("2d", Duration.ZERO));
        assertEquals(Duration.ofSeconds(99), TimeFormat.parseDuration("bad", Duration.ofSeconds(99)));
        assertEquals(LocalTime.of(14, 30), TimeFormat.parseDailyTime("14:30"));
        assertNull(TimeFormat.parseDailyTime("99:99"));
    }
}
