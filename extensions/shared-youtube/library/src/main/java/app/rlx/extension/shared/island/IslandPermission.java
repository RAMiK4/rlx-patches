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
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;

import androidx.annotation.NonNull;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.ui.CustomDialog;
import app.morphe.extension.shared.utils.ActivityLifecycleAdapter;

/**
 * The two permissions for the window of the island, which the user gives in the settings of Android. One is enough:
 * the accessibility service (above the status bar) or to display over other apps (below it).
 */
final class IslandPermission {

    /** Android connects the service a moment after it is turned on. */
    private static final long SERVICE_DELAY_MILLISECONDS = 700;

    private IslandPermission() {
    }

    static boolean isGranted(Context context) {
        return IslandService.isOn() || canDrawOverlays(context);
    }

    /** If the island has the better one of the windows this app can have. */
    static boolean isBestGranted(Context context) {
        return IslandService.isOn() || !IslandService.isDeclared(context) && canDrawOverlays(context);
    }

    static boolean canDrawOverlays(Context context) {
        return Settings.canDrawOverlays(context);
    }

    /** Asks for the better one of the permissions this app can have. */
    static void request(Context context, Runnable onReturn) {
        if (IslandService.isDeclared(context)) {
            requestService(context, onReturn);
        } else {
            requestOverlay(context, onReturn);
        }
    }

    /**
     * Explains the permission to display over other apps and opens its settings.
     *
     * @param onReturn Called when the user is back in the app.
     */
    static void requestOverlay(Context context, Runnable onReturn) {
        show(context, "morphe_dynamic_island_permission_title",
                str("morphe_dynamic_island_permission_message", Utils.getApplicationName()),
                // Android 15 blocks this permission for apps that are not from a store.
                Build.VERSION.SDK_INT >= 35,
                new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri(context)), onReturn);
    }

    /**
     * Explains the accessibility service and opens its settings.
     *
     * @param onReturn Called when the user is back in the app.
     */
    static void requestService(Context context, Runnable onReturn) {
        IslandSettings.SERVICE_ASKED.save(true);
        // Android has no way for apps to open the page of the service. This marks it in the list, where supported.
        String component = IslandService.getComponent(context).flattenToString();
        Bundle arguments = new Bundle();
        arguments.putString(":settings:fragment_args_key", component);
        Intent intent = new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .putExtra(":settings:fragment_args_key", component)
                .putExtra(":settings:show_fragment_args", arguments);

        show(context, "morphe_dynamic_island_service_title",
                str("morphe_dynamic_island_service_message", getServiceLabel(context)),
                // Android 13 blocks accessibility services of apps that are not from a store.
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU,
                intent, () -> {
                    onReturn.run();
                    Utils.runOnMainThreadDelayed(onReturn, SERVICE_DELAY_MILLISECONDS);
                });
    }

    /** The name Android shows in the list of the accessibility services. */
    private static String getServiceLabel(Context context) {
        try {
            PackageManager manager = context.getPackageManager();
            return manager.getServiceInfo(IslandService.getComponent(context), 0).loadLabel(manager).toString();
        } catch (PackageManager.NameNotFoundException ex) {
            return Utils.getApplicationName();
        }
    }

    private static void show(Context context, String titleKey, String message, boolean restricted, Intent settings,
                             Runnable onReturn) {
        new CustomDialog.Builder(context)
                .setTitle(str(titleKey))
                .setMessage(restricted
                        ? message + "\n\n" + str("morphe_dynamic_island_permission_restricted")
                        : message)
                .setOkButton(str("morphe_dynamic_island_permission_open"), () -> open(context, settings, onReturn))
                .setNeutralButton(str("morphe_dynamic_island_permission_app_info"), () -> open(context,
                        new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context)), onReturn))
                .setCancelButton()
                .show();
    }

    private static Uri packageUri(Context context) {
        return Uri.parse("package:" + context.getPackageName());
    }

    private static void open(Context context, Intent intent, Runnable onReturn) {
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
            context.startActivity(intent);
        } catch (Exception ex) {
            Logger.printException(() -> "Could not open " + intent.getAction(), ex);
        }
    }
}
