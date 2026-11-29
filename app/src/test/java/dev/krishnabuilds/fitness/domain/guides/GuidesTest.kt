package dev.krishnabuilds.fitness.domain.guides

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.checkin.CheckInFacts
import dev.krishnabuilds.fitness.domain.checkin.Decision
import dev.krishnabuilds.fitness.domain.checkin.WeekFocus
import dev.krishnabuilds.fitness.domain.profile.Goal
import dev.krishnabuilds.fitness.ui.guides.GuideLinks
import org.junit.Test
import java.io.File

class GuidesTest {
    private val dir = listOf("src/main/assets/guides", "app/src/main/assets/guides").map(::File).first { it.isDirectory }
    private val files = dir.listFiles { f -> f.name.endsWith(".md") }!!.sortedBy { it.name }
    private val guides = files.associate { it.nameWithoutExtension to GuideParser.parse(it.readText()) }

    @Test fun `every bundled guide parses, with sources, headings and a sensible length`() {
        assertThat(guides).hasSize(20)
        guides.forEach { (file, g) ->
            assertThat(g.id).isEqualTo(file)
            assertThat(g.sources).isNotEmpty()
            assertThat(g.summary.length).isAtMost(120)
            assertThat(g.blocks.filterIsInstance<Block.Heading>()).isNotEmpty()
            assertThat(g.minutes).isIn(1..4)
            // No stray Markdown left in the text.
            val text = g.blocks.joinToString(" ") { b ->
                when (b) {
                    is Block.Heading -> b.text
                    is Block.Paragraph -> b.spans.joinToString("") { it.text }
                    is Block.Bullets -> b.items.joinToString(" ") { i -> i.joinToString("") { it.text } }
                }
            }
            assertThat(text).doesNotContain("**")
            assertThat(text).doesNotContain("##")
        }
        GuideCategory.entries.forEach { c -> assertThat(guides.values.any { it.category == c }).isTrue() }
    }

    @Test fun `every guide the app links to exists`() {
        val ids = guides.keys
        val linked = GuideLinks.forInsight.values + GuideLinks.forCycleNote.values + GuideRecommender.ranked(
            GuideSignals(
                insightIds = setOf("diabetes", "whtr", "iron", "vitamin_d", "bones", "strength"),
                allInsightIds = setOf("b12", "bmi", "muscle"),
                avgSleepHours = 5.0, neverMeasured = true, tracksCycle = true, plantBased = true, proteinShort = true, newToTraining = true,
            ),
        )
        val focus = CheckInFacts(
            weekStart = "2026-11-23", goal = Goal.LOSE_FAT, weightKg = 70.0, weighIns = 1, days = 7, workoutsDone = 1, workoutsDue = 4,
            kcalOnTargetDays = 1, planDays = 7, waterDaysMet = 1, avgSleepHours = 5.0, decision = Decision.ON_TRACK, kcalBefore = 1800, kcalAfter = 1800,
            proteinOnTargetDays = 1, proteinPlanDays = 7, proteinTargetG = 100,
        ).let { f -> (0..1).flatMap { WeekFocus.of(f, measurementsDue = true, waterRemindersOn = false) } }.mapNotNull { it.guideId }
        (linked + focus).forEach { assertThat(ids).contains(it) }
    }

    @Test fun `parser handles headings, paragraphs, bullets and bold`() {
        val g = GuideParser.parse(
            """
            ---
            id: t
            title: T
            category: HABITS
            summary: S
            sources: A | B
            ---
            First line
            continues here.

            ## Heading
            - **Bold** start
            - plain
            After list.
            """.trimIndent(),
        )
        assertThat(g.sources).containsExactly("A", "B").inOrder()
        assertThat(g.blocks).containsExactly(
            Block.Paragraph(listOf(Span("First line continues here."))),
            Block.Heading("Heading"),
            Block.Bullets(listOf(listOf(Span("Bold", bold = true), Span(" start")), listOf(Span("plain")))),
            Block.Paragraph(listOf(Span("After list."))),
        ).inOrder()
        assertThat(GuideParser.spans("a **b")).containsExactly(Span("a **b"))
    }

    @Test fun `bad front matter is rejected`() {
        val bad = listOf("no front matter", "---\nid: x\n---\n", "---\nid: x\ntitle: T\ncategory: NOPE\nsummary: s\nsources: a\n---\n")
        bad.forEach { text -> runCatching { GuideParser.parse(text) }.let { assertThat(it.exceptionOrNull()).isInstanceOf(GuideFormatException::class.java) } }
    }

    @Test fun `the pick follows the person's data and skips what's been read`() {
        val all = guides.keys
        assertThat(GuideRecommender.pick(GuideSignals(insightIds = setOf("diabetes", "whtr")), emptySet(), all)).isEqualTo("diabetes-risk")
        assertThat(GuideRecommender.pick(GuideSignals(insightIds = setOf("diabetes", "whtr")), setOf("diabetes-risk"), all)).isEqualTo("waist")
        assertThat(GuideRecommender.pick(GuideSignals(avgSleepHours = 5.8, plantBased = true), emptySet(), all)).isEqualTo("sleep")
        assertThat(GuideRecommender.pick(GuideSignals(), emptySet(), all)).isEqualTo("scales")
        assertThat(GuideRecommender.pick(GuideSignals(), all, all)).isNull()
    }
}
