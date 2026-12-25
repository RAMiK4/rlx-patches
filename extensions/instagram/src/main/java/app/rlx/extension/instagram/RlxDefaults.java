/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram;

import android.content.Context;
import android.preference.PreferenceManager;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import app.morphe.extension.instagram.constants.Constants;
import app.rlx.extension.piko.RlxDefaultSettings;

/**
 * The RLX default settings of Piko's Instagram patches, where they differ from Piko's defaults,
 * and the dark theme of Instagram. Written by {@link RlxDefaultSettings} before Instagram starts:
 * called from the start of {@code InstagramAppShell.onCreate}.
 */
@SuppressWarnings("unused")
public final class RlxDefaults {

    /** Raise when the defaults change: settings that are not saved yet get the new ones once. */
    private static final int VERSION = 3;

    private static final Map<String, Object> DEFAULTS = new LinkedHashMap<>();

    /** Settings of Instagram itself, in its default preferences. */
    private static final Map<String, Object> INSTAGRAM_DEFAULTS = new LinkedHashMap<>();

    static {
        // No welcome dialog on the first start (also no pulse of the Piko settings button).
        DEFAULTS.put("first_time_piko", false);

        // Navigation bar: Home, Reels, Search, Messages, Profile; starts on Home.
        DEFAULTS.put("navigation_tabs",
                "v2|home:1,reels:1,search:1,messages:1,profile:1,notifications:0,create:0|home");

        // Action bar icons
        DEFAULTS.put("action_bar_user_profile", set("SETTINGS_ICON", "PROFILE_INFO_ICON", "CREATE"));
        DEFAULTS.put("show_profile_threads", false);
        DEFAULTS.put("action_bar_inbox", set("GHOST_MODE_ICON", "SETTINGS_ICON"));

        // Ghost mode
        DEFAULTS.put("view_stories_anonymously", true);
        DEFAULTS.put("view_live_anonymously", true);
        DEFAULTS.put("mark_story_seen_after_interaction", true);

        // Messages
        DEFAULTS.put("save_deleted_messages", true);
        DEFAULTS.put("unlimited_replays", true);
        DEFAULTS.put("instants_download", true);
        DEFAULTS.put("hide_group_creation_button_on_sharesheet", false);

        // Stories
        DEFAULTS.put("disable_story_flipping", true);
        DEFAULTS.put("loop_story", true);
        DEFAULTS.put("customise_story_timestamp", "timeleft");
        DEFAULTS.put("customise_story_ring_size", "80");

        // Feed, Reels and profiles
        DEFAULTS.put("disable_feed_auto_refresh", true);
        DEFAULTS.put("disable_swipe_to_create", true);
        DEFAULTS.put("resume_reels_after_scrolling", true);
        DEFAULTS.put("disable_discover_people", true);
        DEFAULTS.put("follow_back_color_indicator", false);

        // Downloads
        DEFAULTS.put("enable_direct_download", true);
        DEFAULTS.put("embed_download_metadata", true);

        // Developer options: a long press on Home opens the options, not the MetaConfig overrides.
        DEFAULTS.put("directly_open_metaconfig", false);

        // Instagram's own theme setting: dark (-1 follows the system, 1 is light).
        INSTAGRAM_DEFAULTS.put("dark_mode_toggle_setting", 2);
    }

    private RlxDefaults() {
    }

    private static Set<String> set(String... values) {
        return new HashSet<>(Arrays.asList(values));
    }

    public static void apply(Context context) {
        RlxDefaultSettings.apply(
                context.getSharedPreferences(Constants.PIKO_SETTINGS, Context.MODE_PRIVATE), VERSION, DEFAULTS);
        RlxDefaultSettings.apply(PreferenceManager.getDefaultSharedPreferences(context), VERSION, INSTAGRAM_DEFAULTS);
    }
}
