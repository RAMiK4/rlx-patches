/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import android.content.Context;
import android.view.View;

import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** A video with its player, and what the patch fills in to use it. */
final class TestVideo {
    final View view;
    final Object inner = new Object();
    String module;
    /** What the player was made for. */
    String tag = "ig_video_player";
    State state = State.PLAYING;
    int position;
    int duration;
    float volume = 1;
    float speed = 1;
    float innerVolume = 1;
    boolean innerPlaying = true;
    boolean innerReleased;
    /** Instagram has given the inner player back. */
    boolean released;
    final List<String> calls = new ArrayList<>();

    /** As in Instagram, where the text of a state is not its name. */
    enum State {
        PREPARING, PLAYING, PAUSED;

        @Override
        public String toString() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    TestVideo(Context context, String module, int duration) {
        view = new View(context);
        this.module = module;
        this.duration = duration;
    }

    /** As the patched player does it: it does not pass a pause on when it is paused. */
    void pause(String reason) {
        VideoPlayer.onEnd(this);
        if (state != State.PLAYING) return;
        if (!BackgroundPlayback.keepPlaying(inner, reason)) innerPlaying = false;
        state = State.PAUSED;
    }

    /** As Reels do it when they are not visible anymore. */
    void release(String reason) {
        pause(reason);
        if (!BackgroundPlayback.keepPlayer(inner, true, true)) innerReleased = true;
        released = true;
    }

    /** As the one of a reel that was opened a moment ago: its state changes first, and nothing pauses it. */
    void releaseWithoutPause() {
        VideoPlayer.onEnd(this);
        state = State.PAUSED;
        if (!BackgroundPlayback.keepPlayer(inner, true, true)) innerReleased = true;
        released = true;
    }

    void play() {
        if (VideoPlayer.onPlay(this)) return;
        state = State.PLAYING;
        innerPlaying = true;
    }

    void setVolume(float volume) {
        if (!BackgroundPlayback.keepVolume(inner, volume)) innerVolume = volume;
        this.volume = volume;
    }

    boolean isHeard() {
        return innerPlaying && !innerReleased && innerVolume > 0;
    }

    static final List<TestVideo> videos = new ArrayList<>();

    static void clear() {
        videos.clear();
        ReflectionHelpers.<List<?>>getStaticField(VideoPlayer.class, "started").clear();
    }

    /** Started in a way the patch does not see. */
    static void forget() {
        ReflectionHelpers.<List<?>>getStaticField(VideoPlayer.class, "started").clear();
    }

    private static TestVideo withInner(Object inner) {
        for (TestVideo video : videos) if (video.inner == inner) return video;
        throw new AssertionError();
    }

    @Implements(VideoPlayer.class)
    public static class Players {
        @Implementation
        protected static int position(Object player) {
            TestVideo video = (TestVideo) player;
            return video.released ? 0 : video.position;
        }

        @Implementation
        protected static int innerPosition(Object inner) { return withInner(inner).position; }

        @Implementation
        protected static void play(Object player, String reason) { ((TestVideo) player).play(); }

        @Implementation
        protected static void pause(Object player, String reason) { ((TestVideo) player).pause(reason); }

        @Implementation
        protected static void setVolume(Object player, float volume) { ((TestVideo) player).setVolume(volume); }

        @Implementation
        protected static void resizeInner(Object inner) { withInner(inner).calls.add("resize"); }

        @Implementation
        protected static void resetInner(Object inner) { withInner(inner).calls.add("reset"); }

        @Implementation
        protected static void releaseInner(Object inner, boolean keep) { withInner(inner).innerReleased = true; }

        @Implementation
        protected static int duration(Object player) {
            int duration = ((TestVideo) player).duration;
            if (duration == 0) throw new IllegalStateException("Required value was null.");
            return duration;
        }

        @Implementation
        protected static View view(Object player) { return ((TestVideo) player).view; }

        @Implementation
        protected static Enum<?> state(Object player) { return ((TestVideo) player).state; }

        @Implementation
        protected static void seek(Object player, int position) { ((TestVideo) player).calls.add("seek " + position); }

        @Implementation
        protected static float volume(Object player) { return ((TestVideo) player).volume; }

        @Implementation
        protected static String module(Object player) { return ((TestVideo) player).module; }

        @Implementation
        protected static String tag(Object player) { return ((TestVideo) player).tag; }

        @Implementation
        protected static Object inner(Object player) {
            TestVideo video = (TestVideo) player;
            return video.released ? null : video.inner;
        }

        /** The pause of the inner player has the hook of the background playback. */
        @Implementation
        protected static void pauseInner(Object inner, String reason) {
            if (!BackgroundPlayback.keepPlaying(inner, reason)) withInner(inner).innerPlaying = false;
        }

        @Implementation
        protected static void playInner(Object inner, String reason) { withInner(inner).innerPlaying = true; }
    }

    @Implements(StoryVideo.class)
    public static class Stories {
        @Implementation
        protected static Object player(Object stories) { return stories; }

        @Implementation
        protected static View view(Object player) { return ((TestVideo) player).view; }

        @Implementation
        protected static int position(Object player) { return ((TestVideo) player).position; }

        @Implementation
        protected static int duration(Object player) { return ((TestVideo) player).duration; }

        @Implementation
        protected static void seek(Object player, int position) { ((TestVideo) player).calls.add("seek " + position); }

        @Implementation
        protected static void pause(Object player, String reason) { ((TestVideo) player).calls.add("pause"); }

        @Implementation
        protected static void resume(Object player, String reason) { ((TestVideo) player).calls.add("resume"); }

        @Implementation
        protected static void setSpeed(Object player, float speed) {
            ((TestVideo) player).speed = StoryVideo.speed(speed);
        }
    }
}
