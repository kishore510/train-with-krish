package dev.krishnabuilds.fitness.domain.help

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HelpTest {
    @Test fun `topic ids are unique and every topic has answers`() {
        assertThat(Help.topics.map { it.id }).containsNoDuplicates()
        Help.topics.forEach { t ->
            assertThat(t.items).isNotEmpty()
            t.items.forEach { assertThat(it.answer).isNotEmpty() }
        }
    }

    @Test fun `search keeps only matching questions, and a topic title keeps them all`() {
        val pounds = Help.search("pounds")
        assertThat(pounds.map { it.id }).containsExactly("units")
        assertThat(pounds.single().items).hasSize(1)
        assertThat(Help.search("  ").size).isEqualTo(Help.topics.size)
        assertThat(Help.search("weekly check-in").first { it.id == "checkin" }.items.size)
            .isEqualTo(Help.topics.first { it.id == "checkin" }.items.size)
        assertThat(Help.search("zzz")).isEmpty()
    }

    @Test fun `change log is newest first`() {
        val days = ChangeLog.entries.map { it.day }
        assertThat(days).isInOrder(Comparator.reverseOrder<java.time.LocalDate>())
        ChangeLog.entries.forEach { assertThat(it.points).isNotEmpty() }
    }
}
