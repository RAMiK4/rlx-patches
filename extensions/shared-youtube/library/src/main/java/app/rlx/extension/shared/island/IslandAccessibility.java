/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.ComponentName;
import android.content.Context;
import android.provider.Settings;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityManager.AccessibilityStateChangeListener;

import androidx.annotation.Nullable;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Utils;

/**
 * Hides {@link IslandService} from the app. With an accessibility service turned on, YouTube can change its player for
 * screen readers (such as the additional 10 seconds buttons), but the service of the island needs none of that.
 * <p>
 * Also hides the service of another app with this patch. Other accessibility services work as always.
 */
@SuppressWarnings("unused")
public final class IslandAccessibility {

    /** The listeners of the app and the ones Android calls in place of them, both only while the app uses them. */
    private static final Map<AccessibilityStateChangeListener, WeakReference<AccessibilityStateChangeListener>>
            LISTENERS = new WeakHashMap<>();

    private IslandAccessibility() {
    }

    /**
     * Injection point.
     */
    public static boolean isEnabled(AccessibilityManager manager) {
        return manager.isEnabled() && !isOnlyIslandTurnedOn();
    }

    /**
     * Injection point.
     */
    public static boolean isTouchExplorationEnabled(AccessibilityManager manager) {
        if (!manager.isTouchExplorationEnabled()) return false;
        if (!isIslandTurnedOn()) return true;
        // Never asked for by the island: only on if another service asks for it.
        for (AccessibilityServiceInfo service
                : getEnabledAccessibilityServiceList(manager, AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
            if ((service.flags & AccessibilityServiceInfo.FLAG_REQUEST_TOUCH_EXPLORATION_MODE) != 0) return true;
        }
        return false;
    }

    /**
     * Injection point.
     */
    public static List<AccessibilityServiceInfo> getEnabledAccessibilityServiceList(AccessibilityManager manager,
                                                                                    int feedbackTypeFlags) {
        List<AccessibilityServiceInfo> services = manager.getEnabledAccessibilityServiceList(feedbackTypeFlags);
        if (services == null || services.isEmpty()) return services;
        List<AccessibilityServiceInfo> others = new ArrayList<>(services.size());
        for (AccessibilityServiceInfo service : services) {
            if (service == null || !isIsland(service.getId())) others.add(service);
        }
        return others;
    }

    /**
     * Injection point.
     */
    public static boolean addAccessibilityStateChangeListener(AccessibilityManager manager,
                                                              AccessibilityStateChangeListener listener) {
        if (listener == null) return manager.addAccessibilityStateChangeListener(null);
        AccessibilityStateChangeListener called;
        synchronized (LISTENERS) {
            called = getCalledListener(listener);
            if (called == null) {
                called = enabled -> listener.onAccessibilityStateChanged(enabled && !isOnlyIslandTurnedOn());
                LISTENERS.put(listener, new WeakReference<>(called));
            }
        }
        return manager.addAccessibilityStateChangeListener(called);
    }

    /**
     * Injection point.
     */
    public static boolean removeAccessibilityStateChangeListener(AccessibilityManager manager,
                                                                 AccessibilityStateChangeListener listener) {
        AccessibilityStateChangeListener called;
        synchronized (LISTENERS) {
            called = getCalledListener(listener);
        }
        return manager.removeAccessibilityStateChangeListener(called == null ? listener : called);
    }

    @Nullable
    private static AccessibilityStateChangeListener getCalledListener(AccessibilityStateChangeListener listener) {
        WeakReference<AccessibilityStateChangeListener> called = LISTENERS.get(listener);
        return called == null ? null : called.get();
    }

    private static boolean isIslandTurnedOn() {
        for (String service : getTurnedOnServices()) {
            if (isIsland(service)) return true;
        }
        return false;
    }

    private static boolean isOnlyIslandTurnedOn() {
        boolean island = false;
        for (String service : getTurnedOnServices()) {
            if (service.isEmpty()) continue;
            if (!isIsland(service)) return false;
            island = true;
        }
        return island;
    }

    private static boolean isIsland(@Nullable String service) {
        ComponentName component = service == null ? null : ComponentName.unflattenFromString(service);
        return component != null && IslandService.class.getName().equals(component.getClassName());
    }

    private static String[] getTurnedOnServices() {
        Context context = Utils.getContext();
        // Android keeps the value in the app until it changes.
        String services = context == null ? null : Settings.Secure.getString(context.getContentResolver(),
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        return services == null ? new String[0] : services.split(":");
    }
}
