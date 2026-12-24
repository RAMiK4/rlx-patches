/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import static app.morphe.extension.shared.StringRef.str;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import androidx.annotation.NonNull;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.ui.CustomDialog;
import app.morphe.extension.shared.utils.ActivityLifecycleAdapter;

/**
 * The permission to display over other apps, which the user gives in the settings of Android.
 */
final class IslandPermission {

    private IslandPermission() {
    }

    static boolean isGranted(Context context) {
        return Settings.canDrawOverlays(context);
    }

    /**
     * Explains the permission and opens its settings.
     *
     * @param onReturn Called when the user is back in the app.
     */
    static void request(Context context, Runnable onReturn) {
        String message = str("morphe_dynamic_island_permission_message", Utils.getApplicationName());
        // Android 15 blocks this permission for apps that are not from a store.
        if (Build.VERSION.SDK_INT >= 35) {
            message += "\n\n" + str("morphe_dynamic_island_permission_restricted");
        }

        new CustomDialog.Builder(context)
                .setTitle(str("morphe_dynamic_island_permission_title"))
                .setMessage(message)
                .setOkButton(str("morphe_dynamic_island_permission_open"), () ->
                        open(context, Settings.ACTION_MANAGE_OVERLAY_PERMISSION, onReturn))
                .setNeutralButton(str("morphe_dynamic_island_permission_app_info"), () ->
                        open(context, Settings.ACTION_APPLICATION_DETAILS_SETTINGS, onReturn))
                .setCancelButton()
                .show();
    }

    private static void open(Context context, String action, Runnable onReturn) {
        try {
            Activity activity = Utils.findActivity(context);
            if (activity != null) {
                activity.getApplication().registerActivityLifecycleCallbacks(new ActivityLifecycleAdapter() {
                    @Override
                    public void onActivityResumed(@NonNull Activity resumed) {
                        if (resumed != activity) return;
                        activity.getApplication().unregisterActivityLifecycleCallbacks(this);
                        onReturn.run();
                    }
                });
            }
            context.startActivity(new Intent(action, Uri.parse("package:" + context.getPackageName())));
        } catch (Exception ex) {
            Logger.printException(() -> "Could not open " + action, ex);
        }
    }
}
