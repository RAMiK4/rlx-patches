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
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, manifest = Config.NONE, qualifiers = "w400dp-h800dp-mdpi")
public class VideoSeekBarTest {
    /** 7 dp on both sides are left for the thumb. */
    private static final int WIDTH = 1014;

    private final List<String> calls = new ArrayList<>();
    private VideoSeekBar bar;
    private int slop;

    @Before
    public void setUp() {
        Activity host = Robolectric.buildActivity(Activity.class).setup().get();
        Utils.setContext(host.getApplicationContext());
        slop = ViewConfiguration.get(host).getScaledTouchSlop();
        bar = new VideoSeekBar(host, new VideoSeekBar.Listener() {
            @Override
            public void onScrubStart() { calls.add("start"); }

            @Override
            public void onSeek(int position) { calls.add("seek " + position); }

            @Override
            public void onScrubCancel() { calls.add("cancel"); }
        });
        bar.layout(0, 0, WIDTH, VideoSeekBar.height(host));
        bar.setProgress(2000, 10_000);
    }

    private boolean touch(int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(0, 0, action, x, y, 0);
        boolean handled = bar.onTouchEvent(event);
        bar.draw(new Canvas(Bitmap.createBitmap(WIDTH, bar.getHeight(), Bitmap.Config.ARGB_8888)));
        return handled;
    }

    private float line() {
        return bar.getHeight() - 10;
    }

    @Test
    public void followsTheFingerAndSeeksWhenItIsUp() {
        assertTrue(touch(MotionEvent.ACTION_DOWN, 207, line()));
        assertEquals("only held", 2000, bar.shownPosition());
        assertTrue(touch(MotionEvent.ACTION_MOVE, 507, line() - 200));
        assertEquals(5000, bar.shownPosition());
        bar.setProgress(2100, 10_000);
        assertEquals("the video goes on meanwhile", 5000, bar.shownPosition());
        touch(MotionEvent.ACTION_MOVE, 3000, line());
        assertEquals(10_000, bar.shownPosition());
        touch(MotionEvent.ACTION_UP, 807, line());
        assertEquals(List.of("start", "seek 8000"), calls);
        assertFalse(bar.isScrubbing());
        assertEquals("until the player is there", 8000, bar.shownPosition());
    }

    @Test
    public void aTapSeeksToo() {
        touch(MotionEvent.ACTION_DOWN, 607, line());
        touch(MotionEvent.ACTION_UP, 607, line());
        assertEquals(List.of("start", "seek 6000"), calls);
    }

    @Test
    public void leavesScrollsToTheFeed() {
        assertTrue(touch(MotionEvent.ACTION_DOWN, 207, line()));
        assertFalse(touch(MotionEvent.ACTION_MOVE, 207, line() - 2 * slop - 1));
        assertFalse(touch(MotionEvent.ACTION_MOVE, 407, line() - 2 * slop - 1));
        assertFalse(touch(MotionEvent.ACTION_UP, 407, line()));
        assertTrue(calls.isEmpty());
    }

    @Test
    public void theSpaceOfTheTimeTakesNoTouches() {
        assertFalse(touch(MotionEvent.ACTION_DOWN, 207, 5));
        bar.setProgress(0, 0);
        assertFalse("without a video", touch(MotionEvent.ACTION_DOWN, 207, line()));
    }

    @Test
    public void aCancelledTouchDoesNotSeek() {
        touch(MotionEvent.ACTION_DOWN, 207, line());
        touch(MotionEvent.ACTION_MOVE, 507, line());
        touch(MotionEvent.ACTION_CANCEL, 507, line());
        assertEquals(List.of("start", "cancel"), calls);
        assertEquals(2000, bar.shownPosition());
    }

    @Test
    public void showsTheTime() {
        assertEquals("0:00", VideoSeekBar.time(999));
        assertEquals("1:05", VideoSeekBar.time(65_400));
        assertEquals("1:01:01", VideoSeekBar.time(3_661_000));
    }
}
