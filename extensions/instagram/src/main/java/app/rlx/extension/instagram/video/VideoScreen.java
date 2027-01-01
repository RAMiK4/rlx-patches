/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.preference.PreferenceCategory;
import android.preference.PreferenceScreen;

import app.morphe.extension.instagram.settings.preference.PreferenceHelper;

/**
 * The page <i>Video</i> in the settings of Piko: everything that changes how videos play.
 */
@SuppressWarnings("deprecation")
public final class VideoScreen {
    /** Piko opens keys with this prefix as a screen of their own. */
    public static final String FRAGMENT = "piko_frag_rlx_video";
    public static final String TITLE = "piko_rlx_video_title";
    public static final String ICON = "instagram_circle_play_outline_24";

    private VideoScreen() {
    }

    /**
     * @return If one of the patches is included.
     */
    public static boolean isAvailable() {
        return hasPlayback() || StoryVideo.isIncluded() || hasFeed() || hasReels();
    }

    private static boolean hasPlayback() {
        return VideoQuality.isIncluded() || BackgroundPlayback.isIncluded();
    }

    private static boolean hasReels() {
        return ReelSkip.isIncluded() || ReelHold.isIncluded() || ReelEdgeSwipes.isIncluded() || ReelsPip.isIncluded();
    }

    private static boolean hasFeed() {
        return FeedSeekBar.isIncluded() || FeedTap.isIncluded();
    }

    public static void build(Context context, PreferenceScreen screen, PreferenceHelper helper) {
        if (hasPlayback()) {
            PreferenceCategory category = helper.addCategory(screen, str("piko_rlx_video_playback"));
            if (VideoQuality.isIncluded()) VideoQuality.addSettings(context, category);
            if (BackgroundPlayback.isIncluded()) BackgroundPlayback.addSettings(category, helper);
        }
        if (hasReels()) {
            PreferenceCategory category = helper.addCategory(screen, str("piko_navigation_tab_reels"));
            if (ReelSkip.isIncluded()) ReelSkip.addSettings(category, helper);
            if (ReelHold.isIncluded()) ReelHold.addSettings(category, helper);
            if (ReelEdgeSwipes.isIncluded()) ReelEdgeSwipes.addSettings(category, helper);
            if (ReelsPip.isIncluded()) ReelsPip.addSettings(category, helper);
        }
        if (StoryVideo.isIncluded()) {
            PreferenceCategory category = helper.addCategory(screen, str("piko_category_story"));
            StoryVideo.addSettings(category, helper);
        }
        if (hasFeed()) {
            PreferenceCategory category = helper.addCategory(screen, str("piko_category_posts"));
            if (FeedSeekBar.isIncluded()) FeedSeekBar.addSettings(category, helper);
            if (FeedTap.isIncluded()) FeedTap.addSettings(category, helper);
        }
        if (BackgroundPlayback.isIncluded()) PlaybackLog.addEntry(context, screen);
    }
}
