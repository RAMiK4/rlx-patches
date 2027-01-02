/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import android.graphics.RectF;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import app.morphe.extension.shared.Logger;

/**
 * The video player that Instagram uses for the feed, Reels and most other videos. It passes everything on to an inner
 * player, which goes on when only that one is told to.
 */
@SuppressWarnings("unused")
public final class VideoPlayer {

    /** The name of the state of a player that plays. Its text is not the same: <i>playing</i>. */
    private static final String PLAYING = "PLAYING";
    /** What the player of the small window is made for. */
    private static final String SMALL_WINDOW = "CLIPS_PIP";
    /** Instagram keeps a few players ready at most, for the next videos. */
    private static final int MAX_PLAYERS = 12;

    /** The players that were started, the last one first. */
    private static final List<WeakReference<Object>> started = new ArrayList<>();

    private VideoPlayer() {
    }

    /**
     * Injection point: a player starts or goes on. Some calls come here twice.
     *
     * @return If it must not, because its video is not visible or was paused by the user.
     */
    public static boolean onPlay(Object player) {
        try {
            if (SmallWindow.refuses(player) || BackgroundPlayback.refuses(player) || FeedTap.refuses(player)) {
                return true;
            }
        } catch (Exception ex) {
            Logger.printException(() -> "Could not check what plays", ex);
        }
        remember(player);
        try {
            BackgroundPlayback.onPlay(player);
            SmallWindow.onPlay(player);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not follow the video", ex);
        }
        return false;
    }

    /**
     * Injection point: a player has got an inner player. When a video of the feed is opened in Reels, it is the one of
     * the feed, which plays already: nothing starts the video again.
     */
    public static void onInnerPlayer(Object player) {
        try {
            if (!isPlaying(player)) return;
            PlaybackLog.add("goes on in " + module(player));
            remember(player);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not follow the video", ex);
        }
    }

    /** Injection point: a player pauses, stops or gives its inner player back. */
    public static void onEnd(Object player) {
        try {
            if (!isPlaying(player)) return;
            if (!players().contains(player)) {
                PlaybackLog.add("not known before: " + module(player));
                remember(player);
            }
            BackgroundPlayback.onEnd(player);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not follow the end of the video", ex);
        }
    }

    private static void remember(Object player) {
        synchronized (started) {
            Iterator<WeakReference<Object>> players = started.iterator();
            while (players.hasNext()) {
                Object other = players.next().get();
                if (other == null || other == player) players.remove();
            }
            started.add(0, new WeakReference<>(player));
            while (started.size() > MAX_PLAYERS) started.remove(started.size() - 1);
        }
    }

    /** The players that were started, the last one first. */
    static List<Object> players() {
        List<Object> players = new ArrayList<>();
        synchronized (started) {
            for (WeakReference<Object> reference : started) {
                Object player = reference.get();
                if (player != null) players.add(player);
            }
        }
        return players;
    }

    /** The player that was started last, or null. */
    @Nullable
    static Object last() {
        synchronized (started) {
            return started.isEmpty() ? null : started.get(0).get();
        }
    }

    /** The player with the video at this point of the screen, in the window of a view, or null. */
    @Nullable
    static Object at(@NonNull View source, float screenX, float screenY) {
        View window = source.getRootView();
        int[] location = new int[2];
        window.getLocationOnScreen(location);
        float x = screenX - location[0];
        float y = screenY - location[1];
        for (Object player : players()) {
            View view = videoView(player);
            if (view == null || !view.isShown() || view.getRootView() != window) continue;
            RectF bounds = boundsInWindow(view);
            if (x >= bounds.left && x < bounds.right && y >= bounds.top && y < bounds.bottom) return player;
        }
        return null;
    }

    /** What the view covers, also when it or a view around it is enlarged or turned to the side. */
    private static RectF boundsInWindow(View view) {
        RectF bounds = new RectF(0, 0, view.getWidth(), view.getHeight());
        while (true) {
            view.getMatrix().mapRect(bounds);
            if (!(view.getParent() instanceof View)) return bounds;
            View parent = (View) view.getParent();
            bounds.offset(view.getLeft() - parent.getScrollX(), view.getTop() - parent.getScrollY());
            view = parent;
        }
    }

    /** The player with this inner player, or null. */
    @Nullable
    static Object withInner(Object inner) {
        for (Object player : players()) if (inner(player) == inner) return player;
        return null;
    }

    /** On a page of Reels, not in the small window. */
    static boolean isReel(@NonNull Object player) {
        String module = module(player);
        return module != null && module.startsWith("clips_viewer") && !isSmallWindow(player);
    }

    static boolean isSmallWindow(@NonNull Object player) {
        return SMALL_WINDOW.equals(tag(player));
    }

    /** Also the posts of a profile or of a search, which are shown in a feed of their own. */
    static boolean isFeed(@NonNull Object player) {
        String module = module(player);
        return module != null && (module.startsWith("feed_") || module.equals("single_media_feed"));
    }

    /** A post that was opened from a grid, such as the one of a profile. */
    static boolean isFromGrid(@NonNull Object player) {
        String module = module(player);
        return module != null && module.startsWith("feed_contextual");
    }

    static boolean isPlaying(@NonNull Object player) {
        return PLAYING.equals(stateName(player));
    }

    @Nullable
    static String stateName(@NonNull Object player) {
        Enum<?> state = state(player);
        return state == null ? null : state.name();
    }

    /** In milliseconds, 0 when it is not known. */
    static int positionOf(@NonNull Object player) {
        try {
            return Math.max(0, position(player));
        } catch (Exception ex) {
            Logger.printDebug(() -> "No position", ex);
            return 0;
        }
    }

    /** The same of an inner player, also when its outer one is gone. */
    static int innerPositionOf(@NonNull Object inner) {
        try {
            return Math.max(0, innerPosition(inner));
        } catch (Exception ex) {
            Logger.printDebug(() -> "No position", ex);
            return 0;
        }
    }

    /** In milliseconds, 0 when it is not known. Instagram throws without a video. */
    static int durationOf(@NonNull Object player) {
        try {
            return Math.max(0, duration(player));
        } catch (Exception ex) {
            Logger.printDebug(() -> "No duration", ex);
            return 0;
        }
    }

    @Nullable
    static View videoView(@NonNull Object player) {
        try {
            return view(player);
        } catch (Exception ex) {
            Logger.printDebug(() -> "No video", ex);
            return null;
        }
    }

    // Filled in by the patch, which knows the types of Instagram.

    static int position(Object player) { return 0; }
    static int duration(Object player) { return 0; }
    static View view(Object player) { return null; }
    static Enum<?> state(Object player) { return null; }
    static void seek(Object player, int position) {}
    static float volume(Object player) { return 0; }
    /** The screen the player was made for, such as <i>clips_viewer_clips_tab</i>. */
    static String module(Object player) { return null; }
    /** What the player was made for. It stays the same, unlike the screen. */
    static String tag(Object player) { return null; }
    static Object inner(Object player) { return null; }
    static void play(Object player, String reason) {}
    static void pause(Object player, String reason) {}
    static void setVolume(Object player, float volume) {}
    static int innerPosition(Object inner) { return 0; }
    static void resetInner(Object inner) {}
    static void releaseInner(Object inner, boolean keep) {}
    static void pauseInner(Object inner, String reason) {}
    static void playInner(Object inner, String reason) {}
    /** The picture gets the size of its place on the page. */
    static void resizeInner(Object inner) {}
}
