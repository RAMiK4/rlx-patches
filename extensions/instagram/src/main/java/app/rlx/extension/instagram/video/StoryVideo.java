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
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * A progress bar that can be dragged and a speed button for the videos in stories. The views are in
 * {@link StoryControls}.
 */
@SuppressWarnings("unused")
public final class StoryVideo {

    public static final BooleanSetting SEEK_BAR =
            new BooleanSetting("rlx_story_seek_bar", false, NOT_REQUIRED);
    public static final BooleanSetting SPEED_BUTTON =
            new BooleanSetting("rlx_story_speed_button", false, NOT_REQUIRED);

    private static final float NORMAL_SPEED = 1;
    private static final float[] SPEEDS = {NORMAL_SPEED, 1.5f, 2};

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

    /** Only for the video it was chosen for. */
    private static int speedIndex;
    /** The story with the last video. */
    @NonNull
    private static WeakReference<Object> story = new WeakReference<>(null);

    private StoryVideo() {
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

    static boolean hasSeekBar() {
        return SharedPref.getBooleanPref(SEEK_BAR);
    }

    static boolean hasSpeedButton() {
        return SharedPref.getBooleanPref(SPEED_BUTTON);
    }

    /**
     * Injection point.
     *
     * @param stories The story viewer, in which a video is ready or goes on.
     * @param story   The story with this video.
     */
    public static void onVideo(Object stories, Object story) {
        try {
            if (!hasSeekBar() && !hasSpeedButton()) return;
            Object player = player(stories);
            if (player == null) return;
            Utils.runOnMainThread(() -> {
                try {
                    useSpeed(player, story);
                    StoryControls.show(player);
                } catch (Exception ex) {
                    Logger.printException(() -> "Could not show the story controls", ex);
                }
            });
        } catch (Exception ex) {
            Logger.printException(() -> "Could not show the story controls", ex);
        }
    }

    /**
     * Injection point: Instagram goes back to the normal speed after its own gestures.
     *
     * @return The speed that the player gets.
     */
    public static float speed(float speed) {
        try {
            if (speed == NORMAL_SPEED && hasSpeedButton()) return chosenSpeed();
        } catch (Exception ex) {
            Logger.printException(() -> "Could not change the speed of the story", ex);
        }
        return speed;
    }

    static float chosenSpeed() {
        return SPEEDS[speedIndex];
    }

    static void nextSpeed(Object player) {
        speedIndex = (speedIndex + 1) % SPEEDS.length;
        setSpeed(player, chosenSpeed());
    }

    private static void useSpeed(Object player, Object video) {
        boolean wasChanged = chosenSpeed() != NORMAL_SPEED;
        if (video == null || !video.equals(story.get())) speedIndex = 0;
        story = new WeakReference<>(video);
        // The same player can have the next video, and a new one starts at the normal speed.
        if (wasChanged) setSpeed(player, chosenSpeed());
    }

    // Filled in by the patch, which knows the types of Instagram.

    @Nullable
    private static Object player(Object stories) { return null; }
    @Nullable
    static View view(Object player) { return null; }
    static int position(Object player) { return 0; }
    static int duration(Object player) { return 0; }
    static void seek(Object player, int position) {}
    static void pause(Object player, String reason) {}
    static void resume(Object player, String reason) {}
    private static void setSpeed(Object player, float speed) {}

    /** The settings, in the RLX page of the videos. */
    public static void addSettings(PreferenceGroup group, PreferenceHelper helper) {
        group.addPreference(helper.switchPreference(
                str("piko_rlx_story_seek_bar"), str("piko_rlx_story_seek_bar_desc"), SEEK_BAR));
        group.addPreference(helper.switchPreference(
                str("piko_rlx_story_speed"), str("piko_rlx_story_speed_desc"), SPEED_BUTTON));
    }
}
