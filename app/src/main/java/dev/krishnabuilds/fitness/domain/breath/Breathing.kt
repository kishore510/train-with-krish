package dev.krishnabuilds.fitness.domain.breath

import kotlin.math.ceil
import kotlin.math.floor

/** One part of a breath. [from] and [to] are the circle's size (0 = empty lungs, 1 = full). */
data class BreathStep(val cue: String, val seconds: Float, val from: Float, val to: Float) {
    val isHold: Boolean get() = from == to
}

private fun inhale(s: Float, from: Float = 0f, to: Float = 1f) = BreathStep("Breathe in", s, from, to)
private fun hold(s: Float, at: Float) = BreathStep("Hold", s, at, at)
private fun exhale(s: Float) = BreathStep("Breathe out", s, 1f, 0f)

/**
 * Well-known breathing patterns. One round is the list of [steps]. Kept gentle on
 * purpose: holds of 7 s at most, and a note where a long hold isn't for everyone.
 */
enum class BreathPattern(
    val title: String,
    val purpose: String,
    val how: String,
    val steps: List<BreathStep>,
    /** Shown before starting; null when the pattern suits everyone. */
    val caution: String? = null,
) {
    BOX(
        "Box breathing", "Steady focus",
        "In for 4, hold for 4, out for 4, hold for 4. Through the nose if you can.",
        listOf(inhale(4f), hold(4f, 1f), exhale(4f), hold(4f, 0f)),
    ),
    SLOW(
        "Slow breathing", "Calm and relax",
        "Smooth and even: about five and a half seconds in, the same out. No holds.",
        listOf(inhale(5.5f), exhale(5.5f)),
    ),
    RELAX_478(
        "4-7-8", "Wind down for sleep",
        "In through the nose for 4, hold for 7, a long sigh out through the mouth for 8.",
        listOf(inhale(4f), hold(7f, 1f), exhale(8f)),
        caution = "The long hold isn't for everyone: skip this one if you're pregnant or have a heart or breathing condition, and stop if you feel light-headed.",
    ),
    SIGH(
        "Physiological sigh", "A quick reset when stressed",
        "Breathe in through the nose, then a second short sip on top, then a long slow sigh out.",
        listOf(inhale(2f, 0f, 0.8f), BreathStep("Sip in more", 1f, 0.8f, 1f), exhale(6f)),
    ),
    ;

    val roundSeconds: Float get() = steps.sumOf { it.seconds.toDouble() }.toFloat()

    /** Whole rounds that fit in [minutes], at least one. A session never stops mid-breath. */
    fun rounds(minutes: Int): Int = maxOf(1, floor(minutes * 60 / roundSeconds).toInt())

    fun totalSeconds(minutes: Int): Float = rounds(minutes) * roundSeconds

    companion object {
        val MINUTES = listOf(1, 3, 5, 10)
        const val SAFETY = "Breathe gently and comfortably. If you feel dizzy or short of breath, stop and breathe normally."
    }
}

/** Where a session is at a moment: which round and step, how far into it, and the circle's size. */
data class BreathState(
    val round: Int,
    val rounds: Int,
    val stepIndex: Int,
    val step: BreathStep,
    /** 0 to 1 through the current step. */
    val progress: Float,
    /** The number to show: whole seconds left in this step (4, 3, 2, 1). */
    val count: Int,
    val size: Float,
    val finished: Boolean,
)

object BreathTimer {

    /** The state [elapsed] seconds into a session of [pattern] lasting [minutes]. */
    fun at(pattern: BreathPattern, minutes: Int, elapsed: Float): BreathState {
        val rounds = pattern.rounds(minutes)
        val total = rounds * pattern.roundSeconds
        if (elapsed >= total) {
            val last = pattern.steps.last()
            return BreathState(rounds, rounds, pattern.steps.lastIndex, last, 1f, 0, last.to, finished = true)
        }
        val t = elapsed.coerceAtLeast(0f)
        val round = floor(t / pattern.roundSeconds).toInt()
        var inRound = t - round * pattern.roundSeconds
        pattern.steps.forEachIndexed { i, step ->
            if (inRound < step.seconds || i == pattern.steps.lastIndex) {
                val p = (inRound / step.seconds).coerceIn(0f, 1f)
                return BreathState(
                    round = round + 1,
                    rounds = rounds,
                    stepIndex = i,
                    step = step,
                    progress = p,
                    count = ceil(step.seconds - inRound).toInt().coerceAtLeast(1),
                    size = step.from + (step.to - step.from) * ease(p),
                    finished = false,
                )
            }
            inRound -= step.seconds
        }
        error("unreachable")
    }

    /** Breathing isn't linear: slow at the start and end of each breath. */
    fun ease(p: Float): Float = p * p * (3 - 2 * p)
}
