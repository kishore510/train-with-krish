package dev.krishnabuilds.fitness.data.repo

import dev.krishnabuilds.fitness.data.health.StepsSource
import dev.krishnabuilds.fitness.data.prefs.SettingsStore
import dev.krishnabuilds.fitness.domain.steps.Steps
import dev.krishnabuilds.fitness.domain.steps.StepsAverage
import dev.krishnabuilds.fitness.domain.steps.StepsSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Steps on this phone belong to one person, so one profile at most shows them (chosen in
 * Settings). Nothing is stored: totals are read from the source when they're shown.
 * Every read returns null unless that profile has them on, the source is there and the
 * person allowed it, so without steps the app looks exactly as it did.
 */
@Singleton
class StepsRepository @Inject constructor(
    private val source: StepsSource,
    private val settings: SettingsStore,
) {
    fun isAvailable(): Boolean = source.isAvailable()

    suspend fun isAllowed(): Boolean = source.isAvailable() && source.hasPermission()

    /** The profile that shows this phone's steps, if any. */
    val owner: Flow<Long?> = settings.settings.map { it.stepsProfileId }.distinctUntilChanged()

    fun enabledFor(profileId: Long): Flow<Boolean> = owner.map { it == profileId }.distinctUntilChanged()

    suspend fun setOwner(profileId: Long?) = settings.setStepsProfile(profileId)

    /** Today so far and the week before it, for whoever has steps on. */
    suspend fun summary(day: LocalDate): StepsSummary? {
        if (!isAllowed()) return null
        val daily = source.dailySteps(day.minusDays(7), day) ?: return null
        return Steps.summary(day, daily)
    }

    /** The daily average over a check-in week, or null when [profileId] doesn't show steps. */
    suspend fun weekAverage(profileId: Long, weekStart: LocalDate): StepsAverage? {
        if (owner.first() != profileId || !isAllowed()) return null
        val weekEnd = weekStart.plusDays(6)
        val daily = source.dailySteps(weekStart, weekEnd) ?: return null
        return Steps.average(daily, weekStart, weekEnd)
    }
}
