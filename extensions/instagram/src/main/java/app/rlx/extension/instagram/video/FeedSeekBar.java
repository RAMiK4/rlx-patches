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
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.lang.ref.WeakReference;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * A progress bar that can be dragged at the lower end of the videos in the feed. Only one video plays there at a time,
 * so there is one bar, which goes along with the video.
 */
@SuppressWarnings("unused")
public final class FeedSeekBar implements VideoSeekBar.Listener, View.OnAttachStateChangeListener {

    public static final BooleanSetting SEEK_BAR =
            new BooleanSetting("rlx_feed_seek_bar", false, NOT_REQUIRED);

    /** There is nothing to look for in shorter ones. */
    @VisibleForTesting
    static final int MIN_DURATION_MS = 3000;
    /** Between the buttons for the tagged people and for the sound, in the lower corners of a video. */
    private static final float SIDE_DP = 52;

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

    @Nullable
    private static FeedSeekBar current;

    private final WeakReference<Object> player;
    private final View video;
    private final VideoSeekBar bar;

    private FeedSeekBar(Object player, View video, FrameLayout container) {
        this.player = new WeakReference<>(player);
        this.video = video;
        bar = new VideoSeekBar(container.getContext(), this);
        bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                VideoSeekBar.height(container.getContext()), Gravity.BOTTOM);
        int side = Math.round(SIDE_DP * container.getResources().getDisplayMetrics().density);
        params.leftMargin = side;
        params.rightMargin = side;
        container.addView(bar, params);
        video.addOnAttachStateChangeListener(this);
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
     * Injection point: the video of the feed that plays, a few times per second.
     */
    public static void onProgress(Object player, int position, int duration) {
        try {
            if (player == null || current == null && !SharedPref.getBooleanPref(SEEK_BAR)) return;
            if (!Utils.isCurrentlyOnMainThread()) {
                Utils.runOnMainThread(() -> onProgress(player, position, duration));
                return;
            }
            update(player, position, duration);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not show the progress bar of the feed", ex);
        }
    }

    private static void update(Object player, int position, int duration) {
        View video = VideoPlayer.videoView(player);
        ViewParent parent = video == null ? null : video.getParent();
        FeedSeekBar seekBar = current;
        if (seekBar != null && (seekBar.player.get() != player || seekBar.video != video
                || seekBar.bar.getParent() != parent)) {
            seekBar.remove();
            seekBar = null;
        }
        if (duration < MIN_DURATION_MS || !(parent instanceof FrameLayout) || !SharedPref.getBooleanPref(SEEK_BAR)) {
            if (seekBar != null) seekBar.remove();
            return;
        }

        FrameLayout container = (FrameLayout) parent;
        if (seekBar == null) {
            seekBar = new FeedSeekBar(player, video, container);
            current = seekBar;
        } else if (container.getChildAt(container.getChildCount() - 1) != seekBar.bar) {
            // Instagram adds the video and its cover when they are ready.
            seekBar.bar.bringToFront();
        }
        seekBar.bar.setProgress(position, duration);
    }

    private void remove() {
        if (current == this) current = null;
        video.removeOnAttachStateChangeListener(this);
        ViewParent parent = bar.getParent();
        if (parent instanceof ViewGroup) ((ViewGroup) parent).removeView(bar);
    }

    @Override
    public void onViewAttachedToWindow(@NonNull View view) {
    }

    /** The video is over, or another post is shown in its place. */
    @Override
    public void onViewDetachedFromWindow(@NonNull View view) {
        // Not while the views are being taken away.
        Utils.runOnMainThread(this::remove);
    }

    @Override
    public void onScrubStart() {
    }

    @Override
    public void onSeek(int position) {
        Object player = this.player.get();
        if (player != null) VideoPlayer.seek(player, position);
    }

    @Override
    public void onScrubCancel() {
    }

    /** The settings, in the RLX page of the videos. */
    public static void addSettings(PreferenceGroup group, PreferenceHelper helper) {
        group.addPreference(helper.switchPreference(
                str("piko_rlx_feed_seek_bar"), str("piko_rlx_feed_seek_bar_desc"), SEEK_BAR));
    }
}
