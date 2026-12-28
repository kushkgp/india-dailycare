package com.example.dailycare.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import org.junit.Test;

public class CoreTest {
    private final Rules.Targets t = new Rules.Targets();
    private final ZoneId zone = ZoneId.of("Asia/Kolkata");

    private long at(int day, int hour, int minute) {
        return ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli();
    }

    private Rules.Level bp(int sys, int dia) {
        return Rules.bp(sys, dia, t).level;
    }

    private Rules.Level sugar(int value, Rules.SugarTag tag) {
        return Rules.sugar(value, tag, t).level;
    }

    @Test public void bpBoundaries() {
        assertEquals(Rules.Level.NORMAL, bp(129, 79));
        assertEquals(Rules.Level.ABOVE_TARGET, bp(130, 79));
        assertEquals(Rules.Level.ABOVE_TARGET, bp(129, 80));
        assertEquals(Rules.Level.ABOVE_TARGET, bp(179, 119));
        assertEquals(Rules.Level.URGENT, bp(180, 90));
        assertEquals(Rules.Level.URGENT, bp(150, 120));
        assertEquals(Rules.Level.SEE_DOCTOR, bp(89, 65));
        assertEquals(Rules.Level.SEE_DOCTOR, bp(100, 59));
        assertEquals(Rules.Level.NORMAL, bp(90, 60));
    }

    @Test public void lowSugarBoundaries() {
        for (Rules.SugarTag tag : Rules.SugarTag.values()) {
            assertEquals(Rules.Level.URGENT, sugar(53, tag));
            assertEquals(Rules.Level.SEE_DOCTOR, sugar(54, tag));
            assertEquals(Rules.Level.SEE_DOCTOR, sugar(69, tag));
            assertTrue(Rules.sugar(69, tag, t).lowSugar);
            assertFalse(Rules.sugar(70, tag, t).lowSugar);
            assertEquals(Rules.Level.SEE_DOCTOR, sugar(300, tag));
        }
    }

    @Test public void sugarTargetsDependOnMealTime() {
        assertEquals(Rules.Level.NORMAL, sugar(130, Rules.SugarTag.FASTING));
        assertEquals(Rules.Level.ABOVE_TARGET, sugar(131, Rules.SugarTag.FASTING));
        assertEquals(Rules.Level.ABOVE_TARGET, sugar(75, Rules.SugarTag.BEFORE_MEAL));
        assertEquals(Rules.Level.NORMAL, sugar(179, Rules.SugarTag.AFTER_MEAL));
        assertEquals(Rules.Level.ABOVE_TARGET, sugar(180, Rules.SugarTag.AFTER_MEAL));
    }

    @Test public void rejectsTypingMistakes() {
        assertFalse(Rules.validBp(80, 120));
        assertFalse(Rules.validBp(1200, 80));
        assertTrue(Rules.validBp(120, 80));
        assertFalse(Rules.validSugar(1000));
        assertFalse(Rules.validPulse(10));
        assertTrue(Rules.validTargets(t));
        t.fastingMin = 50;
        assertFalse(Rules.validTargets(t));
    }

    @Test public void reminderGoesToTodayOrTomorrow() {
        assertEquals(at(28, 9, 0), Plan.nextTrigger(at(28, 8, 59), 9 * 60, zone));
        assertEquals(at(29, 9, 0), Plan.nextTrigger(at(28, 9, 0), 9 * 60, zone));
        assertEquals(at(29, 0, 0), Plan.nextTrigger(at(28, 23, 59), 0, zone));
    }

    @Test public void lateReminderIsKeptForOneHour() {
        assertEquals(at(28, 9, 0), Plan.fireAt(at(28, 9, 0), at(28, 9, 30), 540, zone));
        assertEquals(at(29, 9, 0), Plan.fireAt(at(28, 9, 0), at(28, 10, 30), 540, zone));
        assertEquals(at(28, 9, 0), Plan.fireAt(0, at(28, 8, 0), 540, zone));
    }

    @Test public void parsesTabletTimes() {
        assertEquals(Arrays.asList(480, 1230), Plan.parseTimes("20:30, 8:00, 08:00"));
        assertNull(Plan.parseTimes("8"));
        assertNull(Plan.parseTimes("24:00"));
        assertNull(Plan.parseTimes("08:00,"));
        assertNull(Plan.parseTimes(""));
        assertEquals("08:05", Plan.formatTime(485));
    }

    @Test public void refillWarning() {
        assertEquals(5, Plan.daysLeft(10, 1, 2));
        assertTrue(Plan.needsRefill(10, 1, 2));
        assertFalse(Plan.needsRefill(12, 1, 2));
        assertTrue(Plan.needsRefill(0, 0.5, 1));
        assertFalse(Plan.needsRefill(-1, 1, 1));
    }

    @Test public void stressNeedsThreeHighCheckIns() {
        assertFalse(Plan.stressStaysHigh(Arrays.asList(5, 5)));
        assertTrue(Plan.stressStaysHigh(Arrays.asList(4, 4, 4)));
        assertFalse(Plan.stressStaysHigh(Arrays.asList(5, 4, 2)));
    }

    @Test public void dailyTipRotates() {
        assertEquals(Tips.ALL[0], Tips.forDay(0));
        assertEquals(Tips.ALL[0], Tips.forDay(Tips.ALL.length));
        assertEquals(Tips.ALL[Tips.ALL.length - 1], Tips.forDay(-1));
    }
}
