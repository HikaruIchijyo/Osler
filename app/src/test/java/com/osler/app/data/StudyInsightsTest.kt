package com.osler.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class StudyInsightsTest {

    @Test
    fun streakFromHistory_countsConsecutiveDaysEndingToday() {
        val days = setOf(100L, 101L, 102L, 104L)
        // 103 is missing, so streak ending at 104 is only day 104.
        assertEquals(1, StudyInsights.streakFromHistory(days, epochDay = 104L))
    }

    @Test
    fun streakFromHistory_countsWhenTodayMissingButYesterdayPresent() {
        val days = setOf(100L, 101L, 102L)
        assertEquals(3, StudyInsights.streakFromHistory(days, epochDay = 103L))
    }

    @Test
    fun streakFromHistory_returnsZeroOnMissedDay() {
        val days = setOf(100L, 101L)
        assertEquals(0, StudyInsights.streakFromHistory(days, epochDay = 103L))
    }

    @Test
    fun streakFromHistory_emptyReturnsZero() {
        assertEquals(0, StudyInsights.streakFromHistory(emptySet(), epochDay = 200L))
    }

    @Test
    fun streakFromHistory_singleToday() {
        assertEquals(1, StudyInsights.streakFromHistory(setOf(50L), epochDay = 50L))
    }
}
