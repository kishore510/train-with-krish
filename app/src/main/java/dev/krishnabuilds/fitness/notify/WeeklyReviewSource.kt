package dev.krishnabuilds.fitness.notify

import dev.krishnabuilds.fitness.data.db.CheckInStatus
import dev.krishnabuilds.fitness.data.db.Profile
import dev.krishnabuilds.fitness.data.repo.CheckInRepository
import dev.krishnabuilds.fitness.domain.checkin.WeekSummary
import dev.krishnabuilds.fitness.domain.reminders.SkipRules
import kotlinx.coroutines.flow.first
import java.time.Clock
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton

/** What the Sunday notification says, or null when there's nothing to review. */
fun interface WeeklyReviewSource {
    suspend fun summary(profile: Profile, today: LocalDate): String?
}

@Singleton
class CheckInWeeklyReviewSource @Inject constructor(
    private val checkIns: CheckInRepository,
    private val clock: Clock,
) : WeeklyReviewSource {
    override suspend fun summary(profile: Profile, today: LocalDate): String? {
        val week = CheckInRepository.reviewedWeek(today)
        val started = profile.createdAt.atZone(clock.zone).toLocalDate()
        val stored = checkIns.observe(profile.id, week).first()
        val decided = stored != null && stored.status != CheckInStatus.OPEN
        if (SkipRules.weeklyReview(!started.isAfter(week.plusDays(6)), decided) != null) return null
        return WeekSummary.line(checkIns.compute(profile, week).facts)
    }
}
