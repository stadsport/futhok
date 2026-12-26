package dev.flowtype.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.flowtype.ime.KeyboardStyle
import dev.flowtype.settings.ui.ButtonGroup
import dev.flowtype.settings.ui.CardTitle
import dev.flowtype.settings.ui.FlowTheme
import dev.flowtype.settings.ui.NavCard
import dev.flowtype.settings.ui.SettingRow
import dev.flowtype.settings.ui.SettingsCard
import dev.flowtype.settings.ui.SettingsPage
import dev.flowtype.settings.ui.StepperSlider
import dev.flowtype.settings.ui.SwitchCard

/**
 * Debug builds only: each settings building block once, for checking Material Flow on a phone.
 * The theme buttons change the keyboard's real theme setting, so the page recolours with it.
 */
class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            FlowTheme {
                var mode by rememberStringPref(KeyboardStyle.PREF_MODE, KeyboardStyle.DEFAULT_MODE)
                var on by remember { mutableStateOf(true) }
                var off by remember { mutableStateOf(false) }
                var size by remember { mutableFloatStateOf(100f) }
                SettingsPage("Gallery", onBack = { finish() }) {
                    item {
                        SettingsCard {
                            CardTitle("Theme")
                            Spacer(Modifier.height(20.dp))
                            ButtonGroup(
                                listOf("system" to "System", "light" to "Light", "dark" to "Dark", "black" to "Black"),
                                selected = mode,
                                onSelected = { mode = it },
                            )
                        }
                    }
                    item {
                        SwitchCard("Show suggestions", "Shows suggested words above the keys while you type.", on, { on = it }) {
                            StepperSlider("Label size", size, 70f, 150f, 5f, { "${it.toInt()}%" }, { size = it })
                        }
                    }
                    item { SwitchCard("Key sounds", "Plays a click on each key.", off, { off = it }) }
                    item { SettingsCard { SettingRow("A row with no control", "Description text only.") } }
                    item { NavCard("Typing", "Autocorrect, suggestions and capitals.") {} }
                }
            }
        }
    }
}
