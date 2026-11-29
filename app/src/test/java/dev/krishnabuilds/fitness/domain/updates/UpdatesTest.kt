package dev.krishnabuilds.fitness.domain.updates

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class UpdatesTest {
    private val today = LocalDate.of(2026, 11, 29)
    private val quiet = UpdateInput(
        today = today, pendingReviewWeek = null, lastMeasured = today.minusDays(3), measurementsDueInDays = 11,
        lastPhotos = today.minusDays(3), photosDueInDays = 11, gpCheckIds = emptyList(), notificationsBlocked = false,
    )

    @Test fun `nothing waiting means an empty list`() {
        assertThat(Updates.of(quiet, emptySet())).isEmpty()
    }

    @Test fun `everything waiting, most time-bound first`() {
        val all = quiet.copy(
            pendingReviewWeek = LocalDate.of(2026, 11, 23), measurementsDueInDays = 0, photosDueInDays = -2,
            gpCheckIds = listOf("whtr", "diabetes"), notificationsBlocked = true,
        )
        val items = Updates.of(all, emptySet())
        assertThat(items.map { it.target }).containsExactly(
            UpdateTarget.CHECK_IN, UpdateTarget.REMINDERS, UpdateTarget.BODY, UpdateTarget.BODY, UpdateTarget.PHOTOS,
        ).inOrder()
        assertThat(items.first().key).isEqualTo("review:2026-11-23")
        assertThat(items.first { it.key.startsWith("health:") }.key).isEqualTo("health:diabetes,whtr")
        assertThat(items.first { it.key.startsWith("health:") }.title).isEqualTo("2 health notes worth a look")
    }

    @Test fun `dismissing hides only that occurrence`() {
        val due = quiet.copy(measurementsDueInDays = 0)
        val key = Updates.of(due, emptySet()).single().key
        assertThat(Updates.of(due, setOf(key))).isEmpty()
        // Measured again, and due again two weeks later: a new key, so it shows.
        val later = due.copy(lastMeasured = today.plusDays(11), today = today.plusDays(25))
        assertThat(Updates.of(later, setOf(key))).hasSize(1)
    }

    @Test fun `never measured asks for a first set, never photographed stays quiet`() {
        val fresh = quiet.copy(lastMeasured = null, measurementsDueInDays = null, lastPhotos = null, photosDueInDays = null)
        assertThat(Updates.of(fresh, emptySet()).map { it.key }).containsExactly("measure:first")
    }

    @Test fun `a period expected soon and cycle GP notes link to the cycle screen`() {
        val items = Updates.of(
            quiet.copy(periodExpected = today.plusDays(2), cycleCheckIds = listOf("cycle_irregular"), lastPeriodStart = today.minusDays(26)),
            emptySet(),
        )
        assertThat(items.map { it.target }).containsExactly(UpdateTarget.CYCLE, UpdateTarget.CYCLE)
        assertThat(items.first().title).isEqualTo("Period expected around 1 Dec")
        assertThat(items.first().key).isEqualTo("period:2026-12-01")
    }
}
