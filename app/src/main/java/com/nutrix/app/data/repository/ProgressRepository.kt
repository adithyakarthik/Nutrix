package com.nutrix.app.data.repository

import com.nutrix.app.data.local.dao.DiaryDao
import com.nutrix.app.data.local.dao.WaterDao
import com.nutrix.app.model.Nutrient
import com.nutrix.app.model.NutrientGoals
import com.nutrix.app.model.Nutrients
import java.time.LocalDate

/** One day's totals, and whether it cleared the two goals that make up the streak. */
data class DayProgress(
    val date: LocalDate,
    val caloriesConsumed: Double,
    val proteinConsumed: Double,
    val waterMl: Int,
    val hasActivity: Boolean,
    val metGoal: Boolean,
)

/**
 * Day-by-day history for the streak counter and the weekly trend — the two views that need more
 * than "today", which is all the other repositories are shaped for.
 *
 * A day counts toward the streak when it clears both protein and water, not calories: calories
 * has a target band on either side (over or under both miss), so "met" is ambiguous there, while
 * protein and water are plain at-least targets — the two numbers a bodybuilder actually wants to
 * clear every single day.
 */
class ProgressRepository(
    private val diaryDao: DiaryDao,
    private val waterDao: WaterDao,
) {

    /** The last [days] days, today first. */
    suspend fun history(goals: NutrientGoals, waterGoalMl: Int, days: Int = 30): List<DayProgress> {
        val today = LocalDate.now()
        val from = today.minusDays((days - 1).toLong())
        val diaryRows = diaryDao.entriesBetween(from.toEpochDay(), today.toEpochDay())
        val waterRows = waterDao.entriesBetween(from.toEpochDay(), today.toEpochDay())
        val proteinTarget = goals.target(Nutrient.PROTEIN)

        return (0 until days).map { offset ->
            val date = today.minusDays(offset.toLong())
            val epochDay = date.toEpochDay()
            val dayNutrients = Nutrients.sum(diaryRows.filter { it.epochDay == epochDay }.map { it.nutrients })
            val waterMl = waterRows.filter { it.epochDay == epochDay }.sumOf { it.amountMl }
            val protein = dayNutrients.amountOr0(Nutrient.PROTEIN)
            val hasActivity = diaryRows.any { it.epochDay == epochDay } || waterRows.any { it.epochDay == epochDay }
            val proteinMet = proteinTarget == null || proteinTarget <= 0 || protein >= proteinTarget
            val waterMet = waterGoalMl <= 0 || waterMl >= waterGoalMl

            DayProgress(
                date = date,
                caloriesConsumed = dayNutrients.amountOr0(Nutrient.ENERGY),
                proteinConsumed = protein,
                waterMl = waterMl,
                hasActivity = hasActivity,
                // An empty day with no logging at all never counts as "met" — only a target
                // nobody tried to hit would pass vacuously otherwise.
                metGoal = hasActivity && proteinMet && waterMet,
            )
        }
    }
}

/** Consecutive met days counting back from [from] (inclusive); stops at the first miss. */
fun List<DayProgress>.consecutiveStreak(from: Int = 0): Int {
    var streak = 0
    for (index in from until size) {
        if (this[index].metGoal) streak++ else break
    }
    return streak
}
