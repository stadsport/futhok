package dev.flowtype.settings.ui

import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** The step grid of a [StepperSlider]. */
object StepMath {
    /** The number of steps between [min] and [max]. */
    fun steps(min: Float, max: Float, step: Float): Int = ((max - min) / step).roundToInt()

    /** [v] snapped to the nearest step, within [min] and [max], without float drift. */
    fun snap(v: Float, min: Float, max: Float, step: Float): Float {
        val n = ((v - min) / step).roundToInt()
        val snapped = min + n * step
        // Round away binary noise (2.3000002) at six decimals.
        val clean = ((snapped.toDouble() * 1e6).roundToLong() / 1e6).toFloat()
        return clean.coerceIn(min, max)
    }
}
