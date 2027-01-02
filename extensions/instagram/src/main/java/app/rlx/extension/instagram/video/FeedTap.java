/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static app.morphe.extension.instagram.settings.RestartPolicy.NOT_REQUIRED;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.preference.PreferenceGroup;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.shared.Logger;

/**
 * A tap in the middle of a video in the feed pauses it or lets it go on. Around it a tap does what it does in
 * Instagram: it turns the sound on or off, or opens the reel.
 */
@SuppressWarnings("unused")
public final class FeedTap {

    public static final BooleanSetting TAP_TO_PAUSE =
            new BooleanSetting("rlx_feed_tap_pause", true, NOT_REQUIRED);

    /** Of the width and the height, on each side of the middle. */
    private static final float MARGIN = 0.25f;

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

    /** The part of a feed that plays its videos, by the player it uses. Other videos are not in here. */
    private static final Map<Object, WeakReference<Object>> controllers = new WeakHashMap<>();

    /** The video the user has paused, until the user plays it or the feed plays another one. */
    @Nullable
    private static Object pausedVideo;

    private FeedTap() {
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
     * @param player The one the feed uses from now on, or null when it is left.
     */
    public static void onController(Object controller, Object player) {
        if (player != null) controllers.put(player, new WeakReference<>(controller));
    }

    /**
     * Injection point.
     *
     * @param media The photo or video of the post that was tapped once.
     * @param state Of the post.
     * @return If the tap was used here.
     */
    public static boolean onTap(View media, MotionEvent event, Object state) {
        try {
            if (media == null || event == null || !SharedPref.getBooleanPref(TAP_TO_PAUSE)) return false;
            Object player = VideoPlayer.at(media, event.getRawX(), event.getRawY());
            if (player == null) return ignore("no video here");
            WeakReference<Object> reference = controllers.get(player);
            Object controller = reference == null ? null : reference.get();
            if (controller == null) return ignore("not of a feed: " + VideoPlayer.module(player));
            View video = VideoPlayer.videoView(player);
            if (video == null || !isMiddle(video, event.getRawX(), event.getRawY())) return ignore("near an edge");

            // Instagram does the same for a tap when a screen reader is on. It shows the icon for the play itself.
            boolean play = !VideoPlayer.isPlaying(player);
            pausedVideo = play ? null : video(controller);
            setPlaying(controller, play);
            setPaused(state, !play);
            PlaybackLog.add("feed tap: " + (play ? "play" : "pause") + ", now " + VideoPlayer.stateName(player));
            if (play) PausedIcon.hide();
            else PausedIcon.show(video);
            return true;
        } catch (Exception ex) {
            Logger.printException(() -> "Could not pause the video of the feed", ex);
            return false;
        }
    }

    /**
     * Injection point: a feed starts its video. It does so for a paused one as soon as the feed moves a bit.
     *
     * @return If the video stays paused.
     */
    public static boolean staysPaused(Object controller) {
        try {
            if (pausedVideo == null) return false;
            Object video = video(controller);
            if (video == null) return false;
            if (video.equals(pausedVideo) && SharedPref.getBooleanPref(TAP_TO_PAUSE)) {
                for (Map.Entry<Object, WeakReference<Object>> entry : controllers.entrySet()) {
                    // The view can be a new one.
                    if (entry.getValue().get() == controller) PausedIcon.show(VideoPlayer.videoView(entry.getKey()));
                }
                return true;
            }
            pausedVideo = null;
            PausedIcon.hide();
        } catch (Exception ex) {
            Logger.printException(() -> "Could not keep the video of the feed paused", ex);
        }
        return false;
    }

    /** The same for a video that starts by itself when it is ready. */
    static boolean refuses(Object player) {
        WeakReference<Object> reference = pausedVideo == null ? null : controllers.get(player);
        Object controller = reference == null ? null : reference.get();
        return controller != null && staysPaused(controller);
    }

    private static boolean ignore(String reason) {
        PlaybackLog.add("feed tap: " + reason);
        return false;
    }

    private static boolean isMiddle(@NonNull View video, float screenX, float screenY) {
        int[] location = new int[2];
        video.getLocationOnScreen(location);
        float x = (screenX - location[0]) / video.getWidth();
        float y = (screenY - location[1]) / video.getHeight();
        return x >= MARGIN && x <= 1 - MARGIN && y >= MARGIN && y <= 1 - MARGIN;
    }

    // Filled in by the patch, which knows the types of Instagram.

    /** The one the feed plays now, in a post with more than one the visible one. Equal when the id is the same. */
    static Object video(Object controller) { return null; }
    static void setPlaying(Object controller, boolean play) {}
    /** So that the feed does not start the video again. */
    static void setPaused(Object state, boolean paused) {}

    /** The settings, in the RLX page of the videos. */
    public static void addSettings(PreferenceGroup group, PreferenceHelper helper) {
        group.addPreference(helper.switchPreference(
                str("piko_rlx_feed_tap_pause"), str("piko_rlx_feed_tap_pause_desc"), TAP_TO_PAUSE));
    }
}
