package dev.krishnabuilds.fitness.domain.exercise

import com.google.common.truth.Truth.assertThat
import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.profile.Equipment
import org.junit.Test
import java.io.File

/** The bundled library is data the validator trusts, so check it like code. */
class ExerciseLibraryTest {

    private val library: ExerciseLibrary by lazy {
        val file = listOf("src/main/assets/${ExerciseLibrary.ASSET}", "app/src/main/assets/${ExerciseLibrary.ASSET}").map(::File).first { it.exists() }
        ExerciseLibrary.parse(file.readText())
    }

    @Test fun `about a hundred moves with warm-ups, main moves and cool-downs`() {
        val byKind = library.all.groupBy { it.kind }.mapValues { it.value.size }
        assertThat(library.all.size).isAtLeast(100)
        assertThat(byKind.getValue(ExerciseKind.WARMUP)).isAtLeast(20)
        assertThat(byKind.getValue(ExerciseKind.MAIN)).isAtLeast(60)
        assertThat(byKind.getValue(ExerciseKind.COOLDOWN)).isAtLeast(20)
    }

    @Test fun `every move says in a line why it's worth doing`() {
        library.all.forEach { e ->
            assertThat(e.benefit.trim()).isNotEmpty()
            assertThat(e.benefit.length).isAtMost(100)
            assertThat(e.benefit).doesNotContain("\n")
        }
        assertThat(library.all.map { it.benefit }.toSet().size).isEqualTo(library.all.size) // no copy-paste
    }

    @Test fun `entries are well formed`() {
        library.all.forEach { e ->
            assertThat(e.id).matches("[a-z][a-z0-9_]*")
            assertThat(e.name).isNotEmpty()
            assertThat(e.cue.length).isAtMost(120)
            assertThat(e.difficulty).isIn(1..3)
            assertThat(e.muscleGroups).isNotEmpty()
            if (e.kind == ExerciseKind.WARMUP) assertThat(e.id).startsWith("wu_")
            if (e.kind == ExerciseKind.COOLDOWN) assertThat(e.id).startsWith("cd_")
        }
    }

    /** A bodyweight-only profile protecting any one area must still be able to get a full session. */
    @Test fun `every single limitation still leaves a bodyweight session`() {
        (listOf(emptySet<BodyArea>()) + BodyArea.entries.map { setOf(it) }).forEach { limits ->
            val ok = library.availableFor(emptySet(), limits).groupBy { it.kind }
            assertThat(ok[ExerciseKind.WARMUP].orEmpty().size).isAtLeast(4)
            assertThat(ok[ExerciseKind.MAIN].orEmpty().size).isAtLeast(6)
            assertThat(ok[ExerciseKind.COOLDOWN].orEmpty().size).isAtLeast(4)
        }
    }

    @Test fun `every move names its figure, and every figure is used`() {
        val file = listOf("src/main/assets/${ExerciseLibrary.ASSET}", "app/src/main/assets/${ExerciseLibrary.ASSET}").map(::File).first { it.exists() }
        val raw = kotlinx.serialization.json.Json.parseToJsonElement(file.readText()) as kotlinx.serialization.json.JsonArray
        raw.forEach { assertThat((it as kotlinx.serialization.json.JsonObject).keys).contains("motion") }
        // Some figures are only for yoga poses (domain/yoga), not the workout library.
        val used = library.all.map { it.motion }.toSet() + dev.krishnabuilds.fitness.domain.yoga.Yoga.POSES.map { it.motion }
        assertThat(used).containsExactlyElementsIn(Motion.entries)
    }

    @Test fun `equipment and limitations filter the list`() {
        val bodyweight = library.availableFor(emptySet(), emptySet()).map { it.id }
        assertThat(bodyweight).contains("pushup")
        assertThat(bodyweight).doesNotContain("db_goblet_squat")
        assertThat(library.availableFor(setOf(Equipment.DUMBBELLS), emptySet()).map { it.id }).contains("db_goblet_squat")
        assertThat(library.availableFor(setOf(Equipment.FULL_GYM), emptySet()).map { it.id }).containsAtLeast("lat_pulldown", "barbell_deadlift")
        assertThat(library.availableFor(emptySet(), setOf(BodyArea.KNEE)).map { it.id }).doesNotContain("bodyweight_squat")
    }

    @Test fun `weight is logged only for loaded moves`() {
        assertThat(library["db_goblet_squat"]!!.logsWeight).isTrue()
        assertThat(library["pushup"]!!.logsWeight).isFalse()
        assertThat(library["band_row"]!!.logsWeight).isFalse()
        assertThat(library["stationary_bike"]!!.logsWeight).isFalse()
    }
}
