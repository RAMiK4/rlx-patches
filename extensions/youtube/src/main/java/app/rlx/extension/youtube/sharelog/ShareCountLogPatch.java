/*
 * Copyright 2026 RLX Patches (https://github.com/RAMiK4/rlx-patches).
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.rlx.extension.youtube.sharelog;

import androidx.annotation.GuardedBy;

import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import app.morphe.extension.shared.ByteTrieSearch;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Test patch: logs what the server sends for the share button of videos and Shorts, to find out if it
 * includes a share count. Nothing is changed in the app, and the log is only in memory until it is copied.
 */
@SuppressWarnings("unused")
public final class ShareCountLogPatch {

    /** The clipboard of Android cannot hold much more. */
    private static final int MAX_LOG_LENGTH = 200_000;

    private static final ByteTrieSearch actionBarSearch = new ByteTrieSearch(ByteTrieSearch.convertStringsToBytes(
            ShareButtonData.VIDEO_ACTION_BAR,
            ShareButtonData.SHORTS_OVERLAY,
            ShareButtonData.VIDEO_SHARE_ID,
            ShareButtonData.SHORTS_SHARE_ID
    ));

    /** Without duplicates: elements are parsed again when they are shown again. */
    @GuardedBy("ShareCountLogPatch.class")
    private static final Set<String> entries = new LinkedHashSet<>();
    @GuardedBy("ShareCountLogPatch.class")
    private static final Map<Integer, Integer> entityTypes = new TreeMap<>();
    @GuardedBy("ShareCountLogPatch.class")
    private static int logLength;

    private ShareCountLogPatch() {
    }

    /**
     * Injection point.
     */
    public static byte[] onElementLoaded(byte[] bytes) {
        try {
            if (bytes != null && actionBarSearch.matches(bytes)) {
                Utils.runOnBackgroundThread(() -> {
                    try {
                        String description = ShareButtonData.describeElement(bytes);
                        if (description != null) {
                            add("ACTION BAR\n" + description);
                        }
                    } catch (Exception ex) {
                        Logger.printException(() -> "describeElement failure", ex);
                    }
                });
            }
        } catch (Exception ex) {
            Logger.printException(() -> "onElementLoaded failure", ex);
        }
        return bytes;
    }

    /**
     * Injection point.
     */
    public static byte[] onEntityLoaded(int type, byte[] payload) {
        try {
            if (payload != null) {
                Utils.runOnBackgroundThread(() -> {
                    try {
                        String description = ShareButtonData.describeEntity(payload);
                        synchronized (ShareCountLogPatch.class) {
                            entityTypes.merge(type, 1, Integer::sum);
                        }
                        add("ENTITY " + type + '\n' + description);
                    } catch (Exception ex) {
                        Logger.printException(() -> "describeEntity failure", ex);
                    }
                });
            }
        } catch (Exception ex) {
            Logger.printException(() -> "onEntityLoaded failure", ex);
        }
        return payload;
    }

    private static synchronized void add(String entry) {
        if (logLength + entry.length() <= MAX_LOG_LENGTH && entries.add(entry)) {
            logLength += entry.length();
        }
    }

    static synchronized int getEntryCount() {
        return entries.size();
    }

    static synchronized String getLog() {
        return "RLX share log, YouTube " + Utils.getAppVersionName()
                + "\nentity types (type=times): " + entityTypes + "\n\n"
                + String.join("\n", entries);
    }
}
