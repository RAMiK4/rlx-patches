/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static app.morphe.extension.instagram.settings.RestartPolicy.NOT_REQUIRED;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.os.SystemClock;
import android.preference.PreferenceGroup;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import java.lang.ref.WeakReference;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.shared.Logger;
import app.rlx.extension.instagram.reels.ReelFill;

/**
 * A double tap on the left or right side of a reel goes 10 seconds back or forward. In the middle it is a like, as
 * always. The same for the videos of a profile and of other grids, but not in the home feed.
 */
@SuppressWarnings("unused")
public final class ReelSkip {

    public static final BooleanSetting DOUBLE_TAP_SKIP =
            new BooleanSetting("rlx_reel_double_tap_skip", true, NOT_REQUIRED);

    private static final int SKIP_MS = 10_000;
    /** Of the width of the screen, on each side. */
    private static final float SIDE = 0.36f;
    /** So that a skip over the end does not start the video again at once. */
    private static final int END_MS = 500;
    /** The player needs a moment until it is at the new position. */
    private static final int SEEK_MS = 1000;

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

    /** The last skip, for the next one right after it. */
    @NonNull
    private static WeakReference<Object> lastPlayer = new WeakReference<>(null);
    private static int lastPosition;
    private static long lastTime;

    private ReelSkip() {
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
     * @param view The reel that was tapped.
     * @return If the double tap was used here.
     */
    public static boolean onDoubleTap(View view, MotionEvent event) {
        return skip(view, event, false);
    }

    /**
     * Injection point.
     *
     * @param view The photo or video of the post that was tapped.
     * @return If the double tap was used here.
     */
    public static boolean onPostDoubleTap(View view, MotionEvent event) {
        return skip(view, event, true);
    }

    private static boolean skip(View view, MotionEvent event, boolean post) {
        try {
            if (view == null || event == null || !SharedPref.getBooleanPref(DOUBLE_TAP_SKIP)) return false;
            View root = view.getRootView();
            int[] location = new int[2];
            root.getLocationOnScreen(location);
            int turned = post ? 0 : ReelFill.turned();
            float down = (event.getRawY() - location[1]) / root.getHeight();
            int side = side(turned == 0 ? (event.getRawX() - location[0]) / root.getWidth()
                    : turned > 0 ? down : 1 - down);
            if (side == 0) return false;

            Object player = VideoPlayer.at(view, event.getRawX(), event.getRawY());
            if (!post && (player == null || !VideoPlayer.isReel(player))) {
                PlaybackLog.add("double tap: " + (player == null ? "no video here" : VideoPlayer.module(player)));
            }
            if (player == null || !(post ? VideoPlayer.isFromGrid(player) : VideoPlayer.isReel(player))) return false;
            int duration = VideoPlayer.durationOf(player);
            if (duration <= 0) return false;

            long now = SystemClock.uptimeMillis();
            boolean again = lastPlayer.get() == player && now - lastTime < SEEK_MS;
            int target = target(again ? lastPosition : VideoPlayer.positionOf(player), duration, side);
            lastPlayer = new WeakReference<>(player);
            lastPosition = target;
            lastTime = now;
            VideoPlayer.seek(player, target);
            GestureHint.show(view, str(side < 0 ? "piko_rlx_reel_skip_back" : "piko_rlx_reel_skip_forward"),
                    turned == 0 ? Gravity.CENTER_VERTICAL | (side < 0 ? Gravity.LEFT : Gravity.RIGHT)
                            : Gravity.CENTER_HORIZONTAL | (side < 0 == turned > 0 ? Gravity.TOP : Gravity.BOTTOM));
            return true;
        } catch (Exception ex) {
            Logger.printException(() -> "Could not skip in the reel", ex);
            return false;
        }
    }

    /**
     * @param x From 0 at the left to 1 at the right.
     * @return -1 for back, 1 for forward, 0 in the middle.
     */
    @VisibleForTesting
    static int side(float x) {
        return x < SIDE ? -1 : x > 1 - SIDE ? 1 : 0;
    }

    @VisibleForTesting
    static int target(int position, int duration, int side) {
        int last = Math.max(position, duration - END_MS);
        return Math.max(0, Math.min(position + side * SKIP_MS, last));
    }

    /** The settings, in the RLX page of the videos. */
    public static void addSettings(PreferenceGroup group, PreferenceHelper helper) {
        group.addPreference(helper.switchPreference(
                str("piko_rlx_reel_double_tap_skip"), str("piko_rlx_reel_double_tap_skip_desc"), DOUBLE_TAP_SKIP));
    }
}
