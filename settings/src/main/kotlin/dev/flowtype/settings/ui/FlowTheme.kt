package dev.flowtype.settings.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import dev.flowtype.ime.KeyboardStyle
import dev.flowtype.settings.rememberStringPref
import com.android.inputmethod.latin.R as ImeR

/** Material Flow's colours as Compose colours, plus the user's accent. */
@Immutable
class FlowPalette(tokens: FlowTokens, val accent: Color, val light: Boolean) {
    val appBar = Color(tokens.appBar)
    val onAppBar = Color(tokens.onAppBar)
    val appBarDivider = Color(tokens.appBarDivider)
    val page = Color(tokens.page)
    val card = Color(tokens.card)
    val cardBorder = Color(tokens.cardBorder)
    val shadow = Color(tokens.shadow)
    val cardTitle = Color(tokens.cardTitle)
    val cardMeta = Color(tokens.cardMeta)
    val cardDescription = Color(tokens.cardDescription)
    val bodyText = Color(tokens.bodyText)
    val panel = Color(tokens.panel)
    val panelBorder = Color(tokens.panelBorder)
    val divider = Color(tokens.divider)
    val onAccent = Color(tokens.onAccent)
    val switchOff = Color(tokens.switchOff)
    val sliderActive = Color(tokens.sliderActive)
    val sliderInactive = Color(tokens.sliderInactive)

    /** Selected segments and pressed states: the accent at 22%, as on the keyboard. */
    val accentSoft = accent.copy(alpha = 0.22f)
}

val LocalFlowPalette = staticCompositionLocalOf {
    FlowPalette(FlowTokens.Dark, Color(0xFFE53935), light = false)
}

/** Type styles (teleprompter `AppText`): Roboto with the Material 3 type scale. */
object FlowText {
    /** The name of a setup page, over its card. */
    val pageTitle = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium)
    val headerTitle = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.15.sp)
    val cardTitle = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.15.sp)
    val label = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.1.sp)
    val cardBody = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.25.sp)
    val cardMeta = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp)
    val segment = TextStyle(fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.15.sp)
}

/**
 * The settings screens' theme. It follows the keyboard's own theme settings (the theme;
 * Follow the system, Light, Dark or Black; and the accent colour), and changes with them.
 */
@Composable
fun FlowTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val mode by rememberStringPref(KeyboardStyle.PREF_MODE, KeyboardStyle.DEFAULT_MODE)
    val themeName by rememberStringPref(KeyboardStyle.PREF_THEME, KeyboardStyle.THEME_CLASSIC)
    val accentName by rememberStringPref(KeyboardStyle.PREF_ACCENT, KeyboardStyle.DEFAULT_ACCENT)
    val surface = KeyboardStyle.surface(mode, isSystemInDarkTheme())
    val light = surface == KeyboardStyle.MODE_LIGHT
    val palette = remember(surface, themeName, accentName) {
        val keyboard = KeyboardStyle.keyboardTheme(context, themeName, accentName, surface)
        fun colour(attr: Int) = KeyboardStyle.color(keyboard, attr, 0).toLong() and 0xFFFFFFFF
        val tokens = if (KeyboardStyle.theme(themeName) == KeyboardStyle.THEME_CLASSIC) {
            FlowTokens.forSurface(surface)
        } else {
            FlowTokens.forTheme(
                surface,
                BoardColours(
                    background = colour(ImeR.attr.flowBackground),
                    keyboard = colour(ImeR.attr.flowKeyboard),
                    card = colour(ImeR.attr.flowCard),
                    rule = colour(ImeR.attr.flowStripRule),
                    border = colour(ImeR.attr.flowPanelBorder),
                    text = colour(ImeR.attr.flowText),
                    typed = colour(ImeR.attr.flowTextTyped),
                    dim = colour(ImeR.attr.flowTextDim),
                    onAccent = colour(ImeR.attr.flowOnAccent),
                ),
            )
        }
        FlowPalette(tokens, Color(colour(ImeR.attr.flowAccent)), light)
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light
            }
        }
    }

    val base = if (light) lightColorScheme() else darkColorScheme()
    val scheme = base.copy(
        primary = palette.accent,
        onPrimary = palette.onAccent,
        primaryContainer = palette.accentSoft,
        onPrimaryContainer = palette.onAppBar,
        secondary = palette.accent,
        onSecondary = palette.onAccent,
        secondaryContainer = palette.accentSoft,
        onSecondaryContainer = palette.onAppBar,
        background = palette.page,
        onBackground = palette.cardTitle,
        surface = palette.page,
        onSurface = palette.cardTitle,
        onSurfaceVariant = palette.cardMeta,
        outline = palette.cardBorder,
        outlineVariant = palette.divider,
        // Neutral surfaces for dialogs and menus, with no tint from the accent.
        surfaceContainerLowest = palette.panel,
        surfaceContainerLow = palette.panel,
        surfaceContainer = palette.card,
        surfaceContainerHigh = palette.panel,
        surfaceContainerHighest = palette.card,
        surfaceTint = Color.Transparent,
        error = palette.accent,
        onError = palette.onAccent,
        inverseSurface = palette.cardTitle,
        inverseOnSurface = palette.page,
        inversePrimary = palette.accent,
    )
    val typography = Typography(
        titleMedium = FlowText.cardTitle,
        bodyMedium = FlowText.cardBody,
        labelLarge = FlowText.label,
        bodySmall = FlowText.cardMeta,
    )

    CompositionLocalProvider(LocalFlowPalette provides palette) {
        MaterialTheme(colorScheme = scheme, typography = typography, content = content)
    }
}
