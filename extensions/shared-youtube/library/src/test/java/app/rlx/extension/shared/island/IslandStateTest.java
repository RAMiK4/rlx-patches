/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

import app.rlx.extension.shared.island.IslandState.Conditions;

public final class IslandStateTest {

    private static Conditions playing() {
        return new Conditions(true, true, false, true, true, 0, 30_000, false, false, true);
    }

    private static Conditions paused(long milliseconds, long limit) {
        return new Conditions(true, true, false, true, false, milliseconds, limit, false, false, true);
    }

    @Test
    public void shownWhilePlayingInTheBackground() {
        assertTrue(playing().isShown());
    }

    @Test
    public void hiddenIfAnyConditionIsMissing() {
        assertFalse(new Conditions(false, true, false, true, true, 0, 30_000, false, false, true).isShown());
        assertFalse(new Conditions(true, false, false, true, true, 0, 30_000, false, false, true).isShown());
        assertFalse(new Conditions(true, true, true, true, true, 0, 30_000, false, false, true).isShown());
        assertFalse(new Conditions(true, true, false, false, true, 0, 30_000, false, false, true).isShown());
        assertFalse(new Conditions(true, true, false, true, true, 0, 30_000, true, false, true).isShown());
    }

    @Test
    public void landscape_hidesOnlyIfSet() {
        Conditions landscape = new Conditions(true, true, false, true, true, 0, 30_000, false, true, true);
        assertFalse(landscape.isShown());
        assertTrue(landscape.isShownInPortrait());
        assertTrue(new Conditions(true, true, false, true, true, 0, 30_000, false, true, false).isShown());
    }

    @Test
    public void paused_staysForTheSetTime() {
        assertTrue(paused(0, 30_000).isShown());
        assertTrue(paused(29_999, 30_000).isShown());
        assertFalse(paused(30_000, 30_000).isShown());
        assertFalse(paused(0, 0).isShown());
    }

    @Test
    public void position_advancesOnlyWhilePlaying() {
        assertEquals(12_000, IslandState.position(10_000, 1_000, 1, true, 3_000, 60_000));
        assertEquals(14_000, IslandState.position(10_000, 1_000, 2, true, 3_000, 60_000));
        assertEquals(10_000, IslandState.position(10_000, 1_000, 1, false, 3_000, 60_000));
        assertEquals(10_000, IslandState.position(10_000, 0, 1, true, 3_000, 60_000));
    }

    @Test
    public void position_isInTheVideo() {
        assertEquals(60_000, IslandState.position(59_000, 1_000, 1, true, 9_000, 60_000));
        assertEquals(0, IslandState.position(-1, 1_000, 1, false, 9_000, 60_000));
        // A live stream has no duration.
        assertEquals(67_000, IslandState.position(59_000, 1_000, 1, true, 9_000, 0));
    }

    @Test
    public void progress() {
        assertEquals(0.25f, IslandState.progress(15_000, 60_000), 0);
        assertEquals(1, IslandState.progress(90_000, 60_000), 0);
        assertEquals(0, IslandState.progress(15_000, 0), 0);
        assertEquals(0, IslandState.progress(15_000, -1), 0);
    }

    @Test
    public void time() {
        assertEquals("0:00", IslandState.formatTime(-5));
        assertEquals("0:05", IslandState.formatTime(5_999));
        assertEquals("12:34", IslandState.formatTime(754_000));
        assertEquals("1:02:03", IslandState.formatTime(3_723_000));
    }

    @Test
    public void accentColor_isTheColorfulPartMadeBright() {
        int[] pixels = new int[256];
        Arrays.fill(pixels, 0xFF202020);
        Arrays.fill(pixels, 0, 64, 0xFF901010);
        final int color = IslandState.accentColor(pixels);
        assertEquals(255, color >>> 24);
        assertEquals(255, color >> 16 & 0xFF);
        assertTrue((color & 0xFF) < 120);
        assertTrue((color >> 8 & 0xFF) < 120);
    }

    @Test
    public void accentColor_isWhiteForGray() {
        int[] pixels = new int[256];
        Arrays.fill(pixels, 0xFF808080);
        assertEquals(0xFFFFFFFF, IslandState.accentColor(pixels));
        Arrays.fill(pixels, 0xFF000000);
        assertEquals(0xFFFFFFFF, IslandState.accentColor(pixels));
        assertEquals(0xFFFFFFFF, IslandState.accentColor(new int[0]));
    }
}
