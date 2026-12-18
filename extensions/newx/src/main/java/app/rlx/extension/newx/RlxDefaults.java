/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.newx;

import android.content.Context;

import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;

import app.rlx.extension.piko.RlxDefaultSettings;

/**
 * The RLX default settings of Piko's X (NewX) patches, where they differ from Piko's defaults.
 * Written by {@link RlxDefaultSettings} into the settings of the patches (Morphe's
 * {@code morphe_prefs}) before X starts: called from the start of the {@code Application.onCreate}
 * of X, before any setting is loaded.
 */
@SuppressWarnings("unused")
public final class RlxDefaults {

    /** Raise when the defaults change: settings that are not saved yet get the new ones once. */
    private static final int VERSION = 2;

    /** The file of Morphe's {@code Setting.preferences}. */
    static final String PREFERENCES = "morphe_prefs";

    private static final Map<String, Object> DEFAULTS = new LinkedHashMap<>();

    /** Earlier RLX defaults of settings that now have Piko's default: see {@link RlxDefaultSettings}. */
    private static final Map<String, Object> REPLACED = new LinkedHashMap<>();

    static {
        // Navigation bar: Home, Explore, Messages, Notifications, and Profile in the place of Grok.
        DEFAULTS.put("newx.navigation.items.order", "HOME,EXPLORE,DM,NOTIFICATIONS,GROK");
        DEFAULTS.put("newx.navigation.items.hidden", "SPACES,COMMUNITIES");
        DEFAULTS.put("newx.navigation.items.replacement", "{\"GROK\":{\"d\":\"PROFILE\"}}");

        // Side menu: Grok shortcut, the other items hidden. Items named by resource ids are left out:
        // those ids change with the X version.
        DEFAULTS.put("newx.navigation.show_grok_in_drawer", true);
        DEFAULTS.put("newx.content.hidden_drawer_items", new HashSet<>(Arrays.asList(
                "MEDIA_TRANSPARENCY", "RESOURCE_NAME_drawer_grok_bot_try_grok_bot", "RESOURCE_NAME_monetization_drawer_menu_title",
                "HELP_CENTER", "RESOURCE_NAME_drawer_feedback_and_issues", "RESOURCE_NAME_drawer_grok_bot_automate_work",
                "RESOURCE_NAME_drawer_sports_title", "RESOURCE_NAME_help_center", "RESOURCE_NAME_drawer_media_transparency_title",
                "RESOURCE_NAME_quick_promote_boost_button_text", "GROK", "PREMIUM",
                "RESOURCE_NAME_drawer_calls_title", "RESOURCE_NAME_offline_videos_title", "RESOURCE_NAME_follow_requests_title",
                "RESOURCE_NAME_drawer_grok_bot_create_a_bot", "RESOURCE_NAME_bookmarks_title", "RESOURCE_NAME_drawer_grok_bot_hire_a_bot",
                "RESOURCE_NAME_drawer_profile_title", "IMPRINT", "RESOURCE_NAME_birdwatch_pivot_header_title",
                "RESOURCE_NAME_drawer_debug_menu_title", "RESOURCE_NAME_drawer_get_grok", "RESOURCE_NAME_drawer_money_title",
                "RESOURCE_NAME_drawer_grok_bot_try_ai_teammate", "RESOURCE_NAME_drawer_imprint_title", "RESOURCE_NAME_settings_subscription_title",
                "RESOURCE_NAME_drawer_open_grok", "FEEDBACK")));

        // Appearance
        DEFAULTS.put("newx.theme.dark_style", "material");

        // Timeline and posts
        DEFAULTS.put("newx.timeline.hide_add_tab_button", true);
        DEFAULTS.put("newx.timeline.hide_new_post_pill", false);
        DEFAULTS.put("newx.content.hide_discover_more", true);
        DEFAULTS.put("newx.content.show_poll_results", true);
        DEFAULTS.put("newx.post_actions_media.media_tab_default", "Videos");

        // Downloads: ask for the video quality, no thumbnails in the media picker.
        DEFAULTS.put("newx.content.inline_download.video_quality", "ask");
        DEFAULTS.put("newx.content.media_picker_thumbnails", false);

        // Blur effects on again (Piko's default), RLX 2.7.6 and earlier turned them off.
        REPLACED.put("newx.appearance.disable_blur", true);

        // Debug tools off
        DEFAULTS.put("newx.advanced.debug_tools.server_logging", false);
        DEFAULTS.put("newx.content.browse_tweet_object", false);
    }

    private RlxDefaults() {
    }

    public static void apply(Context context) {
        RlxDefaultSettings.apply(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE), VERSION, DEFAULTS, REPLACED);
    }
}
