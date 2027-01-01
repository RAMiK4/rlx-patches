/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static app.morphe.extension.instagram.settings.RestartPolicy.NOT_REQUIRED;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.preference.PreferenceGroup;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.util.Arrays;
import java.util.TreeSet;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.StringSetting;
import app.morphe.extension.shared.Logger;

/**
 * Plays videos in the chosen quality. Instagram has every video in several qualities and moves between them by its own
 * rules, often far below what the connection allows. Its player can also be told to use one of them: that is done here
 * before every part of the video is loaded, so a lower one can be taken when the connection is too slow.
 */
@SuppressWarnings("unused")
public final class VideoQuality {

    static final String AUTOMATIC = "auto";
    private static final String HIGHEST = "highest";

    /** The values that are saved. The other ones are the shorter side of a video. */
    static final String[] VALUES = {AUTOMATIC, HIGHEST, "1080", "720", "540", "480", "360"};

    public static final StringSetting QUALITY =
            new StringSetting("rlx_video_quality", "1080", NOT_REQUIRED);

    /** The names of the qualities: many videos are a few pixels smaller or larger. */
    private static final int[] NAMES = {144, 240, 360, 480, 540, 720, 1080, 1440, 2160};
    private static final float TOLERANCE = 0.03f;

    /** How much faster than a video the connection has to be for it. */
    private static final float RESERVE = 1.2f;
    /** With this much of the video loaded, a slower connection is no reason to change the quality. */
    private static final long LOADED_US = 6_000_000;

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

    /** The quality of the last video, and the ones it has, for the settings. */
    @Nullable
    private static volatile String last;
    @Nullable
    private static volatile String available;

    private VideoQuality() {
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
     * Injection point: the player decides which quality it loads next.
     *
     * @param chooser The part of the player that decides. It uses the quality that is set there, if there is one.
     * @param formats The qualities of the video, or the ones of its sound.
     * @param loaded  How much of the video is loaded and not played yet, in microseconds.
     */
    public static void choose(Object chooser, Object[] formats, long loaded) {
        try {
            int index = index(chooser, formats, loaded);
            if (index < 0) return;
            String id = id(formats[index]);
            if (id == null) return;
            pin(chooser, id);

            TreeSet<Integer> qualities = new TreeSet<>();
            for (Object format : formats) qualities.add(quality(width(format), height(format)));
            StringBuilder names = new StringBuilder();
            for (int quality : qualities.descendingSet()) {
                if (names.length() > 0) names.append(", ");
                names.append(quality).append('p');
            }
            last = quality(width(formats[index]), height(formats[index])) + "p";
            available = names.toString();
        } catch (Exception ex) {
            Logger.printException(() -> "Could not choose the quality of the video", ex);
        }
    }

    /**
     * Injection point: the first part of a video is loaded before it is shown.
     *
     * @return The same qualities, or only the one to load.
     */
    public static Object[] preload(Object chooser, Object[] formats) {
        try {
            int index = index(chooser, formats, 0);
            return index < 0 ? formats : Arrays.copyOfRange(formats, index, index + 1);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not choose the quality to preload", ex);
            return formats;
        }
    }

    /** -1 when Instagram should decide. */
    private static int index(Object chooser, Object[] formats, long loaded) {
        if (!included || formats == null || formats.length == 0) return -1;
        String setting = SharedPref.getStringPref(QUALITY);
        if (setting == null || setting.equals(AUTOMATIC) || isOther(chooser)) return -1;

        int[] qualities = new int[formats.length];
        int[] bitrates = new int[formats.length];
        String pinned = pinned(chooser);
        int current = -1;
        for (int i = 0; i < formats.length; i++) {
            qualities[i] = quality(width(formats[i]), height(formats[i]));
            if (qualities[i] <= 0) return -1; // The sound.
            bitrates[i] = bitrate(formats[i]);
            if (pinned != null && pinned.equals(id(formats[i]))) current = i;
        }
        int wanted = setting.equals(HIGHEST) ? Integer.MAX_VALUE : Integer.parseInt(setting);
        return index(qualities, bitrates, wanted, bandwidth(chooser), current, loaded);
    }

    /**
     * The highest quality that is not above the wanted one and that the connection is fast enough for.
     *
     * @param speed   Of the connection in bits per second, 0 or less when it is not known yet.
     * @param current The one that is played, or -1.
     * @param loaded  In microseconds.
     */
    @VisibleForTesting
    static int index(int[] qualities, int[] bitrates, int wanted, long speed, int current, long loaded) {
        int lowest = Integer.MAX_VALUE;
        for (int quality : qualities) lowest = Math.min(lowest, quality);
        int limit = Math.max(wanted, lowest); // When all are above it, the lowest.

        int best = -1;
        int smallest = -1;
        for (int i = 0; i < qualities.length; i++) {
            if (qualities[i] > limit) continue;
            if (smallest < 0 || bitrates[i] < bitrates[smallest]) smallest = i;
            boolean fits = speed <= 0 || (i == current
                    ? loaded >= LOADED_US || bitrates[i] <= speed
                    : bitrates[i] * RESERVE <= speed);
            if (fits && (best < 0 || qualities[i] > qualities[best]
                    || qualities[i] == qualities[best] && bitrates[i] > bitrates[best])) best = i;
        }
        return best >= 0 ? best : smallest;
    }

    /** Such as 720, 0 for the sound. */
    @VisibleForTesting
    static int quality(int width, int height) {
        int side = Math.min(width, height);
        for (int name : NAMES) {
            if (Math.abs(side - name) <= name * TOLERANCE) return name;
        }
        return Math.max(0, side);
    }

    /** The last video since Instagram was started, or null. */
    @Nullable
    static String lastVideo() {
        String quality = last;
        return quality == null ? null : str("piko_rlx_video_quality_last", quality, available);
    }

    // Filled in by the patch, which knows the types of Instagram.

    /** A small preview or a live video. */
    private static boolean isOther(Object chooser) { return false; }
    /** In bits per second. */
    private static long bandwidth(Object chooser) { return 0; }
    private static String pinned(Object chooser) { return null; }
    private static void pin(Object chooser, String id) {}
    private static String id(Object format) { return null; }
    private static int width(Object format) { return 0; }
    private static int height(Object format) { return 0; }
    private static int bitrate(Object format) { return 0; }

    /** The names of {@link #VALUES}. */
    static String[] names() {
        String[] names = new String[VALUES.length];
        for (int i = 0; i < names.length; i++) {
            String value = VALUES[i];
            names[i] = value.equals(AUTOMATIC) ? str("piko_rlx_video_quality_auto")
                    : value.equals(HIGHEST) ? str("piko_rlx_video_quality_highest") : value + "p";
        }
        return names;
    }

    /** The setting, in the RLX page of the videos. */
    public static void addSettings(Context context, PreferenceGroup group) {
        group.addPreference(new VideoQualityPreference(context));
    }
}
