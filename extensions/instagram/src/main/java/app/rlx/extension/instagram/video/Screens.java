/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.instagram.video;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Follows the screens of Instagram: which one is in front, and when one is left.
 */
final class Screens implements Application.ActivityLifecycleCallbacks {

    @NonNull
    private static WeakReference<Application> followed = new WeakReference<>(null);
    /** The screen that was started or resumed last. */
    @NonNull
    private static WeakReference<Activity> front = new WeakReference<>(null);

    private Screens() {
    }

    /** From the settings initialization of Piko, before the first screen. */
    static void follow() {
        try {
            Application app = (Application) Utils.getContext().getApplicationContext();
            if (followed.get() == app) return;
            followed = new WeakReference<>(app);
            front.clear();
            app.registerActivityLifecycleCallbacks(new Screens());
        } catch (Exception ex) {
            Logger.printException(() -> "Could not follow the screens", ex);
        }
    }

    /** The screen in front, also when it is the small window or was left. */
    @Nullable
    static Activity front() {
        return front.get();
    }

    static boolean isSmallWindow() {
        Activity activity = front.get();
        return activity != null && activity.isInPictureInPictureMode();
    }

    // The callbacks come before the fragments of the screen, which start and pause their videos.

    @Override
    public void onActivityStarted(@NonNull Activity activity) {
        front = new WeakReference<>(activity);
        log("started", activity);
        SmallWindow.onChanged(activity);
        BackgroundPlayback.onStarted(activity);
    }

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
        front = new WeakReference<>(activity);
        log("resumed", activity);
        SmallWindow.onResumed(activity);
        BackgroundPlayback.onResumed(activity);
    }

    @Override
    public void onActivityPaused(@NonNull Activity activity) {
        log("paused", activity);
        SmallWindow.onChanged(activity);
        BackgroundPlayback.onPaused(activity);
    }

    @Override
    public void onActivityStopped(@NonNull Activity activity) {
        log("stopped", activity);
        SmallWindow.onChanged(activity);
        BackgroundPlayback.onStopped(activity);
    }

    @Override
    public void onActivityDestroyed(@NonNull Activity activity) {
        if (front.get() == activity) front.clear();
        BackgroundPlayback.onDestroyed(activity);
    }

    @Override
    public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle state) {
    }

    @Override
    public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle state) {
    }

    private static void log(String what, Activity activity) {
        PlaybackLog.add(activity.getClass().getSimpleName() + " " + what
                + (activity.isInPictureInPictureMode() ? " (small window)" : ""));
    }
}
