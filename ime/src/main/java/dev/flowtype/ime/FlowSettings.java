package dev.flowtype.ime;

/**
 * FlowType's settings screen. It lives in the :settings module, which depends on this one, so the
 * keyboard names it rather than linking to it. {@code FlowSettingsTest} in :settings checks the name.
 */
public final class FlowSettings {
    public static final String ACTIVITY = "dev.flowtype.settings.FlowSettingsActivity";

    /** Opens the settings on Report a Problem. */
    public static final String EXTRA_REPORT = "dev.flowtype.settings.REPORT";

    private FlowSettings() {}
}
