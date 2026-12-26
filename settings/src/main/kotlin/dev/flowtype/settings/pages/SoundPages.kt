package dev.flowtype.settings.pages

import android.media.AudioManager
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.booleanResource
import androidx.compose.ui.res.integerResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.inputmethod.latin.AudioAndHapticFeedbackManager
import com.android.inputmethod.latin.settings.Settings
import dev.flowtype.ime.KeyHaptics
import dev.flowtype.settings.R
import dev.flowtype.settings.rememberBooleanPref
import dev.flowtype.settings.rememberFloatPref
import dev.flowtype.settings.rememberIntPref
import dev.flowtype.settings.rememberStringPref
import dev.flowtype.settings.ui.ButtonGroup
import dev.flowtype.settings.ui.CardDescription
import dev.flowtype.settings.ui.CardTitle
import dev.flowtype.settings.ui.SettingsCard
import dev.flowtype.settings.ui.SettingsPage
import dev.flowtype.settings.ui.StepperSlider
import dev.flowtype.settings.ui.SwitchCard
import dev.flowtype.settings.ui.SwitchRow
import com.android.inputmethod.latin.R as ImeR

/** The keyboard's feedback helper, set up for this screen's samples. */
@Composable
private fun rememberFeedback(): AudioAndHapticFeedbackManager {
    val context = LocalContext.current
    return remember {
        AudioAndHapticFeedbackManager.init(context.applicationContext)
        AudioAndHapticFeedbackManager.getInstance()
    }
}

/** Vibration, sounds, popups, the long-press delay and the emoji key (upstream's Preferences and Advanced). */
@Composable
fun SoundPage(onBack: () -> Unit) {
    val context = LocalContext.current
    val feedback = rememberFeedback()
    val audio = remember { context.getSystemService(AudioManager::class.java) }
    var vibrate by rememberBooleanPref(Settings.PREF_VIBRATE_ON, booleanResource(ImeR.bool.config_default_vibration_enabled))
    var strength by rememberIntPref(Settings.PREF_FLOW_KEY_CLICK_STRENGTH, KeyHaptics.DEFAULT_STRENGTH_PERCENT)
    var deleteTicks by rememberBooleanPref(Settings.PREF_FLOW_DELETE_TICKS, true)
    var sound by rememberBooleanPref(Settings.PREF_SOUND_ON, booleanResource(ImeR.bool.config_default_sound_enabled))
    val resources = LocalResources.current
    val defaultVolume = remember(resources) { Settings.readDefaultKeypressSoundVolume(resources) }
    var volume by rememberFloatPref(Settings.PREF_KEYPRESS_SOUND_VOLUME, defaultVolume)
    var popups by rememberBooleanPref(Settings.PREF_POPUP_ON, booleanResource(ImeR.bool.config_default_key_preview_popup))
    val showPopupOption = booleanResource(ImeR.bool.config_enable_show_key_preview_popup_option)
    val percent = stringResource(R.string.percent_value)

    val ms = stringResource(R.string.ms_value)

    val defaultLongPress = integerResource(ImeR.integer.config_default_longpress_key_timeout)
    var longPress by rememberIntPref(Settings.PREF_KEY_LONGPRESS_TIMEOUT, defaultLongPress)
    val minLongPress = integerResource(ImeR.integer.config_min_longpress_timeout)
    val maxLongPress = integerResource(ImeR.integer.config_max_longpress_timeout)
    val longPressStep = integerResource(ImeR.integer.config_longpress_timeout_step)

    val linger = integerResource(ImeR.integer.config_key_preview_linger_timeout).toString()
    var popupDelay by rememberStringPref(Settings.PREF_KEY_PREVIEW_POPUP_DISMISS_DELAY, linger)

    val defaultDuration = remember(resources) { Settings.readDefaultKeypressVibrationDuration(resources) }
    var duration by rememberIntPref(Settings.PREF_VIBRATION_DURATION_SETTINGS, defaultDuration)
    val maxDuration = integerResource(ImeR.integer.config_max_vibration_duration)

    var emoji by rememberBooleanPref(Settings.PREF_ENABLE_EMOJI_ALT_PHYSICAL_KEY, true)

    SettingsPage(stringResource(R.string.home_sound), onBack) {
        if (feedback.hasVibrator()) {
            item {
                SwitchCard(
                    stringResource(R.string.sound_vibration),
                    stringResource(R.string.sound_vibration_description),
                    vibrate,
                    { vibrate = it },
                ) {
                    StepperSlider(
                        label = stringResource(R.string.sound_click_strength),
                        value = strength.toFloat(),
                        min = 10f,
                        max = 100f,
                        step = 10f,
                        format = { percent.format(it.toInt()) },
                        onChange = {
                            strength = it.toInt()
                            feedback.playKeyClickSample(strength)
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    SwitchRow(
                        stringResource(R.string.sound_delete_ticks),
                        stringResource(R.string.sound_delete_ticks_description),
                        deleteTicks,
                        { deleteTicks = it },
                    )
                }
            }
        }
        item {
            SwitchCard(
                stringResource(R.string.sound_sounds),
                stringResource(R.string.sound_sounds_description),
                sound,
                { sound = it },
            ) {
                // A negative volume means the system's own key sound volume.
                val system = volume < 0f
                SwitchRow(
                    stringResource(R.string.sound_system_volume),
                    null,
                    system,
                    { useSystem -> volume = if (useSystem) -1f else 0.5f },
                )
                if (!system) {
                    Spacer(Modifier.height(8.dp))
                    StepperSlider(
                        label = stringResource(R.string.sound_volume),
                        value = (volume * 100f).coerceIn(0f, 100f),
                        min = 0f,
                        max = 100f,
                        step = 5f,
                        format = { percent.format(it.toInt()) },
                        onChange = {
                            volume = it / 100f
                            audio.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, volume)
                        },
                    )
                }
            }
        }
        item {
            SettingsCard {
                CardTitle(stringResource(R.string.advanced_long_press))
                Spacer(Modifier.height(8.dp))
                CardDescription(stringResource(R.string.advanced_long_press_description))
                Spacer(Modifier.height(12.dp))
                StepperSlider(
                    label = stringResource(R.string.advanced_long_press_label),
                    value = longPress.toFloat(),
                    min = minLongPress.toFloat(),
                    max = maxLongPress.toFloat(),
                    step = longPressStep.toFloat(),
                    format = { ms.format(it.toInt()) },
                    onChange = { longPress = it.toInt() },
                )
            }
        }
        if (showPopupOption) {
            item {
                SwitchCard(
                    stringResource(R.string.sound_popups),
                    stringResource(R.string.sound_popups_description),
                    popups,
                    { popups = it },
                )
            }
        }
        if (showPopupOption) {
            item {
                SettingsCard {
                    CardTitle(stringResource(R.string.advanced_popup_linger))
                    Spacer(Modifier.height(8.dp))
                    CardDescription(stringResource(R.string.advanced_popup_linger_description))
                    Spacer(Modifier.height(16.dp))
                    ButtonGroup(
                        listOf(
                            "0" to stringResource(R.string.advanced_popup_linger_none),
                            linger to stringResource(R.string.advanced_popup_linger_short),
                        ),
                        selected = if (popupDelay == "0") "0" else linger,
                        onSelected = { if (popups) popupDelay = it },
                        enabled = popups,
                    )
                }
            }
        }
        if (feedback.hasVibrator()) {
            item {
                // A negative length means FlowType's own click.
                SwitchCard(
                    stringResource(R.string.advanced_fixed_vibration),
                    stringResource(R.string.advanced_fixed_vibration_description),
                    duration >= 0,
                    { on -> duration = if (on) 20 else -1 },
                    enabled = vibrate,
                ) {
                    StepperSlider(
                        label = stringResource(R.string.advanced_vibration_length),
                        value = duration.coerceIn(1, maxDuration).toFloat(),
                        min = 1f,
                        max = maxDuration.toFloat(),
                        step = 1f,
                        format = { ms.format(it.toInt()) },
                        onChange = {
                            duration = it.toInt()
                            feedback.vibrate(duration.toLong())
                        },
                        enabled = vibrate,
                    )
                }
            }
        }
        item {
            SwitchCard(
                stringResource(R.string.advanced_emoji_key),
                stringResource(R.string.advanced_emoji_key_description),
                emoji,
                { emoji = it },
            )
        }
    }
}
