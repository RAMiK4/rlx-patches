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
 * Shows if the island is above the status bar, and opens the settings of the accessibility service it needs for that.
 */
@SuppressWarnings({"unused", "deprecation"})
public class IslandServicePreference extends Preference {

    public IslandServicePreference(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    public boolean isEnabled() {
        return super.isEnabled() && IslandService.isDeclared(getContext());
    }

    @Override
    public CharSequence getSummary() {
        if (!IslandService.isDeclared(getContext())) return str("morphe_dynamic_island_service_summary_missing");
        if (IslandService.isOn()) return str("morphe_dynamic_island_service_summary_on");
        return str(IslandService.isTurnedOn(getContext())
                ? "morphe_dynamic_island_service_summary_stopped"
                : "morphe_dynamic_island_service_summary_off");
    }

    @Override
    protected void onClick() {
        IslandPermission.requestService(getContext(), this::notifyChanged);
    }
}
