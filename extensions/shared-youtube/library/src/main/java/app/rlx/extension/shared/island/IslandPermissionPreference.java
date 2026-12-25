/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import static app.morphe.extension.shared.StringRef.str;

import android.content.Context;
import android.preference.Preference;
import android.util.AttributeSet;

/**
 * Shows if the island may be displayed over other apps, and opens the settings of this permission.
 */
@SuppressWarnings({"unused", "deprecation"})
public class IslandPermissionPreference extends Preference {

    public IslandPermissionPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public CharSequence getSummary() {
        if (IslandService.isOn()) return str("morphe_dynamic_island_permission_summary_not_needed");
        return str(IslandPermission.canDrawOverlays(getContext())
                ? "morphe_dynamic_island_permission_summary_on"
                : "morphe_dynamic_island_permission_summary_off");
    }

    @Override
    protected void onClick() {
        IslandPermission.requestOverlay(getContext(), this::notifyChanged);
    }
}
