package com.osler.app.data

data class AchievementDef(val id: String, val title: String, val description: String)

object Achievements {
    val all = listOf(
        AchievementDef("first_correct", "First correct", "Answer your first question correctly."),
        AchievementDef("correct_10", "10 correct", "Answer 10 questions correctly."),
        AchievementDef("correct_50", "50 correct", "Answer 50 questions correctly."),
        AchievementDef("correct_100", "100 correct", "Answer 100 questions correctly."),
        AchievementDef("streak_3", "3-day streak", "Keep a 3-day QOTD streak."),
        AchievementDef("streak_7", "7-day streak", "Keep a 7-day QOTD streak."),
        AchievementDef("streak_14", "14-day streak", "Keep a 14-day QOTD streak."),
        AchievementDef("streak_30", "30-day streak", "Keep a 30-day QOTD streak."),
        AchievementDef("qotd_10", "10 daily questions", "Answer 10 Question of the Day prompts correctly."),
        AchievementDef("qotd_30", "30 daily questions", "Answer 30 Question of the Day prompts correctly."),
        AchievementDef("doctordle_first", "First diagnosis", "Solve a Doctordle case."),
        AchievementDef("doctordle_10", "10 diagnoses", "Solve 10 Doctordle cases."),
        AchievementDef("doctordle_50", "50 diagnoses", "Solve 50 Doctordle cases."),
        AchievementDef("doctordle_daily_5", "5 daily diagnoses", "Solve 5 daily Doctordle cases."),
        AchievementDef("doctordle_streak_3", "3-day diagnosis streak", "Solve Doctordle on 3 consecutive days."),
        AchievementDef("doctordle_streak_7", "7-day diagnosis streak", "Solve Doctordle on 7 consecutive days."),
        AchievementDef("doctordle_first_guess", "Clinical instinct", "Solve a Doctordle case on the first guess."),
        AchievementDef("perfect_day", "Perfect day", "Answer QOTD correctly and solve Doctordle on the same day."),
    )

    fun evaluate(oslerDb: OslerDb, qotdStreak: Int, totalCorrectAnswers: Int) : List<String> {
        val unlocked = mutableListOf<String>()
        fun unlock(id: String) { if (oslerDb.unlockAchievement(id)) unlocked += id }
        if (totalCorrectAnswers >= 1) unlock("first_correct")
        if (totalCorrectAnswers >= 10) unlock("correct_10")
        if (totalCorrectAnswers >= 50) unlock("correct_50")
        if (totalCorrectAnswers >= 100) unlock("correct_100")
        if (qotdStreak >= 3) unlock("streak_3")
        if (qotdStreak >= 7) unlock("streak_7")
        if (qotdStreak >= 14) unlock("streak_14")
        if (qotdStreak >= 30) unlock("streak_30")
        val qotdCorrectDays = oslerDb.qotdHistoryDays().count { it.value }
        if (qotdCorrectDays >= 10) unlock("qotd_10")
        if (qotdCorrectDays >= 30) unlock("qotd_30")
        val stats = oslerDb.doctordleStats()
        if (stats.solved >= 1) unlock("doctordle_first")
        if (stats.solved >= 10) unlock("doctordle_10")
        if (stats.solved >= 50) unlock("doctordle_50")
        if (stats.dailySolved >= 5) unlock("doctordle_daily_5")
        val today = java.time.LocalDate.now().toEpochDay()
        val docStreak = oslerDb.doctordleStreak(today)
        if (docStreak >= 3) unlock("doctordle_streak_3")
        if (docStreak >= 7) unlock("doctordle_streak_7")
        // Perfect day: any day where QOTD was correct and Doctordle was solved.
        val qotdDays = oslerDb.qotdHistoryDays()
        val docDays = oslerDb.doctordleDailyDays()
        val perfect = qotdDays.any { (day, correct) -> correct && docDays[day]?.solved == true }
        if (perfect) unlock("perfect_day")
        return unlocked
    }

    fun evaluateDoctordleRun(oslerDb: OslerDb, solved: Boolean, guesses: Int): List<String> {
        val unlocked = mutableListOf<String>()
        fun unlock(id: String) { if (oslerDb.unlockAchievement(id)) unlocked += id }
        if (solved && guesses == 1) unlock("doctordle_first_guess")
        if (solved) {
            val stats = oslerDb.doctordleStats()
            if (stats.solved >= 1) unlock("doctordle_first")
            if (stats.solved >= 10) unlock("doctordle_10")
        }
        return unlocked
    }
}
