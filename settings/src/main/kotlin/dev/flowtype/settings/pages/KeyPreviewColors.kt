package dev.flowtype.settings.pages

import android.content.res.Resources
import androidx.compose.ui.graphics.Color
import dev.flowtype.ime.KeyboardStyle
import com.android.inputmethod.latin.R as ImeR

/** The colours the keyboard previews are drawn in, read from the keyboard's own theme. */
class KeyPreviewColors(theme: Resources.Theme) {
    private fun Resources.Theme.colour(attr: Int) = Color(KeyboardStyle.color(this, attr, 0))

    val backdrop = theme.colour(ImeR.attr.flowKeyboard)
    val border = theme.colour(ImeR.attr.flowPanelBorder)
    val letterKey = theme.colour(ImeR.attr.flowKey)
    val keyOutline = theme.colour(ImeR.attr.flowKeyBorder)
    val keyText = theme.colour(ImeR.attr.flowKeyText)
    val accent = theme.colour(ImeR.attr.flowAccent)
    val keyAccent = theme.colour(ImeR.attr.flowKeyAccent)
}
