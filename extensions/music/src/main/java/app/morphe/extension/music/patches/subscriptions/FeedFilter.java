/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.extension.music.patches.subscriptions;

import androidx.annotation.Nullable;

import app.morphe.extension.music.patches.subscriptions.FeedItem.Release;
import app.morphe.extension.music.patches.subscriptions.FeedItem.Video;

/**
 * What the page shows, selected in the filter bar at the top of it.
 */
public enum FeedFilter {
    ALL("morphe_music_subscriptions_filter_all", 300),
    /**
     * Fewer entries, as the time of each release needs a request.
     */
    RELEASES("morphe_music_subscriptions_filter_releases", 150),
    VIDEOS("morphe_videos", 300);

    /**
     * Name of the string with the label of the filter.
     */
    final String labelName;

    final int maxEntries;

    /**
     * Continuation the app requests when the filter is selected. The server does not have it.
     */
    final String continuation = "morphe_subscriptions_" + name();

    FeedFilter(String labelName, int maxEntries) {
        this.labelName = labelName;
        this.maxEntries = maxEntries;
    }

    boolean includes(FeedItem item) {
        return switch (this) {
            case ALL -> true;
            case RELEASES -> item instanceof Release;
            case VIDEOS -> item instanceof Video;
        };
    }

    /**
     * @return The filter, or null if the continuation is one of the server.
     */
    @Nullable
    static FeedFilter fromContinuation(@Nullable String continuation) {
        for (FeedFilter filter : values()) {
            if (filter.continuation.equals(continuation)) return filter;
        }
        return null;
    }
}
