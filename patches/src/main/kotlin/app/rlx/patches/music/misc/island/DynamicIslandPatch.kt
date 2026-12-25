/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.music.misc.island

import app.morphe.patches.music.misc.extension.sharedExtensionPatch
import app.morphe.patches.music.misc.settings.settingsPatch
import app.morphe.patches.music.shared.Constants.COMPATIBILITY_YOUTUBE_MUSIC
import app.morphe.patches.music.shared.MusicActivityOnCreateFingerprint
import app.rlx.patches.music.settings.RLX_CUSTOMIZATIONS_SCREEN
import app.rlx.patches.shared.island.baseDynamicIslandPatch
import app.rlx.patches.shared.island.baseDynamicIslandServicePatch

@Suppress("unused")
val dynamicIslandPatch = baseDynamicIslandPatch(
    COMPATIBILITY_YOUTUBE_MUSIC,
    RLX_CUSTOMIZATIONS_SCREEN,
    MusicActivityOnCreateFingerprint,
    sharedExtensionPatch,
    settingsPatch,
)

@Suppress("unused")
val dynamicIslandServicePatch = baseDynamicIslandServicePatch(
    COMPATIBILITY_YOUTUBE_MUSIC,
    "YT Music RLX - Dynamic Island",
    dynamicIslandPatch,
)
