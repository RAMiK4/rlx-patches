/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static app.morphe.extension.instagram.settings.RestartPolicy.NOT_REQUIRED;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.PreferenceGroup;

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
 * Keeps the sound of a reel or of a video in the feed when the app goes to the background or the screen is turned off,
 * with a notification ({@link PlaybackService}) to pause and to stop it.
 * <p>
 * Instagram pauses the video as always, but that does not reach the inner player. So the app is in the state it
 * expects when it is opened again, and goes on by itself. Another screen of Instagram also pauses the one before it:
 * the video is then paused here, a moment later.
 */
@SuppressWarnings("unused")
public final class BackgroundPlayback {

    public static final BooleanSetting BACKGROUND =
            new BooleanSetting("rlx_video_background", false, NOT_REQUIRED);

    /** Why Instagram pauses a video when its screen is left. */
    private static final String SCREEN_LEFT = "fragment_paused";
    private static final String RESUME = "resume";

    private static final int CHECK_MS = 1000;
    /** Instagram pauses the video at once or shortly after the screen is left. */
    private static final int LEAVE_MS = 1000;
    /** A screen that is still visible after this time was not left, such as under a question of Android. */
    @VisibleForTesting
    static final int VISIBLE_MS = 3000;
    /** Without progress for this long, the video is over or there is no connection. */
    @VisibleForTesting
    static final int STUCK_MS = 20_000;
    /** A video that is paused for this long is forgotten. */
    @VisibleForTesting
    static final int PAUSED_MS = 5 * 60_000;
    /** Instagram gives the sound back when it pauses: taking it before that would count as another app. */
    private static final int AUDIO_FOCUS_DELAY_MS = 500;

    private static final Handler handler = new Handler(Looper.getMainLooper());

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

    /** The screen that was left last, until one of Instagram is in front again. */
    @NonNull
    private static WeakReference<Activity> left = new WeakReference<>(null);
    private static long leftAt;

    @Nullable
    private static Session session;

    private BackgroundPlayback() {
    }

    /**
     * Injection point.
     */
    public static void enable() {
        if (included) return;
        included = true;
        try {
            Application app = (Application) Utils.getContext().getApplicationContext();
            app.registerActivityLifecycleCallbacks(new Screens());
        } catch (Exception ex) {
            Logger.printException(() -> "Could not prepare the background playback", ex);
        }
    }

    public static boolean isIncluded() {
        return included;
    }

    /**
     * Injection point: Instagram pauses a video.
     *
     * @param inner  The inner player.
     * @param reason Why, as Instagram calls it.
     * @return If the inner player should go on.
     */
    public static boolean keepPlaying(Object inner, String reason) {
        try {
            if (!included || Looper.myLooper() != Looper.getMainLooper()) return false;
            Session active = session;
            if (active != null && active.inner == inner) {
                if (active.pausing) return false;
                if (SCREEN_LEFT.equals(reason)) return true;
                active.end();
                return false;
            }
            if (!SCREEN_LEFT.equals(reason) || !SharedPref.getBooleanPref(BACKGROUND)) return false;

            Activity screen = left.get();
            if (screen == null || SystemClock.uptimeMillis() - leftAt > LEAVE_MS || !canLeave(screen)) return false;
            Object player = VideoPlayer.withInner(inner);
            if (player == null || !VideoPlayer.isReel(player) && !VideoPlayer.isFeed(player)) return false;
            // Videos in the feed are muted most of the time: there is nothing to listen to.
            if (!VideoPlayer.isPlaying(player) || VideoPlayer.volume(player) <= 0) return false;
            if (active != null) return false;

            Context context = screen.getApplicationContext();
            session = new Session(context, screen, player, inner);
            if (!PlaybackService.start(context)) {
                session = null;
                return false;
            }
            session.start();
            return true;
        } catch (Exception ex) {
            Logger.printException(() -> "Could not play in the background", ex);
            if (session != null) session.end();
            return false;
        }
    }

    private static boolean canLeave(Activity screen) {
        // Instagram has its own ways for the small window.
        return !screen.isFinishing() && !screen.isChangingConfigurations() && !screen.isInPictureInPictureMode();
    }

    static boolean isActive() {
        return session != null;
    }

    static boolean isPlaying() {
        return session != null && session.playing;
    }

    static int position() {
        return session == null ? 0 : VideoPlayer.positionOf(session.player);
    }

    // From the notification, the lock screen or a headset.

    static void play() {
        if (session != null) session.play();
    }

    static void pause() {
        if (session != null) session.pause();
    }

    static void stop() {
        if (session != null) session.stop();
    }

    /** One video in the background. */
    private static final class Session implements Runnable, AudioManager.OnAudioFocusChangeListener {
        final WeakReference<Activity> screen;
        final Object player;
        final Object inner;
        final AudioManager audio;
        final AudioFocusRequest focus;
        final long startedAt = SystemClock.uptimeMillis();
        /** The screen is not visible anymore. */
        boolean gone;
        boolean playing = true;
        /** The inner player is told to pause from here. */
        boolean pausing;
        /** Something else plays for a moment, such as a call. */
        boolean interrupted;
        int position = -1;
        long changedAt = startedAt;

        Session(Context context, Activity screen, Object player, Object inner) {
            this.screen = new WeakReference<>(screen);
            this.player = player;
            this.inner = inner;
            audio = context.getSystemService(AudioManager.class);
            focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                            .build())
                    .setOnAudioFocusChangeListener(this, handler)
                    .build();
        }

        void start() {
            handler.postDelayed(this::takeFocus, AUDIO_FOCUS_DELAY_MS);
            handler.postDelayed(this, CHECK_MS);
        }

        private void takeFocus() {
            if (session == this && playing
                    && audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) pause();
        }

        @Override
        public void run() {
            if (session != this) return;
            try {
                check();
            } catch (Exception ex) {
                Logger.printException(() -> "Could not follow the video in the background", ex);
                stop();
            }
            if (session == this) handler.postDelayed(this, CHECK_MS);
        }

        private void check() {
            long now = SystemClock.uptimeMillis();
            Activity activity = screen.get();
            if (!gone && activity != null && activity.isInPictureInPictureMode()) {
                end(); // The small window goes on by itself.
                return;
            }
            if (!gone && now - startedAt >= VISIBLE_MS) {
                stop();
                return;
            }
            int position = VideoPlayer.positionOf(player);
            if (position != this.position) {
                this.position = position;
                if (playing) changedAt = now;
            }
            if (now - changedAt > (playing ? STUCK_MS : PAUSED_MS)) stop();
        }

        void play() {
            interrupted = false;
            if (playing) return;
            playing = true;
            changedAt = SystemClock.uptimeMillis();
            takeFocus();
            if (!playing) return;
            VideoPlayer.playInner(inner, RESUME);
            PlaybackService.update();
        }

        void pause() {
            if (!playing) return;
            playing = false;
            changedAt = SystemClock.uptimeMillis();
            pauseInner();
            PlaybackService.update();
        }

        private void pauseInner() {
            pausing = true;
            try {
                VideoPlayer.pauseInner(inner, SCREEN_LEFT);
            } finally {
                pausing = false;
            }
        }

        /** As if the video had been paused when the screen was left. */
        void stop() {
            try {
                if (playing) pauseInner();
            } finally {
                playing = false;
                end();
            }
        }

        /** Instagram takes over again. */
        void end() {
            if (session != this) return;
            session = null;
            handler.removeCallbacks(this);
            audio.abandonAudioFocusRequest(focus);
            PlaybackService.stop();
        }

        @Override
        public void onAudioFocusChange(int change) {
            if (session != this) return;
            switch (change) {
                case AudioManager.AUDIOFOCUS_LOSS:
                    interrupted = false;
                    pause();
                    break;
                case AudioManager.AUDIOFOCUS_LOSS_TRANSIENT:
                    interrupted = playing;
                    pause();
                    break;
                case AudioManager.AUDIOFOCUS_GAIN:
                    if (interrupted) play();
                    break;
                default:
                    break; // Android makes the sound quieter by itself.
            }
        }
    }

    private static final class Screens implements Application.ActivityLifecycleCallbacks {
        /** Before the fragments of the screen, which pause their videos. */
        @Override
        public void onActivityPaused(@NonNull Activity activity) {
            left = new WeakReference<>(activity);
            leftAt = SystemClock.uptimeMillis();
        }

        @Override
        public void onActivityStarted(@NonNull Activity activity) {
            // Another screen of Instagram, or the one of the video before it is in front again.
            if (session != null && session.screen.get() != activity) session.stop();
        }

        @Override
        public void onActivityResumed(@NonNull Activity activity) {
            left = new WeakReference<>(null);
            if (session == null) return;
            if (session.screen.get() == activity) session.end();
            else session.stop();
        }

        @Override
        public void onActivityStopped(@NonNull Activity activity) {
            if (session != null && session.screen.get() == activity) session.gone = true;
        }

        @Override
        public void onActivityDestroyed(@NonNull Activity activity) {
            if (session != null && session.screen.get() == activity) session.stop();
        }

        @Override
        public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
        }

        @Override
        public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {
        }
    }

    /** The settings, in the RLX page of the videos. */
    public static void addSettings(PreferenceGroup group, PreferenceHelper helper) {
        group.addPreference(helper.switchPreference(
                str("piko_rlx_video_background"), str("piko_rlx_video_background_desc"), BACKGROUND));
    }
}
