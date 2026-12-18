/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.piko;

import android.content.SharedPreferences;

import java.util.Map;
import java.util.Set;

import app.morphe.extension.shared.Logger;

/**
 * Writes the RLX default settings of Piko's Instagram and X patches. Each default is written once,
 * on the first start of a build that has it, and only if the setting is not saved yet (it still has
 * Piko's default): what the user changed is kept, also across updates.
 */
public final class RlxDefaultSettings {

    /** Saved with the settings: the version of the defaults that were applied last. */
    public static final String VERSION_KEY = "rlx_defaults_version";

    private RlxDefaultSettings() {
    }

    /**
     * @param version Raise it when the defaults change: settings that are not saved yet get the new
     *                ones once.
     * @param defaults Boolean, String or Set of String values.
     */
    public static void apply(SharedPreferences preferences, int version, Map<String, Object> defaults) {
        apply(preferences, version, defaults, null);
    }

    /**
     * @param replaced Earlier RLX defaults of settings that now have Piko's default: a setting that
     *                 still has its earlier RLX default goes back to Piko's default, once.
     */
    @SuppressWarnings("unchecked")
    public static void apply(SharedPreferences preferences, int version, Map<String, Object> defaults,
                             Map<String, Object> replaced) {
        try {
            if (preferences.getInt(VERSION_KEY, 0) >= version) return;
            SharedPreferences.Editor editor = preferences.edit();
            if (replaced != null) {
                Map<String, ?> saved = preferences.getAll();
                for (Map.Entry<String, Object> entry : replaced.entrySet()) {
                    if (entry.getValue().equals(saved.get(entry.getKey()))) editor.remove(entry.getKey());
                }
            }
            for (Map.Entry<String, Object> entry : defaults.entrySet()) {
                String key = entry.getKey();
                if (preferences.contains(key)) continue;
                Object value = entry.getValue();
                if (value instanceof Boolean) {
                    editor.putBoolean(key, (Boolean) value);
                } else if (value instanceof Integer) {
                    editor.putInt(key, (Integer) value);
                } else if (value instanceof String) {
                    editor.putString(key, (String) value);
                } else {
                    editor.putStringSet(key, (Set<String>) value);
                }
            }
            editor.putInt(VERSION_KEY, version).commit();
        } catch (Exception ex) {
            Logger.printException(() -> "Could not apply the RLX default settings", ex);
        }
    }
}
