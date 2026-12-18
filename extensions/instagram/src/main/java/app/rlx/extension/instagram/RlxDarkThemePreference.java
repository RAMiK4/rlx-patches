/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.ListPreference;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;

import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.utils.InstaUtils;
import app.morphe.extension.shared.Logger;

/**
 * Appearance → Theme: Instagram's own theme setting (system, light or dark), in Instagram's default
 * preferences, where Instagram reads it on start. A change restarts the app.
 */
@SuppressWarnings("deprecation")
public final class RlxDarkThemePreference extends ListPreference {
    static final String KEY = "dark_mode_toggle_setting";
    private static final String[] VALUES = {"-1", "1", "2"};

    public RlxDarkThemePreference(Context context) {
        super(InstagramPreferenceStyle.dialogContext(context));
        setPersistent(false);
        setKey("rlx_instagram_theme");
        String title = str("piko_rlx_theme_title");
        setTitle(title);
        setDialogTitle(title);
        setEntries(new CharSequence[]{
                str("piko_rlx_theme_system"), str("piko_rlx_theme_light"), str("piko_rlx_theme_dark")});
        setEntryValues(VALUES);
        setValue(String.valueOf(current(context)));
        updateSummary();
        setOnPreferenceChangeListener((preference, newValue) -> {
            try {
                int mode = Integer.parseInt(String.valueOf(newValue));
                if (mode == current(getContext())) return false;
                PreferenceManager.getDefaultSharedPreferences(getContext().getApplicationContext())
                        .edit().putInt(KEY, mode).commit();
                InstaUtils.restartApp(getContext().getApplicationContext());
            } catch (Exception ex) {
                Logger.printException(() -> "Could not change the theme", ex);
            }
            return false;
        });
    }

    private static int current(Context context) {
        SharedPreferences preferences =
                PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext());
        try {
            return preferences.getInt(KEY, -1);
        } catch (ClassCastException ex) {
            return -1;
        }
    }

    private void updateSummary() {
        CharSequence entry = getEntry();
        setSummary(entry == null ? "" : entry);
    }

    @Override
    protected View onCreateView(ViewGroup parent) {
        return InstagramPreferenceStyle.createPreferenceView(getContext(), InstagramPreferenceStyle.TRAILING_CHEVRON);
    }

    @Override
    protected void onBindView(View view) {
        InstagramPreferenceStyle.bindText(this, view);
    }
}
