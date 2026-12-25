/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import androidx.annotation.Nullable;

/**
 * Where the island is on the screen, in pixels. Only math, without Android classes.
 */
final class IslandGeometry {

    /** A rectangle on the screen. */
    record Box(int left, int top, int width, int height) {
        int right() {
            return left + width;
        }

        int bottom() {
            return top + height;
        }

        int centerX() {
            return left + width / 2;
        }

        int centerY() {
            return top + height / 2;
        }
    }

    /** The size and the offsets of the settings. */
    record Placement(int width, int height, int offsetX, int offsetY, int tapArea) {
    }

    private IslandGeometry() {
    }

    /**
     * @return The camera in the bounds of a cutout. Many phones report a hole from the edge of the screen on,
     *         but the camera is only the round part at the bottom of it.
     */
    static Box camera(int left, int top, int right, int bottom) {
        final int width = right - left;
        final int cameraTop = top <= 0 && bottom - top > width ? bottom - width : top;
        return new Box(left, cameraTop, width, bottom - cameraTop);
    }

    /**
     * @return If the camera is in the middle third of the top of the screen, where the island goes around it.
     *         The island ignores a camera in a corner.
     */
    static boolean isCentered(@Nullable Box camera, int screenWidth) {
        return camera != null && camera.width > 0
                && camera.centerX() > screenWidth / 3 && camera.centerX() < screenWidth * 2 / 3;
    }

    /**
     * @param camera The camera cutout at the top of the screen, or null.
     * @return The collapsed island. It is wide enough to show the thumbnail and the indicator next to the camera,
     *         and always on the screen.
     */
    static Box collapsed(int screenWidth, int statusBarHeight, @Nullable Box camera, Placement placement) {
        final boolean centered = isCentered(camera, screenWidth);
        final int height = placement.height;

        int width = placement.width;
        if (centered && Math.abs(placement.offsetX) < camera.width / 2 + height
                && placement.offsetY < camera.height / 2 + height / 2) {
            width = Math.max(width, camera.width + 2 * (height + height / 4));
        }
        width = Math.min(Math.max(width, height * 2), screenWidth);

        final int centerX = (centered ? camera.centerX() : screenWidth / 2) + placement.offsetX;
        final int centerY = (centered ? camera.centerY() : statusBarHeight / 2) + placement.offsetY;

        return new Box(
                clamp(centerX - width / 2, 0, screenWidth - width),
                Math.max(centerY - height / 2, 0),
                width,
                height
        );
    }

    /**
     * @param aboveStatusBar If the window is above the status bar, so it gets all touches on the island.
     * @return The window of the collapsed island. Below the status bar it is higher than the island, because Android
     *         gives touches on the status bar to the system and not to the windows below it.
     */
    static Box collapsedWindow(Box collapsed, int statusBarHeight, boolean aboveStatusBar, Placement placement) {
        if (aboveStatusBar) return collapsed;
        final int bottom = Math.max(collapsed.bottom(), statusBarHeight + placement.tapArea);
        // Below the status bar all of the island can be touched.
        return new Box(collapsed.left, collapsed.top, collapsed.width,
                (collapsed.top >= statusBarHeight ? collapsed.bottom() : bottom) - collapsed.top);
    }

    /**
     * @return The top of the content of the expanded island, from its own top, if the status bar is drawn over the
     *         island: below the camera and the status bar.
     */
    static int contentTopBelowStatusBar(Box collapsed, int statusBarHeight, @Nullable Box camera, int padding) {
        final int cameraBottom = camera == null ? 0 : camera.bottom();
        return Math.max(Math.max(cameraBottom, statusBarHeight) - collapsed.top, 0) + padding;
    }

    /**
     * @param padding   Smallest space above the content.
     * @param textInset Space between the top of the content and its text. Only the text has to be below the camera.
     * @return The same for an island that covers the status bar.
     */
    static int contentTopOverStatusBar(Box collapsed, @Nullable Box camera, int padding, int textInset) {
        final int cameraBottom = camera == null ? 0 : camera.bottom();
        return Math.max(cameraBottom - collapsed.top - textInset, padding);
    }

    /**
     * @param margin Smallest space left and right of the expanded island.
     */
    static Box expanded(int screenWidth, Box collapsed, int maxWidth, int height, int margin) {
        final int width = Math.max(Math.min(screenWidth - 2 * margin, maxWidth), collapsed.width);
        final int free = screenWidth - width;
        final int left = free < 2 * margin
                ? free / 2
                : clamp(collapsed.centerX() - width / 2, margin, free - margin);
        // The island grows out of the collapsed one, which has to stay inside.
        return new Box(clamp(left, collapsed.right() - width, collapsed.left), collapsed.top, width, height);
    }

    /**
     * @return Width of the part of the collapsed island right of the camera, or of its right half without one.
     */
    static int spaceRightOfCamera(Box collapsed, @Nullable Box camera) {
        final boolean covers = camera != null
                && camera.left < collapsed.right() && camera.right() > collapsed.centerX()
                && camera.top < collapsed.bottom() && camera.bottom() > collapsed.top;
        return collapsed.right() - (covers ? camera.right() : collapsed.centerX());
    }

    static float lerp(float from, float to, float fraction) {
        return from + (to - from) * fraction;
    }

    static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(value, Math.max(min, max)));
    }
}
