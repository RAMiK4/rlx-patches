/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static app.morphe.extension.instagram.settings.RestartPolicy.REQUIRED;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.UiModeManager;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.preference.PreferenceGroup;

import java.util.Map;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.shared.Logger;

/**
 * Turns on the small window (picture-in-picture) of Instagram for Reels, which only some accounts have.
 */
@SuppressWarnings("unused")
public final class ReelsPip {

    public static final BooleanSetting PIP = new BooleanSetting("rlx_reel_pip", false, REQUIRED);

    /** <i>ig_android_reels_pip</i>: if there is a small window, and if it opens when the app is left. */
    private static final String[] FLAGS = {"87480::0", "87480::1"};

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

    private ReelsPip() {
    }

    /**
     * Injection point.
     */
    public static void enable() {
        included = true;
        Screens.follow();
    }

    public static boolean isIncluded() {
        return included;
    }

    /** The small window of Instagram closes by itself on older versions of Android. */
    private static boolean isSupported() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S;
    }

    /** The features of Instagram that the small window needs, in the list of Piko. */
    public static void addFlags(Map<String, Boolean> flags) {
        if (!isOn()) return;
        for (String flag : FLAGS) flags.put(flag, true);
    }

    /**
     * Injection point: instead of the setting of Instagram, which not every account has, and for every reel.
     */
    public static boolean isOn() {
        try {
            return included && isSupported() && SharedPref.getBooleanPref(PIP);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not read the setting of the small window", ex);
            return false;
        }
    }

    /**
     * Injection point: the window of a screen has changed, such as into the small one. Android tells its own theme with
     * that, and Instagram uses its colors from then on, also when the theme of Instagram is another one.
     *
     * @param mode The theme that is chosen in Instagram, as Android calls it (<i>UiModeManager</i>).
     * @return The change with the theme of Instagram.
     */
    public static Configuration keepTheme(Activity activity, Configuration change, int mode) {
        try {
            if (change == null || !isOn()
                    || mode != UiModeManager.MODE_NIGHT_NO && mode != UiModeManager.MODE_NIGHT_YES) return change;
            // The colors of the whole app, after everything else has got the change.
            new Handler(Looper.getMainLooper()).post(() -> {
                try {
                    applyTheme(activity, mode);
                } catch (Exception ex) {
                    Logger.printException(() -> "Could not keep the theme of the app", ex);
                }
            });
            int night = mode == UiModeManager.MODE_NIGHT_YES
                    ? Configuration.UI_MODE_NIGHT_YES : Configuration.UI_MODE_NIGHT_NO;
            if ((change.uiMode & Configuration.UI_MODE_NIGHT_MASK) == night) return change;
            PlaybackLog.add("theme stays");
            Configuration own = new Configuration(change);
            own.uiMode = change.uiMode & ~Configuration.UI_MODE_NIGHT_MASK | night;
            return own;
        } catch (Exception ex) {
            Logger.printException(() -> "Could not keep the theme", ex);
            return change;
        }
    }

    // Filled in by the patch, which knows the types of Instagram.
    static void applyTheme(Activity activity, int mode) {}

    /** The settings, in the RLX page of the videos. */
    public static void addSettings(PreferenceGroup group, PreferenceHelper helper) {
        group.addPreference(helper.availableWhen(helper.switchPreference(
                str("piko_rlx_reel_pip"), str("piko_rlx_reel_pip_desc"), PIP), ReelsPip::isSupported));
    }
}
