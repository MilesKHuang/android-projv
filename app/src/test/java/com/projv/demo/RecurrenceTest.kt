package com.projv.demo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class RecurrenceTest {
    private val zone = ZoneId.of("Asia/Shanghai")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int): Long =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun parseHm_acceptsValidTimesAndRejectsTheRest() {
        assertNotNull(Recurrence.parseHm("08:05"))
        assertNotNull(Recurrence.parseHm(" 23:59 "))
        assertNull(Recurrence.parseHm("24:00"))
        assertNull(Recurrence.parseHm("8am"))
        assertNull(Recurrence.parseHm(""))
    }

    @Test
    fun daily_isLaterTodayWhenTheTimeIsStillAhead() {
        val now = at(2026, 12, 15, 7, 0)
        assertEquals(at(2026, 12, 15, 8, 0), Recurrence.nextFire("08:00", "daily", now, null, zone))
    }

    @Test
    fun daily_rollsToTomorrowOnceTheTimeHasPassed() {
        val now = at(2026, 12, 15, 9, 0)
        assertEquals(at(2026, 12, 16, 8, 0), Recurrence.nextFire("08:00", "daily", now, null, zone))
    }

    @Test
    fun none_isTheSameNextOccurrence() {
        val now = at(2026, 12, 15, 9, 0)
        assertEquals(at(2026, 12, 16, 8, 0), Recurrence.nextFire("08:00", "none", now, null, zone))
    }

    @Test
    fun weekly_anchorsOnTheDueDatesWeekday() {
        // 2026-12-15 is a Tuesday; the due date 2026-12-18 is a Friday.
        val now = at(2026, 12, 15, 10, 0)
        assertEquals(at(2026, 12, 18, 8, 0), Recurrence.nextFire("08:00", "weekly", now, "2026-12-18", zone))
    }

    @Test
    fun afterFire_noneIsNullAndDailyMovesToTheNextDay() {
        assertNull(Recurrence.afterFire("none", "08:00", at(2026, 12, 15, 8, 0), null, zone))
        assertEquals(
            at(2026, 12, 16, 8, 0),
            Recurrence.afterFire("daily", "08:00", at(2026, 12, 15, 8, 0), null, zone),
        )
        assertEquals(
            at(2026, 12, 25, 8, 0),
            Recurrence.afterFire("weekly", "08:00", at(2026, 12, 18, 8, 0), "2026-12-18", zone),
        )
    }

    @Test
    fun ledger_threeDayBuffer() {
        val now = 10L * 24 * 3600 * 1000
        assertEquals(true, SessionLedger.shouldResume(now - 3600 * 1000, true, now))
        assertEquals(true, SessionLedger.shouldResume(now - 71 * 3600 * 1000, true, now))
        assertEquals(false, SessionLedger.shouldResume(now - 73 * 3600 * 1000, true, now))
        assertEquals(false, SessionLedger.shouldResume(now - 3600 * 1000, false, now))
        assertEquals(false, SessionLedger.shouldResume(0L, true, now))
    }
}
