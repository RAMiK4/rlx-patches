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

import app.rlx.extension.shared.island.IslandGeometry.Box;
import app.rlx.extension.shared.island.IslandGeometry.Placement;

/** The screen of the tests is 1080 wide, with 3 pixels per dp. */
public final class IslandGeometryTest {
    private static final int SCREEN = 1080;
    private static final int STATUS_BAR = 100;
    private static final Box HOLE = new Box(500, 20, 80, 80);

    private static Placement placement(int width, int height, int offsetX, int offsetY, int tapArea) {
        return new Placement(width, height, offsetX, offsetY, tapArea);
    }

    @Test
    public void holeReportedFromTheEdge_isTheRoundPartAtItsBottom() {
        assertEquals(new Box(500, 40, 80, 80), IslandGeometry.camera(500, 0, 580, 120));
        assertEquals(new Box(500, 20, 80, 80), IslandGeometry.camera(500, 20, 580, 100));
        // A wide notch is as it is.
        assertEquals(new Box(300, 0, 480, 90), IslandGeometry.camera(300, 0, 780, 90));
    }

    @Test
    public void collapsed_isCenteredOnTheCamera() {
        Box island = IslandGeometry.collapsed(SCREEN, STATUS_BAR, HOLE, placement(510, 96, 0, 0, 36));
        assertEquals(HOLE.centerX(), island.centerX());
        assertEquals(HOLE.centerY(), island.centerY());
        assertEquals(510, island.width());
        assertEquals(96, island.height());
    }

    @Test
    public void collapsed_isInTheMiddleWithoutACameraThere() {
        Placement placement = placement(510, 96, 0, 0, 36);
        Box middle = new Box(285, 2, 510, 96);
        assertEquals(middle, IslandGeometry.collapsed(SCREEN, STATUS_BAR, null, placement));
        assertEquals(middle, IslandGeometry.collapsed(SCREEN, STATUS_BAR, new Box(40, 20, 80, 80), placement));
    }

    @Test
    public void collapsed_hasSpaceNextToTheCamera() {
        Box island = IslandGeometry.collapsed(SCREEN, STATUS_BAR, HOLE, placement(100, 96, 0, 0, 36));
        assertTrue(island.right() - HOLE.right() >= 96);
        assertTrue(HOLE.left() - island.left() >= 96);

        // Moved away from the camera it is as narrow as set, but never narrower than two circles.
        assertEquals(200, IslandGeometry.collapsed(
                SCREEN, STATUS_BAR, HOLE, placement(200, 96, 0, 200, 36)).width());
        assertEquals(192, IslandGeometry.collapsed(
                SCREEN, STATUS_BAR, HOLE, placement(100, 96, 0, 200, 36)).width());
    }

    @Test
    public void collapsed_staysOnTheScreen() {
        for (int offset = -2000; offset <= 2000; offset += 250) {
            Box island = IslandGeometry.collapsed(SCREEN, STATUS_BAR, HOLE, placement(510, 96, offset, offset, 36));
            assertTrue(island.left() >= 0);
            assertTrue(island.right() <= SCREEN);
            assertTrue(island.top() >= 0);
        }
        assertEquals(SCREEN, IslandGeometry.collapsed(
                SCREEN, STATUS_BAR, HOLE, placement(3000, 96, 0, 0, 36)).width());
    }

    @Test
    public void window_reachesBelowTheStatusBar() {
        Placement placement = placement(510, 96, 0, 0, 36);
        Box island = IslandGeometry.collapsed(SCREEN, STATUS_BAR, HOLE, placement);
        Box window = IslandGeometry.collapsedWindow(island, STATUS_BAR, false, placement);
        assertEquals(island.top(), window.top());
        assertEquals(STATUS_BAR + 36, window.bottom());

        // An island that is below the status bar can be touched as it is.
        Placement below = placement(510, 96, 0, 200, 36);
        Box belowIsland = IslandGeometry.collapsed(SCREEN, STATUS_BAR, HOLE, below);
        assertEquals(belowIsland, IslandGeometry.collapsedWindow(belowIsland, STATUS_BAR, false, below));
    }

    @Test
    public void windowAboveTheStatusBar_isTheIsland() {
        Placement placement = placement(510, 96, 0, 0, 36);
        Box island = IslandGeometry.collapsed(SCREEN, STATUS_BAR, HOLE, placement);
        assertEquals(island, IslandGeometry.collapsedWindow(island, STATUS_BAR, true, placement));
    }

    @Test
    public void expandedContentOverTheStatusBar_isOnlyBelowTheCamera() {
        Box island = new Box(285, 12, 510, 96);
        // The status bar is covered, the text starts at the bottom of the camera.
        assertEquals(100 - 12 - 10, IslandGeometry.contentTopOverStatusBar(island, HOLE, 72, 10));
        assertEquals(84, IslandGeometry.contentTopOverStatusBar(island, HOLE, 84, 10));
        assertEquals(72, IslandGeometry.contentTopOverStatusBar(island, null, 72, 10));
        assertEquals(72, IslandGeometry.contentTopOverStatusBar(new Box(285, 300, 510, 96), HOLE, 72, 10));
    }

    @Test
    public void expanded_containsTheCollapsedIsland() {
        for (int offset = -500; offset <= 500; offset += 100) {
            for (int width = 100; width <= 1080; width += 140) {
                Box island = IslandGeometry.collapsed(SCREEN, STATUS_BAR, HOLE, placement(width, 96, offset, 0, 36));
                Box expanded = IslandGeometry.expanded(SCREEN, island, 1260, 600, 30);
                assertTrue(expanded.left() <= island.left());
                assertTrue(expanded.right() >= island.right());
                assertTrue(expanded.left() >= 0);
                assertTrue(expanded.right() <= SCREEN);
                assertEquals(island.top(), expanded.top());
            }
        }
    }

    @Test
    public void expanded_isNotWiderThanACard() {
        Box island = IslandGeometry.collapsed(2400, STATUS_BAR, null, placement(510, 96, 0, 0, 36));
        Box expanded = IslandGeometry.expanded(2400, island, 1260, 600, 30);
        assertEquals(1260, expanded.width());
        assertEquals(1200, expanded.centerX());
    }

    @Test
    public void expandedContent_isBelowTheCameraAndTheStatusBar() {
        Box island = new Box(285, 12, 510, 96);
        assertEquals(100 - 12 + 36, IslandGeometry.contentTopBelowStatusBar(island, STATUS_BAR, HOLE, 36));
        assertEquals(160 - 12 + 36, IslandGeometry.contentTopBelowStatusBar(
                island, STATUS_BAR, new Box(500, 80, 80, 80), 36));
        assertEquals(36, IslandGeometry.contentTopBelowStatusBar(new Box(285, 300, 510, 96), STATUS_BAR, HOLE, 36));
    }

    @Test
    public void spaceRightOfTheCamera() {
        Box island = new Box(285, 12, 510, 96);
        assertEquals(795 - 580, IslandGeometry.spaceRightOfCamera(island, HOLE));
        assertEquals(255, IslandGeometry.spaceRightOfCamera(island, null));
        assertEquals(255, IslandGeometry.spaceRightOfCamera(new Box(285, 300, 510, 96), HOLE));
    }

    @Test
    public void cameraInACorner_isIgnored() {
        assertTrue(IslandGeometry.isCentered(HOLE, SCREEN));
        assertFalse(IslandGeometry.isCentered(new Box(40, 20, 80, 80), SCREEN));
        assertFalse(IslandGeometry.isCentered(new Box(960, 20, 80, 80), SCREEN));
        assertFalse(IslandGeometry.isCentered(null, SCREEN));
    }
}
