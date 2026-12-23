package com.music.violence

import com.music.violence.data.stats.ReplayPeriod
import com.music.violence.ui.replay.monthAnchor
import com.music.violence.ui.replay.replayMonthTabs
import com.music.violence.ui.replay.replayYears
import com.music.violence.ui.replay.yearAnchor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class ReplayPeriodsTest {
    private val today = LocalDate.of(2026, 12, 2)
    private val recorded = listOf(YearMonth.of(2025, 11), YearMonth.of(2026, 3), YearMonth.of(2026, 10))

    @Test
    fun `month tabs list the year's recorded months and the current one`() {
        assertEquals(
            listOf(YearMonth.of(2026, 3), YearMonth.of(2026, 10), YearMonth.of(2026, 12)),
            replayMonthTabs(recorded, 2026, today),
        )
        assertEquals(listOf(YearMonth.of(2025, 11)), replayMonthTabs(recorded, 2025, today))
    }

    @Test
    fun `years are newest first and always include this one`() {
        assertEquals(listOf(2026, 2025), replayYears(recorded, today))
        assertEquals(listOf(2026), replayYears(emptyList(), today))
    }

    @Test
    fun `a past pick is anchored and the current one follows today`() {
        assertNull(monthAnchor(YearMonth.of(2026, 12), today))
        assertNull(yearAnchor(2026, today))
        val march = monthAnchor(YearMonth.of(2026, 3), today)!!
        assertTrue(ReplayPeriod.THIS_MONTH.covers(YearMonth.of(2026, 3), march))
        assertFalse(ReplayPeriod.THIS_MONTH.covers(YearMonth.of(2026, 12), march))
        val lastYear = yearAnchor(2025, today)!!
        assertTrue(ReplayPeriod.THIS_YEAR.covers(YearMonth.of(2025, 11), lastYear))
        assertFalse(ReplayPeriod.THIS_YEAR.covers(YearMonth.of(2026, 3), lastYear))
    }
}
