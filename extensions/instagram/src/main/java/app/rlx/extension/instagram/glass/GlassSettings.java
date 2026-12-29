/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.glass;

import static app.morphe.extension.instagram.settings.RestartPolicy.NOT_REQUIRED;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.StringSetting;

/**
 * The look of the glass navigation bar and of the glass menus, set with sliders in Appearance → Glass effect. The
 * values are read again for every frame, so a change shows without a restart.
 */
public final class GlassSettings {

    /**
     * A number with a range, saved as text like the other settings of Piko, so it is part of its backup.
     */
    public static final class Range extends StringSetting {
        public final int min;
        public final int max;
        public final int normal;

        Range(String key, int normal, int min, int max) {
            super(key, Integer.toString(normal), NOT_REQUIRED);
            this.normal = normal;
            this.min = min;
            this.max = max;
        }

        /**
         * @return The saved value inside the range, or the normal value if it is not a number.
         */
        public int get() {
            try {
                return clamp(Integer.parseInt(SharedPref.getStringPref(this).trim()));
            } catch (NumberFormatException ex) {
                return normal;
            }
        }

        public int clamp(int value) {
            return Math.max(min, Math.min(max, value));
        }
    }

    /** Blur radius of the content behind the navigation bar, in dp. */
    public static final Range NAVIGATION_BLUR = new Range("rlx_glass_navigation_blur", 20, 0, 40);
    /** Opacity of the color of the navigation bar over the blurred content, in percent. */
    public static final Range NAVIGATION_TINT = new Range("rlx_glass_navigation_tint", 30, 0, 100);
    /** Height of the navigation bar, in dp. */
    public static final Range NAVIGATION_HEIGHT = new Range("rlx_glass_navigation_height", 50, 44, 60);
    /** Space added below the navigation bar, in dp. */
    public static final Range NAVIGATION_GAP = new Range("rlx_glass_navigation_gap", 8, 0, 24);

    /** Blur radius of the content behind the menus, in dp. */
    public static final Range MENU_BLUR = new Range("rlx_glass_menus_blur", 30, 0, 40);
    /** Opacity of the color of the menus over the blurred content, in percent. */
    public static final Range MENU_TINT = new Range("rlx_glass_menus_tint", 50, 0, 100);

    private GlassSettings() {
    }
}
