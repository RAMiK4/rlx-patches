/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.piko.settings;

import androidx.annotation.Nullable;

import app.morphe.extension.crimera.settings.SettingsValueValidator;

/**
 * The validator of a text setting that is a whole number with a range: the settings show the setting as a slider
 * instead of a text field. Its value is saved as text, so it is part of the backup like the other settings.
 */
public abstract class SettingsSlider implements SettingsValueValidator {
    public final int min;
    public final int max;
    public final int normal;

    /**
     * @param normal The value while the setting is not changed.
     */
    protected SettingsSlider(int normal, int min, int max) {
        if (min >= max || normal < min || normal > max) throw new IllegalArgumentException("Invalid range");
        this.normal = normal;
        this.min = min;
        this.max = max;
    }

    /**
     * @return The value with its unit, such as "30 dp".
     */
    public abstract String valueText(int value);

    /**
     * @return The number inside the range, or the normal value if the text is not a number.
     */
    public final int parse(@Nullable String text) {
        try {
            return text == null ? normal : clamp(Integer.parseInt(text.trim()));
        } catch (NumberFormatException ex) {
            return normal;
        }
    }

    public final int clamp(int value) {
        return Math.max(min, Math.min(max, value));
    }

    /** A slider only gives valid values, and a saved value is corrected when it is read. */
    @Override
    @Nullable
    public final String errorMessage(String value) {
        return null;
    }
}
