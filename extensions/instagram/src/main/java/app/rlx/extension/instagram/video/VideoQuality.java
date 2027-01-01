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

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.StringSetting;
import app.morphe.extension.shared.Logger;

/**
 * Plays videos in the chosen quality. Instagram gets a list of the qualities of every video (a DASH manifest) and
 * moves between them with the speed of the connection. Here only the chosen one and the next lower one stay in the
 * list, so there still is one to fall back to.
 */
@SuppressWarnings("unused")
public final class VideoQuality {

    static final String AUTOMATIC = "auto";
    private static final String HIGHEST = "highest";

    /** The values that are saved. The other ones are the height of a video in landscape format. */
    static final String[] VALUES = {AUTOMATIC, HIGHEST, "1080", "720", "540", "480", "360"};

    public static final StringSetting QUALITY =
            new StringSetting("rlx_video_quality", AUTOMATIC, NOT_REQUIRED);

    private static final String SET = "<AdaptationSet";
    private static final String SET_END = "</AdaptationSet>";
    private static final String REPRESENTATION = "<Representation";
    private static final String REPRESENTATION_END = "</Representation>";

    /** Instagram reads the same list again for the preload, the start and the repetition of a video. */
    private static final int CACHE_SIZE = 8;
    private static final Map<String, String> cache = new LinkedHashMap<>(CACHE_SIZE, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Entry<String, String> eldest) {
            return size() > CACHE_SIZE;
        }
    };
    private static String cachedQuality = AUTOMATIC;

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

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
     * Injection point.
     *
     * @param manifest The qualities of a video, or null when Instagram has no such list.
     */
    public static String filter(String manifest) {
        try {
            if (manifest == null) return null;
            String quality = SharedPref.getStringPref(QUALITY);
            if (quality == null || quality.equals(AUTOMATIC)) return manifest;
            synchronized (cache) {
                if (!quality.equals(cachedQuality)) {
                    cache.clear();
                    cachedQuality = quality;
                }
                String filtered = cache.get(manifest);
                if (filtered == null) {
                    filtered = filter(manifest, wanted(quality));
                    cache.put(manifest, filtered);
                }
                return filtered;
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Could not choose the quality of the video", ex);
            return manifest;
        }
    }

    private static int wanted(String quality) {
        return quality.equals(HIGHEST) ? Integer.MAX_VALUE : Integer.parseInt(quality);
    }

    /** One quality of the video, from its first to its last character in the manifest. */
    private static final class Entry {
        final int start;
        final int end;
        final int quality;

        Entry(int start, int end, int quality) {
            this.start = start;
            this.end = end;
            this.quality = quality;
        }
    }

    /**
     * @param wanted The highest quality to play, such as 720.
     */
    @VisibleForTesting
    static String filter(@NonNull String manifest, int wanted) {
        StringBuilder result = new StringBuilder(manifest.length());
        int copied = 0;
        int set = manifest.indexOf(SET);
        while (set >= 0) {
            int end = manifest.indexOf(SET_END, set);
            if (end < 0) break;
            List<Entry> entries = entries(manifest, set, end);
            int chosen = chosen(entries, wanted);
            int lower = nextLower(entries, chosen);
            for (Entry entry : entries) {
                // Without a quality it is not a video.
                if (chosen == 0 || entry.quality == chosen || entry.quality == lower) continue;
                result.append(manifest, copied, entry.start);
                copied = entry.end;
            }
            set = manifest.indexOf(SET, end);
        }
        return copied == 0 ? manifest : result.append(manifest, copied, manifest.length()).toString();
    }

    private static List<Entry> entries(String manifest, int from, int to) {
        List<Entry> entries = new ArrayList<>();
        int start = manifest.indexOf(REPRESENTATION, from);
        while (start >= 0 && start < to) {
            int tagEnd = manifest.indexOf('>', start);
            if (tagEnd < 0 || tagEnd > to) break;
            int end = tagEnd + 1;
            // Not another element whose name starts like this.
            if (Character.isWhitespace(manifest.charAt(start + REPRESENTATION.length()))) {
                if (manifest.charAt(tagEnd - 1) != '/') {
                    int close = manifest.indexOf(REPRESENTATION_END, tagEnd);
                    if (close < 0 || close > to) break;
                    end = close + REPRESENTATION_END.length();
                }
                entries.add(new Entry(start, end, quality(manifest.substring(start, tagEnd))));
            }
            start = manifest.indexOf(REPRESENTATION, end);
        }
        return entries;
    }

    /** From the name that Instagram gives it, such as <i>720p</i>, or else from the shorter side. 0 for the sound. */
    private static int quality(String tag) {
        int label = number(tag, " FBQualityLabel=\"");
        if (label > 0) return label;
        return Math.min(number(tag, " width=\""), number(tag, " height=\""));
    }

    private static int number(String tag, String attribute) {
        int start = tag.indexOf(attribute);
        if (start < 0) return 0;
        int number = 0;
        for (int i = start + attribute.length(); i < tag.length(); i++) {
            int digit = tag.charAt(i) - '0';
            if (digit < 0 || digit > 9 || number > 100_000) break;
            number = number * 10 + digit;
        }
        return number;
    }

    /** The highest quality that is not above the wanted one. If there is none, the lowest. */
    private static int chosen(List<Entry> entries, int wanted) {
        int chosen = 0;
        int lowest = Integer.MAX_VALUE;
        for (Entry entry : entries) {
            if (entry.quality == 0) return 0;
            lowest = Math.min(lowest, entry.quality);
            if (entry.quality <= wanted) chosen = Math.max(chosen, entry.quality);
        }
        return chosen > 0 || entries.isEmpty() ? chosen : lowest;
    }

    private static int nextLower(List<Entry> entries, int chosen) {
        int lower = 0;
        for (Entry entry : entries) {
            if (entry.quality < chosen) lower = Math.max(lower, entry.quality);
        }
        return lower;
    }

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
