package dev.krishnabuilds.fitness.domain.yoga

import dev.krishnabuilds.fitness.domain.exercise.Motion
import dev.krishnabuilds.fitness.domain.profile.BodyArea
import dev.krishnabuilds.fitness.domain.profile.BodyArea.ANKLE
import dev.krishnabuilds.fitness.domain.profile.BodyArea.KNEE
import dev.krishnabuilds.fitness.domain.profile.BodyArea.LOWER_BACK
import dev.krishnabuilds.fitness.domain.profile.BodyArea.NECK
import dev.krishnabuilds.fitness.domain.profile.BodyArea.SHOULDER
import dev.krishnabuilds.fitness.domain.profile.BodyArea.WRIST

/**
 * One yoga pose: beginner-friendly, held for a time, shown by its own figure.
 * [stresses] are the areas it loads; a profile protecting one of them gets
 * [instead] (and that pose's own fallback, and so on) or nothing.
 */
data class YogaPose(
    val id: String,
    val name: String,
    val motion: Motion,
    val cue: String,
    val benefit: String,
    val holdSec: Int,
    /** Done on one side, then the other. */
    val sided: Boolean = false,
    val stresses: Set<BodyArea> = emptySet(),
    val instead: String? = null,
)

/** A ready-made session: poses in order, each with its usual hold unless [holds] says otherwise. */
data class YogaSession(
    val id: String,
    val title: String,
    val blurb: String,
    val emoji: String,
    val poses: List<String>,
    val holds: Map<Int, Int> = emptyMap(),
)

/** One step of a session as played: a pose, a side (or none), and how long. */
data class YogaStep(val pose: YogaPose, val side: String?, val seconds: Int) {
    val title: String get() = if (side == null) pose.name else "${pose.name} · $side side"
}

object Yoga {

    val POSES: List<YogaPose> = listOf(
        YogaPose("mountain_breath", "Mountain with arm sweeps", Motion.MOUNTAIN_REACH,
            "Stand tall, feet hip-width apart. Breathe in and sweep the arms up; breathe out and lower them.",
            "Wakes the body and settles the breath before you move.", 40),
        YogaPose("neck_release", "Neck release", Motion.STANDING_CALM,
            "Shoulders down, let one ear drift toward the shoulder. Breathe slowly; don't pull.",
            "Eases neck and shoulder tension from screens.", 25, sided = true, stresses = setOf(NECK), instead = "mountain_breath"),
        YogaPose("forward_fold", "Standing forward fold", Motion.FORWARD_FOLD,
            "Soft knees, fold from the hips and let the head hang heavy. Come up slowly.",
            "Lengthens the hamstrings and back, and calms the mind.", 35, stresses = setOf(LOWER_BACK), instead = "knees_to_chest"),
        YogaPose("chair", "Chair pose", Motion.CHAIR,
            "Sit back as if into a chair, weight in the heels, arms reaching up.",
            "Builds strength in the legs and back, and warms you up.", 25, stresses = setOf(KNEE), instead = "mountain_breath"),
        YogaPose("warrior_one", "Warrior I", Motion.WARRIOR_ONE,
            "Long stance, front knee over the ankle, back heel down, arms up. Hips face forward.",
            "Strengthens the legs and opens the front of the hips.", 30, sided = true, stresses = setOf(KNEE), instead = "mountain_breath"),
        YogaPose("warrior_two", "Warrior II", Motion.WARRIOR_TWO,
            "From Warrior I, open the hips to the side and reach the arms out long. Gaze over the front hand.",
            "Builds stamina in the legs and opens the hips and chest.", 30, sided = true, stresses = setOf(KNEE), instead = "mountain_breath"),
        YogaPose("tree", "Tree pose", Motion.TREE,
            "Foot on the inner calf or thigh, never the knee. Hands together or overhead. Use a wall if you need.",
            "Trains balance and steadies a busy mind.", 30, sided = true, stresses = setOf(ANKLE), instead = "mountain_breath"),
        YogaPose("cat_cow", "Cat–cow", Motion.CAT_COW,
            "On hands and knees. Breathe in, drop the belly and lift the chest; breathe out, round the back.",
            "Mobilises the whole spine and eases stiffness.", 45, stresses = setOf(WRIST, KNEE), instead = "seated_cat_cow"),
        YogaPose("seated_cat_cow", "Seated cat–cow", Motion.EASY_SEAT,
            "Hands on the knees. Breathe in and lift the chest; breathe out and round the back.",
            "Loosens the spine, sitting comfortably.", 40),
        YogaPose("down_dog", "Downward dog", Motion.DOWN_DOG,
            "From hands and knees, lift the hips up and back. Bend the knees as much as you like.",
            "Stretches the back of the legs and strengthens the arms.", 30, stresses = setOf(WRIST, SHOULDER), instead = "forward_fold"),
        YogaPose("child", "Child's pose", Motion.CHILD_POSE,
            "Knees wide, sit back toward the heels, arms long, forehead down. Breathe into the back.",
            "A resting pose that softens the back and hips.", 45, stresses = setOf(KNEE), instead = "knees_to_chest"),
        YogaPose("cobra", "Sphinx to cobra", Motion.COBRA,
            "Lying face down on the forearms, then press up only as far as feels easy. Shoulders away from the ears.",
            "Gently extends the spine after sitting hunched.", 30, stresses = setOf(LOWER_BACK, WRIST), instead = "bridge"),
        YogaPose("low_lunge", "Low lunge", Motion.KNEELING_STRETCH,
            "Back knee down on something soft, front knee over the ankle, hips sink forward.",
            "Opens tight hip flexors from sitting.", 30, sided = true, stresses = setOf(KNEE), instead = "figure_four"),
        YogaPose("bridge", "Bridge", Motion.BRIDGE,
            "On your back, feet flat. Press into the feet and lift the hips; lower slowly.",
            "Strengthens the glutes and back, and opens the chest.", 30),
        YogaPose("seated_fold", "Seated forward fold", Motion.SEATED_FOLD,
            "Legs long, knees soft. Reach up, then fold forward from the hips.",
            "Stretches the hamstrings and back, and quiets the mind.", 40, stresses = setOf(LOWER_BACK), instead = "butterfly"),
        YogaPose("butterfly", "Butterfly", Motion.BUTTERFLY,
            "Soles together, knees fall open. Sit tall, then lean forward a little.",
            "Opens the inner thighs and hips.", 45, stresses = setOf(KNEE), instead = "easy_seat"),
        YogaPose("easy_seat", "Easy seat breathing", Motion.EASY_SEAT,
            "Sit cross-legged on a cushion, hands on the knees. Long, slow breaths.",
            "Settles the breath and the mind.", 60),
        YogaPose("seated_twist", "Seated twist", Motion.SEATED_TWIST,
            "Sit tall, one hand behind you, turn gently from the belly. Grow tall on each breath in.",
            "Keeps the spine supple and eases the back.", 30, sided = true, stresses = setOf(LOWER_BACK), instead = "easy_seat"),
        YogaPose("knees_to_chest", "Knees to chest", Motion.KNEES_TO_CHEST,
            "On your back, hug the knees in and rock gently side to side.",
            "Releases the lower back.", 40),
        YogaPose("figure_four", "Figure-four stretch", Motion.LYING_STRETCH,
            "On your back, ankle over the opposite knee, draw that thigh in gently.",
            "Releases deep hip and glute tension.", 30, sided = true),
        YogaPose("supine_twist", "Lying twist", Motion.SUPINE_TWIST,
            "On your back, let both knees fall to one side. Shoulders stay down.",
            "Unwinds the back and hips before rest.", 30, sided = true),
        YogaPose("happy_baby", "Happy baby", Motion.HAPPY_BABY,
            "On your back, knees wide, hold the feet or shins and rock gently.",
            "Opens the hips and relaxes the lower back.", 40),
        YogaPose("rest", "Resting pose", Motion.BREATHE,
            "Lie back, arms by your sides, palms up. Let the body go heavy and breathe naturally.",
            "Lets the body absorb the practice. Don't skip it.", 90),
    )

    val SESSIONS: List<YogaSession> = listOf(
        YogaSession("morning", "Morning wake-up", "Standing flow to get you moving.", "🌅",
            listOf("mountain_breath", "neck_release", "forward_fold", "chair", "warrior_one", "warrior_two", "tree", "forward_fold", "mountain_breath")),
        YogaSession("desk", "Desk break", "Neck, shoulders and back, no mat needed.", "💻",
            listOf("neck_release", "mountain_breath", "forward_fold", "seated_cat_cow", "seated_twist", "easy_seat"),
            holds = mapOf(5 to 45)),
        YogaSession("hips", "Hips and lower back", "Gentle floor stretches for stiff hips.", "🦋",
            listOf("cat_cow", "child", "down_dog", "low_lunge", "butterfly", "figure_four", "supine_twist", "knees_to_chest", "rest")),
        YogaSession("evening", "Evening wind-down", "Slow, seated and lying poses before bed.", "🌙",
            listOf("easy_seat", "seated_cat_cow", "seated_fold", "butterfly", "supine_twist", "happy_baby", "knees_to_chest", "rest"),
            holds = mapOf(7 to 150)),
        YogaSession("strength", "Gentle strength", "Standing and floor poses that build strength.", "💪",
            listOf("mountain_breath", "chair", "warrior_one", "warrior_two", "tree", "cat_cow", "down_dog", "cobra", "child", "bridge", "rest")),
    )

    private val byId = POSES.associateBy { it.id }

    fun pose(id: String): YogaPose? = byId[id]

    fun session(id: String): YogaSession? = SESSIONS.firstOrNull { it.id == id }

    /** Seconds between poses to read the next one and get into it. */
    const val GET_READY_SEC = 6

    /** The pose to do instead of [id] for someone protecting [protect]: its fallback chain, or null to skip it. */
    fun safe(id: String, protect: Set<BodyArea>): YogaPose? {
        var p = byId[id]
        val seen = mutableSetOf<String>()
        while (p != null && (p.stresses intersect protect).isNotEmpty()) {
            if (!seen.add(p.id)) return null
            p = p.instead?.let(byId::get)
        }
        return p
    }

    /** [session] as played for someone protecting [protect]: swaps made, sides split, repeats in a row merged. */
    fun steps(session: YogaSession, protect: Set<BodyArea> = emptySet()): List<YogaStep> {
        val out = mutableListOf<YogaStep>()
        session.poses.forEachIndexed { i, id ->
            val pose = safe(id, protect) ?: return@forEachIndexed
            if (out.lastOrNull()?.pose?.id == pose.id) return@forEachIndexed
            val seconds = session.holds[i] ?: pose.holdSec
            if (pose.sided) {
                out += YogaStep(pose, "Right", seconds)
                out += YogaStep(pose, "Left", seconds)
            } else {
                out += YogaStep(pose, null, seconds)
            }
        }
        return out
    }

    /** How long [steps] take with the pauses to get ready, rounded to whole minutes (at least 1). */
    fun minutes(steps: List<YogaStep>): Int =
        maxOf(1, Math.round((steps.sumOf { it.seconds } + steps.size * GET_READY_SEC) / 60.0).toInt())

    /** Poses swapped or left out for [protect], for a note before starting. */
    fun changed(session: YogaSession, protect: Set<BodyArea>): Int = session.poses.count { safe(it, protect)?.id != it }
}
