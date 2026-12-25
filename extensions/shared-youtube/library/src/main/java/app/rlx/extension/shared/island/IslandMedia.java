/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import android.graphics.Bitmap;
import android.media.session.PlaybackState;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * What the island shows of the media session. Only used on the main thread.
 */
final class IslandMedia {
    @NonNull
    String title = "";
    @NonNull
    String artist = "";
    /** 0 or less if not known, such as of a live stream. */
    long duration;
    @Nullable
    Bitmap artwork;
    /** The colors of the left and of the right half of the artwork. */
    int accentColor = IslandState.NO_COLOR;
    int secondAccentColor = IslandState.NO_COLOR;
    /** A button of the app, such as to like a song. */
    @Nullable
    PlaybackState.CustomAction customAction;

    /** If the media plays or is about to, such as while it loads. */
    boolean playing;
    private boolean advancing;
    private long position;
    private long positionUpdatedAt;
    private float speed = 1;
    private long actions;

    void setPlaybackState(@Nullable PlaybackState state) {
        final int value = state == null ? PlaybackState.STATE_NONE : state.getState();
        playing = switch (value) {
            case PlaybackState.STATE_PLAYING, PlaybackState.STATE_BUFFERING, PlaybackState.STATE_CONNECTING,
                 PlaybackState.STATE_FAST_FORWARDING, PlaybackState.STATE_REWINDING,
                 PlaybackState.STATE_SKIPPING_TO_NEXT, PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
                 PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM -> true;
            default -> false;
        };
        advancing = value == PlaybackState.STATE_PLAYING;
        if (state != null) {
            position = state.getPosition();
            positionUpdatedAt = state.getLastPositionUpdateTime();
            speed = state.getPlaybackSpeed();
            actions = state.getActions();
        }
        customAction = state == null ? null : preferredAction(state.getCustomActions());
    }

    @Nullable
    private static PlaybackState.CustomAction preferredAction(List<PlaybackState.CustomAction> actions) {
        List<String> names = new ArrayList<>();
        for (PlaybackState.CustomAction action : actions) names.add(action.getAction());
        final int index = IslandState.preferredAction(names);
        return index < 0 ? null : actions.get(index);
    }

    long position() {
        return IslandState.position(position, positionUpdatedAt, speed, advancing,
                SystemClock.elapsedRealtime(), duration);
    }

    float progress() {
        return IslandState.progress(position(), duration);
    }

    /** Shows the new position until the player reports it. */
    void seekTo(long newPosition) {
        position = newPosition;
        positionUpdatedAt = SystemClock.elapsedRealtime();
    }

    boolean canSkipToNext() {
        return (actions & PlaybackState.ACTION_SKIP_TO_NEXT) != 0;
    }

    boolean canSkipToPrevious() {
        return (actions & PlaybackState.ACTION_SKIP_TO_PREVIOUS) != 0;
    }

    boolean canSeek() {
        return duration > 0 && (actions & PlaybackState.ACTION_SEEK_TO) != 0;
    }
}
