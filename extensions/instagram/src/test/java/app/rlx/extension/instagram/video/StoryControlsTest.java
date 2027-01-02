/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.app.Activity;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.ReflectionHelpers;

import java.lang.ref.WeakReference;
import java.time.Duration;
import java.util.List;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w400dp-h800dp-mdpi",
        shadows = {TestVideo.Stories.class, StoryControlsTest.Ids.class},
        instrumentedPackages = {"app.rlx.extension.instagram.video", "app.morphe.extension.shared"})
public class StoryControlsTest {
    private static final int COMPOSER = 71;
    private static final int COMPOSER_HEIGHT = 60;

    @Implements(ResourceUtils.class)
    public static class Ids {
        @Implementation
        protected static int getIdentifier(ResourceType type, String name) {
            return name.equals("reel_viewer_message_composer_container") ? COMPOSER : 0;
        }
    }

    private Activity host;
    private FrameLayout content;
    private FrameLayout page;
    private TestVideo video;

    @Before
    public void setUp() {
        host = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setContext(host.getApplicationContext());
        resetStore();
        ReflectionHelpers.setStaticField(StoryVideo.class, "speedIndex", 0);
        ReflectionHelpers.setStaticField(StoryVideo.class, "story", new WeakReference<>(null));
        video = new TestVideo(host, "reel_feed_timeline", 10_000);
        page = new FrameLayout(host);
        page.addView(video.view);
        host.setContentView(page);
        content = host.findViewById(android.R.id.content);
        idle(0);
    }

    @After
    public void tearDown() {
        ReflectionHelpers.setStaticField(StoryControls.class, "current", null);
        resetStore();
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private static void idle(int milliseconds) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds));
    }

    private void turnOn() {
        SharedPref.setBooleanPref(StoryVideo.SEEK_BAR.key, true);
        SharedPref.setBooleanPref(StoryVideo.SPEED_BUTTON.key, true);
    }

    private void play(int milliseconds) {
        for (int i = 0; i < milliseconds; i += 100) {
            video.position += 100;
            idle(100);
        }
    }

    /** The bar and the button, or null. */
    private ViewGroup row() {
        for (int i = 0; i < content.getChildCount(); i++) {
            View child = content.getChildAt(i);
            if (child != page) return (ViewGroup) child;
        }
        return null;
    }

    private VideoSeekBar bar() {
        return (VideoSeekBar) row().getChildAt(0);
    }

    private TextView speed() {
        return (TextView) row().getChildAt(1);
    }

    @Test
    public void nothingChangesWhenItIsOff() {
        SharedPref.setBooleanPref(StoryVideo.SEEK_BAR.key, false);
        SharedPref.setBooleanPref(StoryVideo.SPEED_BUTTON.key, false);
        StoryVideo.onVideo(video, "story");
        play(500);
        assertNull(row());
        assertEquals(1, StoryVideo.speed(1), 0);
        assertEquals(2, StoryVideo.speed(2), 0);
    }

    @Test
    public void isOnlyThereWhileAVideoPlays() {
        turnOn();
        StoryVideo.onVideo(video, "story");
        idle(300);
        assertEquals("not started yet", View.INVISIBLE, row().getVisibility());
        play(500);
        assertEquals(View.VISIBLE, row().getVisibility());
        idle(900);
        assertEquals("held", View.INVISIBLE, row().getVisibility());
        play(500);
        assertEquals(View.VISIBLE, row().getVisibility());

        video.duration = 0;
        play(200);
        assertEquals("a photo or a live video", View.INVISIBLE, row().getVisibility());
    }

    @Test
    public void isRemovedWithTheStories() {
        turnOn();
        StoryVideo.onVideo(video, "story");
        play(500);
        assertNotNull(row());
        page.removeView(video.view);
        idle(200);
        assertEquals(View.INVISIBLE, row().getVisibility());
        idle(5000);
        assertNull(row());
    }

    @Test
    public void staysAboveTheReplyBox() {
        turnOn();
        StoryVideo.onVideo(video, "story");
        play(500);
        int bottom = page.getHeight();
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) row().getLayoutParams();
        int height = VideoSeekBar.height(host);
        assertEquals(bottom - 4 - height, params.topMargin);
        assertEquals(12, params.leftMargin);
        assertEquals(page.getWidth() - 24, params.width);

        View composer = new View(host);
        composer.setId(COMPOSER);
        page.addView(composer, new FrameLayout.LayoutParams(-1, COMPOSER_HEIGHT, Gravity.BOTTOM));
        play(200);
        assertEquals(bottom - COMPOSER_HEIGHT - 4 - height, params.topMargin);
    }

    /** As on a phone: the reply box is a small part of a view that fills the page. */
    @Test
    public void aReplyBoxCanHaveTheSizeOfThePage() {
        turnOn();
        View composer = new View(host);
        composer.setId(COMPOSER);
        page.addView(composer);
        StoryVideo.onVideo(video, "story");
        play(500);
        assertEquals(View.VISIBLE, row().getVisibility());
        FrameLayout.LayoutParams params = (FrameLayout.LayoutParams) row().getLayoutParams();
        assertEquals(page.getHeight() - 4 - VideoSeekBar.height(host), params.topMargin);
    }

    @Test
    public void isNotThereWhileThePageMoves() {
        turnOn();
        StoryVideo.onVideo(video, "story");
        play(500);
        for (int i = 1; i <= 5; i++) {
            page.setPadding(0, i * 30, 0, 0);
            play(100);

        }
        page.setPadding(0, 0, 0, 0);
        play(400);
        assertEquals(View.VISIBLE, row().getVisibility());
    }

    @Test
    public void usesTheNearestReplyBox() {
        View other = new View(host);
        other.setId(COMPOSER);
        page.addView(other);
        FrameLayout story = new FrameLayout(host);
        View mine = new View(host);
        mine.setId(COMPOSER);
        View view = new View(host);
        story.addView(view);
        story.addView(mine);
        page.addView(story);
        assertSame(mine, StoryControls.near(view, COMPOSER));
        assertNull(StoryControls.near(view, 0));
        assertNull(StoryControls.near(view, 72));
    }

    @Test
    public void draggingPausesTheVideoAndGoesOnFromThere() {
        turnOn();
        StoryVideo.onVideo(video, "story");
        play(500);
        VideoSeekBar bar = bar();
        float y = bar.getHeight() - 10;
        float right = bar.getWidth();
        bar.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 20, y, 0));
        bar.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, right / 2, y, 0));
        idle(2000);
        assertEquals("the video is paused now", View.VISIBLE, row().getVisibility());
        bar.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, right, y, 0));
        assertEquals("a moment before the end", List.of("pause", "seek 9900", "resume"), video.calls);
    }

    @Test
    public void theSpeedIsOnlyForOneVideo() {
        turnOn();
        String story = "1";
        StoryVideo.onVideo(video, story);
        play(500);
        assertEquals("1x", speed().getText());
        speed().performClick();
        assertEquals("1.5x", speed().getText());
        assertEquals(1.5f, video.speed, 0);
        assertEquals("after the gesture of Instagram", 1.5f, StoryVideo.speed(1), 0);
        assertEquals("the gesture itself", 2, StoryVideo.speed(2), 0);

        StoryVideo.onVideo(video, new String(story));
        play(500);
        assertEquals("the same video goes on", 1.5f, video.speed, 0);
        speed().performClick();
        assertEquals(2, video.speed, 0);

        StoryVideo.onVideo(video, "2");
        play(500);
        assertEquals("the next one with the same player", 1, video.speed, 0);
        assertEquals("1x", speed().getText());
        assertEquals(1, StoryVideo.speed(1), 0);
        speed().performClick();
        assertEquals(1.5f, video.speed, 0);

        page.removeView(video.view);
        video = new TestVideo(host, "reel_feed_timeline", 5000);
        page.addView(video.view);
        StoryVideo.onVideo(video, "3");
        play(500);
        assertEquals(1, video.speed, 0);
        assertEquals("1x", speed().getText());
        for (int i = 0; i < 3; i++) speed().performClick();
        assertEquals("from 2x to 1x", 1, video.speed, 0);
    }

    @Test
    public void eachPartHasItsOwnSwitch() {
        SharedPref.setBooleanPref(StoryVideo.SEEK_BAR.key, true);
        SharedPref.setBooleanPref(StoryVideo.SPEED_BUTTON.key, false);
        StoryVideo.onVideo(video, "story");
        play(500);
        assertEquals(View.VISIBLE, bar().getVisibility());
        assertEquals(View.GONE, speed().getVisibility());

        SharedPref.setBooleanPref(StoryVideo.SEEK_BAR.key, false);
        SharedPref.setBooleanPref(StoryVideo.SPEED_BUTTON.key, true);
        StoryVideo.onVideo(video, "story");
        play(500);
        assertEquals(View.INVISIBLE, bar().getVisibility());
        assertEquals(View.VISIBLE, speed().getVisibility());
    }
}
