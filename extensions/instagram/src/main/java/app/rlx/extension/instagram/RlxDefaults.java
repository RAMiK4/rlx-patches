/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.settings.SettingsBackup;
import app.morphe.extension.shared.Logger;
import app.rlx.extension.piko.RlxDefaultSettings;

/**
 * The RLX default settings of Piko's Instagram patches, where they differ from Piko's defaults,
 * the recommended flags RLX changes, and the dark theme of Instagram. Written by {@link RlxDefaultSettings} before Instagram starts:
 * called from the start of {@code InstagramAppShell.onCreate}.
 */
@SuppressWarnings("unused")
public final class RlxDefaults {

    /** Raise when the defaults change: settings that are not saved yet get the new ones once. */
    private static final int VERSION = 5;

    private static final Map<String, Object> DEFAULTS = new LinkedHashMap<>();

    /** Earlier RLX defaults of settings that now have Piko's default. */
    private static final Map<String, Object> REPLACED = new LinkedHashMap<>();

    /**
     * Piko's recommended flags: hidden features of Instagram, by the key of the flag. Piko uses only
     * the flags in the list of the installed Instagram version.
     */
    private static final Map<String, String> FLAG_DEFAULTS = new LinkedHashMap<>();

    /** Settings of Instagram itself, in its default preferences. */
    private static final Map<String, Object> INSTAGRAM_DEFAULTS = new LinkedHashMap<>();

    static {
        // No welcome dialog on the first start (also no pulse of the Piko settings button).
        DEFAULTS.put("first_time_piko", false);

        // Navigation bar: Home, Reels, Search, Messages, Profile; starts on Home.
        DEFAULTS.put("navigation_tabs",
                "v2|home:1,reels:1,search:1,messages:1,profile:1,notifications:0,create:0,saved:0|home");

        // Action bar icons
        DEFAULTS.put("action_bar_user_profile", set("SETTINGS_ICON", "PROFILE_INFO_ICON", "CREATE"));
        DEFAULTS.put("show_profile_threads", false);
        DEFAULTS.put("action_bar_inbox", set("GHOST_MODE_ICON", "SETTINGS_ICON"));

        // Ghost mode
        DEFAULTS.put("view_stories_anonymously", true);
        DEFAULTS.put("view_live_anonymously", true);
        // Piko's default (off) again, on until RLX 2.9.1.
        REPLACED.put("mark_story_seen_after_interaction", true);

        // Messages
        DEFAULTS.put("save_deleted_messages", true);
        DEFAULTS.put("unlimited_replays", true);
        DEFAULTS.put("instants_download", true);
        DEFAULTS.put("hide_group_creation_button_on_sharesheet", false);

        // Stories
        DEFAULTS.put("disable_story_flipping", true);
        // Piko's default (off) again, on until RLX 2.9.1.
        REPLACED.put("loop_story", true);
        DEFAULTS.put("customise_story_timestamp", "timeleft");
        DEFAULTS.put("customise_story_ring_size", "80");

        // Feed, Reels and profiles
        DEFAULTS.put("disable_feed_auto_refresh", true);
        DEFAULTS.put("disable_swipe_to_create", true);
        DEFAULTS.put("resume_reels_after_scrolling", true);
        DEFAULTS.put("hide_reels_comment_bar", true);
        DEFAULTS.put("disable_discover_people", true);
        DEFAULTS.put("follow_back_color_indicator", false);

        // Downloads
        DEFAULTS.put("enable_direct_download", true);
        DEFAULTS.put("embed_download_metadata", true);
        // Most players have no sound with the format of the DASH files of Instagram (xHE-AAC).
        DEFAULTS.put("dash_audio_aac_lc", true);

        // Developer options: a long press on Home opens the options, not the MetaConfig overrides.
        DEFAULTS.put("directly_open_metaconfig", false);

        // Recommended flags: stories
        FLAG_DEFAULTS.put("126445", "enable"); // New style for the timestamp on the posted Stories
        FLAG_DEFAULTS.put("118413", "enable"); // Edit stories after you have been posted
        FLAG_DEFAULTS.put("85030", "enable"); // New fonts and animations for Stories
        FLAG_DEFAULTS.put("119728", "enable"); // Stories viewer list redesign
        FLAG_DEFAULTS.put("125004", "enable"); // New Instagram Plus fonts for Stories

        // Recommended flags: Reels
        FLAG_DEFAULTS.put("109947", "enable"); // Overflow menu playback speed in reels
        FLAG_DEFAULTS.put("121815", "enable"); // Quick playback menu in reels
        FLAG_DEFAULTS.put("103957", "enable"); // Watching Reels and videos in the feed at 2x playback speed
        FLAG_DEFAULTS.put("83371::10", "enable"); // Per-session auto-scroll

        // Recommended flags: profile, search, messages, quality and navigation
        FLAG_DEFAULTS.put("46551", "enable"); // Allow profile photo expansion
        FLAG_DEFAULTS.put("93842", "enable"); // Explore zoom animation
        FLAG_DEFAULTS.put("98405", "enable"); // Show a spoiler of the temporary photo/video in direct
        FLAG_DEFAULTS.put("23744::0,55416::7,76431::0,116170::0", "enable"); // High quality uploads
        FLAG_DEFAULTS.put("79665::16", "disable"); // Swipeable tab layout: the classic layout

        // Instagram's own theme setting: dark (-1 follows the system, 1 is light).
        INSTAGRAM_DEFAULTS.put("dark_mode_toggle_setting", 2);
    }

    private RlxDefaults() {
    }

    private static Set<String> set(String... values) {
        return new HashSet<>(Arrays.asList(values));
    }

    public static void apply(Context context) {
        SharedPreferences settings = context.getSharedPreferences(Constants.PIKO_SETTINGS, Context.MODE_PRIVATE);
        // Before the settings, which save the version of the defaults.
        if (settings.getInt(RlxDefaultSettings.VERSION_KEY, 0) < VERSION) applyFlags(context);
        RlxDefaultSettings.apply(settings, VERSION, DEFAULTS, REPLACED);
        RlxDefaultSettings.apply(PreferenceManager.getDefaultSharedPreferences(context), VERSION, INSTAGRAM_DEFAULTS);
    }

    /**
     * Not with {@link RlxDefaultSettings}: Piko's backup allows only flags in the preferences of the
     * flags, not the version of the defaults. A flag that is saved, also as <i>Default</i>, is kept.
     */
    private static void applyFlags(Context context) {
        try {
            // An interrupted import or reset replaces all flags when Piko loads them.
            SettingsBackup.finishPendingFlagRestore(context);
            SharedPreferences flags = context.getSharedPreferences(Constants.REC_FLAGS, Context.MODE_PRIVATE);
            SharedPreferences.Editor editor = flags.edit();
            for (Map.Entry<String, String> flag : FLAG_DEFAULTS.entrySet()) {
                if (!flags.contains(flag.getKey())) editor.putString(flag.getKey(), flag.getValue());
            }
            editor.commit();
        } catch (Exception ex) {
            Logger.printException(() -> "Could not apply the RLX default flags", ex);
        }
    }
}
