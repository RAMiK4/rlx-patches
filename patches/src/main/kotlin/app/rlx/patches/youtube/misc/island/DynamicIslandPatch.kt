/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.youtube.misc.island

import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.misc.settings.settingsPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import app.morphe.patches.youtube.shared.YouTubeActivityOnCreateFingerprint
import app.rlx.patches.shared.island.baseDynamicIslandPatch
import app.rlx.patches.shared.island.baseDynamicIslandServicePatch
import app.rlx.patches.youtube.settings.RLX_CUSTOMIZATIONS_SCREEN

@Suppress("unused")
val dynamicIslandPatch = baseDynamicIslandPatch(
    COMPATIBILITY_YOUTUBE,
    RLX_CUSTOMIZATIONS_SCREEN,
    YouTubeActivityOnCreateFingerprint,
    sharedExtensionPatch,
    settingsPatch,
)

@Suppress("unused")
val dynamicIslandServicePatch = baseDynamicIslandServicePatch(
    COMPATIBILITY_YOUTUBE,
    "YouTube RLX - Dynamic Island",
    dynamicIslandPatch,
)
