/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import android.accessibilityservice.AccessibilityService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.provider.Settings;
import android.view.accessibility.AccessibilityEvent;

import androidx.annotation.Nullable;

import app.morphe.extension.shared.Logger;

/**
 * Lets the island be above the status bar: Android has no other window there for an app.
 * <p>
 * It is only used for its window. Its declaration (rlx/island/service.xml) asks for no events and not for the content
 * of the screen, so it learns nothing of other apps. Only in the app with the patch that declares it.
 */
public final class IslandService extends AccessibilityService {

    /** While the service is turned on. Only used on the main thread. */
    @Nullable
    private static IslandService instance;
    @Nullable
    private static Boolean declared;

    @Nullable
    static IslandService get() {
        return instance;
    }

    static boolean isOn() {
        return instance != null;
    }

    static ComponentName getComponent(Context context) {
        return new ComponentName(context.getPackageName(), IslandService.class.getName());
    }

    /** If the app was patched with the service. */
    static boolean isDeclared(Context context) {
        if (declared == null) {
            try {
                context.getPackageManager().getServiceInfo(getComponent(context), 0);
                declared = true;
            } catch (PackageManager.NameNotFoundException ex) {
                declared = false;
            }
        }
        return declared;
    }

    /** If the user turned the service on in Android, also while Android does not run it. */
    static boolean isTurnedOn(Context context) {
        String services = Settings.Secure.getString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (services == null) return false;
        ComponentName component = getComponent(context);
        for (String service : services.split(":")) {
            if (component.equals(ComponentName.unflattenFromString(service))) return true;
        }
        return false;
    }

    @Override
    protected void onServiceConnected() {
        Logger.printDebug(() -> "Island service connected");
        instance = this;
        DynamicIsland.onWindowChanged();
    }

    @Override
    public boolean onUnbind(Intent intent) {
        disconnect();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        disconnect();
        super.onDestroy();
    }

    private void disconnect() {
        if (instance != this) return;
        instance = null;
        DynamicIsland.onWindowChanged();
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
    }

    @Override
    public void onInterrupt() {
    }
}
