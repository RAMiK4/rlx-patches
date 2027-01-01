/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;

import androidx.annotation.Nullable;

/**
 * Keeps the app awake while a video plays in the background, with the notification of {@link PlaybackControls}.
 * Without it, Android may stop the app there.
 */
public final class PlaybackService extends Service {

    /** Android can refuse it for a moment, such as when the screen is turned off right now. */
    private static final int ATTEMPTS = 4;

    @Nullable
    private static PlaybackService running;
    private static int attempts;

    private boolean foreground;
    private int lastStart;

    /** Only while the app is still visible or was so a moment ago: later Android does not allow it. */
    static void start(Context context) {
        attempts = 0;
        retry(context);
    }

    /** Tries it again when it did not work. The video does not wait for it. */
    static void retry(Context context) {
        if (running != null && running.foreground || attempts >= ATTEMPTS) return;
        attempts++;
        try {
            if (context.startService(new Intent(context, PlaybackService.class)) == null) {
                PlaybackLog.add("no service");
            }
        } catch (RuntimeException ex) {
            PlaybackLog.add("service refused", ex);
        }
    }

    static void stop() {
        if (running != null) running.finish();
    }

    @Override
    public int onStartCommand(@Nullable Intent intent, int flags, int startId) {
        // The next video can come before Android has stopped the service of the last one.
        running = this;
        lastStart = startId;
        if (intent != null) PlaybackControls.onAction(intent.getAction());
        Notification notification = PlaybackControls.notification();
        if (notification == null) {
            finish();
        } else {
            show(notification);
        }
        return START_NOT_STICKY;
    }

    private void show(Notification notification) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(PlaybackControls.NOTIFICATION, notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            } else {
                startForeground(PlaybackControls.NOTIFICATION, notification);
            }
            if (!foreground) PlaybackLog.add("service runs");
            foreground = true;
        } catch (RuntimeException ex) {
            PlaybackLog.add("service not in front", ex);
        }
    }

    private void finish() {
        if (running == this) running = null;
        foreground = false;
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf(lastStart);
    }

    /** The app was swiped away in the list of the recent apps. */
    @Override
    public void onTaskRemoved(Intent rootIntent) {
        PlaybackLog.add("app swiped away");
        PlaybackControls.stopVideo();
        finish();
    }

    @Override
    public void onDestroy() {
        if (running == this) running = null;
        foreground = false;
        super.onDestroy();
    }

    @Nullable
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
