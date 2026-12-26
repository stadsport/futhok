package dev.flowtype.settings.pages

import android.provider.Settings
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import dev.flowtype.ime.Dictation
import dev.flowtype.ime.ScreenReader
import dev.flowtype.settings.ui.FlowPalette
import dev.flowtype.settings.ui.LocalFlowPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The moving picture at the top of each setup page (docs/STYLE.md, "Setup"): what the step does,
 * shown rather than said. Each is drawn on a 220 by 100 grid in the settings' own colours, so it
 * follows the theme, and loops; [SetupArt.at] says where each is in its loop.
 *
 * They are decoration: a screen reader hears nothing of them, and with Android's animations off,
 * or a screen reader on, each stands still at the moment that shows it best.
 */
object SetupArt {
    /** How long one loop takes, in milliseconds. */
    fun periodMs(step: SetupStep): Int = when (step) {
        SetupStep.MIC_KEY -> 4400
        SetupStep.TOUR_LAYOUT -> 6000
        SetupStep.TOUR_CURSOR -> 5600
        SetupStep.FINISH -> 3000
        else -> 3600
    }

    /** Whether the picture starts over; the last page's plays once and stays at its [rest]. */
    fun loops(step: SetupStep): Boolean = step != SetupStep.FINISH

    /** The moment, from 0 to 1, a picture that stands still shows. */
    fun rest(step: SetupStep): Float = when (step) {
        SetupStep.THEME -> 0.5f
        SetupStep.ENABLE, SetupStep.SWITCH -> 0.8f
        SetupStep.VOICE -> 0.88f
        SetupStep.MICROPHONE -> 0.3f
        SetupStep.MIC_KEY -> 0.45f
        SetupStep.TUNE -> 0.9f
        SetupStep.TOUR_LAYOUT -> 0.6f
        SetupStep.TOUR_CURSOR -> 0.7f
        SetupStep.TOUR_PRIVATE -> 0.8f
        SetupStep.FINISH -> 0.7f
    }

    /** How far along [from]..[to] the moment [t] is, from 0 to 1. */
    fun seg(t: Float, from: Float, to: Float): Float = ((t - from) / (to - from)).coerceIn(0f, 1f)

    /** Slow at both ends. */
    fun smooth(x: Float): Float = x * x * (3 - 2 * x)

    /** Fast, then settling. */
    fun settle(x: Float): Float = 1 - (1 - x).pow(3)

    /** Up and down again over [from]..[to]. */
    fun bump(t: Float, from: Float, to: Float): Float = sin(PI.toFloat() * seg(t, from, to))

    /** The mic key's story for each way it can work: when the finger is down, and what follows. */
    class MicStory(
        /** The moments the finger is on the key, each from..to. */
        val downs: List<Pair<Float, Float>>,
        /** The bar opens over this stretch. */
        val opens: Pair<Float, Float>,
        /** It listens from..to. */
        val listens: Pair<Float, Float>,
        /** The words come in over this stretch. */
        val writes: Pair<Float, Float>,
        /** The bar closes again over this stretch; null if it stays open. */
        val closes: Pair<Float, Float>?,
    )

    fun micStory(micKey: String): MicStory = when (micKey) {
        // A tap opens it and listens; another tap stops, and the words go in.
        Dictation.MIC_TAP -> MicStory(listOf(0.16f to 0.21f, 0.62f to 0.67f), 0.21f to 0.31f, 0.31f to 0.64f, 0.68f to 0.8f, null)
        // The same, but it takes a hold to open.
        Dictation.MIC_HOLD -> MicStory(listOf(0.14f to 0.3f, 0.62f to 0.67f), 0.16f to 0.3f, 0.3f to 0.64f, 0.68f to 0.8f, null)
        // Held all the while; letting go ends it and the bar goes.
        else -> MicStory(listOf(0.14f to 0.62f), 0.16f to 0.3f, 0.3f to 0.62f, 0.64f to 0.76f, 0.74f to 0.84f)
    }
}

/** The picture for [step]; [micKey] is what the mic key page shows. */
@Composable
fun SetupPicture(step: SetupStep, micKey: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val p = LocalFlowPalette.current
    val still = remember {
        ScreenReader.isOn(context) ||
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    var t by remember(step) { mutableFloatStateOf(SetupArt.rest(step)) }
    LaunchedEffect(step, still, micKey) {
        if (still) {
            t = SetupArt.rest(step)
            return@LaunchedEffect
        }
        val period = SetupArt.periodMs(step) * 1_000_000L
        val start = withFrameNanos { it }
        if (SetupArt.loops(step)) {
            while (true) withFrameNanos { now -> t = ((now - start) % period) / period.toFloat() }
        } else {
            t = 0f
            while (t < SetupArt.rest(step)) withFrameNanos { now -> t = minOf(SetupArt.rest(step), (now - start) / period.toFloat()) }
        }
    }
    val ink = remember(p) { Ink(p) }
    Canvas(modifier.fillMaxWidth().height(132.dp).clearAndSetSemantics {}) {
        val u = size.height / 100f
        // Each loop fades in and out, so that its start doesn't jump.
        val shown = if (still || !SetupArt.loops(step)) 1f else SetupArt.seg(t, 0f, 0.05f) * (1 - SetupArt.seg(t, 0.95f, 1f))
        withTransform({
            translate((size.width - 220 * u) / 2, 0f)
            scale(u, u, Offset.Zero)
        }) {
            drawContext.canvas.saveLayer(Rect(-200f, -20f, 420f, 120f), androidx.compose.ui.graphics.Paint().apply { alpha = shown })
            when (step) {
                SetupStep.THEME -> theme(t, ink)
                SetupStep.ENABLE -> enable(t, ink)
                SetupStep.SWITCH -> switch(t, ink)
                SetupStep.VOICE -> voice(t, ink)
                SetupStep.MICROPHONE -> microphone(t, ink)
                SetupStep.MIC_KEY -> micKey(t, ink, SetupArt.micStory(micKey), micKey != Dictation.MIC_TAP)
                SetupStep.TUNE -> tune(t, ink)
                SetupStep.TOUR_LAYOUT -> layout(t, ink)
                SetupStep.TOUR_CURSOR -> cursor(t, ink)
                SetupStep.TOUR_PRIVATE -> private(t, ink)
                SetupStep.FINISH -> finish(t, ink)
            }
            drawContext.canvas.restore()
        }
    }
}

/** The colours the pictures are drawn in. */
private class Ink(p: FlowPalette) {
    val accent = p.accent
    val onAccent = p.onAccent
    val soft = p.accent.copy(alpha = 0.14f)
    val fill = p.card
    val line = p.cardBorder
    val strong = p.cardTitle
    val dim = p.cardDescription
    val faint = p.cardDescription.copy(alpha = 0.35f)
    val track = p.sliderInactive
}

private fun seg(t: Float, a: Float, b: Float) = SetupArt.seg(t, a, b)
private fun smooth(x: Float) = SetupArt.smooth(x)
private fun settle(x: Float) = SetupArt.settle(x)
private fun bump(t: Float, a: Float, b: Float) = SetupArt.bump(t, a, b)

private fun DrawScope.box(x: Float, y: Float, w: Float, h: Float, r: Float, fill: Color?, line: Color? = null, width: Float = 1.2f) {
    if (w <= 0 || h <= 0) return
    if (fill != null) drawRoundRect(fill, Offset(x, y), Size(w, h), CornerRadius(r, r))
    if (line != null) drawRoundRect(line, Offset(x, y), Size(w, h), CornerRadius(r, r), style = Stroke(width))
}

private fun DrawScope.stroke(color: Color, x1: Float, y1: Float, x2: Float, y2: Float, width: Float = 1.6f) =
    drawLine(color, Offset(x1, y1), Offset(x2, y2), width, StrokeCap.Round)

/** A fingertip: lighter while it hovers, smaller and firmer while it presses ([down] from 0 to 1). */
private fun DrawScope.finger(x: Float, y: Float, down: Float, ink: Ink, alpha: Float = 1f) {
    if (alpha <= 0f) return
    val r = 8.5f - 1.5f * down
    drawCircle(ink.strong.copy(alpha = alpha * (0.16f + 0.2f * down)), r, Offset(x, y))
    drawCircle(ink.strong.copy(alpha = alpha * 0.75f), r, Offset(x, y), style = Stroke(1.4f))
}

/** A ring that leaves a tap: [age] from 0, when it is made, to 1, when it is gone. */
private fun DrawScope.ripple(x: Float, y: Float, age: Float, color: Color, reach: Float = 14f) {
    if (age <= 0f || age >= 1f) return
    drawCircle(color.copy(alpha = 0.6f * (1 - age)), 4f + reach * settle(age), Offset(x, y), style = Stroke(1.4f))
}

/** A tick in a box [size] wide around ([cx], [cy]), drawn as far as [done], from 0 to 1. */
private fun DrawScope.tick(cx: Float, cy: Float, size: Float, done: Float, color: Color, width: Float) {
    if (done <= 0f) return
    val a = Offset(cx - 0.3f * size, cy + 0.02f * size)
    val b = Offset(cx - 0.08f * size, cy + 0.24f * size)
    val c = Offset(cx + 0.32f * size, cy - 0.22f * size)
    val first = seg(done, 0f, 0.4f)
    val second = seg(done, 0.4f, 1f)
    drawLine(color, a, a + (b - a) * first, width, StrokeCap.Round)
    if (second > 0f) drawLine(color, b, b + (c - b) * second, width, StrokeCap.Round)
}

/** A small microphone standing on ([cx], [bottom]). */
private fun DrawScope.mic(cx: Float, bottom: Float, s: Float, head: Color, stand: Color) {
    box(cx - 3f * s, bottom - 17f * s, 6f * s, 11f * s, 3f * s, head)
    drawArc(stand, 0f, 180f, false, Offset(cx - 5.5f * s, bottom - 15f * s), Size(11f * s, 11f * s), style = Stroke(1.3f * s, cap = StrokeCap.Round))
    stroke(stand, cx, bottom - 4f * s, cx, bottom - 1f * s, 1.3f * s)
    stroke(stand, cx - 3f * s, bottom - 1f * s, cx + 3f * s, bottom - 1f * s, 1.3f * s)
}

/** A cloud around ([cx], [cy]). */
private fun DrawScope.cloud(cx: Float, cy: Float, color: Color) {
    drawCircle(color, 9f, Offset(cx - 9f, cy + 2f))
    drawCircle(color, 12f, Offset(cx + 1f, cy - 3f))
    drawCircle(color, 8f, Offset(cx + 12f, cy + 3f))
    box(cx - 16f, cy + 1f, 34f, 10f, 5f, color)
}

/**
 * A small keyboard in the box: three rows of ten keys and a bottom row with the spacebar.
 * [lit] says how far each key stands out (0 to 1) by its row and its place across (0 to 1).
 * [spaceGrows] widens the spacebar at the Enter key's cost, with handles.
 */
private fun DrawScope.keys(x: Float, y: Float, w: Float, h: Float, ink: Ink, spaceGrows: Float = 0f, lit: (Int, Float) -> Float = { _, _ -> 0f }) {
    val gap = 2f
    val rowH = (h - 3 * gap) / 4
    for (row in 0..2) {
        val keyW = (w - 9 * gap) / 10
        for (i in 0..9) {
            val on = lit(row, (i + 0.5f) / 10)
            box(x + i * (keyW + gap), y + row * (rowH + gap) - 1.5f * on, keyW, rowH, 2f, lerp(ink.fill, lerp(ink.fill, ink.accent, 0.3f), on), lerp(ink.line, ink.accent, on), 0.9f)
        }
    }
    val unit = (w - 4 * gap) / 10
    val widths = floatArrayOf(1.5f, 1f, 5f + 1.1f * spaceGrows, 1f, 1.5f - 1.1f * spaceGrows)
    var kx = x
    val ky = y + 3 * (rowH + gap)
    widths.forEachIndexed { i, share ->
        val kw = share * unit
        val enter = i == 4
        val on = lit(3, (kx + kw / 2 - x) / w)
        box(kx, ky, kw, rowH, 2f, if (enter) ink.accent else lerp(ink.fill, lerp(ink.fill, ink.accent, 0.3f), on), if (enter) null else if (i == 2 && spaceGrows > 0.02f) ink.accent else lerp(ink.line, ink.accent, on), 0.9f)
        if (i == 2 && spaceGrows > 0.02f) {
            box(kx - 1.2f, ky + 1.5f, 2.4f, rowH - 3f, 1.2f, ink.accent)
            box(kx + kw - 1.2f, ky + 1.5f, 2.4f, rowH - 3f, 1.2f, ink.accent)
        }
        kx += kw + gap
    }
}

/** Colours: a keyboard in the chosen colours, with a wave running over its keys. */
private fun DrawScope.theme(t: Float, ink: Ink) {
    box(38f, 12f, 144f, 76f, 8f, ink.fill.copy(alpha = 0.5f), ink.line)
    keys(46f, 20f, 128f, 60f, ink) { row, across ->
        bump((t * 1.7f - across * 0.75f - row * 0.07f).mod(1.7f), 0.12f, 0.42f)
    }
}

/** A list of keyboards in which Futhok's switch is turned on. */
private fun DrawScope.enable(t: Float, ink: Ink) {
    val on = smooth(seg(t, 0.36f, 0.48f))
    box(40f, 14f, 140f, 72f, 8f, ink.fill, ink.line)
    box(41f, 50.5f, 138f, 34.5f, 7f, ink.accent.copy(alpha = 0.12f * on))
    stroke(ink.line, 40f, 50f, 180f, 50f, 1.2f)
    // Another keyboard, already on.
    box(52f, 26f, 12f, 12f, 3f, ink.faint)
    box(72f, 29.5f, 44f, 5f, 2.5f, ink.faint)
    box(146f, 26f, 22f, 12f, 6f, ink.track)
    drawCircle(ink.dim, 4.2f, Offset(162f, 32f))
    // Futhok.
    box(52f, 62f, 12f, 12f, 3f, ink.accent)
    box(72f, 65.5f, 34f, 5f, 2.5f, ink.strong.copy(alpha = 0.8f))
    box(146f, 62f, 22f, 12f, 6f, lerp(ink.track, ink.accent, on))
    drawCircle(lerp(ink.dim, ink.onAccent, on), 4.2f, Offset(152f + 10f * on, 68f))
    ripple(157f, 68f, seg(t, 0.34f, 0.56f), ink.accent)
    val come = settle(seg(t, 0.12f, 0.3f))
    val go = smooth(seg(t, 0.5f, 0.66f))
    finger(157f + 22f * (1 - come) + 10f * go, 70f + 26f * (1 - come) + 22f * go, bump(t, 0.3f, 0.4f), ink, come * (1 - go))
}

/** The phone's keyboard chooser, in which Futhok is picked. */
private fun DrawScope.switch(t: Float, ink: Ink) {
    val on = smooth(seg(t, 0.36f, 0.48f))
    box(40f, 14f, 140f, 72f, 8f, ink.fill, ink.line)
    box(41f, 50.5f, 138f, 34.5f, 7f, ink.accent.copy(alpha = 0.12f * on))
    // The keyboard in use until now.
    drawCircle(ink.dim, 5f, Offset(57f, 32f), style = Stroke(1.4f))
    drawCircle(ink.dim, 2.6f * (1 - on), Offset(57f, 32f))
    box(72f, 29.5f, 50f, 5f, 2.5f, ink.faint)
    // Futhok.
    drawCircle(lerp(ink.dim, ink.accent, on), 5f, Offset(57f, 68f), style = Stroke(1.4f))
    drawCircle(ink.accent, 2.6f * on, Offset(57f, 68f))
    box(72f, 62f, 12f, 12f, 3f, ink.accent)
    box(90f, 65.5f, 34f, 5f, 2.5f, ink.strong.copy(alpha = 0.8f))
    ripple(57f, 68f, seg(t, 0.34f, 0.56f), ink.accent)
    val come = settle(seg(t, 0.12f, 0.3f))
    val go = smooth(seg(t, 0.5f, 0.66f))
    finger(57f + 26f * (1 - come) + 12f * go, 70f + 26f * (1 - come) + 22f * go, bump(t, 0.3f, 0.4f), ink, come * (1 - go))
}

/** Models come down from the internet into the phone once; then the cloud is no longer needed. */
private fun DrawScope.voice(t: Float, ink: Ink) {
    val got = smooth(seg(t, 0.08f, 0.6f))
    val offline = smooth(seg(t, 0.64f, 0.76f))
    cloud(58f, 38f, lerp(ink.faint, ink.faint.copy(alpha = 0.14f), offline))
    if (offline > 0f) stroke(ink.dim, 40f, 54f, 40f + 38f * offline, 54f - 34f * offline, 1.8f)
    // The pieces on their way.
    for (i in 0..2) {
        val along = (t * 2.6f + i / 3f).mod(1f)
        val alpha = (1 - seg(t, 0.56f, 0.62f)) * bump(along, 0f, 1f)
        box(80f + 52f * along - 2.5f, 42f + 8f * sin(PI.toFloat() * along) - 2.5f, 5f, 5f, 1.5f, ink.accent.copy(alpha = alpha))
    }
    // The phone, filling up.
    box(138f, 10f, 36f, 80f, 7f, ink.fill, ink.strong.copy(alpha = 0.8f), 1.6f)
    val bars = floatArrayOf(8f, 16f, 24f, 14f, 20f, 10f)
    bars.forEachIndexed { i, tall ->
        val lit = seg(got, i / 7f, (i + 1) / 7f)
        box(144.5f + i * 4f, 38f - tall / 2, 2.4f, tall, 1.2f, lerp(ink.faint, ink.accent, lit))
    }
    box(145f, 60f, 22f, 4f, 2f, ink.track.copy(alpha = 1 - offline))
    box(145f, 60f, 22f * got, 4f, 2f, ink.accent.copy(alpha = 1 - offline))
    val ready = settle(seg(t, 0.68f, 0.8f))
    drawCircle(ink.accent, 8f * ready, Offset(156f, 68f))
    tick(156f, 68f, 12f, seg(t, 0.74f, 0.84f), ink.onAccent, 1.8f)
}

/** A microphone that hears. */
private fun DrawScope.microphone(t: Float, ink: Ink) {
    drawCircle(ink.soft, 30f, Offset(110f, 50f))
    mic(110f, 72f, 2.3f, ink.accent, ink.strong)
    for (i in 0..2) {
        val age = (t * 2f - i * 0.16f).mod(1f)
        val color = ink.accent.copy(alpha = 0.75f * bump(age, 0f, 1f))
        val r = 36f + 12f * i + 6f * age
        val box = Rect(Offset(110f, 48f), r)
        drawArc(color, -26f, 52f, false, box.topLeft, box.size, style = Stroke(2f, cap = StrokeCap.Round))
        drawArc(color, 154f, 52f, false, box.topLeft, box.size, style = Stroke(2f, cap = StrokeCap.Round))
    }
}

/** The bar above the keys, with the mic key at its right end, and a finger doing what was chosen. */
private fun DrawScope.micKey(t: Float, ink: Ink, story: SetupArt.MicStory, holds: Boolean) {
    val open = smooth(seg(t, story.opens.first, story.opens.second)) -
        (story.closes?.let { smooth(seg(t, it.first, it.second)) } ?: 0f)
    val listening = t >= story.listens.first && t < story.listens.second
    val mx = 176f
    val my = 46f
    // What was said, written.
    val written = seg(t, story.writes.first, story.writes.second)
    floatArrayOf(30f, 18f, 38f, 24f).foldIndexed(34f) { i, x, wide ->
        val part = seg(written, i / 4f, (i + 1) / 4f)
        box(x, 15f, wide * part, 6f, 3f, ink.strong.copy(alpha = 0.75f))
        x + wide + 5f
    }
    // The bar, and the keys below it.
    val bar = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(30f, 34f, 190f, 58f), CornerRadius(7f, 7f))) }
    box(30f, 34f, 160f, 24f, 7f, ink.fill, ink.line)
    clipPath(bar) {
        drawCircle(ink.accent, 170f * open, Offset(mx, my))
        if (listening) for (i in 0..2) {
            val age = (t * 9f - i / 3f).mod(1f)
            drawCircle(ink.onAccent.copy(alpha = 0.55f * (1 - age)), 12f + 120f * age, Offset(mx, my), style = Stroke(1.6f))
        }
    }
    drawCircle(lerp(ink.soft, Color.Black.copy(alpha = 0.25f), open.coerceIn(0f, 1f)), 9f, Offset(mx, my))
    mic(mx, my + 6.5f, 0.72f, lerp(ink.accent, ink.onAccent, open.coerceIn(0f, 1f)), lerp(ink.strong, ink.onAccent, open.coerceIn(0f, 1f)))
    for (row in 0..1) for (i in 0..9) box(30f + i * 16.2f, 64f + row * 15f, 14.2f, 12f, 2.5f, ink.fill, ink.line, 0.9f)
    // The finger.
    val first = story.downs.first().first
    val last = story.downs.last().second
    val come = settle(seg(t, first - 0.1f, first - 0.01f))
    val go = smooth(seg(t, last + 0.04f, last + 0.16f))
    val down = story.downs.maxOf { (from, to) -> if (t >= from && t < to) 1f else 0f }
    // Between two taps the finger lifts off the key, so that a tap doesn't look like a hold.
    val near = story.downs.maxOf { (from, to) -> smooth(seg(t, from - 0.05f, from)) * (1 - smooth(seg(t, to, to + 0.05f))) }
    val fx = mx + 2f + 16f * (1 - come) + 8f * go + 7f * (1 - near)
    val fy = my + 4f + 30f * (1 - come) + 26f * go + 13f * (1 - near)
    story.downs.forEach { (from, to) ->
        ripple(mx, my, seg(t, if (holds && from == first) to else from, (if (holds && from == first) to else from) + 0.1f), if (open > 0.5f) ink.onAccent else ink.accent)
    }
    // A hold shows as a ring closing around the fingertip.
    if (holds && t >= first && t < story.opens.second) {
        val box = Rect(Offset(fx, fy), 11.5f)
        drawArc(ink.strong, -90f, 360f * seg(t, first, story.opens.second), false, box.topLeft, box.size, style = Stroke(1.8f, cap = StrokeCap.Round))
    }
    finger(fx, fy, down, ink, come * (1 - go))
}

/** Taps land a little off a key's middle, and the key's target moves to where they land. */
private fun DrawScope.tune(t: Float, ink: Ink) {
    // A key between its neighbours.
    box(8f, 12f, 56f, 76f, 10f, ink.fill.copy(alpha = 0.5f), ink.line.copy(alpha = 0.5f), 1.2f)
    box(156f, 12f, 56f, 76f, 10f, ink.fill.copy(alpha = 0.5f), ink.line.copy(alpha = 0.5f), 1.2f)
    box(70f, 12f, 80f, 76f, 10f, ink.fill, ink.line, 1.5f)
    val moved = smooth(seg(t, 0.66f, 0.82f))
    val cx = 110f + 11f * moved
    val cy = 50f + 9f * moved
    // Where the key's middle is.
    drawCircle(ink.faint, 10f, Offset(110f, 50f), style = Stroke(1.2f))
    stroke(ink.faint, 106f, 50f, 114f, 50f, 1.2f)
    stroke(ink.faint, 110f, 46f, 110f, 54f, 1.2f)
    val taps = listOf(124f to 57f, 117f to 62f, 123f to 64f, 118f to 54f, 125f to 60f)
    taps.forEachIndexed { i, (x, y) ->
        val at = 0.1f + i * 0.1f
        ripple(x, y, seg(t, at, at + 0.14f), ink.accent, 9f)
        drawCircle(ink.accent, 2.6f * settle(seg(t, at, at + 0.05f)), Offset(x, y))
    }
    // What the keyboard aims at now.
    drawCircle(lerp(ink.dim, ink.accent, moved), 13f, Offset(cx, cy), style = Stroke(1.8f))
}

/** The keyboard gets narrower and moves, splits in two tilted halves, and one key is made wider. */
private fun DrawScope.layout(t: Float, ink: Ink) {
    val narrow = smooth(seg(t, 0.07f, 0.19f)) - smooth(seg(t, 0.27f, 0.36f))
    val split = smooth(seg(t, 0.42f, 0.53f)) - smooth(seg(t, 0.64f, 0.72f))
    val wide = smooth(seg(t, 0.78f, 0.87f)) - smooth(seg(t, 0.93f, 0.97f))
    val x = 34f + 44f * narrow
    val w = 152f - 44f * narrow
    val y = 22f
    val h = 64f
    if (split > 0.01f) {
        // Two halves, each with half the keys, leaning towards the thumbs.
        val half = (w - 22f * split) / 2
        for (side in 0..1) {
            val hx = if (side == 0) x else x + w - half
            rotate((if (side == 0) 7f else -7f) * split, Offset(hx + half / 2, y + h / 2)) {
                val keyW = (half - 4 * 2f) / 5
                val rowH = (h - 3 * 2f) / 4
                for (row in 0..3) for (i in 0..4) {
                    val enter = row == 3 && side == 1 && i == 4
                    val space = row == 3 && (if (side == 0) i in 2..4 else i in 0..2)
                    if (space && i != (if (side == 0) 2 else 0)) continue
                    val kw = if (space) 3 * keyW + 2 * 2f else keyW
                    box(hx + i * (keyW + 2f), y + row * (rowH + 2f), kw, rowH, 2f, if (enter) ink.accent else ink.fill, if (enter) null else ink.line, 0.9f)
                }
            }
        }
    } else {
        keys(x, y, w, h, ink, spaceGrows = wide)
    }
    // The handles on the keyboard's sides while it is sized.
    val sizing = seg(t, 0.03f, 0.07f) * (1 - seg(t, 0.36f, 0.4f))
    box(x - 4.5f, y + h / 2 - 10f, 3f, 20f, 1.5f, ink.accent.copy(alpha = sizing))
    box(x + w + 1.5f, y + h / 2 - 10f, 3f, 20f, 1.5f, ink.accent.copy(alpha = sizing))
    finger(x - 3f, y + h / 2 + 6f, seg(t, 0.06f, 0.08f) * (1 - seg(t, 0.34f, 0.36f)), ink, sizing)
    // A finger on the spacebar's handle while that key is sized.
    val keying = seg(t, 0.74f, 0.78f) * (1 - seg(t, 0.95f, 0.98f))
    val unit = (w - 8f) / 10
    finger(x + 2.5f * unit + 4f + (5f + 1.1f * wide) * unit + 1f, y + h - 3f, keying, ink, keying)
}

/**
 * Two ways to steer the cursor. First a finger slides along the spacebar and the cursor runs along
 * its line. Then it holds the spacebar until the keys make way, and moves up and across: the cursor
 * goes from line to line with it.
 */
private fun DrawScope.cursor(t: Float, ink: Ink) {
    // The slide.
    val slide = smooth(seg(t, 0.12f, 0.28f))
    val first = seg(t, 0.08f, 0.1f) * (1 - seg(t, 0.3f, 0.32f))
    // The hold, and the moves that follow it.
    val pad = smooth(seg(t, 0.5f, 0.54f)) * (1 - smooth(seg(t, 0.88f, 0.92f)))
    val second = seg(t, 0.4f, 0.42f) * (1 - seg(t, 0.88f, 0.9f))
    val up = smooth(seg(t, 0.56f, 0.68f))
    val across = smooth(seg(t, 0.72f, 0.84f))
    // Three lines of text.
    val lines = listOf(floatArrayOf(22f, 34f, 16f, 28f, 20f), floatArrayOf(30f, 14f, 26f, 36f, 18f), floatArrayOf(18f, 28f, 22f, 14f, 32f))
    lines.forEachIndexed { row, words ->
        words.fold(38f) { x, wide ->
            box(x, 5f + row * 11f, wide, 5f, 2.5f, ink.strong.copy(alpha = 0.5f))
            x + wide + 5f
        }
    }
    // The cursor steps from line to line, as it does in text.
    val row = 2 - (2f * up).roundToInt() + across.roundToInt()
    val caret = 170f - 62f * slide + 40f * across
    box(caret - 1f, 2f + row * 11f, 2f, 11f, 1f, ink.accent)
    // The keys: they fade while the whole keyboard is the cursor's.
    val dim = 1 - 0.75f * pad
    for (i in 0..9) box(34f + i * 15.4f, 44f, 13.4f, 15f, 3f, ink.fill.copy(alpha = dim), ink.line.copy(alpha = dim), 0.9f)
    box(34f, 63f, 22f, 17f, 3f, ink.fill.copy(alpha = dim), ink.line.copy(alpha = dim), 0.9f)
    box(164f, 63f, 22f, 17f, 3f, ink.fill.copy(alpha = dim), ink.line.copy(alpha = dim), 0.9f)
    val held = maxOf(first, second)
    box(60f, 63f, 100f, 17f, 3f, lerp(ink.fill, lerp(ink.fill, ink.accent, 0.18f), held), lerp(ink.line, ink.accent, held), 1.2f)
    if (pad > 0f) box(33f, 43f, 154f, 38f, 5f, null, ink.accent.copy(alpha = 0.7f * pad), 1.2f)
    // The finger, and the way it has come.
    val startX = 138f
    val fx = if (t < 0.36f) startX - 44f * slide else 110f + 28f * across
    val fy = if (t < 0.36f) 72f else 72f - 20f * up + 9f * across
    if (first > 0f) stroke(ink.accent.copy(alpha = 0.5f * first), startX, 72f, fx, 72f, 2.2f)
    if (second > 0f && up > 0f) {
        stroke(ink.accent.copy(alpha = 0.5f * second), 110f, 72f, 110f, 72f - 20f * up, 2.2f)
        if (across > 0f) stroke(ink.accent.copy(alpha = 0.5f * second), 110f, 52f, fx, fy, 2.2f)
    }
    if (t >= 0.42f && t < 0.56f) {
        val ring = Rect(Offset(fx, fy), 11.5f)
        drawArc(ink.strong, -90f, 360f * seg(t, 0.42f, 0.52f), false, ring.topLeft, ring.size, style = Stroke(1.8f, cap = StrokeCap.Round))
    }
    val shown = if (t < 0.36f) settle(seg(t, 0.02f, 0.08f)) * (1 - smooth(seg(t, 0.31f, 0.36f)))
    else settle(seg(t, 0.36f, 0.41f)) * (1 - smooth(seg(t, 0.89f, 0.95f)))
    val away = if (t < 0.36f) 1 - settle(seg(t, 0.02f, 0.08f)) + smooth(seg(t, 0.31f, 0.36f)) else 1 - settle(seg(t, 0.36f, 0.41f)) + smooth(seg(t, 0.89f, 0.95f))
    finger(fx + 5f * away, fy + 12f * away, held, ink, shown)
}

/** What is typed and said stays in the phone: it turns back at the edge, and the cloud is crossed out. */
private fun DrawScope.private(t: Float, ink: Ink) {
    box(84f, 8f, 46f, 84f, 8f, ink.fill, ink.strong.copy(alpha = 0.8f), 1.6f)
    for (row in 0..2) for (i in 0..4) box(89.5f + i * 7.4f, 62f + row * 8.4f, 5.8f, 6.4f, 1.5f, ink.faint)
    // A shield with a tick.
    val safe = settle(seg(t, 0.46f, 0.6f))
    val shield = Path().apply {
        moveTo(107f, 18f)
        lineTo(121f, 23f)
        lineTo(121f, 36f)
        quadraticTo(121f, 48f, 107f, 54f)
        quadraticTo(93f, 48f, 93f, 36f)
        lineTo(93f, 23f)
        close()
    }
    drawPath(shield, lerp(ink.soft, ink.accent, safe))
    tick(107f, 36f, 20f, seg(t, 0.54f, 0.68f), ink.onAccent, 2.2f)
    // What would leave turns back at the phone's edge.
    for (i in 0..2) {
        val age = (t * 2.4f + i / 3f).mod(1f)
        val alpha = (1 - seg(t, 0.5f, 0.58f)) * bump(age, 0f, 1f)
        val out = sin(PI.toFloat() * age)
        box(131f + 13f * out - 2f, 30f + 10f * i - 4f * cos(PI.toFloat() * age) - 2f, 4f, 4f, 1.2f, ink.accent.copy(alpha = alpha))
    }
    // The cloud it never reaches.
    val crossed = smooth(seg(t, 0.2f, 0.34f))
    cloud(172f, 34f, lerp(ink.faint, ink.faint.copy(alpha = 0.16f), crossed))
    if (crossed > 0f) stroke(ink.dim, 154f, 50f, 154f + 38f * crossed, 50f - 34f * crossed, 1.8f)
}

/** A tick, and a small burst around it. */
private fun DrawScope.finish(t: Float, ink: Ink) {
    val grown = settle(seg(t, 0.04f, 0.16f))
    drawCircle(ink.soft, 34f * grown, Offset(110f, 50f))
    drawCircle(ink.accent, 24f * grown, Offset(110f, 50f))
    tick(110f, 50f, 34f, seg(t, 0.13f, 0.24f), ink.onAccent, 4f)
    val flown = settle(seg(t, 0.2f, 0.4f))
    val gone = seg(t, 0.32f, 0.5f)
    for (i in 0..9) {
        val angle = (i * 36f + 12f) * PI.toFloat() / 180f
        val from = 31f + 8f * flown
        val to = from + 6f * (1 - gone)
        val color = (if (i % 3 == 0) ink.strong else ink.accent).copy(alpha = if (flown > 0f) 1 - gone else 0f)
        stroke(color, 110f + from * cos(angle), 50f + from * sin(angle), 110f + to * cos(angle), 50f + to * sin(angle), 2f)
    }
}
