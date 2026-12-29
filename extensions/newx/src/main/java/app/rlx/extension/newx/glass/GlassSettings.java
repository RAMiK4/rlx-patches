/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.newx.glass;

import app.morphe.extension.crimera.settings.SettingsRegistry;
import app.morphe.extension.newx.settings.NewXLogger;
import app.morphe.extension.shared.StringRef;
import app.rlx.extension.piko.settings.SettingsSlider;

/**
 * The look of the glass navigation bar and of the glass menus of X, set with sliders in Appearance → Glass effect.
 * <p>
 * Each slider is a class of its own, which the patches name as the validator of its setting. X builds the style of
 * its glass once, so the settings of the bar need a restart. Those of the menus are read for every frame.
 */
public final class GlassSettings {

    public abstract static class Range extends SettingsSlider {
        public final String id;
        private final String unit;

        Range(String id, int normal, int min, int max, String unit) {
            super(normal, min, max);
            this.id = id;
            this.unit = unit;
        }

        public final int get() {
            try {
                return parse(SettingsRegistry.getStringOrDefault(id, Integer.toString(normal)));
            } catch (RuntimeException ex) {
                NewXLogger.printException(() -> "Glass effect: setting failure " + id, ex);
                return normal;
            }
        }

        @Override
        public final String valueText(int value) {
            final String text = StringRef.str(unit, value);
            return value == normal ? StringRef.str("piko_newx_rlx_glass_default", text) : text;
        }
    }

    private static final String UNIT_DP = "piko_newx_rlx_glass_unit_dp";
    private static final String UNIT_PERCENT = "piko_newx_rlx_glass_unit_percent";

    /** Blur radius of the content behind the navigation bar, in dp. */
    public static final class NavigationBlur extends Range {
        public NavigationBlur() {
            super("newx.navigation.glass_navigation_bar_blur", 16, 0, 40, UNIT_DP);
        }
    }

    /** Opacity of the color of the navigation bar over the blurred content, in percent. */
    public static final class NavigationTint extends Range {
        public NavigationTint() {
            super("newx.navigation.glass_navigation_bar_tint", 25, 0, 100, UNIT_PERCENT);
        }
    }

    /** Height of the navigation bar, in dp. */
    public static final class NavigationHeight extends Range {
        public NavigationHeight() {
            super("newx.navigation.glass_navigation_bar_height", 50, 44, 62, UNIT_DP);
        }
    }

    /** Space added below the navigation bar, in dp. */
    public static final class NavigationGap extends Range {
        public NavigationGap() {
            super("newx.navigation.glass_navigation_bar_gap", 8, 0, 24, UNIT_DP);
        }
    }

    /** Blur radius of the content behind the menus, in dp. */
    public static final class MenuBlur extends Range {
        public MenuBlur() {
            super("newx.appearance.glass_menus_blur", 30, 0, 40, UNIT_DP);
        }
    }

    /** Opacity of the color of the menus over the blurred content, in percent. */
    public static final class MenuTint extends Range {
        public MenuTint() {
            super("newx.appearance.glass_menus_tint", 50, 0, 100, UNIT_PERCENT);
        }
    }

    public static final Range NAVIGATION_BLUR = new NavigationBlur();
    public static final Range NAVIGATION_TINT = new NavigationTint();
    public static final Range NAVIGATION_HEIGHT = new NavigationHeight();
    public static final Range NAVIGATION_GAP = new NavigationGap();
    public static final Range MENU_BLUR = new MenuBlur();
    public static final Range MENU_TINT = new MenuTint();

    private GlassSettings() {
    }
}
