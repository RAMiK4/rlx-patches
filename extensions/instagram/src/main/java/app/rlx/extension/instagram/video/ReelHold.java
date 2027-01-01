/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static app.morphe.extension.instagram.settings.RestartPolicy.NOT_REQUIRED;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.preference.PreferenceGroup;
import android.util.DisplayMetrics;

import androidx.annotation.VisibleForTesting;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * A reel plays at 2x speed while the finger is held at the edge of the screen. The buttons cover most of the right
 * edge, so that there the area goes on next to them, as wide as the one at the left edge.
 */
@SuppressWarnings("unused")
public final class ReelHold {

    public static final BooleanSetting RIGHT_SIDE =
            new BooleanSetting("rlx_reel_hold_right", false, NOT_REQUIRED);

    /** The width of the buttons. */
    private static final float BUTTONS_DP = 56;

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

    private ReelHold() {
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

    /**
     * Injection point: Instagram checks if a held finger is at one of the edges.
     *
     * @param x Of the finger, from the left.
     * @return The same place, or for the right side the one at the left edge that is as far from the buttons.
     */
    public static float edge(float x) {
        try {
            if (!SharedPref.getBooleanPref(RIGHT_SIDE)) return x;
            Activity front = Screens.front();
            DisplayMetrics screen = (front == null ? Utils.getContext() : front).getResources().getDisplayMetrics();
            return edge(x, screen.widthPixels, screen.density);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not check the edge for the speed", ex);
            return x;
        }
    }

    @VisibleForTesting
    static float edge(float x, int width, float density) {
        return x <= width / 2f ? x : Math.max(0, width - x - BUTTONS_DP * density);
    }

    /** The settings, in the RLX page of the videos. */
    public static void addSettings(PreferenceGroup group, PreferenceHelper helper) {
        group.addPreference(helper.switchPreference(
                str("piko_rlx_reel_hold_right"), str("piko_rlx_reel_hold_right_desc"), RIGHT_SIDE));
    }
}
