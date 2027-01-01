/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.feedsound;

import static app.morphe.extension.instagram.settings.RestartPolicy.NOT_REQUIRED;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.media.AudioManager;
import android.os.SystemClock;
import android.preference.PreferenceScreen;

import androidx.annotation.Nullable;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Starts the videos in the feed with the sound on. Instagram keeps what the user chose with the sound button for as
 * long as the app is in use, and starts muted until something was chosen. That choice always wins, so a muted video
 * keeps the next ones muted too.
 */
@SuppressWarnings("unused")
public final class FeedSound {

    public static final BooleanSetting START_WITH_SOUND =
            new BooleanSetting("rlx_feed_start_with_sound", true, NOT_REQUIRED);

    /** The name of Instagram for the icon of a video with its sound on. */
    private static final String SOUND_ON = "SOUND_ON";

    /** The feed asks many times while it scrolls, the ringer mode is a call to the system. */
    private static final long RINGER_MODE_CACHE_MS = 1000;

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

    private static volatile boolean ringerOn;
    private static volatile long ringerCheckedAt = Long.MIN_VALUE;

    private FeedSound() {
    }

    /**
     * Injection point.
     */
    public static void enable() {
        included = true;
    }

    public static boolean isIncluded() {
        return included;
    }

    /**
     * Injection point.
     *
     * @param choice If the user turned the sound on or off since the app was opened, or null if neither.
     */
    @Nullable
    public static Boolean choice(@Nullable Boolean choice) {
        if (choice != null) return choice;
        try {
            if (SharedPref.getBooleanPref(START_WITH_SOUND) && isRingerOn()) return Boolean.TRUE;
        } catch (Exception ex) {
            Logger.printException(() -> "Could not read the sound of the feed", ex);
        }
        return null;
    }

    /**
     * Injection point: nothing has to be said about the sound when it is on from the start. The icon of a muted video
     * and the one of a video without sound stay.
     *
     * @param icon What the icon in the corner of a video is for.
     */
    public static boolean hidesIcon(Object icon) {
        try {
            return SOUND_ON.equals(String.valueOf(icon)) && SharedPref.getBooleanPref(START_WITH_SOUND);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not hide the sound icon", ex);
            return false;
        }
    }

    private static boolean isRingerOn() {
        long now = SystemClock.elapsedRealtime();
        if (ringerCheckedAt == Long.MIN_VALUE || now - ringerCheckedAt > RINGER_MODE_CACHE_MS) {
            AudioManager audio = (AudioManager) Utils.getContext().getSystemService(Context.AUDIO_SERVICE);
            ringerOn = audio != null && audio.getRingerMode() == AudioManager.RINGER_MODE_NORMAL;
            ringerCheckedAt = now;
        }
        return ringerOn;
    }

    /** The setting, in Piko's page of the posts. */
    public static void addSettings(PreferenceScreen screen, PreferenceHelper helper) {
        if (!included) return;
        screen.addPreference(helper.switchPreference(
                str("piko_rlx_feed_sound"), str("piko_rlx_feed_sound_desc"), START_WITH_SOUND));
    }
}
