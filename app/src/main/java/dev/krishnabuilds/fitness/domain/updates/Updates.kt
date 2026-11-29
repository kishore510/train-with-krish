package dev.krishnabuilds.fitness.domain.updates

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Where an update's button goes. */
enum class UpdateTarget { CHECK_IN, BODY, PHOTOS, REMINDERS, CYCLE }

/**
 * Something waiting for the person, shown under the bell on Today. [key] names this
 * exact occurrence (e.g. the review of one week), so dismissing it hides only that one:
 * the next week's review gets a new key and shows again.
 */
data class UpdateItem(
    val key: String,
    val emoji: String,
    val title: String,
    val body: String,
    val target: UpdateTarget,
    val action: String,
)

/** What the updates are worked out from. */
data class UpdateInput(
    val today: LocalDate,
    /** Monday of the week the check-in reviews, when it's waiting to be done; null otherwise. */
    val pendingReviewWeek: LocalDate?,
    /** Null when never measured / never photographed. */
    val lastMeasured: LocalDate?,
    val measurementsDueInDays: Long?,
    val lastPhotos: LocalDate?,
    val photosDueInDays: Long?,
    /** Ids of body insights worth raising with a GP. */
    val gpCheckIds: List<String>,
    /** Whether any reminder is on but Android won't show notifications. */
    val notificationsBlocked: Boolean,
    /** Cycle tracking: the predicted next period start, when it's within two days or past. */
    val periodExpected: LocalDate? = null,
    /** Ids of cycle notes worth raising with a GP, and the period they're about. */
    val cycleCheckIds: List<String> = emptyList(),
    val lastPeriodStart: LocalDate? = null,
)

/**
 * The inbox is derived, never stored: each item exists only while its condition holds,
 * so doing the thing clears it everywhere. Order: what's most time-bound first.
 */
object Updates {
    private val dayFmt = DateTimeFormatter.ofPattern("d MMM", Locale.UK)

    fun of(input: UpdateInput, dismissed: Set<String>): List<UpdateItem> = buildList {
        input.pendingReviewWeek?.let { week ->
            add(
                UpdateItem(
                    "review:$week", "📋", "Your weekly review is ready",
                    "${week.format(dayFmt)} – ${week.plusDays(6).format(dayFmt)}: how it went, whether calories should change, and next week's focus.",
                    UpdateTarget.CHECK_IN, "Open review",
                ),
            )
        }
        if (input.notificationsBlocked) {
            add(
                UpdateItem(
                    "notifications:blocked", "🔕", "Notifications are off",
                    "Your reminders, including the Sunday review, can't reach your phone until you allow notifications.",
                    UpdateTarget.REMINDERS, "Fix",
                ),
            )
        }
        if (input.gpCheckIds.isNotEmpty()) {
            val n = input.gpCheckIds.size
            add(
                UpdateItem(
                    "health:" + input.gpCheckIds.sorted().joinToString(","), "🩺",
                    if (n == 1) "A health note worth a look" else "$n health notes worth a look",
                    "From your measurements and profile: something worth raising with your GP.",
                    UpdateTarget.BODY, "See why",
                ),
            )
        }
        input.periodExpected?.let { d ->
            add(
                UpdateItem(
                    "period:$d", "🌸",
                    if (d.isAfter(input.today)) "Period expected around ${d.format(dayFmt)}" else "Period expected ${d.format(dayFmt)}",
                    "Log it on the day it starts, so the estimates and the weekly review stay right.",
                    UpdateTarget.CYCLE, "Open cycle",
                ),
            )
        }
        if (input.cycleCheckIds.isNotEmpty()) {
            add(
                UpdateItem(
                    "cycle:${input.lastPeriodStart}:" + input.cycleCheckIds.sorted().joinToString(","), "🩺",
                    "A cycle note worth a look",
                    "Something in your recent cycles is worth raising with your GP.",
                    UpdateTarget.CYCLE, "See why",
                ),
            )
        }
        when {
            input.lastMeasured == null -> add(
                UpdateItem(
                    "measure:first", "📏", "Add your measurements",
                    "Waist, hips and a few more. Your waist says more about health than BMI, and shows fat loss the scales miss.",
                    UpdateTarget.BODY, "Measure",
                ),
            )
            (input.measurementsDueInDays ?: 1) <= 0 -> add(
                UpdateItem(
                    "measure:${input.lastMeasured}", "📏", "Measurements are due",
                    "It's been two weeks since ${input.lastMeasured.format(dayFmt)}. Two minutes with a tape.",
                    UpdateTarget.BODY, "Measure",
                ),
            )
        }
        if (input.lastPhotos != null && (input.photosDueInDays ?: 1) <= 0) {
            add(
                UpdateItem(
                    "photos:${input.lastPhotos}", "📸", "Progress photos are due",
                    "Front, side and back, in the same spot and light as ${input.lastPhotos.format(dayFmt)}.",
                    UpdateTarget.PHOTOS, "Take photos",
                ),
            )
        }
    }.filter { it.key !in dismissed }
}
