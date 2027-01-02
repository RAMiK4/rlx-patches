/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.MotionEvent;
import android.widget.FrameLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w400dp-h800dp-mdpi",
        shadows = {TestVideo.Players.class, FeedTapTest.Feed.class, BackgroundPlaybackTest.Icons.class},
        instrumentedPackages = {"app.rlx.extension.instagram.video", "app.morphe.extension.shared"})
public class FeedTapTest {
    private FrameLayout media;
    private TestVideo video;
    private boolean[] paused;

    /** The feed plays its videos with the player it has at the moment. */
    @Implements(FeedTap.class)
    public static class Feed {
        @Implementation
        protected static void setPlaying(Object controller, boolean play) {
            TestVideo video = (TestVideo) ((Object[]) controller)[0];
            if (play) video.play(); else video.pause("tapped");
        }

        @Implementation
        protected static Object video(Object controller) { return ((Object[]) controller)[1]; }

        @Implementation
        protected static void setPaused(Object state, boolean paused) { ((boolean[]) state)[0] = paused; }
    }

    private Object[] controller;

    @Before
    public void setUp() {
        Activity host = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setContext(host.getApplicationContext());
        resetStore();
        TestVideo.clear();
        video = new TestVideo(host, "feed_timeline", 60_000);
        media = new FrameLayout(host);
        media.addView(video.view);
        host.setContentView(media);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        video.play();
        controller = new Object[] {video, "1"};
        FeedTap.onController(controller, video);
        FeedTap.onController(controller, null);
        paused = new boolean[1];
        ReflectionHelpers.setStaticField(FeedTap.class, "pausedVideo", null);
    }

    /** As Instagram does when the feed has moved. */
    private void feedStarts() {
        if (!FeedTap.staysPaused(controller)) video.play();
    }

    @Test
    public void staysPausedUntilTheUserPlaysIt() {
        tap(200, 400);
        feedStarts();
        video.play(); // Ready again, such as after another screen.
        assertEquals(TestVideo.State.PAUSED, video.state);

        controller[1] = null;
        assertFalse("there is nothing to start", FeedTap.staysPaused(controller));
        controller[1] = new String("1");
        feedStarts();
        assertEquals("no video in between", TestVideo.State.PAUSED, video.state);

        tap(200, 400);
        assertEquals(TestVideo.State.PLAYING, video.state);
        video.pause("scroll");
        feedStarts();
        assertEquals(TestVideo.State.PLAYING, video.state);
    }

    @Test
    public void showsThatItIsPaused() {
        int views = media.getChildCount();
        tap(200, 400);
        assertEquals(views + 1, media.getChildCount());
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMinutes(1));
        feedStarts();
        assertEquals("it stays", views + 1, media.getChildCount());
        tap(200, 400);
        assertEquals(views, media.getChildCount());

        tap(200, 400);
        controller[1] = "2";
        feedStarts();
        assertEquals("another video", views, media.getChildCount());
    }

    @Test
    public void theNextVideoStartsByItself() {
        tap(200, 400);
        controller[1] = "2";
        feedStarts();
        assertEquals(TestVideo.State.PLAYING, video.state);
        controller[1] = "1";
        video.pause("scroll");
        feedStarts();
        assertEquals("also when the user comes back", TestVideo.State.PLAYING, video.state);
    }

    @Test
    public void nothingStaysPausedWhenItIsOff() {
        tap(200, 400);
        SharedPref.setBooleanPref(FeedTap.TAP_TO_PAUSE.key, false);
        feedStarts();
        assertEquals(TestVideo.State.PLAYING, video.state);
    }

    @After
    public void tearDown() {
        TestVideo.clear();
        resetStore();
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private boolean tap(float x, float y) {
        return FeedTap.onTap(media, MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, y, 0), paused);
    }

    @Test
    public void nothingChangesWhenItIsOff() {
        SharedPref.setBooleanPref(FeedTap.TAP_TO_PAUSE.key, false);
        assertFalse(tap(200, 400));
        assertEquals(TestVideo.State.PLAYING, video.state);
    }

    @Test
    public void theMiddlePausesAndPlays() {
        assertTrue(tap(200, 400));
        assertEquals(TestVideo.State.PAUSED, video.state);
        assertTrue("the feed does not start it again", paused[0]);
        assertTrue(tap(260, 300));
        assertEquals(TestVideo.State.PLAYING, video.state);
        assertFalse(paused[0]);
    }

    @Test
    public void otherTapsAreForInstagram() {
        for (float[] point : List.of(new float[] {60, 400}, new float[] {340, 400}, new float[] {200, 120},
                new float[] {200, 700}, new float[] {390, 790})) assertFalse(tap(point[0], point[1]));
        TestVideo reel = new TestVideo(media.getContext(), "clips_viewer_clips_tab", 30_000);
        media.addView(reel.view);
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
        reel.play();
        assertFalse("reels have their own", tap(200, 400));
        media.removeView(reel.view);
        TestVideo.clear();
        assertFalse("a photo", tap(200, 400));
        assertEquals(TestVideo.State.PLAYING, video.state);
    }
}
