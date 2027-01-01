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

import java.util.ArrayList;
import java.util.List;

/** A video with its player, and what the patch fills in to use it. */
final class TestVideo {
    final View view;
    final Object inner = new Object();
    String module;
    String state = "PLAYING";
    int position;
    int duration;
    float volume = 1;
    float speed = 1;
    boolean innerPlaying = true;
    final List<String> calls = new ArrayList<>();

    TestVideo(Context context, String module, int duration) {
        view = new View(context);
        this.module = module;
        this.duration = duration;
    }

    /** As the patched player does it. */
    void pause(String reason) {
        if (!BackgroundPlayback.keepPlaying(inner, reason)) innerPlaying = false;
        state = "PAUSED";
    }

    void play() {
        VideoPlayer.onPlay(this);
        state = "PLAYING";
        innerPlaying = true;
    }

    static final List<TestVideo> videos = new ArrayList<>();

    private static TestVideo withInner(Object inner) {
        for (TestVideo video : videos) if (video.inner == inner) return video;
        throw new AssertionError();
    }

    @Implements(VideoPlayer.class)
    public static class Players {
        @Implementation
        protected static int position(Object player) { return ((TestVideo) player).position; }

        @Implementation
        protected static int duration(Object player) {
            int duration = ((TestVideo) player).duration;
            if (duration == 0) throw new IllegalStateException("Required value was null.");
            return duration;
        }

        @Implementation
        protected static View view(Object player) { return ((TestVideo) player).view; }

        @Implementation
        protected static Object state(Object player) { return ((TestVideo) player).state; }

        @Implementation
        protected static void seek(Object player, int position) { ((TestVideo) player).calls.add("seek " + position); }

        @Implementation
        protected static float volume(Object player) { return ((TestVideo) player).volume; }

        @Implementation
        protected static String module(Object player) { return ((TestVideo) player).module; }

        @Implementation
        protected static Object inner(Object player) { return ((TestVideo) player).inner; }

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
