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
import android.view.MotionEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w400dp-h800dp-mdpi",
        shadows = TestVideo.Players.class, instrumentedPackages = "app.rlx.extension.instagram.video")
public class FeedSeekBarTest {
    private Activity host;
    private LinearLayout feed;
    private FrameLayout post;
    private TestVideo video;

    @Before
    public void setUp() {
        host = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setContext(host.getApplicationContext());
        resetStore();
        feed = new LinearLayout(host);
        feed.setOrientation(LinearLayout.VERTICAL);
        host.setContentView(feed);
        video = new TestVideo(host, "feed_timeline", 10_000);
        post = post(video);
        idle();
    }

    @After
    public void tearDown() {
        ReflectionHelpers.setStaticField(FeedSeekBar.class, "current", null);
        resetStore();
    }

    private static void resetStore() {
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
    }

    private static void idle() {
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private FrameLayout post(TestVideo video) {
        FrameLayout post = new FrameLayout(host);
        post.addView(video.view);
        feed.addView(post, new LinearLayout.LayoutParams(-1, 300));
        return post;
    }

    private static VideoSeekBar bar(FrameLayout post) {
        View last = post.getChildAt(post.getChildCount() - 1);
        return last instanceof VideoSeekBar ? (VideoSeekBar) last : null;
    }

    private void progress(TestVideo video, int position) {
        FeedSeekBar.onProgress(video, position, video.duration);
        idle();
    }

    @Test
    public void nothingChangesWhenItIsOff() {
        SharedPref.setBooleanPref(FeedSeekBar.SEEK_BAR.key, false);
        progress(video, 1000);
        assertNull(bar(post));
    }

    @Test
    public void showsAndChangesThePosition() {
        SharedPref.setBooleanPref(FeedSeekBar.SEEK_BAR.key, true);
        progress(video, 1000);
        VideoSeekBar bar = bar(post);
        assertEquals(1000, bar.shownPosition());
        assertEquals("the corners have buttons", 52, bar.getLeft());
        assertEquals(post.getHeight(), bar.getBottom());

        post.addView(new View(host));
        progress(video, 1200);
        assertSame("over what was added later", bar, bar(post));
        assertEquals(1200, bar.shownPosition());

        bar.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 20, bar.getHeight() - 5, 0));
        bar.onTouchEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, bar.getWidth(), bar.getHeight() - 5, 0));
        assertEquals(List.of("seek 10000"), video.calls);
    }

    @Test
    public void goesAlongWithTheVideo() {
        SharedPref.setBooleanPref(FeedSeekBar.SEEK_BAR.key, true);
        progress(video, 1000);
        TestVideo next = new TestVideo(host, "feed_timeline", 20_000);
        FrameLayout nextPost = post(next);
        progress(next, 500);
        assertNull(bar(post));
        assertNotNull(bar(nextPost));

        // The same player with the next video.
        post.removeView(video.view);
        nextPost.removeView(next.view);
        idle();
        assertNull("the video is over", bar(nextPost));
        post.addView(next.view);
        progress(next, 0);
        assertNotNull(bar(post));
    }

    @Test
    public void shortVideosHaveNoBar() {
        SharedPref.setBooleanPref(FeedSeekBar.SEEK_BAR.key, true);
        progress(video, 1000);
        video.duration = FeedSeekBar.MIN_DURATION_MS - 1;
        progress(video, 0);
        assertNull(bar(post));
    }

    @Test
    public void isRemovedWhenItIsTurnedOff() {
        SharedPref.setBooleanPref(FeedSeekBar.SEEK_BAR.key, true);
        progress(video, 1000);
        SharedPref.setBooleanPref(FeedSeekBar.SEEK_BAR.key, false);
        progress(video, 1100);
        assertNull(bar(post));
    }
}
