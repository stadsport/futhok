package dev.flowtype.ime;

import android.media.AudioAttributes;
import android.os.Build;
import android.os.VibrationAttributes;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * Key haptics that feel like a key going down and coming back up: a firm click when a key is
 * pressed and a lighter one when it is released.
 *
 * <p>The strength setting picks from a ladder of effects measured with the Fold7's
 * accelerometer (docs/HAPTICS.md): the motor's prebaked heavy click (peak 0.25 m/s²) and click
 * (0.16), then the short click and tick primitives (0.09 and 0.05 at full scale), which the
 * system's touch intensity cuts far more than the prebaked effects. The release is always one
 * rung below the press. Devices without prebaked effects use the primitives alone. The
 * vibrations are touch feedback, so the system's touch feedback setting applies.
 */
public final class KeyHaptics {
    public static final int DEFAULT_STRENGTH_PERCENT = 100;
    public static final int MIN_STRENGTH_PERCENT = 10;
    public static final int MAX_STRENGTH_PERCENT = 100;
    /** At or above: press with the heavy click. */
    static final int HEAVY_FROM = 70;
    /** At or above (and below HEAVY_FROM): press with the click. */
    static final int CLICK_FROM = 40;
    /** Gap between the press and release in the settings sample, ms. */
    private static final int SAMPLE_GAP_MS = 90;

    /** What the motor can play, best first. */
    enum Kind { PREBAKED, PRIMITIVES, NONE }

    /** One rung of the ladder; {@code scale} only matters for primitives. */
    static final class Step {
        enum Type { HEAVY_CLICK, CLICK, PRIMITIVE_CLICK, PRIMITIVE_TICK }
        final Type type;
        final float scale;

        Step(Type type, float scale) {
            this.type = type;
            this.scale = scale;
        }
    }

    private final Vibrator mVibrator;
    private final Kind mKind;
    private int mBuiltFor = -1;
    private VibrationEffect mPress;
    private VibrationEffect mRelease;
    private int mCursorTickFor = -1;
    private VibrationEffect mCursorTick;

    public KeyHaptics(Vibrator vibrator) {
        mVibrator = vibrator;
        mKind = vibrator == null || !vibrator.hasVibrator() ? Kind.NONE
                : choose(vibrator.areAllEffectsSupported(VibrationEffect.EFFECT_CLICK,
                                VibrationEffect.EFFECT_HEAVY_CLICK) == Vibrator.VIBRATION_EFFECT_SUPPORT_YES,
                        vibrator.arePrimitivesSupported(VibrationEffect.Composition.PRIMITIVE_CLICK,
                                VibrationEffect.Composition.PRIMITIVE_TICK));
    }

    /** Prebaked effects if the motor has them, else primitives if it has both, else none. */
    static Kind choose(boolean prebakedSupported, boolean[] primitivesSupported) {
        if (prebakedSupported) return Kind.PREBAKED;
        boolean all = primitivesSupported.length > 0;
        for (boolean s : primitivesSupported) all &= s;
        return all ? Kind.PRIMITIVES : Kind.NONE;
    }

    static int clampStrength(int percent) {
        return Math.max(MIN_STRENGTH_PERCENT, Math.min(MAX_STRENGTH_PERCENT, percent));
    }

    /** The press effect for a strength. */
    static Step pressStep(Kind kind, int percent) {
        int p = clampStrength(percent);
        if (kind == Kind.PREBAKED) {
            if (p >= HEAVY_FROM) return new Step(Step.Type.HEAVY_CLICK, 1f);
            if (p >= CLICK_FROM) return new Step(Step.Type.CLICK, 1f);
            // Below the prebaked click: the click primitive, scaled across the remaining range.
            return new Step(Step.Type.PRIMITIVE_CLICK, p / (float) CLICK_FROM);
        }
        return new Step(Step.Type.PRIMITIVE_CLICK, p / 100f);
    }

    /** The release effect: one rung lighter than the press. */
    static Step releaseStep(Kind kind, int percent) {
        Step press = pressStep(kind, percent);
        switch (press.type) {
            case HEAVY_CLICK: return new Step(Step.Type.CLICK, 1f);
            case CLICK: return new Step(Step.Type.PRIMITIVE_CLICK, 1f);
            default: return new Step(Step.Type.PRIMITIVE_TICK, press.scale);
        }
    }

    /** False when this device has neither: the caller falls back to the system's key tap. */
    public boolean isAvailable() {
        return mKind != Kind.NONE;
    }

    public void onPress(int strengthPercent) {
        build(strengthPercent);
        play(mPress);
    }

    public void onRelease(int strengthPercent) {
        build(strengthPercent);
        play(mRelease);
    }

    /**
     * A light tick for each step of the spacebar cursor and each deletion of a held Backspace: the
     * click primitive (0.09 m/s² at full strength on the Fold7), lighter than any key click so a run
     * of them stays a texture.
     */
    public void onCursorTick(int strengthPercent) {
        if (mKind == Kind.NONE) return;
        if (mCursorTickFor != clampStrength(strengthPercent)) {
            mCursorTickFor = clampStrength(strengthPercent);
            mCursorTick = effect(cursorTickStep(mCursorTickFor));
        }
        play(mCursorTick);
    }

    /**
     * Whether a key event is a held Backspace deleting once more, which ticks if [on]. The first
     * press (a [repeatCount] of 0) has its own click, and with nothing left to delete it is still.
     */
    public static boolean isDeleteTick(boolean on, int code, int repeatCount, boolean canDelete) {
        return on && repeatCount > 0 && canDelete
                && code == com.android.inputmethod.latin.common.Constants.CODE_DELETE;
    }

    /** The cursor tick for a strength: the click primitive, scaled with the strength. */
    static Step cursorTickStep(int percent) {
        return new Step(Step.Type.PRIMITIVE_CLICK, clampStrength(percent) / 100f);
    }

    /** A press and its release, for the settings slider. */
    public void playSample(int strengthPercent) {
        build(strengthPercent);
        play(mPress);
        final VibrationEffect release = mRelease;
        new android.os.Handler(android.os.Looper.getMainLooper()).postDelayed(() -> play(release), SAMPLE_GAP_MS);
    }

    private void build(int strengthPercent) {
        int percent = clampStrength(strengthPercent);
        if (percent == mBuiltFor || mKind == Kind.NONE) return;
        mBuiltFor = percent;
        mPress = effect(pressStep(mKind, percent));
        mRelease = effect(releaseStep(mKind, percent));
    }

    private static VibrationEffect effect(Step step) {
        switch (step.type) {
            case HEAVY_CLICK: return VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK);
            case CLICK: return VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK);
            case PRIMITIVE_CLICK:
                return VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, step.scale).compose();
            default:
                return VibrationEffect.startComposition()
                        .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, step.scale).compose();
        }
    }

    private void play(VibrationEffect effect) {
        if (effect == null) return;
        // Samsung queues a new touch vibration behind the one still playing: the heavy click
        // counts as about 115 ms, though it is felt within the first 70, so a release came
        // 60-90 ms late and fast typing dropped clicks (docs/HAPTICS.md). Stop our own previous
        // click first, so each one plays the moment it is asked for.
        mVibrator.cancel();
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            mVibrator.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_TOUCH));
        } else {
            mVibrator.vibrate(effect, new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION).build());
        }
    }
}
