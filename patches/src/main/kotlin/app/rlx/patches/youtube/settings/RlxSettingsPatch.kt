/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.youtube.settings

import app.morphe.patches.shared.misc.settings.preference.PreferenceScreenPreference.Sorting
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.misc.settings.PreferenceScreen
import app.morphe.patches.youtube.shared.YouTubeActivityOnCreateFingerprint
import app.rlx.patches.shared.moveToRlxCustomizations
import app.rlx.patches.shared.rlxCorePatch

/**
 * The "RLX Customizations" screen of the YouTube settings. RLX patches add their settings here, and the Morphe
 * branding, theme and settings options are moved here (RlxCustomizations.kt).
 */
val RLX_CUSTOMIZATIONS_SCREEN = PreferenceScreen.Screen(
    // The first screen of the "App" section (RlxSettingsLayout.kt).
    key = "morphe_rlx_customizations_screen",
    titleKey = "rlx_customizations_screen_title",
    summaryKey = null,
    icon = "@drawable/rlx_settings_screen_customizations",
    iconBold = "@drawable/rlx_settings_screen_customizations_bold",
    layout = "@layout/preference_with_icon",
    sorting = Sorting.UNSORTED,
)

/**
 * Applied by the Morphe settings patch of YouTube, see rlx/README.md.
 */
val rlxSettingsPatch = rlxCorePatch(
    appId = "youtube",
    sharedExtensionPatch = sharedExtensionPatch,
    mainActivityOnCreateFingerprint = YouTubeActivityOnCreateFingerprint,
    customizationsScreen = RLX_CUSTOMIZATIONS_SCREEN,
)

/**
 * Moves the Morphe settings of RLX Customizations there, then groups and orders the screens of the settings
 * (RlxSettingsLayout.kt). Called by the Morphe settings patch of YouTube right before the settings are written
 * (RLX hook), see rlx/README.md.
 */
fun moveRlxCustomizations() {
    moveToRlxCustomizations(
        settings = PreferenceScreen,
        target = RLX_CUSTOMIZATIONS_SCREEN,
    )
    applyRlxSettingsLayout()
}
