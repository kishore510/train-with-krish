package dev.krishnabuilds.fitness.domain.exercise

import kotlinx.serialization.Serializable
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * A side-view stick-figure pose, as absolute angles in degrees. Limbs: 0 points
 * straight down, +90 forward (to the right), -90 backward, 180 straight up. Torso:
 * 0 is upright, +90 leans forward flat, -90 lies back flat (head to the left).
 * "Near" limbs are drawn in front, "far" ones behind.
 */
data class Pose(
    val torso: Float,
    val nearThigh: Float, val nearShin: Float,
    val farThigh: Float, val farShin: Float,
    val nearUpperArm: Float, val nearForearm: Float,
    val farUpperArm: Float, val farForearm: Float,
) {
    val angles: List<Float> get() = listOf(torso, nearThigh, nearShin, farThigh, farShin, nearUpperArm, nearForearm, farUpperArm, farForearm)

    fun lerp(to: Pose, t: Float): Pose {
        val a = angles
        val b = to.angles
        val v = a.indices.map { a[it] + (b[it] - a[it]) * t }
        return Pose(v[0], v[1], v[2], v[3], v[4], v[5], v[6], v[7], v[8])
    }

    companion object {
        fun standing(arms: Float = 0f, fore: Float = arms) = Pose(0f, 0f, 0f, 0f, 0f, arms, fore, arms, fore)
    }
}

/** Where a figure is pinned up and down: whatever is lowest on the floor, or the hands on a bar. */
enum class Anchor { GROUND, HANDS }

/** What stays still left to right: the hips, or a planted foot (so feet don't slide). */
enum class Pin { HIP, NEAR_FOOT, FAR_FOOT }

/** The movement a figure shows. Two key poses; the animation eases between them. */
@Serializable
enum class Motion(
    val start: Pose,
    val end: Pose,
    /** Seconds for one start → end → start cycle. */
    val cycleSec: Float = 2.4f,
    val anchor: Anchor = Anchor.GROUND,
    /** Plays start → end and starts over (circles) instead of going back and forth. */
    val loops: Boolean = false,
    val pin: Pin = Pin.HIP,
) {
    SQUAT(Pose.standing(85f), Pose(40f, 85f, -30f, 85f, -30f, 85f, 85f, 85f, 85f), pin = Pin.NEAR_FOOT),
    LUNGE(Pose(0f, 15f, 5f, -15f, -5f, 0f, 0f, 0f, 0f), Pose(0f, 85f, 0f, -15f, -85f, 0f, 0f, 0f, 0f), pin = Pin.NEAR_FOOT),
    HINGE(Pose.standing(), Pose(75f, -10f, 5f, -10f, 5f, 0f, 0f, 0f, 0f), pin = Pin.NEAR_FOOT),
    SWING(Pose(60f, -5f, 10f, -5f, 10f, -20f, -20f, -20f, -20f), Pose(0f, 0f, 0f, 0f, 0f, 90f, 90f, 90f, 90f), 1.4f, pin = Pin.NEAR_FOOT),
    PUSHUP(Pose(73f, -73f, -73f, -73f, -73f, 0f, 0f, 0f, 0f), Pose(84f, -84f, -84f, -84f, -84f, -55f, 15f, -55f, 15f), pin = Pin.NEAR_FOOT),
    PLANK(Pose(78f, -78f, -78f, -78f, -78f, 0f, 90f, 0f, 90f), Pose(80f, -80f, -80f, -80f, -80f, 0f, 90f, 0f, 90f), 4f, pin = Pin.NEAR_FOOT),
    CLIMBER(Pose(72f, -72f, -72f, -72f, -72f, 0f, 0f, 0f, 0f), Pose(72f, 30f, -70f, -72f, -72f, 0f, 0f, 0f, 0f), 1.2f, pin = Pin.FAR_FOOT),
    ALL_FOURS(Pose(73f, 0f, -90f, 0f, -90f, 0f, 0f, 0f, 0f), Pose(79f, 0f, -90f, 0f, -90f, 0f, 0f, 0f, 0f), 4f),
    BIRD_DOG(Pose(76f, 0f, -90f, 0f, -90f, 0f, 0f, 0f, 0f), Pose(76f, 0f, -90f, -86f, -86f, 95f, 95f, 0f, 0f), 3f),
    BRIDGE(Pose(-90f, 145f, 35f, 145f, 35f, 90f, 90f, 90f, 90f), Pose(-104f, 115f, 8.8f, 115f, 8.8f, 90f, 90f, 90f, 90f), 6f),
    CORE_LYING(Pose(-90f, 90f, 90f, 90f, 90f, 175f, 175f, 175f, 175f), Pose(-90f, 175f, 175f, 95f, 95f, 175f, 175f, 100f, 100f), 3f),
    CRUNCH(Pose(-90f, 145f, -10f, 145f, -10f, 160f, 160f, 160f, 160f), Pose(-55f, 145f, -10f, 145f, -10f, 120f, 120f, 120f, 120f)),
    PRESS_OVERHEAD(Pose(0f, 0f, 0f, 0f, 0f, 20f, 170f, 20f, 170f), Pose.standing(180f)),
    PRESS_FORWARD(Pose(0f, 0f, 0f, 0f, 0f, -60f, 90f, -60f, 90f), Pose.standing(90f)),
    BENCH_PRESS(Pose(-90f, 90f, 0f, 90f, 0f, 100f, 180f, 100f, 180f), Pose(-90f, 90f, 0f, 90f, 0f, 180f, 180f, 180f, 180f)),
    ROW(Pose(40f, -5f, 5f, -5f, 5f, 0f, 0f, 0f, 0f), Pose(40f, -5f, 5f, -5f, 5f, -70f, 10f, -70f, 10f), 2f, pin = Pin.NEAR_FOOT),
    STANDING_ROW(Pose(0f, 0f, 0f, 0f, 0f, 90f, 90f, 90f, 90f), Pose(0f, 0f, 0f, 0f, 0f, -20f, 90f, -20f, 90f), 2f),
    PULLDOWN(Pose(0f, 80f, 0f, 80f, 0f, 170f, 170f, 170f, 170f), Pose(0f, 80f, 0f, 80f, 0f, 20f, 170f, 20f, 170f)),
    PULLUP(Pose(0f, 20f, -40f, 20f, -40f, 180f, 180f, 180f, 180f), Pose(0f, 25f, -45f, 25f, -45f, 35f, 170f, 35f, 170f), anchor = Anchor.HANDS),
    HANG(Pose(0f, 15f, -35f, 15f, -35f, 180f, 180f, 180f, 180f), Pose(0f, 22f, -28f, 10f, -40f, 180f, 180f, 180f, 180f), 4f, Anchor.HANDS),
    KNEE_RAISE(Pose(0f, 15f, -35f, 15f, -35f, 180f, 180f, 180f, 180f), Pose(0f, 95f, 0f, 95f, 0f, 180f, 180f, 180f, 180f), 2.2f, Anchor.HANDS),
    CURL(Pose.standing(), Pose(0f, 0f, 0f, 0f, 0f, 0f, 150f, 0f, 150f), 2f),
    PUSHDOWN(Pose(5f, 0f, 0f, 0f, 0f, 0f, 120f, 0f, 120f), Pose(5f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), 2f),
    TRICEPS_OVERHEAD(Pose(0f, 0f, 0f, 0f, 0f, 175f, 20f, 175f, 20f), Pose.standing(175f), 2f),
    RAISE(Pose.standing(), Pose.standing(90f), 2f),
    DIP(Pose(10f, 80f, 0f, 80f, 0f, -10f, -10f, -10f, -10f), Pose(10f, 80f, 0f, 80f, 0f, -80f, 0f, -80f, 0f), 2f, pin = Pin.NEAR_FOOT),
    MARCH(Pose(0f, 70f, -10f, -10f, 0f, -35f, 45f, 35f, 80f), Pose(0f, -10f, 0f, 70f, -10f, 35f, 80f, -35f, 45f), 1.2f),
    JUMPING_JACK(Pose.standing(10f), Pose(0f, 15f, 15f, -15f, -15f, 175f, 175f, 175f, 175f), 1.1f),
    JUMP(Pose(30f, 70f, -20f, 70f, -20f, -30f, -30f, -30f, -30f), Pose.standing(170f), 1.3f, pin = Pin.NEAR_FOOT),
    WALK(Pose(0f, 25f, 15f, -25f, -10f, 0f, 0f, 0f, 0f), Pose(0f, -25f, -10f, 25f, 15f, 0f, 0f, 0f, 0f), 1.4f),
    LEG_SWING(Pose(0f, 50f, 50f, 0f, 0f, 90f, 90f, 0f, 0f), Pose(0f, -35f, -35f, 0f, 0f, 90f, 90f, 0f, 0f), 1.6f, pin = Pin.FAR_FOOT),
    ARM_CIRCLE(Pose.standing(0f), Pose.standing(360f), 2.2f, loops = true),
    TWIST(Pose(0f, 0f, 0f, 0f, 0f, 60f, 90f, -40f, 30f), Pose(0f, 0f, 0f, 0f, 0f, -40f, 30f, 60f, 90f), 2f),
    STEP_UP(Pose(0f, 85f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), Pose(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), pin = Pin.FAR_FOOT),
    CALF_RAISE(Pose(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f), Pose(-3f, 3f, 3f, 3f, 3f, 0f, 0f, 0f, 0f), 1.8f, pin = Pin.NEAR_FOOT),
    WALL_SIT(Pose(0f, 90f, 0f, 90f, 0f, 90f, 90f, 90f, 90f), Pose(0f, 88f, 2f, 88f, 2f, 92f, 92f, 92f, 92f), 4f, pin = Pin.NEAR_FOOT),
    FORWARD_FOLD(Pose(0f, 4f, 0f, -4f, 0f, 165f, 165f, 192f, 192f), Pose(120f, -8f, 0f, -8f, 0f, 10f, 10f, 10f, 10f), 6f, pin = Pin.NEAR_FOOT),
    KNEELING_STRETCH(Pose(0f, 80f, 0f, -10f, -90f, 0f, 0f, 0f, 0f), Pose(-8f, 95f, 5f, -20f, -90f, 0f, 0f, 0f, 0f), 4f, pin = Pin.NEAR_FOOT),
    CHILD_POSE(Pose(76.5f, 0f, -90f, 0f, -90f, 0f, 0f, 0f, 0f), Pose(117f, 59.7f, -90f, 59.7f, -90f, 95f, 95f, 95f, 95f), 6f),
    LYING_STRETCH(Pose(-90f, 145f, 35f, 145f, 35f, 100f, 100f, 100f, 100f), Pose(-90f, 215f, 110f, 145f, 35f, 140f, 130f, 100f, 100f), 5f),
    SEATED(Pose(0f, 90f, 90f, 90f, 90f, 30f, 60f, 30f, 60f), Pose(25f, 90f, 90f, 90f, 90f, 60f, 80f, 60f, 80f), 4f),
    BREATHE(Pose(-90f, 90f, 90f, 90f, 90f, 100f, 100f, 100f, 100f), Pose(-90f, 90f, 90f, 90f, 90f, 106f, 106f, 106f, 106f), 6f),
    STAND_STRETCH(Pose.standing(), Pose(0f, -10f, -160f, 0f, 0f, 180f, 180f, -20f, 5f), 4f, pin = Pin.FAR_FOOT),
    // Yoga and clearer floor work: angles checked by drawing every key pose, and
    // fitted so the parts that rest on the floor (hips, knees, hands, feet) touch it.
    COBRA(Pose(60f, -90f, -90f, -90f, -90f, 0f, 90f, 0f, 90f), Pose(47f, -90f, -90f, -90f, -90f, -45f, 45.2f, -45f, 45.2f), 6f),
    SUPERMAN(Pose(90f, -90f, -90f, -90f, -90f, 90f, 90f, 90f, 90f), Pose(80f, -80f, -80f, -80f, -80f, 80f, 80f, 80f, 80f), 4f),
    BUTTERFLY(Pose(10f, 120f, -60f, 120f, -60f, 0f, 25f, 0f, 25f), Pose(22f, 100f, -80f, 100f, -80f, 0f, 25f, 0f, 25f), 5f),
    KNEES_TO_CHEST(Pose(-90f, 145f, 35f, 145f, 35f, 100f, 100f, 100f, 100f), Pose(-90f, 215f, 110f, 215f, 110f, 140f, 130f, 140f, 130f), 5f),
    SUPINE_TWIST(Pose(-90f, 145f, 35f, 145f, 35f, -90f, -90f, -90f, -90f), Pose(-90f, 105f, 30f, 110f, 35f, -90f, -90f, -90f, -90f), 6f),
    STANDING_CALM(Pose(0f, 4f, 0f, -4f, 0f, 8f, 8f, -6f, -6f), Pose(0f, 4f, 0f, -4f, 0f, 16f, 16f, -12f, -12f), 5f),
    CAT_COW(Pose(72f, 0f, -90f, 0f, -90f, 0f, 0f, 0f, 0f), Pose(82f, 0f, -90f, 0f, -90f, 0f, 0f, 0f, 0f), 5f),
    DOWN_DOG(Pose(76.5f, 0f, -90f, 0f, -90f, 0f, 0f, 0f, 0f), Pose(127f, -30f, -30f, -30f, -30f, 47.4f, 45f, 47.4f, 45f), 6f),
    SEATED_FOLD(Pose(0f, 90f, 90f, 92f, 92f, 165f, 165f, 190f, 190f), Pose(62f, 90f, 90f, 90f, 90f, 95f, 95f, 95f, 95f), 6f),
    EASY_SEAT(Pose(0f, 80f, -100f, 80f, -100f, 40f, 90f, 40f, 90f), Pose(0f, 80f, -100f, 80f, -100f, 45f, 95f, 45f, 95f), 6f),
    SEATED_TWIST(Pose(0f, 80f, -100f, 80f, -100f, 40f, 90f, 40f, 90f), Pose(0f, 80f, -100f, 80f, -100f, -40f, -10f, 60f, 100f), 6f),
    HAPPY_BABY(Pose(-90f, 145f, 35f, 145f, 35f, 100f, 100f, 100f, 100f), Pose(-90f, 215f, 180f, 215f, 180f, 165f, 175f, 165f, 175f), 6f),
    MOUNTAIN_REACH(Pose(0f, 4f, 0f, -4f, 0f, 10f, 10f, -6f, -6f), Pose(0f, 4f, 0f, -4f, 0f, 165f, 165f, 192f, 192f), 6f),
    CHAIR(Pose(0f, 4f, 0f, -4f, 0f, 10f, 10f, -6f, -6f), Pose(28f, 64f, -16f, 60f, -20f, 140f, 140f, 155f, 155f), 6f, pin = Pin.NEAR_FOOT),
    WARRIOR_ONE(Pose(0f, 42.9f, 0f, -30f, -30f, 10f, 10f, -6f, -6f), Pose(0f, 54.6f, -5f, -38f, -38f, 165f, 165f, 192f, 192f), 6f, pin = Pin.NEAR_FOOT),
    WARRIOR_TWO(Pose(0f, 42.9f, 0f, -30f, -30f, 10f, 10f, -6f, -6f), Pose(0f, 54.6f, -5f, -38f, -38f, 90f, 90f, -90f, -90f), 6f, pin = Pin.NEAR_FOOT),
    TREE(Pose(0f, 4f, 0f, -4f, 0f, 30f, 150f, 20f, 150f), Pose(0f, 55f, -80f, 0f, 0f, 165f, 165f, 192f, 192f), 6f, pin = Pin.FAR_FOOT),
}

/** Joint positions of a posed figure, in figure units (hip at 0,0; y grows downward). */
data class Skeleton(
    val head: Pt, val neck: Pt, val hip: Pt,
    val nearKnee: Pt, val nearFoot: Pt, val farKnee: Pt, val farFoot: Pt,
    val nearElbow: Pt, val nearHand: Pt, val farElbow: Pt, val farHand: Pt,
) {
    val points: List<Pt> get() = listOf(head, neck, hip, nearKnee, nearFoot, farKnee, farFoot, nearElbow, nearHand, farElbow, farHand)

    /** Every joint scaled about the hip's original position (0, 0). */
    fun scaled(k: Float) = if (k == 1f) this else Skeleton(
        head * k, neck * k, hip * k, nearKnee * k, nearFoot * k, farKnee * k, farFoot * k,
        nearElbow * k, nearHand * k, farElbow * k, farHand * k,
    )

    fun shifted(dx: Float, dy: Float) = Skeleton(
        head + Pt(dx, dy), neck + Pt(dx, dy), hip + Pt(dx, dy), nearKnee + Pt(dx, dy), nearFoot + Pt(dx, dy), farKnee + Pt(dx, dy),
        farFoot + Pt(dx, dy), nearElbow + Pt(dx, dy), nearHand + Pt(dx, dy), farElbow + Pt(dx, dy), farHand + Pt(dx, dy),
    )
}

data class Pt(val x: Float, val y: Float) {
    operator fun plus(o: Pt) = Pt(x + o.x, y + o.y)
    operator fun times(k: Float) = Pt(x * k, y * k)
}

/** Forward kinematics with fixed bone lengths, so a figure never stretches. */
object Figure {
    const val TORSO = 30f
    const val NECK = 8f
    const val HEAD_R = 6f
    const val THIGH = 22f
    const val SHIN = 22f
    const val UPPER_ARM = 15f
    const val FOREARM = 14f
    /** The drawing box is SIZE × SIZE units; the floor is at FLOOR, a bar at BAR. */
    const val SIZE = 100f
    const val FLOOR = 94f
    const val BAR = 1f

    private fun limb(from: Pt, angleDeg: Float, length: Float): Pt {
        val r = Math.toRadians(angleDeg.toDouble())
        return Pt(from.x + (sin(r) * length).toFloat(), from.y + (cos(r) * length).toFloat())
    }

    fun pose(p: Pose): Skeleton {
        val hip = Pt(0f, 0f)
        val t = Math.toRadians(p.torso.toDouble())
        val up = Pt(sin(t).toFloat(), -cos(t).toFloat())
        val neck = Pt(up.x * TORSO, up.y * TORSO)
        val head = Pt(neck.x + up.x * NECK, neck.y + up.y * NECK)
        val nk = limb(hip, p.nearThigh, THIGH)
        val fk = limb(hip, p.farThigh, THIGH)
        val ne = limb(neck, p.nearUpperArm, UPPER_ARM)
        val fe = limb(neck, p.farUpperArm, UPPER_ARM)
        return Skeleton(
            head, neck, hip,
            nk, limb(nk, p.nearShin, SHIN), fk, limb(fk, p.farShin, SHIN),
            ne, limb(ne, p.nearForearm, FOREARM), fe, limb(fe, p.farForearm, FOREARM),
        )
    }

    /** Room left at the box's sides and top, so arms overhead or a long lying body never run off it. */
    const val MARGIN = 6f

    private val scales = mutableMapOf<Motion, Float>()

    /**
     * How much [motion]'s figure is shrunk to fit the box: 1 for most moves; less for a
     * long lying body or arms overhead. Bones, the head and the stroke all scale together.
     */
    fun scale(motion: Motion): Float = synchronized(scales) {
        scales.getOrPut(motion) {
            val boxes = listOf(motion.start, motion.end).map { p ->
                val s = pinned(motion, pose(p))
                val xs = s.points.map { it.x } + listOf(s.head.x - HEAD_R, s.head.x + HEAD_R)
                val ys = s.points.map { it.y } + listOf(s.head.y - HEAD_R, s.head.y + HEAD_R)
                floatArrayOf(xs.min(), xs.max(), ys.min(), ys.max())
            }
            val width = boxes.maxOf { it[1] } - boxes.minOf { it[0] }
            val height = boxes.maxOf { it[3] - it[2] }
            val room = if (motion.anchor == Anchor.HANDS) SIZE - BAR else FLOOR - MARGIN
            minOf(1f, (SIZE - 2 * MARGIN) / width, room / height)
        }
    }

    /**
     * The figure at [t] (0 = start pose, 1 = end pose), placed in the box: scaled to fit
     * ([scale]), centred left–right on both key poses (so it doesn't drift), and pinned to
     * the floor (lowest point, the head's edge included) or by the hands to the bar.
     */
    fun place(motion: Motion, t: Float): Skeleton {
        val k = scale(motion)
        val a = pinned(motion, pose(motion.start)).scaled(k)
        val b = pinned(motion, pose(motion.end)).scaled(k)
        val all = a.points + b.points
        val minX = all.minOf { it.x } - HEAD_R * k
        val maxX = all.maxOf { it.x } + HEAD_R * k
        val dx = SIZE / 2 - (minX + maxX) / 2
        val s = pinned(motion, pose(motion.start.lerp(motion.end, t))).scaled(k)
        val dy = when (motion.anchor) {
            Anchor.GROUND -> FLOOR - max(s.points.maxOf { it.y }, s.head.y + HEAD_R * k)
            Anchor.HANDS -> BAR - min(s.nearHand.y, s.farHand.y)
        }
        return s.shifted(dx, dy)
    }

    /**
     * Which way the face points at [t], as a unit vector: the torso's direction turned a
     * quarter forward. Upright faces right; face-down points at the floor; on the back,
     * at the ceiling. Drawn as an eye, so prone and supine moves can't be mixed up.
     */
    fun facing(motion: Motion, t: Float): Pt {
        val torso = motion.start.torso + (motion.end.torso - motion.start.torso) * t
        val r = Math.toRadians(torso.toDouble())
        return Pt(cos(r).toFloat(), sin(r).toFloat())
    }

    /** Floor work: the hips, a knee or the head rests on the floor in either key pose. Drawn on a mat. */
    fun onMat(motion: Motion): Boolean {
        if (motion.anchor != Anchor.GROUND) return false
        val k = scale(motion)
        return listOf(0f, 1f).any { t ->
            val s = place(motion, t)
            listOf(s.hip, s.nearKnee, s.farKnee).any { FLOOR - it.y < 3f } || FLOOR - (s.head.y + HEAD_R * k) < 2f
        }
    }

    private fun pinned(motion: Motion, s: Skeleton): Skeleton = when (motion.pin) {
        Pin.HIP -> s
        Pin.NEAR_FOOT -> s.shifted(-s.nearFoot.x, 0f)
        Pin.FAR_FOOT -> s.shifted(-s.farFoot.x, 0f)
    }

    /** Which bones move noticeably in [motion], so they can be highlighted. Index as in [Pose.angles]. */
    fun moving(motion: Motion): Set<Int> =
        motion.start.angles.indices.filter { kotlin.math.abs(motion.start.angles[it] - motion.end.angles[it]) >= 12f }.toSet()
}
