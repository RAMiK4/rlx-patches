/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import android.app.Activity;
import android.app.PictureInPictureUiState;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcel;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewParent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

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

    private static final String PAUSE = "pip_stashed";
    private static final String PLAY = "pip_unstashed";

    private static final int CHECK_MS = 1000;
    private static final int FIRST_CHECK_MS = 300;
    /** A closed window is not one anymore, but it is also not one for a moment when it opens. */
    private static final int CLOSED_CHECKS = 3;
    /** The page of Reels gets its size back step by step, and its picture does not always follow. */
    private static final int[] RESIZE_MS = {0, 150, 400, 800, 1500, 3000};
    private static final float MIN_SIZE = 0.9f;
    /** Instagram has opened the video long before that. */
    @VisibleForTesting
    static final int OPEN_MS = 400;
    private static final int SECOND_SOUND_MS = 1500;

    private static final Handler handler = new Handler(Looper.getMainLooper());

    @Nullable
    private static volatile SmallWindow current;
    /** The screen that is the small window, until it has its full size again. */
    @NonNull
    private static WeakReference<Activity> small = new WeakReference<>(null);
    private static long stoppedAt = -OPEN_MS * 10;

    /** The players of windows that are closed. Instagram does not always stop them, and never needs them again. */
    private static final Set<Object> closed = Collections.newSetFromMap(new WeakHashMap<>());

    /** The inner player of each window, as long as Instagram has it somewhere. */
    private static final Map<Object, Object> inners = new WeakHashMap<>();

    /** The last window that was closed while nobody saw it, until the app is opened again. */
    @Nullable
    private static SmallWindow before;

    private final Object player;
    /** The screen that became the small window. */
    @NonNull
    private WeakReference<Activity> screen = new WeakReference<>(null);
    private boolean playing;
    private int position = -1;
    private int duration;
    private long seenAt;
    private int closedChecks;
    private long pausedAt;
    /** Paused here, because the screen was turned off. */
    private boolean waits;
    /** Stopped with the button: without buttons until it plays again. */
    private boolean stopped;

    private SmallWindow(Object player) {
        this.player = player;
    }

    /** Instagram starts a video. */
    static void onPlay(@NonNull Object player) {
        if (!VideoPlayer.isSmallWindow(player)) {
            if (VideoPlayer.isReel(player)) handler.postDelayed(SmallWindow::keepOneSound, SECOND_SOUND_MS);
            return;
        }
        SmallWindow window = current;
        if (window == null || window.player != player) {
            if (window != null) window.end();
            PlaybackLog.add("small window opened");
            window = new SmallWindow(player);
            current = window;
            before = null;
        }
        window.stopped = false;
        handler.removeCallbacks(window);
        handler.postDelayed(window, FIRST_CHECK_MS);
    }

    /** If this video has to wait, because it is covered by the small window. */
    static boolean refuses(@NonNull Object player) {
        if (closed.contains(player)) return true;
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
        Activity activity = screen();
        return activity != null && activity.isInPictureInPictureMode() && VideoPlayer.inner(player) != null;
    }

    /** Another screen can already be in front of it: Reels are in a screen of their own sometimes. */
    @Nullable
    private Activity screen() {
        if (screen.get() == null) {
            Activity activity = small.get();
            if (activity == null || !activity.isInPictureInPictureMode()) activity = Screens.front();
            if (activity != null && activity.isInPictureInPictureMode()) screen = new WeakReference<>(activity);
        }
        return screen.get();
    }

    /**
     * Without the playback in the background, the window is silent while the screen is off. Instagram does the same with
     * some accounts.
     */
    private void followScreen() {
        boolean isOff = Screens.areHidden()
                || !Utils.getContext().getSystemService(PowerManager.class).isInteractive();
        if (!isOff) {
            if (!waits) return;
            waits = false;
            PlaybackLog.add("small window goes on");
            VideoPlayer.play(player, PLAY);
        } else if (!waits && VideoPlayer.inner(player) != null && VideoPlayer.isPlaying(player) && !goesOnHidden()) {
            waits = true;
            PlaybackLog.add("small window waits");
            VideoPlayer.pause(player, PAUSE);
        }
    }

    private static boolean goesOnHidden() {
        return BackgroundPlayback.isIncluded() && SharedPref.getBooleanPref(BackgroundPlayback.BACKGROUND);
    }

    private static void followScreen(Activity activity) {
        SmallWindow window = current;
        if (window == null || !activity.isInPictureInPictureMode() || window.screen() != activity) return;
        try {
            window.followScreen();
        } catch (Exception ex) {
            PlaybackLog.add("screen off", ex);
            Logger.printException(() -> "Could not pause the small window", ex);
        }
    }

    /** A screen was opened, resumed, paused or left. */
    static void onChanged(Activity activity) {
        if (!activity.isInPictureInPictureMode() || small.get() == activity) return;
        small = new WeakReference<>(activity);
        handler.postDelayed(() -> openVideo(activity), OPEN_MS);
    }

    static void onStarted(Activity activity) {
        onChanged(activity);
        followScreen(activity);
    }

    static void onStopped(Activity activity) {
        onChanged(activity);
        followScreen(activity);
        if (activity.isInPictureInPictureMode()) stoppedAt = SystemClock.uptimeMillis();
    }

    /**
     * Instagram shows the video in the window when Android reports that it opens. Without that report, the window shows
     * a corner of the page. So Instagram gets the report here.
     */
    private static void openVideo(Activity activity) {
        try {
            if (small.get() != activity || !activity.isInPictureInPictureMode() || current != null
                    || SystemClock.uptimeMillis() - stoppedAt <= OPEN_MS) return;
            Object player = VideoPlayer.last();
            if (player == null || !VideoPlayer.isReel(player)) return;
            PlaybackLog.add("small window without a video");
            reportOpening(activity);
        } catch (Exception ex) {
            PlaybackLog.add("no video for the small window", ex);
            Logger.printException(() -> "Could not open the video of the small window", ex);
        }
    }

    private static void reportOpening(Activity activity) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return;
        // Android has no other way to make one.
        Parcel parcel = Parcel.obtain();
        try {
            parcel.writeBoolean(false);
            parcel.writeBoolean(true);
            parcel.setDataPosition(0);
            PictureInPictureUiState state = PictureInPictureUiState.CREATOR.createFromParcel(parcel);
            if (state.isTransitioningToPip() && !state.isStashed()) activity.onPictureInPictureUiStateChanged(state);
            else PlaybackLog.add("unknown state of the small window");
        } finally {
            parcel.recycle();
        }
    }

    /** One reel plays at a time. Instagram sometimes forgets the one before it after the small window. */
    private static void keepOneSound() {
        try {
            Object last = VideoPlayer.last();
            if (last == null || !VideoPlayer.isPlaying(last)) return;
            for (Object player : VideoPlayer.players()) {
                if (player == last || !VideoPlayer.isReel(player) && !closed.contains(player)) continue;
                silence(player);
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Could not pause the video before this one", ex);
        }
    }

    /**
     * The video of a closed window. Its state says that it is paused before its sound is over, and Instagram can have
     * taken its inner player away without a pause.
     */
    private static void silenceClosed() {
        for (Object player : closed) {
            Object inner = VideoPlayer.inner(player);
            if (inner == null) inner = inners.get(player);
            if (inner == null) continue;
            Object owner = VideoPlayer.withInner(inner);
            // The page may have got it.
            if (owner != null && owner != player) continue;
            try {
                if (VideoPlayer.inner(player) != null) VideoPlayer.setVolume(player, 0);
                VideoPlayer.pauseInner(inner, PAUSE);
            } catch (Exception ex) {
                PlaybackLog.add("closed window", ex);
            }
        }
    }

    private static void silence(Object player) {
        if (VideoPlayer.inner(player) == null || !VideoPlayer.isPlaying(player)) return;
        PlaybackLog.add("second sound: " + VideoPlayer.module(player));
        VideoPlayer.pause(player, PAUSE);
    }

    static void onResumed(Activity activity) {
        onChanged(activity);
        if (activity.isInPictureInPictureMode()) return;
        boolean wasSmall = small.get() == activity;
        SmallWindow window = current;
        if (window != null) {
            Activity screen = window.screen();
            if (screen == null || screen == activity) window.goBack();
            wasSmall |= screen == activity;
        } else if (before != null && before.screen.get() == activity) {
            before.goOnInPage();
        }
        before = null;
        if (!wasSmall) return;
        small.clear();
        for (Object player : VideoPlayer.players()) {
            if (!VideoPlayer.isSmallWindow(player)) continue;
            closed.add(player);
            PlaybackLog.add("closed window: " + VideoPlayer.stateName(player)
                    + (VideoPlayer.inner(player) == null ? ", no inner player" : ""));
            silence(player);
        }
        silenceClosed();
        for (int delay : RESIZE_MS) handler.postDelayed(SmallWindow::resize, delay);
    }

    /** The picture of a reel keeps the size it got in the small window, in the corner of the page. */
    private static void resize() {
        if (Screens.isSmallWindow()) return;
        try {
            silenceClosed();
            for (Object player : VideoPlayer.players()) {
                Object inner = VideoPlayer.isReel(player) ? VideoPlayer.inner(player) : null;
                View video = inner == null ? null : VideoPlayer.videoView(player);
                if (video == null || !video.isShown()) continue;
                String before = sizes(video);
                // The place of the picture can be the one that is too small: it is measured again then.
                if (isInCorner(video)) layOutAgain(video);
                VideoPlayer.resizeInner(inner);
                PlaybackLog.add("size " + before + (isInCorner(video) ? ", still in the corner" : ""));
            }
        } catch (Exception ex) {
            PlaybackLog.add("no new size", ex);
            Logger.printException(() -> "Could not change the size of the video", ex);
        }
    }

    /** A reel has the full width or the full height of its page. */
    private static boolean isInCorner(@NonNull View video) {
        ViewParent parent = video.getParent();
        View root = video.getRootView();
        return parent instanceof View && ((View) parent).getWidth() < root.getWidth() * MIN_SIZE
                && ((View) parent).getHeight() < root.getHeight() * MIN_SIZE;
    }

    private static void layOutAgain(@NonNull View video) {
        ViewParent parent = video.getParent();
        while (parent instanceof View) {
            ((View) parent).forceLayout();
            parent = parent.getParent();
        }
        video.getRootView().requestLayout();
    }

    /** Of the picture and of what is around it, up to the first view with the full width. */
    private static String sizes(@NonNull View video) {
        StringBuilder sizes = new StringBuilder();
        View root = video.getRootView();
        View view = video;
        while (true) {
            sizes.append(view.getWidth()).append('x').append(view.getHeight())
                    .append(" at ").append(view.getLeft()).append(',').append(view.getTop());
            if (view != video && view.getWidth() >= root.getWidth() || !(view.getParent() instanceof View)) break;
            view = (View) view.getParent();
            sizes.append(" in ");
        }
        return sizes.toString();
    }

    /** The page goes on where the small window was. */
    private void goBack() {
        goOnInPage();
        end();
    }

    private void goOnInPage() {
        int position = VideoPlayer.inner(player) == null ? 0 : VideoPlayer.positionOf(player);
        // Instagram may have taken the video away already.
        if (position <= 0 && this.position > 0) {
            position = this.position + (playing ? (int) (SystemClock.uptimeMillis() - seenAt) : 0);
        }
        if (duration > 0 && position > 0) BackgroundPlayback.continueFrom(null, duration, position % duration);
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
            // The reel can still go on from there.
            playing = false;
            if (Screens.areHidden()) before = this;
            end();
            return;
        }
        boolean wasPlaying = playing;
        int lastPosition = position;
        followScreen();
        Object inner = VideoPlayer.inner(player);
        playing = inner != null && VideoPlayer.isPlaying(player);
        if (inner != null) inners.put(player, inner);
        long now = SystemClock.uptimeMillis();
        seenAt = now;
        int seen = inner == null ? 0 : VideoPlayer.positionOf(player);
        // Instagram takes the video away when the window closes, but the page goes on from there.
        if (seen > 0) {
            position = seen;
            duration = VideoPlayer.durationOf(player);
        }
        if (playing) pausedAt = 0;
        else if (pausedAt == 0) pausedAt = now;
        if (playing != wasPlaying) PlaybackLog.add("small window " + (playing ? "plays" : "paused") + " at " + position);

        if (!PlaybackControls.isShown(this)) {
            if (playing && !stopped && VideoPlayer.volume(player) > 0
                    && goesOnHidden()) {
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
        before = null;
        small.clear();
        closed.clear();
        inners.clear();
    }
}
