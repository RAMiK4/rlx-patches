/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared.island;

import android.content.Context;
import android.util.AttributeSet;

import app.morphe.extension.shared.settings.preference.BooleanSettingPreference;

/**
 * Turns the island on, and asks for the permission it needs.
 */
@SuppressWarnings({"unused", "deprecation"})
public class IslandSwitchPreference extends BooleanSettingPreference {

    public IslandSwitchPreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onClick() {
        super.onClick();
        if (isChecked() && !IslandPermission.isBestGranted(getContext())) {
            // Also updates the preferences below, which show if the permissions are given.
            IslandPermission.request(getContext(), this::notifyChanged);
        }
    }
}
