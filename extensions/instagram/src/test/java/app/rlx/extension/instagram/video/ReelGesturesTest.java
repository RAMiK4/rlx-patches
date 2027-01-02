/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Context;
import android.media.AudioManager;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.util.ReflectionHelpers;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.Utils;
import app.rlx.extension.instagram.reels.ReelFill;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w400dp-h800dp-mdpi",
        shadows = {TestVideo.Players.class, ReelGesturesTest.Fill.class},
        instrumentedPackages = {"app.rlx.extension.instagram.video", "app.rlx.extension.instagram.reels"})
public class ReelGesturesTest {
    /** How far the reel is turned to the side. */
    private static int turned;

    @Implements(ReelFill.class)
    public static class Fill {
        @Implementation
        protected static int turned() { return turned; }
    }

    private Activity host;
    private Reels reels;
    private TestVideo video;

    /** The patched layout around the pages. */
    private static final class Reels extends FrameLayout {
        final List<String> touches = new ArrayList<>();

        Reels(Context context) {
            super(context);
        }

        @Override
        public boolean dispatchTouchEvent(MotionEvent event) {
            if (ReelEdgeSwipes.onTouch(this, event)) return true;
            touches.add(MotionEvent.actionToString(event.getAction()).substring("ACTION_".length()));
            return true;
        }
    }

    @Before
    public void setUp() {
        host = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setContext(host.getApplicationContext());
        resetStore();
        reels = new Reels(host);
        video = new TestVideo(host, "clips_viewer_clips_tab", 60_000);
        reels.addView(video.view);
        host.setContentView(reels);
        idle();
        video.position = 30_000;
        video.play();
    }

    @After
    public void tearDown() {
        turned = 0;
        ReflectionHelpers.setStaticField(ReelEdgeSwipes.class, "brightness", null);
        ReflectionHelpers.setStaticField(ReelEdgeSwipes.class, "included", false);
        resetStore();
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static void wait(int milliseconds) {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(milliseconds));
    }

    private boolean doubleTap(float x) {
        return ReelSkip.onDoubleTap(video.view, MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, x, 300, 0));
    }

    private boolean touch(int action, float x, float y) {
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) downAt = now;
        return reels.dispatchTouchEvent(MotionEvent.obtain(downAt, now, action, x, y, 0));
    }

    private long downAt;

    private void swipe(float x, float fromY, float toY) {
        touch(MotionEvent.ACTION_DOWN, x, fromY);
        float step = toY > fromY ? 30 : -30;
        touch(MotionEvent.ACTION_MOVE, x, fromY + step);
        touch(MotionEvent.ACTION_MOVE, x, toY + step);
        touch(MotionEvent.ACTION_UP, x, toY + step);
    }

    private AudioManager audio() {
        return host.getSystemService(AudioManager.class);
    }

    /** Across the screen, which is up and down on a turned video. */
    private void swipeAcross(float y, float fromX, float toX) {
        touch(MotionEvent.ACTION_DOWN, fromX, y);
        float step = toX > fromX ? 30 : -30;
        touch(MotionEvent.ACTION_MOVE, fromX + step, y);
        touch(MotionEvent.ACTION_MOVE, toX + step, y);
        touch(MotionEvent.ACTION_UP, toX + step, y);
    }

    private float brightness() {
        return host.getWindow().getAttributes().screenBrightness;
    }

    @Test
    public void nothingChangesWhenItIsOff() {
        SharedPref.setBooleanPref(ReelSkip.DOUBLE_TAP_SKIP.key, false);
        SharedPref.setBooleanPref(ReelEdgeSwipes.BRIGHTNESS.key, false);
        SharedPref.setBooleanPref(ReelEdgeSwipes.VOLUME.key, false);
        assertFalse(doubleTap(10));
        assertFalse(doubleTap(390));
        int volume = audio().getStreamVolume(AudioManager.STREAM_MUSIC);
        swipe(5, 400, 200);
        swipe(395, 400, 200);
        assertEquals(List.of("DOWN", "MOVE", "MOVE", "UP", "DOWN", "MOVE", "MOVE", "UP"), reels.touches);
        assertEquals(volume, audio().getStreamVolume(AudioManager.STREAM_MUSIC));
        assertEquals(-1, brightness(), 0);
        assertTrue(video.calls.isEmpty());
    }

    @Test
    public void skipsAtTheSidesAndLikesInTheMiddle() {
        SharedPref.setBooleanPref(ReelSkip.DOUBLE_TAP_SKIP.key, true);
        assertFalse(doubleTap(200));
        assertTrue(doubleTap(50));
        wait(2000);
        assertTrue(doubleTap(350));
        assertEquals(List.of("seek 20000", "seek 40000"), video.calls);
    }

    @Test
    public void skipsInTheVideosOfAProfileButNotInTheHomeFeed() {
        SharedPref.setBooleanPref(ReelSkip.DOUBLE_TAP_SKIP.key, true);
        MotionEvent tap = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 140, 300, 0);
        for (String module : List.of("feed_timeline", "single_media_feed", "clips_viewer_clips_tab")) {
            video.module = module;
            assertFalse(module, ReelSkip.onPostDoubleTap(video.view, tap));
        }
        video.module = "feed_contextual_profile";
        assertTrue(ReelSkip.onPostDoubleTap(video.view, tap));
        assertEquals(List.of("seek 20000"), video.calls);
    }

    @Test
    public void gesturesTurnWithTheVideo() {
        SharedPref.setBooleanPref(ReelSkip.DOUBLE_TAP_SKIP.key, true);
        SharedPref.setBooleanPref(ReelEdgeSwipes.BRIGHTNESS.key, true);
        SharedPref.setBooleanPref(ReelEdgeSwipes.VOLUME.key, true);
        MotionEvent top = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 200, 60, 0);
        turned = 90; // The left of the video is at the top of the screen, and up is to the right.
        assertTrue(ReelSkip.onDoubleTap(video.view, top));
        swipeAcross(60, 60, 330);
        assertEquals(1, brightness(), 0.1f);
        swipeAcross(60, 330, 10);
        assertEquals(0.01f, brightness(), 0.01f);
        wait(2000);

        turned = -90;
        assertTrue(ReelSkip.onDoubleTap(video.view, top));
        assertEquals(List.of("seek 20000", "seek 40000"), video.calls);
        audio().setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        swipeAcross(60, 330, 10);
        assertEquals(audio().getStreamMaxVolume(AudioManager.STREAM_MUSIC),
                audio().getStreamVolume(AudioManager.STREAM_MUSIC));
    }

    @Test
    public void addsUpFastSkips() {
        SharedPref.setBooleanPref(ReelSkip.DOUBLE_TAP_SKIP.key, true);
        doubleTap(350);
        wait(400);
        doubleTap(350);
        assertEquals("the player is not there yet", List.of("seek 40000", "seek 50000"), video.calls);
    }

    @Test
    public void staysInTheVideo() {
        assertEquals(0, ReelSkip.target(4000, 60_000, -1));
        assertEquals(59_500, ReelSkip.target(55_000, 60_000, 1));
        assertEquals("not back", 59_900, ReelSkip.target(59_900, 60_000, 1));
        assertEquals(0, ReelSkip.target(0, 300, 1));
    }

    @Test
    public void onlyAReelWithAVideoCanBeSkipped() {
        SharedPref.setBooleanPref(ReelSkip.DOUBLE_TAP_SKIP.key, true);
        video.duration = 0;
        assertFalse("photos", doubleTap(10));
        video.duration = 60_000;
        video.module = "feed_timeline";
        assertFalse(doubleTap(10));
        video.module = "clips_viewer_clips_tab";
        video.view.setVisibility(View.GONE);
        assertFalse("another reel", doubleTap(10));
    }

    @Test
    public void rightEdgeChangesTheVolume() {
        SharedPref.setBooleanPref(ReelEdgeSwipes.VOLUME.key, true);
        SharedPref.setBooleanPref(ReelEdgeSwipes.BRIGHTNESS.key, false);
        int max = audio().getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        audio().setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0);
        swipe(395, 600, 600 - reels.getHeight() * 0.3f);
        assertEquals(Math.round(max / 2f), audio().getStreamVolume(AudioManager.STREAM_MUSIC));
        assertEquals("the page does not move", List.of("DOWN", "CANCEL"), reels.touches);
        swipe(395, 200, 680);
        assertEquals(0, audio().getStreamVolume(AudioManager.STREAM_MUSIC));
        swipe(5, 600, 80);
        assertEquals("the left one has its own switch", -1, brightness(), 0);
    }

    @Test
    public void leftEdgeChangesTheBrightnessOfReels() {
        SharedPref.setBooleanPref(ReelEdgeSwipes.BRIGHTNESS.key, true);
        swipe(5, 200, 680);
        assertEquals(0.01f, brightness(), 0.001f);
        swipe(5, 600, 80);
        assertEquals(1, brightness(), 0.1f);

        reels.setVisibility(View.GONE);
        reels.getViewTreeObserver().dispatchOnGlobalLayout();
        assertEquals("another tab", -1, brightness(), 0);
        reels.setVisibility(View.VISIBLE);
        reels.getViewTreeObserver().dispatchOnGlobalLayout();
        assertEquals(1, brightness(), 0.1f);
        host.setContentView(new View(host));
        idle();
        assertEquals("closed", -1, brightness(), 0);
    }

    @Test
    public void leftEdgeIsWiderThanTheBackGesture() {
        SharedPref.setBooleanPref(ReelEdgeSwipes.BRIGHTNESS.key, true);
        swipe(50, 600, 80);
        assertEquals(1, brightness(), 0.1f);
        swipe(60, 200, 680);
        assertEquals("further inside", 1, brightness(), 0.1f);
    }

    /** The thumb of the other hand reaches over the screen. */
    @Test
    public void swipesMayBeCurved() {
        SharedPref.setBooleanPref(ReelEdgeSwipes.BRIGHTNESS.key, true);
        touch(MotionEvent.ACTION_DOWN, 10, 600);
        touch(MotionEvent.ACTION_MOVE, 22, 598);
        touch(MotionEvent.ACTION_MOVE, 40, 570);
        touch(MotionEvent.ACTION_MOVE, 70, 60);
        touch(MotionEvent.ACTION_UP, 70, 60);
        assertEquals(1, brightness(), 0.1f);
    }

    @Test
    public void changesTheBrightnessOfTheScreenInFront() {
        ReelEdgeSwipes.enable();
        host = Robolectric.buildActivity(Activity.class).setup().get();
        reels = new Reels(host.getApplicationContext());
        host.setContentView(reels);
        idle();
        SharedPref.setBooleanPref(ReelEdgeSwipes.BRIGHTNESS.key, true);
        swipe(5, 600, 80);
        assertEquals(1, brightness(), 0.1f);
    }

    @Test
    public void holdingAtTheRightEdgeIsLikeAtTheLeftOne() {
        SharedPref.setBooleanPref(ReelHold.RIGHT_SIDE.key, false);
        assertEquals("off", 390, ReelHold.edge(390), 0);
        SharedPref.setBooleanPref(ReelHold.RIGHT_SIDE.key, true);
        assertEquals(20, ReelHold.edge(20), 0);
        assertEquals("on the buttons", 0, ReelHold.edge(390), 0);
        assertEquals("next to them", 24, ReelHold.edge(320), 0);
        assertEquals("with more pixels", 48, ReelHold.edge(640, 800, 2), 0);
        assertTrue("the middle has the menu", ReelHold.edge(220) > 100);
    }

    @Test
    public void startsWithTheBrightnessOfTheSystem() {
        assertEquals(0.5f, ReelEdgeSwipes.fromSetting(128), 0.01f);
        assertEquals(1, ReelEdgeSwipes.fromSetting(255), 0);
        assertEquals("a device with more steps", 0.5f, ReelEdgeSwipes.fromSetting(1024), 0.01f);
        assertEquals(1, ReelEdgeSwipes.fromSetting(100_000), 0);

        SharedPref.setBooleanPref(ReelEdgeSwipes.BRIGHTNESS.key, true);
        Settings.System.putInt(host.getContentResolver(), Settings.System.SCREEN_BRIGHTNESS, 128);
        swipe(5, 400, 400 - reels.getHeight() * 0.06f);
        assertEquals("a bit more", 0.64f, brightness(), 0.05f);
    }

    @Test
    public void leavesOtherTouchesToInstagram() {
        SharedPref.setBooleanPref(ReelEdgeSwipes.BRIGHTNESS.key, true);
        SharedPref.setBooleanPref(ReelEdgeSwipes.VOLUME.key, true);
        swipe(200, 600, 200);
        swipe(5, 40, 300);
        swipe(5, reels.getHeight() - 20, 300);
        // To the side.
        touch(MotionEvent.ACTION_DOWN, 5, 400);
        touch(MotionEvent.ACTION_MOVE, 100, 420);
        touch(MotionEvent.ACTION_MOVE, 100, 100);
        touch(MotionEvent.ACTION_UP, 100, 100);
        // Held: the reel plays faster.
        touch(MotionEvent.ACTION_DOWN, 5, 400);
        wait(800);
        touch(MotionEvent.ACTION_MOVE, 5, 300);
        touch(MotionEvent.ACTION_UP, 5, 300);
        // A tap.
        touch(MotionEvent.ACTION_DOWN, 5, 400);
        touch(MotionEvent.ACTION_UP, 5, 400);
        assertFalse(reels.touches.contains("CANCEL"));
        assertEquals(4 * 4 + 3 + 2, reels.touches.size());
        assertEquals(-1, brightness(), 0);
    }

    /** The view around the video is enlarged or turned, not the video itself. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    public void findsAVideoThatIsTurnedOrEnlarged() {
        reels.removeAllViews();
        FrameLayout target = new FrameLayout(host);
        target.addView(video.view);
        int width = reels.getWidth();
        int height = reels.getHeight();
        reels.addView(target);
        int[] place = new int[2];
        reels.getLocationOnScreen(place);
        target.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(width * 9 / 16, View.MeasureSpec.EXACTLY));
        int top = (height - width * 9 / 16) / 2;
        target.layout(0, top, width, top + width * 9 / 16);
        assertNull(VideoPlayer.at(video.view, width / 2f, place[1] + 20));

        float scale = (float) height / width;
        target.setScaleX(scale);
        target.setScaleY(scale);
        for (int degrees : new int[]{90, -90}) {
            target.setRotation(degrees);
            turned = degrees;
            for (float y : new float[]{20, height / 2f, height - 20}) {
                assertEquals(degrees + " at " + y, video, VideoPlayer.at(video.view, width / 2f, place[1] + y));
            }
            video.calls.clear();
            wait(2000);
            assertTrue(ReelSkip.onDoubleTap(video.view,
                    MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, width / 2f, place[1] + height * 0.1f, 0)));
            assertEquals(degrees > 0 ? "[seek 20000]" : "[seek 40000]", video.calls.toString());
        }
    }
}
