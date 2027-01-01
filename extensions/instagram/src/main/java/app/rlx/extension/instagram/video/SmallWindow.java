/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.lang.ref.WeakReference;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * The small window of Reels (picture-in-picture). Instagram plays the reel there with a player of its own, over the
 * page of Reels.
 * <p>
 * Android resumes the screen of the small window for a moment when the phone is unlocked. The page below would start its
 * video then, and take the sound from the small window for good. So that page has to wait until the app is opened.
 */
@SuppressWarnings("unused")
public final class SmallWindow implements PlaybackControls.Video, Runnable {

    private static final String MODULE = "clips_pip_fragment";
    private static final String PAUSE = "pip_stashed";
    private static final String PLAY = "pip_unstashed";

    private static final int CHECK_MS = 1000;
    private static final int FIRST_CHECK_MS = 300;
    /** A closed window is not one anymore, but it is also not one for a moment when it opens. */
    private static final int CLOSED_CHECKS = 3;
    /** The page of Reels gets its size back step by step, and its picture does not always follow. */
    private static final int[] RESIZE_MS = {0, 150, 400, 800, 1500};

    private static final Handler handler = new Handler(Looper.getMainLooper());

    @Nullable
    private static volatile SmallWindow current;

    private final Object player;
    /** The screen that became the small window. */
    @NonNull
    private WeakReference<Activity> screen = new WeakReference<>(null);
    private boolean playing;
    private int position = -1;
    private int closedChecks;
    private long pausedAt;
    /** Stopped with the button: without buttons until it plays again. */
    private boolean stopped;

    private SmallWindow(Object player) {
        this.player = player;
    }

    /** Instagram starts a video. */
    static void onPlay(@NonNull Object player) {
        if (!MODULE.equals(VideoPlayer.module(player))) return;
        SmallWindow window = current;
        if (window == null || window.player != player) {
            if (window != null) window.end();
            PlaybackLog.add("small window opened");
            window = new SmallWindow(player);
            current = window;
        }
        window.stopped = false;
        handler.removeCallbacks(window);
        handler.postDelayed(window, FIRST_CHECK_MS);
    }

    /** If this video has to wait, because it is covered by the small window. */
    static boolean refuses(@NonNull Object player) {
        SmallWindow window = current;
        if (window == null || window.player == player || !window.isInFront()) return false;
        if (!VideoPlayer.isReel(player) && !VideoPlayer.isFeed(player)) return false;
        PlaybackLog.add("below the small window: " + VideoPlayer.module(player));
        return true;
    }

    /**
     * Injection point: a video of Instagram wants to have the sound. The small window has its own way for that.
     */
    public static boolean keepsSound() {
        try {
            SmallWindow window = current;
            boolean keeps = window != null && window.isInFront();
            if (keeps) PlaybackLog.add("the small window keeps the sound");
            return keeps;
        } catch (Exception ex) {
            Logger.printException(() -> "Could not keep the sound of the small window", ex);
            return false;
        }
    }

    private boolean isInFront() {
        return Screens.isSmallWindow() && VideoPlayer.inner(player) != null;
    }

    /** Also when another screen of Instagram is in front. */
    private boolean isOpen() {
        if (screen.get() == null && Screens.isSmallWindow()) screen = new WeakReference<>(Screens.front());
        Activity activity = screen.get();
        return activity != null && activity.isInPictureInPictureMode() && VideoPlayer.inner(player) != null;
    }

    static void onResumed(Activity activity) {
        SmallWindow window = current;
        if (window == null || activity.isInPictureInPictureMode()) return;
        Activity screen = window.screen.get();
        if (screen != null && screen != activity) return;
        window.end();
        for (int delay : RESIZE_MS) handler.postDelayed(SmallWindow::resize, delay);
    }

    /** The picture of a reel keeps the size it got in the small window, in the corner of the page. */
    private static void resize() {
        if (Screens.isSmallWindow()) return;
        try {
            for (Object player : VideoPlayer.players()) {
                Object inner = VideoPlayer.isReel(player) ? VideoPlayer.inner(player) : null;
                if (inner != null) VideoPlayer.resizeInner(inner);
            }
        } catch (Exception ex) {
            PlaybackLog.add("no new size", ex);
            Logger.printException(() -> "Could not change the size of the video", ex);
        }
    }

    private void end() {
        if (current != this) return;
        PlaybackLog.add("small window closed");
        current = null;
        handler.removeCallbacks(this);
        PlaybackControls.hide(this);
    }

    @Override
    public void run() {
        if (current != this) return;
        try {
            check();
        } catch (Exception ex) {
            PlaybackLog.add("small window", ex);
            Logger.printException(() -> "Could not follow the small window", ex);
            end();
        }
        if (current == this) handler.postDelayed(this, CHECK_MS);
    }

    private void check() {
        closedChecks = isOpen() ? 0 : closedChecks + 1;
        if (closedChecks >= CLOSED_CHECKS) {
            end();
            return;
        }
        boolean wasPlaying = playing;
        int lastPosition = position;
        playing = VideoPlayer.isPlaying(player);
        position = VideoPlayer.positionOf(player);
        long now = SystemClock.uptimeMillis();
        if (playing) pausedAt = 0;
        else if (pausedAt == 0) pausedAt = now;
        if (playing != wasPlaying) PlaybackLog.add("small window " + (playing ? "plays" : "paused") + " at " + position);

        if (!PlaybackControls.isShown(this)) {
            if (playing && !stopped && VideoPlayer.volume(player) > 0
                    && BackgroundPlayback.isIncluded() && SharedPref.getBooleanPref(BackgroundPlayback.BACKGROUND)) {
                PlaybackControls.show(Utils.getContext(), this);
            }
        } else if (!playing && now - pausedAt > BackgroundPlayback.PAUSED_MS) {
            PlaybackControls.hide(this);
        } else {
            // From the start again, or another reel.
            if (playing != wasPlaying || position < lastPosition) PlaybackControls.update();
            PlaybackService.retry(Utils.getContext());
        }
    }

    @Override
    public boolean isPlaying() {
        return VideoPlayer.isPlaying(player);
    }

    @Override
    public int position() {
        return VideoPlayer.positionOf(player);
    }

    @Override
    public int duration() {
        return VideoPlayer.durationOf(player);
    }

    @Override
    public void play() {
        VideoPlayer.play(player, PLAY);
    }

    @Override
    public void pause() {
        VideoPlayer.pause(player, PAUSE);
    }

    @Override
    public void stop() {
        pause();
        stopped = true;
    }

    @VisibleForTesting
    static void reset() {
        if (current != null) current.end();
    }
}
