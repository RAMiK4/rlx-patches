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
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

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

    /** The screens that are visible, also behind another window or as the small one. */
    private static final Set<Activity> visible = Collections.newSetFromMap(new WeakHashMap<>());
    private static boolean hidden;

    private Screens() {
    }

    /** From the settings initialization of Piko, before the first screen. */
    static void follow() {
        try {
            Application app = (Application) Utils.getContext().getApplicationContext();
            if (followed.get() == app) return;
            followed = new WeakReference<>(app);
            front.clear();
            visible.clear();
            hidden = false;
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

    /** If no screen of Instagram is visible: another app is in front, or the screen of the phone is off. */
    static boolean areHidden() {
        return hidden;
    }

    private static void show(Activity activity) {
        front = new WeakReference<>(activity);
        visible.add(activity);
        hidden = false;
    }

    static boolean isSmallWindow() {
        Activity activity = front.get();
        return activity != null && activity.isInPictureInPictureMode();
    }

    // The callbacks come before the fragments of the screen, which start and pause their videos.

    @Override
    public void onActivityStarted(@NonNull Activity activity) {
        show(activity);
        log("started", activity);
        SmallWindow.onChanged(activity);
        BackgroundPlayback.onStarted(activity);
    }

    @Override
    public void onActivityResumed(@NonNull Activity activity) {
        show(activity);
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
        visible.remove(activity);
        hidden = visible.isEmpty();
        SmallWindow.onStopped(activity);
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
