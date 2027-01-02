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
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.preference.PreferenceGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.shared.Logger;

/**
 * Keeps the sound of a reel or of a video in the feed when the app goes to the background or the screen is turned off,
 * with buttons to pause and to stop it ({@link PlaybackControls}).
 * <p>
 * Instagram pauses the video as always, but that does not reach the inner player. So the app is in the state it
 * expects when it is opened again, and goes on by itself. Another screen of Instagram also pauses the one before it:
 * the video is then paused here, a moment later.
 * <p>
 * Instagram believes that the inner player is paused and does not pause it again, and it may use another one when the
 * app is opened again. So the inner player is always paused here at the end, unless Instagram has started the same one.
 * <p>
 * Instagram does not pause a video that is still loading, which then starts in the background. So nothing starts while
 * no screen of Instagram is visible, and what still plays then is paused, unless it is the video to listen to.
 */
@SuppressWarnings("unused")
public final class BackgroundPlayback {

    public static final BooleanSetting BACKGROUND =
            new BooleanSetting("rlx_video_background", false, NOT_REQUIRED);

    /** Why Instagram pauses a video when its screen is left. */
    private static final String SCREEN_LEFT = "fragment_paused";
    private static final String RESUME = "resume";
    /** The states of a player before its video is ready. */
    private static final Set<String> LOADING = new HashSet<>(Arrays.asList("PREPARING", "PREPARED"));

    private static final int CHECK_MS = 1000;
    /** Instagram pauses the video at once or shortly after the screen is left. */
    private static final int LEAVE_MS = 1000;
    /** A screen that is still visible after this time was not left, such as under a question of Android. */
    @VisibleForTesting
    static final int VISIBLE_MS = 3000;
    /** Without progress for this long, something has paused the inner player, and it is started again once. */
    @VisibleForTesting
    static final int SILENT_MS = 2500;
    /** Without progress for this long, the video is over or there is no connection. */
    @VisibleForTesting
    static final int STUCK_MS = 20_000;
    /** A video that is paused for this long is forgotten. */
    @VisibleForTesting
    static final int PAUSED_MS = 5 * 60_000;
    /** Instagram may give the sound back when it pauses: taking it before that would count as another app. */
    private static final int AUDIO_FOCUS_DELAY_MS = 500;
    /** How long a video may take to start again after the app was opened, and how often that is checked. */
    private static final int RESUME_MS = 4000;
    private static final int RESUME_CHECK_MS = 50;
    /** Instagram turns the sound on by itself until then. */
    private static final int SOUND_MS = 800;
    /** A smaller difference to the position in the background is not worth a jump. */
    private static final int RESUME_DIFFERENCE_MS = 300;
    /** When to look for videos that still play after the last screen was left. */
    @VisibleForTesting
    static final int[] HIDDEN_CHECKS_MS = {300, 1500};
    /** A video that was loading when the app was left may take this long to start. */
    @VisibleForTesting
    static final int LOADING_MS = 8000;

    private static final Handler handler = new Handler(Looper.getMainLooper());

    /**
     * Set when the patch is included, from the settings initialization of Piko.
     */
    private static boolean included;

    /** The screen that was left last, until one of Instagram is in front again. */
    @NonNull
    private static WeakReference<Activity> left = new WeakReference<>(null);
    private static long leftAt;
    /** The last video, if it was still loading when the screen was left. */
    @NonNull
    private static WeakReference<Object> loading = new WeakReference<>(null);
    /** The video that played when the screen was left, and its length. */
    @NonNull
    private static WeakReference<Object> heard = new WeakReference<>(null);
    private static int heardDuration;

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
        included = true;
        Screens.follow();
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
                // Instagram cleans up in the background. The user can not pause it from there.
                if (!active.pausing) PlaybackLog.add("still plays after " + reason);
                return !active.pausing;
            }
            return active == null && begin(inner, reason);
        } catch (Exception ex) {
            PlaybackLog.add("no background playback", ex);
            Logger.printException(() -> "Could not play in the background", ex);
            if (session != null) session.end();
            return false;
        }
    }

    private static boolean isLeaving() {
        return left.get() != null && SystemClock.uptimeMillis() - leftAt <= LEAVE_MS;
    }

    /**
     * The video goes on in the background, if the app is being left and this is the video to listen to.
     *
     * @param reason Why Instagram ends it. Reels that were opened a moment ago get another one than
     *               {@link #SCREEN_LEFT}, or are taken away without a pause.
     */
    private static boolean begin(Object inner, String reason) {
        boolean screenLeft = SCREEN_LEFT.equals(reason);
        if (!screenLeft && !isLeaving() || !SharedPref.getBooleanPref(BACKGROUND)) return false;
        Activity screen = left.get();
        if (!isLeaving() || !canLeave(screen)) {
            PlaybackLog.add("paused, not left");
            return false;
        }
        Object player = VideoPlayer.withInner(inner);
        // A video that is scrolled away at the same time.
        if (!screenLeft && (player == null || player != heard.get())) {
            PlaybackLog.add("another video ends: " + reason);
            return false;
        }
        if (!screenLeft) PlaybackLog.add("left with " + reason);
        if (player == null || !isFollowed(player)) {
            PlaybackLog.add("paused, " + (player == null ? "unknown" : VideoPlayer.module(player)));
            return false;
        }
        // Videos in the feed are muted most of the time: there is nothing to listen to.
        if (!VideoPlayer.isPlaying(player) && player != heard.get() || VideoPlayer.volume(player) <= 0) {
            PlaybackLog.add("paused, nothing to listen to: " + VideoPlayer.stateName(player)
                    + ", volume " + VideoPlayer.volume(player));
            return false;
        }

        session = new Session(screen.getApplicationContext(), screen, player, inner);
        if (session.duration == 0 && player == heard.get()) session.duration = heardDuration;
        session.start();
        return true;
    }

    /** A video that still plays is ended by Instagram: what its state says does not count after that. */
    static void onEnd(Object player) {
        if (Looper.myLooper() == Looper.getMainLooper() && isLeaving() && player == VideoPlayer.last()) hear(player);
    }

    private static void hear(@Nullable Object player) {
        heard = new WeakReference<>(player);
        heardDuration = player == null ? 0 : VideoPlayer.durationOf(player);
    }

    private static boolean isFollowed(Object player) {
        return VideoPlayer.isReel(player) || VideoPlayer.isFeed(player);
    }

    private static boolean canLeave(Activity screen) {
        // The small window goes on by itself, see SmallWindow.
        return !screen.isFinishing() && !screen.isChangingConfigurations() && !screen.isInPictureInPictureMode();
    }

    /**
     * Injection point: Instagram changes the volume of an inner player. It mutes the video when something else gets
     * the sound, also when that is the playback in the background.
     *
     * @return If the volume stays as it is.
     */
    public static boolean keepVolume(Object inner, float volume) {
        Session active = session;
        if (active == null || active.inner != inner) return false;
        PlaybackLog.add("volume stays, not " + volume);
        return true;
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
            if (!included || Looper.myLooper() != Looper.getMainLooper()) return false;
            if (session == null && isLeaving()) begin(inner, release ? "release" : "reset");
            Session active = session;
            if (active == null || active.inner != inner) return false;
            PlaybackLog.add(release ? "given back later" : "reset later");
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

    /**
     * If this video has to wait, because the screen with it is not visible. Instagram starts it again when the app is
     * opened.
     */
    static boolean refuses(Object player) {
        if (Looper.myLooper() != Looper.getMainLooper() || VideoPlayer.isSmallWindow(player)) return false;
        Session active = session;
        if (active != null) {
            if (!active.isGone() || active.isStarting(player)) return false;
        } else if (!included || !Screens.areHidden() || !isFollowed(player) || startLate(player)) {
            return false;
        }
        PlaybackLog.add("not in the background: " + VideoPlayer.module(player));
        return true;
    }

    /** The app was left while its video was still loading: it starts in the background. */
    private static boolean startLate(Object player) {
        Activity screen = left.get();
        Object inner = VideoPlayer.inner(player);
        if (loading.get() != player || inner == null || screen == null || !canLeave(screen)
                || SystemClock.uptimeMillis() - leftAt > LOADING_MS || VideoPlayer.volume(player) <= 0
                || !SharedPref.getBooleanPref(BACKGROUND)) return false;
        PlaybackLog.add("starts in the background");
        session = new Session(screen.getApplicationContext(), screen, player, inner);
        session.starting = true;
        session.start();
        return true;
    }

    /**
     * What still plays after the last screen was left. Its pause got lost on the way, or it has started meanwhile.
     *
     * @param before Where the videos were the last time.
     */
    private static void checkHidden(Map<Object, Integer> before) {
        if (!Screens.areHidden()) return;
        for (Object player : VideoPlayer.players()) {
            try {
                Object inner = VideoPlayer.inner(player);
                if (inner == null || VideoPlayer.isSmallWindow(player) || !isFollowed(player)
                        || session != null && session.inner == inner) continue;
                int position = VideoPlayer.innerPositionOf(inner);
                Integer last = before.put(inner, position);
                if (VideoPlayer.isPlaying(player)) {
                    PlaybackLog.add("still plays: " + VideoPlayer.module(player));
                    // This can be the video to listen to.
                    VideoPlayer.pause(player, SCREEN_LEFT);
                } else if (last != null && last != position) {
                    PlaybackLog.add("still plays inside: " + VideoPlayer.module(player)
                            + ", " + VideoPlayer.stateName(player));
                    VideoPlayer.pauseInner(inner, SCREEN_LEFT);
                }
            } catch (Exception ex) {
                PlaybackLog.add("still plays", ex);
                Logger.printException(() -> "Could not pause a video in the background", ex);
            }
        }
    }

    /**
     * The next video that plays goes on from here, if it is the same one.
     *
     * @param module The screen of the video, or null for any page of Reels.
     */
    static void continueFrom(@Nullable String module, int duration, int position) {
        resume = new Resume(module, duration, position);
        handler.postDelayed(resume, RESUME_CHECK_MS);
    }

    /** Instagram starts a video: there is never a second one in the background. */
    static void onPlay(Object player) {
        Session active = session;
        if (active == null || Looper.myLooper() != Looper.getMainLooper()
                || active.isStarting(player) && active.isGone()) return;
        PlaybackLog.add("Instagram plays " + VideoPlayer.module(player));
        if (VideoPlayer.inner(player) == active.inner) {
            active.end();
        } else {
            active.stop();
        }
    }

    @VisibleForTesting
    static boolean isActive() {
        return session != null;
    }

    @VisibleForTesting
    static void stop() {
        if (session != null) session.stop();
    }

    // What happens to the screens, see Screens.

    static void onPaused(Activity activity) {
        left = new WeakReference<>(activity);
        leftAt = SystemClock.uptimeMillis();
        resume = null;
        Object last = VideoPlayer.last();
        String state = last == null ? null : VideoPlayer.stateName(last);
        loading = new WeakReference<>(LOADING.contains(state) ? last : null);
        hear("PLAYING".equals(state) ? last : null);
        if (last != null) {
            PlaybackLog.add("left " + VideoPlayer.module(last) + ": " + state + ", volume " + VideoPlayer.volume(last)
                    + (VideoPlayer.inner(last) == null ? ", no inner player" : "")
                    + (SharedPref.getBooleanPref(BACKGROUND) ? "" : ", background off"));
        }
    }

    static void onStarted(Activity activity) {
        heard.clear();
        if (session == null) return;
        // Another screen of Instagram: the one before it will not be seen.
        if (session.screen.get() != activity) session.stop();
        else session.gone = false;
    }

    static void onResumed(Activity activity) {
        left = new WeakReference<>(null);
        if (session == null) return;
        if (session.screen.get() == activity) session.goBack();
        else session.stop();
    }

    static void onStopped(Activity activity) {
        if (session != null && session.screen.get() == activity) session.gone = true;
        if (!included || !Screens.areHidden()) return;
        Map<Object, Integer> positions = new WeakHashMap<>();
        for (int delay : HIDDEN_CHECKS_MS) handler.postDelayed(() -> checkHidden(positions), delay);
    }

    static void onDestroyed(Activity activity) {
        if (session != null && session.screen.get() == activity) session.stop();
    }

    /** One video in the background. */
    private static final class Session
            implements PlaybackControls.Video, Runnable, AudioManager.OnAudioFocusChangeListener {
        final Context context;
        final WeakReference<Activity> screen;
        final Object player;
        final Object inner;
        final AudioManager audio;
        final AudioFocusRequest focus;
        /** What Instagram may forget until the app is opened again. */
        final String module;
        int duration;
        final long startedAt = SystemClock.uptimeMillis();
        /** The screen is not visible anymore. */
        boolean gone = Screens.areHidden();
        /** The video was still loading when the screen was left, and has not started yet. */
        boolean starting;
        boolean playing = true;
        /** The inner player is told to pause from here. */
        boolean pausing;
        /** Something else plays for a moment, such as a call. */
        boolean interrupted;
        /** The inner player asks for the sound by itself, and pauses when something else has it. */
        boolean innerHasSound;
        /** What Instagram wanted to do with the inner player since then. */
        boolean reset;
        boolean released;
        boolean keep;
        int position = -1;
        long changedAt = startedAt;

        Session(Context context, Activity screen, Object player, Object inner) {
            this.context = context;
            this.screen = new WeakReference<>(screen);
            this.player = player;
            this.inner = inner;
            module = VideoPlayer.module(player);
            duration = VideoPlayer.durationOf(player);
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
            PlaybackLog.add("background playback of " + module + ", screen " + (isScreenOn() ? "on" : "off"));
            PlaybackControls.show(context, this);
            handler.postDelayed(this::takeSound, AUDIO_FOCUS_DELAY_MS);
            handler.postDelayed(this, CHECK_MS);
        }

        boolean isStarting(Object player) {
            return starting && VideoPlayer.inner(player) == inner;
        }

        boolean isGone() {
            Activity activity = screen.get();
            return (gone || !isScreenOn()) && (activity == null || !activity.isInPictureInPictureMode());
        }

        private boolean isScreenOn() {
            return context.getSystemService(PowerManager.class).isInteractive();
        }

        private void takeSound() {
            if (session != this || !playing || innerHasSound) return;
            int result = audio.requestAudioFocus(focus);
            PlaybackLog.add("sound " + result + ", mode " + audio.getMode());
            // During a call. Without one, the video still plays.
            if (result != AudioManager.AUDIOFOCUS_REQUEST_GRANTED && audio.getMode() != AudioManager.MODE_NORMAL) pause();
        }

        @Override
        public void run() {
            if (session != this) return;
            try {
                check();
            } catch (Exception ex) {
                PlaybackLog.add("background playback", ex);
                Logger.printException(() -> "Could not follow the video in the background", ex);
                stop();
            }
            if (session == this) handler.postDelayed(this, CHECK_MS);
        }

        private void check() {
            long now = SystemClock.uptimeMillis();
            if (!gone) {
                Activity activity = screen.get();
                if (activity != null && activity.isInPictureInPictureMode()) {
                    // Instagram shows the video there, and has usually started it before, which ends this.
                    if (!released && !reset) VideoPlayer.play(player, RESUME);
                    if (session == this) stop();
                    return;
                }
                if (!isScreenOn()) {
                    gone = true;
                } else if (now - startedAt >= VISIBLE_MS) {
                    PlaybackLog.add("the screen is still visible");
                    stop();
                    return;
                }
            }
            PlaybackService.retry(context);

            int position = VideoPlayer.innerPositionOf(inner);
            if (position != this.position) {
                if (position > 0 && this.position >= 0) starting = false;
                if (duration == 0) duration = VideoPlayer.durationOf(player);
                // From the start again, which the buttons do not know.
                if (position < this.position) PlaybackControls.update();
                this.position = position;
                if (playing) changedAt = now;
            }
            long still = now - changedAt;
            if (still > (playing ? STUCK_MS : PAUSED_MS)) {
                PlaybackLog.add("nothing happens at " + position);
                stop();
            } else if (playing && still > SILENT_MS && !audio.isMusicActive()
                    && audio.getMode() == AudioManager.MODE_NORMAL) {
                startAgain();
            }
        }

        /** With some accounts the inner player pauses by itself when the sound is taken here. */
        private void startAgain() {
            if (innerHasSound) return;
            innerHasSound = true;
            PlaybackLog.add("starts again at " + position);
            audio.abandonAudioFocusRequest(focus);
            VideoPlayer.playInner(inner, RESUME);
        }

        @Override
        public boolean isPlaying() {
            return playing;
        }

        @Override
        public int position() {
            return VideoPlayer.innerPositionOf(inner);
        }

        @Override
        public int duration() {
            return duration;
        }

        @Override
        public void play() {
            interrupted = false;
            if (playing) return;
            playing = true;
            changedAt = SystemClock.uptimeMillis();
            takeSound();
            if (playing) VideoPlayer.playInner(inner, RESUME);
            PlaybackControls.update();
        }

        @Override
        public void pause() {
            if (!playing) return;
            playing = false;
            changedAt = SystemClock.uptimeMillis();
            pauseInner();
            PlaybackControls.update();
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
        @Override
        public void stop() {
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
            continueFrom(module, duration, position);
        }

        /** Instagram takes over the inner player as it is. */
        void end() {
            if (session != this) return;
            PlaybackLog.add("background playback ends");
            session = null;
            // What happens to the inner player from now on does not start it again.
            heard.clear();
            handler.removeCallbacks(this);
            audio.abandonAudioFocusRequest(focus);
            PlaybackControls.hide(this);
        }

        @Override
        public void onAudioFocusChange(int change) {
            if (session != this) return;
            PlaybackLog.add("sound changes: " + change);
            if (innerHasSound) return;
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
        @Nullable
        private final String module;
        private final int duration;
        private final int position;
        private final long until = SystemClock.uptimeMillis() + RESUME_MS;
        /** The player that goes on, once it is there. */
        @Nullable
        private Object player;

        Resume(@Nullable String module, int duration, int position) {
            this.module = module;
            this.duration = duration;
            this.position = position;
        }

        @Override
        public void run() {
            if (resume != this) return;
            try {
                if (player != null) {
                    resume = null;
                    // Instagram muted it because of the sound in the background.
                    if (VideoPlayer.isPlaying(player) && VideoPlayer.volume(player) <= 0) {
                        PlaybackLog.add("sound on again");
                        VideoPlayer.setVolume(player, 1);
                    }
                } else if (goOn()) {
                    handler.postDelayed(this, SOUND_MS);
                } else if (SystemClock.uptimeMillis() < until) {
                    handler.postDelayed(this, RESUME_CHECK_MS);
                } else {
                    resume = null;
                }
            } catch (Exception ex) {
                resume = null;
                PlaybackLog.add("not continued", ex);
                Logger.printException(() -> "Could not continue the video", ex);
            }
        }

        private boolean goOn() {
            Object player = VideoPlayer.last();
            if (player == null || !VideoPlayer.isPlaying(player)) return false;
            int now = VideoPlayer.positionOf(player);
            if (now <= 0) return false;
            if (module == null ? !VideoPlayer.isReel(player) : !module.equals(VideoPlayer.module(player))) {
                // The player of the small window can still be the last one for a moment.
                if (VideoPlayer.isSmallWindow(player)) return false;
                resume = null;
                return true;
            }
            this.player = player;
            // The length is the only thing that is known about the video itself.
            boolean same = duration > 0 && VideoPlayer.durationOf(player) == duration;
            PlaybackLog.add("continues at " + now + ", was at " + position + (same ? "" : " of another video"));
            if (same && position > 0 && Math.abs(now - position) > RESUME_DIFFERENCE_MS) {
                VideoPlayer.seek(player, position);
            }
            return true;
        }
    }

    /** The settings, in the RLX page of the videos. */
    public static void addSettings(PreferenceGroup group, PreferenceHelper helper) {
        group.addPreference(helper.switchPreference(
                str("piko_rlx_video_background"), str("piko_rlx_video_background_desc"), BACKGROUND));
    }
}
