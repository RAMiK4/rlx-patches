/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.music.settings

import app.morphe.patches.music.misc.extension.sharedExtensionPatch
import app.morphe.patches.music.misc.settings.PreferenceScreen
import app.morphe.patches.music.shared.MusicActivityOnCreateFingerprint
import app.morphe.patches.shared.misc.settings.preference.PreferenceScreenPreference.Sorting
import app.rlx.patches.music.layout.rlxMusicHeaderLogoPatch
import app.rlx.patches.shared.moveToRlxCustomizations
import app.rlx.patches.shared.RLX_APP_GROUP_KEY
import app.rlx.patches.shared.putOrphanScreensIntoAppGroup
import app.rlx.patches.shared.putIntoGroup
import app.rlx.patches.shared.rlxCorePatch
import app.rlx.patches.shared.showGroupFirst

/**
 * The "RLX Customizations" screen of the YouTube Music settings. RLX patches add their settings here, and the Morphe
 * branding, theme and settings options are moved here (RlxCustomizations.kt).
 */
val RLX_CUSTOMIZATIONS_SCREEN = PreferenceScreen.Screen(
    // The first screen of the "App" section, which is shown first.
    key = "morphe_rlx_customizations_screen",
    titleKey = "rlx_customizations_screen_title",
    summaryKey = null,
    icon = "@drawable/rlx_settings_screen_customizations",
    iconBold = "@drawable/rlx_settings_screen_customizations_bold",
    layout = "@layout/morphe_preference_with_icon",
    sorting = Sorting.UNSORTED,
)

/**
 * Applied by the Morphe settings patch of YouTube Music, see rlx/README.md.
 */
val rlxSettingsPatch = rlxCorePatch(
    appId = "music",
    sharedExtensionPatch = sharedExtensionPatch,
    mainActivityOnCreateFingerprint = MusicActivityOnCreateFingerprint,
    customizationsScreen = RLX_CUSTOMIZATIONS_SCREEN,
    // The header logo with the name also where YouTube Music 9.50 shows the icon alone.
    appPatches = listOf(rlxMusicHeaderLogoPatch),
)

/**
 * Moves the Morphe settings of RLX Customizations there. Called by the Morphe settings patch of YouTube Music right
 * before the settings are written (RLX hook), see rlx/README.md.
 */
fun moveRlxCustomizations() {
    PreferenceScreen.showGroupFirst(RLX_APP_GROUP_KEY)
    PreferenceScreen.putIntoGroup(RLX_CUSTOMIZATIONS_SCREEN, RLX_APP_GROUP_KEY, first = true)
    PreferenceScreen.putOrphanScreensIntoAppGroup()
    moveToRlxCustomizations(
        settings = PreferenceScreen,
        target = RLX_CUSTOMIZATIONS_SCREEN,
    )
}
