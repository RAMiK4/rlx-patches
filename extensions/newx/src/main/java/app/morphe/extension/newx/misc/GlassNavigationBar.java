package app.morphe.extension.newx.misc;

import app.morphe.extension.crimera.settings.SettingsRegistry;
import app.morphe.extension.newx.settings.NewXLogger;
import app.rlx.extension.newx.glass.GlassSettings;

/**
 * Settings bridge for the NewX glass bottom navigation bar.
 *
 * <p>The glass bar ships behind the {@code android_x_lite_glass_bottom_nav_enabled} feature
 * switch. The patch routes that switch, the bar's stock dimensions, its tint alphas and its
 * scroll-collapse state through this class. RLX: the look has settings ({@link GlassSettings}),
 * in place of Piko's constants (height 50dp, bottom offset 8dp, half of the stock tint alphas).
 */
@SuppressWarnings("unused")
public final class GlassNavigationBar {
    private static final String ENABLED_SETTING = "newx.navigation.glass_navigation_bar";
    private static final String KEEP_EXPANDED_SETTING = "newx.navigation.glass_navigation_bar_keep_expanded";

    // RLX: the stock tint alpha of the bar in the dark theme, in percent (light theme: 40).
    private static final float STOCK_TINT = 50.0f;

    private GlassNavigationBar() {
    }

    /** Returns the glass bar feature switch, forced on while the setting is enabled. */
    public static boolean isEnabled(boolean stockEnabled) {
        return getBoolean(ENABLED_SETTING) || stockEnabled;
    }

    /** Expanded bar height in dp. Replaces the stock 62dp. */
    public static float getHeight() {
        return GlassSettings.NAVIGATION_HEIGHT.get(); // RLX
    }

    // RLX: X 12.53 collapses the bar to 56dp; it shrinks in the same ratio as the expanded height.
    /** Collapsed bar height in dp. Replaces the stock 56dp. */
    public static float getCollapsedHeight() {
        return getHeight() * 56.0f / 62.0f;
    }

    /** Raises the bar above its stock bottom padding. */
    public static float adjustBottomPadding(float stockDp) {
        return stockDp + GlassSettings.NAVIGATION_GAP.get(); // RLX
    }

    /** Lightens the stock glass tint while the glass bar is enabled. */
    public static float scaleTintAlpha(float stockAlpha) {
        // RLX: setting, half of the stock alphas by default.
        return getBoolean(ENABLED_SETTING)
                ? Math.min(1.0f, stockAlpha * GlassSettings.NAVIGATION_TINT.get() / STOCK_TINT)
                : stockAlpha;
    }

    // RLX
    /** Blur radius of the glass in dp while the glass bar is enabled. Replaces the stock 16dp. */
    public static float getBlur(float stockDp) {
        return getBoolean(ENABLED_SETTING) ? GlassSettings.NAVIGATION_BLUR.get() : stockDp;
    }

    /** Keeps the bar expanded instead of shrinking to the home button while scrolling. */
    public static boolean isExpanded(boolean stockExpanded) {
        return stockExpanded || getBoolean(KEEP_EXPANDED_SETTING);
    }

    private static boolean getBoolean(String key) {
        try {
            return SettingsRegistry.getBooleanOrDefault(key, true);
        } catch (RuntimeException exception) {
            NewXLogger.printException(() -> "Failed to read glass navigation bar setting " + key, exception);
            return true;
        }
    }
}
