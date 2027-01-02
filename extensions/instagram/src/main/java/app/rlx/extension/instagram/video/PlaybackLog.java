/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import android.app.NotificationManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Build;
import android.os.PowerManager;
import android.preference.Preference;
import android.preference.PreferenceScreen;
import android.widget.Toast;

import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;
import java.util.Locale;

/**
 * TEST BUILD ONLY: what happened to the videos in the background, to copy from the settings.
 */
final class PlaybackLog {
    private static final int LINES = 1500;
    private static final Deque<String> lines = new ArrayDeque<>();

    private PlaybackLog() {
    }

    static synchronized void add(String line) {
        if (lines.size() == LINES) lines.removeFirst();
        lines.add(new SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(new Date()) + " " + line);
    }

    static void add(String line, Throwable ex) {
        add(line + ": " + ex);
    }

    static synchronized String text(Context context) {
        NotificationManager notifications = context.getSystemService(NotificationManager.class);
        PowerManager power = context.getSystemService(PowerManager.class);
        return "RLX playback log\nAndroid " + Build.VERSION.SDK_INT + ", " + Build.MANUFACTURER + " " + Build.MODEL
                + ", target " + context.getApplicationInfo().targetSdkVersion
                + "\nnotifications " + notifications.areNotificationsEnabled()
                + ", battery saver " + power.isPowerSaveMode()
                + ", battery limits ignored " + power.isIgnoringBatteryOptimizations(context.getPackageName())
                + "\n" + String.join("\n", lines);
    }

    /** At the end of the page of the videos. */
    @SuppressWarnings("deprecation")
    static void addEntry(Context context, PreferenceScreen screen) {
        Preference entry = new Preference(context);
        entry.setTitle("Copy playback log (test build)");
        entry.setSummary("What happened to the videos in the background, in the small window and with the brightness");
        entry.setOnPreferenceClickListener(preference -> {
            context.getSystemService(ClipboardManager.class)
                    .setPrimaryClip(ClipData.newPlainText("RLX playback log", text(context)));
            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show();
            return true;
        });
        screen.addPreference(entry);
    }
}
