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
import android.os.PowerManager;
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
 * <p>
 * Instagram believes that the inner player is paused and does not pause it again, and it may use another one when the
 * app is opened again. So the inner player is always paused here at the end, unless Instagram has started the same one.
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
    /** How long a video may take to start again after the app was opened, and how often that is checked. */
    private static final int RESUME_MS = 4000;
    private static final int RESUME_CHECK_MS = 200;
    /** A smaller difference to the position in the background is not worth a jump. */
    private static final int RESUME_DIFFERENCE_MS = 1500;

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
    @Nullable
    private static Resume resume;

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
                active.stop();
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
        // The small window goes on by itself, and is closed to end the video. But it is not visible without the screen.
        return !screen.isFinishing() && !screen.isChangingConfigurations()
                && (!screen.isInPictureInPictureMode() || !isScreenOn(screen));
    }

    private static boolean isScreenOn(Context context) {
        return context.getSystemService(PowerManager.class).isInteractive();
    }

    /**
     * Injection point: Instagram gives an inner player back, or takes its video away.
     *
     * @param release If it is given back, and not used again.
     * @param keep    What Instagram tells the inner player then.
     * @return If that has to wait for the end of the playback in the background.
     */
    public static boolean keepPlayer(Object inner, boolean release, boolean keep) {
        try {
            Session active = session;
            if (active == null || active.inner != inner || Looper.myLooper() != Looper.getMainLooper()) return false;
            if (release) {
                active.released = true;
                active.keep = keep;
            } else {
                active.reset = true;
            }
            return true;
        } catch (Exception ex) {
            Logger.printException(() -> "Could not keep the video in the background", ex);
            return false;
        }
    }

    /** Instagram starts a video: there is never a second one in the background. */
    static void onPlay(Object player) {
        Session active = session;
        if (active == null || Looper.myLooper() != Looper.getMainLooper()) return;
        if (VideoPlayer.inner(player) == active.inner) {
            active.end();
        } else {
            active.stop();
        }
    }

    static boolean isActive() {
        return session != null;
    }

    static boolean isPlaying() {
        return session != null && session.playing;
    }

    static int position() {
        return session == null ? 0 : VideoPlayer.innerPositionOf(session.inner);
    }

    /** In milliseconds, 0 when it is not known. */
    static int duration() {
        return session == null ? 0 : session.duration;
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
        /** What Instagram may forget until the app is opened again. */
        final String module;
        final int duration;
        final long startedAt = SystemClock.uptimeMillis();
        /** The screen is not visible anymore. */
        boolean gone;
        boolean playing = true;
        /** The inner player is told to pause from here. */
        boolean pausing;
        /** Something else plays for a moment, such as a call. */
        boolean interrupted;
        /** What Instagram wanted to do with the inner player since then. */
        boolean reset;
        boolean released;
        boolean keep;
        int position = -1;
        long changedAt = startedAt;

        Session(Context context, Activity screen, Object player, Object inner) {
            this.screen = new WeakReference<>(screen);
            this.player = player;
            this.inner = inner;
            module = VideoPlayer.module(player);
            duration = VideoPlayer.durationOf(player);
            gone = screen.isInPictureInPictureMode(); // It is not visible anymore, see canLeave.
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
            // The small window asks for the sound itself.
            if (inSmallWindow()) return;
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

        private boolean inSmallWindow() {
            Activity activity = screen.get();
            return !gone && activity != null && activity.isInPictureInPictureMode();
        }

        private void check() {
            long now = SystemClock.uptimeMillis();
            if (inSmallWindow()) {
                // Instagram shows the video there. Usually it has started it again before, which ends this.
                if (!released && !reset) VideoPlayer.play(player, RESUME);
                if (session == this) stop();
                return;
            }
            if (!gone && now - startedAt >= VISIBLE_MS) {
                stop();
                return;
            }
            int position = VideoPlayer.innerPositionOf(inner);
            if (position != this.position) {
                // From the start again, which the notification does not know.
                if (position < this.position) PlaybackService.update();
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
            if (session != this) return;
            try {
                // Also when it should be paused already: nothing else would do it later.
                pauseInner();
            } finally {
                playing = false;
                end();
                if (reset) VideoPlayer.resetInner(inner);
                if (released) VideoPlayer.releaseInner(inner, keep);
            }
        }

        /** The app is opened again: Instagram starts the video that it shows, from here on. */
        void goBack() {
            int position = VideoPlayer.innerPositionOf(inner);
            stop();
            if (position <= 0 || duration <= 0) return;
            resume = new Resume(module, duration, position);
            handler.postDelayed(resume, RESUME_CHECK_MS);
        }

        /** Instagram takes over the inner player as it is. */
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

    /**
     * Instagram remembers where it paused the video, but it went on in the background: the video continues from there.
     */
    private static final class Resume implements Runnable {
        private final String module;
        private final int duration;
        private final int position;
        private final long until = SystemClock.uptimeMillis() + RESUME_MS;

        Resume(String module, int duration, int position) {
            this.module = module;
            this.duration = duration;
            this.position = position;
        }

        @Override
        public void run() {
            if (resume != this) return;
            try {
                Object player = VideoPlayer.last();
                if (player != null && VideoPlayer.isPlaying(player)) {
                    int now = VideoPlayer.positionOf(player);
                    if (now > 0) {
                        resume = null;
                        // The length is the only thing that is known about the video itself.
                        if (VideoPlayer.durationOf(player) == duration && module.equals(VideoPlayer.module(player))
                                && Math.abs(now - position) > RESUME_DIFFERENCE_MS) VideoPlayer.seek(player, position);
                        return;
                    }
                }
                if (SystemClock.uptimeMillis() < until) {
                    handler.postDelayed(this, RESUME_CHECK_MS);
                } else {
                    resume = null;
                }
            } catch (Exception ex) {
                resume = null;
                Logger.printException(() -> "Could not continue the video", ex);
            }
        }
    }

    private static final class Screens implements Application.ActivityLifecycleCallbacks {
        /** Before the fragments of the screen, which pause their videos. */
        @Override
        public void onActivityPaused(@NonNull Activity activity) {
            left = new WeakReference<>(activity);
            leftAt = SystemClock.uptimeMillis();
            resume = null;
        }

        @Override
        public void onActivityStarted(@NonNull Activity activity) {
            if (session == null) return;
            // Another screen of Instagram, or the one of the video before it is in front again.
            if (session.screen.get() != activity) session.stop();
            // The small window does not get to the front.
            else if (activity.isInPictureInPictureMode()) session.goBack();
        }

        @Override
        public void onActivityResumed(@NonNull Activity activity) {
            left = new WeakReference<>(null);
            if (session == null) return;
            // Before the fragments of the screen, which start their videos.
            if (session.screen.get() == activity) session.goBack();
            else session.stop();
        }

        @Override
        public void onActivityStopped(@NonNull Activity activity) {
            if (session != null) {
                if (session.screen.get() == activity) session.gone = true;
            } else if (activity.isInPictureInPictureMode() && !isScreenOn(activity)) {
                // The small window was left some time ago. Its fragments pause their videos after this.
                left = new WeakReference<>(activity);
                leftAt = SystemClock.uptimeMillis();
            }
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
