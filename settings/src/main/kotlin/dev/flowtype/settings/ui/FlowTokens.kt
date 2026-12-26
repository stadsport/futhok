package dev.flowtype.settings.ui

/**
 * Material Flow's colours for the settings screens, as ARGB values: the teleprompter's `AppPalette`
 * (docs/STYLE.md, "Settings screens"). The accent is not here: it is the keyboard theme's. The
 * predefined themes have no tokens of their own either: [forTheme] makes them from the keyboard's.
 */
data class FlowTokens(
    /** Header background, title and the rule under it. */
    val appBar: Long,
    val onAppBar: Long,
    val appBarDivider: Long,
    /** Page background behind the cards. */
    val page: Long,
    /** Cards, their outline and drop shadow. */
    val card: Long,
    val cardBorder: Long,
    val shadow: Long,
    /** Card titles, small labels and the descriptions under titles. */
    val cardTitle: Long,
    val cardMeta: Long,
    val cardDescription: Long,
    /** Running text on reading pages (Data & privacy). */
    val bodyText: Long,
    /** Dialogs and menus. */
    val panel: Long,
    val panelBorder: Long,
    val divider: Long,
    /** Text and icons on the accent. */
    val onAccent: Long,
    /** A switch's knob and outline while off. */
    val switchOff: Long,
    /** Slider track, filled and empty. */
    val sliderActive: Long,
    val sliderInactive: Long,
) {
    companion object {
        val Dark = FlowTokens(
            appBar = 0xFF1A1A1B,
            onAppBar = 0xFFFFFFFF,
            appBarDivider = 0xFF5B5B5B,
            page = 0xFF1A1A1B,
            card = 0xFF212020,
            cardBorder = 0xFF3F3F3F,
            shadow = 0x40000000,
            cardTitle = 0xFFD9D9D9,
            cardMeta = 0xFFD9D9D9,
            cardDescription = 0xFFA8A8A8,
            bodyText = 0xFFE9E9E9,
            panel = 0xFF1A1A1B,
            panelBorder = 0xFF6C6C6C,
            divider = 0xFF3F3F3F,
            onAccent = 0xFFFFFFFF,
            switchOff = 0xFF8A8A8A,
            sliderActive = 0xFFBABABA,
            sliderInactive = 0xFF3D3D3D,
        )

        val Light = FlowTokens(
            appBar = 0xFFFFFFFF,
            onAppBar = 0xFF1A1A1B,
            appBarDivider = 0xFFD6D6D6,
            page = 0xFFF4F4F5,
            card = 0xFFF7F7F7,
            cardBorder = 0xFFE2E2E2,
            shadow = 0x1F000000,
            cardTitle = 0xFF1F1F1F,
            cardMeta = 0xFF3F3F3F,
            cardDescription = 0xFF6B6B6B,
            bodyText = 0xFF2B2B2B,
            panel = 0xFFFFFFFF,
            panelBorder = 0xFFCFCFCF,
            divider = 0xFFE0E0E0,
            onAccent = 0xFFFFFFFF,
            switchOff = 0xFF8A8A8A,
            sliderActive = 0xFF6C6C6C,
            sliderInactive = 0xFFD9D9D9,
        )

        /** Dark on pure black, as the keyboard's Black theme: page, header and dialogs. */
        val Black = Dark.copy(appBar = 0xFF000000, page = 0xFF000000, panel = 0xFF000000)

        /** The tokens for a surface from [dev.flowtype.ime.KeyboardStyle.surface]. */
        fun forSurface(surface: String): FlowTokens = when (surface) {
            "light" -> Light
            "black" -> Black
            else -> Dark
        }

        /** The settings screens in a predefined theme, from the board's colours on the keyboard. */
        fun forTheme(surface: String, c: BoardColours): FlowTokens = forSurface(surface).copy(
            appBar = c.background,
            onAppBar = c.text,
            appBarDivider = c.rule,
            page = c.keyboard,
            card = c.card,
            cardBorder = c.border,
            cardTitle = c.text,
            cardMeta = c.typed,
            cardDescription = c.dim,
            bodyText = c.text,
            panel = c.background,
            panelBorder = c.border,
            divider = c.border,
            onAccent = c.onAccent,
            switchOff = c.dim,
            sliderActive = c.dim,
            sliderInactive = c.border,
        )
    }
}

/** The keyboard theme's board: ime/src/main/res/values/flowtype_attrs.xml says what each is for. */
data class BoardColours(
    val background: Long,
    val keyboard: Long,
    val card: Long,
    val rule: Long,
    val border: Long,
    val text: Long,
    val typed: Long,
    val dim: Long,
    val onAccent: Long,
)

/** Spacing and corners (teleprompter `AppSpacing` and `Subpage`), in dp. */
object FlowSpacing {
    const val CARD_RADIUS = 12
    const val CARD_PADDING = 20
    const val CARD_GAP = 14
    const val PAGE_TOP = 18
    const val PAGE_SIDE = 14
    const val PAGE_MAX_WIDTH = 640
    const val HEADER_HEIGHT = 60
}
