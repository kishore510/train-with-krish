package dev.krishnabuilds.fitness.ui.workout

import android.provider.Settings
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import dev.krishnabuilds.fitness.domain.exercise.Anchor
import dev.krishnabuilds.fitness.domain.exercise.Figure
import dev.krishnabuilds.fitness.domain.exercise.Motion
import dev.krishnabuilds.fitness.domain.exercise.Pt
import dev.krishnabuilds.fitness.ui.theme.AppTheme

/**
 * A stick figure doing [motion], drawn in code (no images, nothing under someone
 * else's licence). The limbs that move are drawn in the profile's accent. With
 * [animate] off, or with system animations turned off, it holds the end pose.
 */
@Composable
fun ExerciseFigure(motion: Motion, modifier: Modifier = Modifier, animate: Boolean = true, label: String? = null) {
    val context = LocalContext.current
    val systemAllows = remember(context) {
        runCatching { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) }.getOrDefault(1f) > 0f
    }
    val t = if (animate && systemAllows) {
        val transition = rememberInfiniteTransition(label = "figure")
        val half = (motion.cycleSec * 500).toInt()
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = if (motion.loops) {
                infiniteRepeatable(tween(half * 2, easing = LinearEasing), RepeatMode.Restart)
            } else {
                infiniteRepeatable(tween(half, easing = FastOutSlowInEasing), RepeatMode.Reverse)
            },
            label = "pose",
        ).value
    } else {
        if (motion.loops) 0f else 1f
    }
    val body = MaterialTheme.colorScheme.onSurface
    val far = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
    val accent = AppTheme.accent.accent
    val floor = MaterialTheme.colorScheme.outlineVariant
    val moving = remember(motion) { Figure.moving(motion) }
    val mat = remember(motion) { Figure.onMat(motion) }
    val matColor = AppTheme.accent.accent.copy(alpha = 0.28f)
    val eye = MaterialTheme.colorScheme.surface
    Canvas(
        modifier.aspectRatio(1f).semantics { if (label != null) contentDescription = label },
    ) { drawFigure(motion, t, moving, body, far, accent, if (mat) matColor else null, floor, eye) }
}

private fun DrawScope.drawFigure(
    motion: Motion, t: Float, moving: Set<Int>, body: Color, far: Color, accent: Color, mat: Color?, floor: Color, eye: Color,
) {
    val unit = size.minDimension / Figure.SIZE
    val k = Figure.scale(motion)
    val s = Figure.place(motion, t)
    fun o(p: Pt) = Offset(p.x * unit, p.y * unit)
    val w = 5.5f * unit * k
    // The far arm and leg sit a little behind and to the side, as they would in depth,
    // so a limb that lines up with its pair (standing, lying) still shows as two.
    val depth = Offset(-1.8f * unit * k, -0.6f * unit * k)
    fun bone(a: Pt, b: Pt, color: Color, shift: Offset = Offset.Zero) = drawLine(color, o(a) + shift, o(b) + shift, strokeWidth = w, cap = StrokeCap.Round)
    fun tint(index: Int, base: Color) = if (index in moving) accent else base

    when {
        motion.anchor == Anchor.HANDS ->
            drawLine(floor, Offset(20 * unit, Figure.BAR * unit - w / 2), Offset(80 * unit, Figure.BAR * unit - w / 2), strokeWidth = 3f * unit, cap = StrokeCap.Round)
        // Floor work lies on a mat, so it reads as "on the floor" at a glance.
        mat != null -> drawRoundRect(
            mat,
            topLeft = Offset(6 * unit, Figure.FLOOR * unit + w / 2 - 0.5f * unit),
            size = Size(88 * unit, 3.5f * unit),
            cornerRadius = CornerRadius(1.75f * unit),
        )
        else -> drawLine(floor, Offset(4 * unit, Figure.FLOOR * unit + w / 2), Offset(96 * unit, Figure.FLOOR * unit + w / 2), strokeWidth = 1.5f * unit, cap = StrokeCap.Round)
    }
    // Far side first, so the near side is drawn over it. Indices follow Pose.angles.
    val farTone = { i: Int -> if (i in moving) accent.copy(alpha = 0.55f) else far }
    bone(s.hip, s.farKnee, farTone(3), depth); bone(s.farKnee, s.farFoot, farTone(4), depth)
    bone(s.neck, s.farElbow, farTone(7), depth); bone(s.farElbow, s.farHand, farTone(8), depth)
    bone(s.hip, s.neck, tint(0, body))
    bone(s.hip, s.nearKnee, tint(1, body)); bone(s.nearKnee, s.nearFoot, tint(2, body))
    bone(s.neck, s.nearElbow, tint(5, body)); bone(s.nearElbow, s.nearHand, tint(6, body))
    val headR = Figure.HEAD_R * unit * k
    drawCircle(body, headR, o(s.head))
    // An eye on the side the face points, so face-down and face-up never look alike.
    val f = Figure.facing(motion, t)
    val up = Offset(f.y, -f.x) // the torso's direction, a quarter turn back from the face
    drawCircle(eye, 1.4f * unit * k, o(s.head) + Offset(f.x, f.y) * (headR * 0.5f) + up * (headR * 0.15f))
}
