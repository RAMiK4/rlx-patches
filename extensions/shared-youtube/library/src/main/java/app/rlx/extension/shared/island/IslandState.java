/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import java.util.List;
import java.util.Locale;

/**
 * When the island is shown and what time it shows. Only logic, without Android classes.
 */
final class IslandState {

    /** All that decides if the island is shown. */
    record Conditions(
            boolean enabled,
            /* With one of the two permissions. */
            boolean windowAllowed,
            boolean appVisible,
            boolean hasMedia,
            boolean playing,
            /* Since playback was paused, 0 while playing. */
            long pausedMilliseconds,
            long pausedLimitMilliseconds,
            boolean dismissed,
            /* If the screen is off or locked, where the system shows its own controls. */
            boolean locked,
            boolean landscape,
            boolean hideInLandscape
    ) {
        boolean isShown() {
            return isWaiting() && !locked && !(landscape && hideInLandscape);
        }

        /** If the island is shown as soon as the screen is unlocked and in portrait. */
        boolean isWaiting() {
            return enabled && windowAllowed && !appVisible && hasMedia && !dismissed
                    && (playing || pausedMilliseconds < pausedLimitMilliseconds);
        }
    }

    /** White, for a thumbnail without a color. */
    static final int NO_COLOR = 0xFFFFFFFF;

    private IslandState() {
    }

    /**
     * @param position  Position when the playback state was set.
     * @param updatedAt Time the playback state was set, or 0 if not known.
     * @param now       The same clock as updatedAt.
     * @param duration  Duration, or 0 or less if not known, such as of a live stream.
     */
    static long position(long position, long updatedAt, float speed, boolean playing, long now, long duration) {
        long current = Math.max(position, 0);
        if (playing && updatedAt > 0 && now > updatedAt) {
            current += (long) ((now - updatedAt) * speed);
        }
        return duration > 0 ? Math.min(current, duration) : Math.max(current, 0);
    }

    static float progress(long position, long duration) {
        return duration <= 0 ? 0 : Math.min(Math.max((float) position / duration, 0), 1);
    }

    /**
     * @return The time as 0:05, 12:34 or 1:02:03.
     */
    static String formatTime(long milliseconds) {
        final long seconds = Math.max(milliseconds, 0) / 1000;
        final long hours = seconds / 3600;
        final long minutes = seconds / 60 % 60;
        return hours > 0
                ? String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds % 60)
                : String.format(Locale.ROOT, "%d:%02d", minutes, seconds % 60);
    }

    /**
     * @return The time as 00:05, 12:34 or 1:02:03, which has the same width for the whole video.
     */
    static String formatPaddedTime(long milliseconds) {
        String time = formatTime(milliseconds);
        return time.length() < 5 ? "0" + time : time;
    }

    /**
     * Apps can add buttons of their own to the media controls, such as to like a song.
     *
     * @param actions The identifiers of the buttons.
     * @return Index of the button to show: to like what is played, or else the first one. -1 without buttons.
     */
    static int preferredAction(List<String> actions) {
        for (int i = 0; i < actions.size(); i++) {
            String action = actions.get(i).toLowerCase(Locale.ROOT);
            if (action.contains("dislike") || action.contains("down")) continue;
            if (action.contains("like") || action.contains("thumb") || action.contains("favorite")) return i;
        }
        return actions.isEmpty() ? -1 : 0;
    }

    /**
     * @param pixels The thumbnail, row by row.
     * @return The colors of its left and of its right half. The same color twice if only one half has a color.
     */
    static int[] accentColors(int[] pixels, int width) {
        final int height = pixels.length / width, half = width / 2;
        int[] left = new int[half * height], right = new int[half * height];
        for (int y = 0; y < height; y++) {
            System.arraycopy(pixels, y * width, left, y * half, half);
            System.arraycopy(pixels, (y + 1) * width - half, right, y * half, half);
        }
        final int leftColor = accentColor(left), rightColor = accentColor(right);
        return new int[]{
                leftColor == NO_COLOR ? rightColor : leftColor,
                rightColor == NO_COLOR ? leftColor : rightColor
        };
    }

    /**
     * @return The color between two opaque colors.
     */
    static int blend(int from, int to, float fraction) {
        int color = 0xFF;
        for (int shift = 16; shift >= 0; shift -= 8) {
            final int a = from >> shift & 0xFF, b = to >> shift & 0xFF;
            color = color << 8 | Math.round(a + (b - a) * fraction);
        }
        return color;
    }

    /**
     * @return A color of the thumbnail that is readable on black: the most colorful of the pixels, made brighter.
     *         White if the thumbnail has no color.
     */
    static int accentColor(int[] pixels) {
        long red = 0, green = 0, blue = 0, weights = 0;
        for (int pixel : pixels) {
            final int r = pixel >> 16 & 0xFF, g = pixel >> 8 & 0xFF, b = pixel & 0xFF;
            final int max = Math.max(r, Math.max(g, b)), min = Math.min(r, Math.min(g, b));
            // Squared, so a few colorful pixels count more than many gray ones.
            final long weight = (long) (max - min) * (max - min);
            red += r * weight;
            green += g * weight;
            blue += b * weight;
            weights += weight;
        }
        // Less than a chroma of 24 on average is gray.
        if (pixels.length == 0 || weights < 24L * 24 * pixels.length) return NO_COLOR;

        final float r = (float) red / weights, g = (float) green / weights, b = (float) blue / weights;
        final float scale = 255 / Math.max(r, Math.max(g, b));
        return 0xFF000000 | lighten(r * scale) << 16 | lighten(g * scale) << 8 | lighten(b * scale);
    }

    private static int lighten(float channel) {
        return Math.min(Math.round(channel + (255 - channel) * 0.25f), 255);
    }
}
