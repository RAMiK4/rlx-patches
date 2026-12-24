/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.youtube.misc.island

import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patches.all.misc.resources.addResourcesPatch
import app.morphe.patches.shared.misc.mediasession.addSetMetadataWithSessionHook
import app.morphe.patches.shared.misc.mediasession.addSetPlaybackStateHook
import app.morphe.patches.shared.misc.mediasession.mediaSessionHookPatch
import app.morphe.patches.shared.misc.settings.preference.ListPreference
import app.morphe.patches.shared.misc.settings.preference.NonInteractivePreference
import app.morphe.patches.shared.misc.settings.preference.PreferenceScreenPreference
import app.morphe.patches.shared.misc.settings.preference.SwitchPreference
import app.morphe.patches.shared.misc.settings.preference.bulletPointPreference
import app.morphe.patches.shared.misc.settings.preference.noTitleUnsortedPreferenceCategory
import app.morphe.patches.shared.misc.settings.preference.seekBarPreference
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.misc.settings.settingsPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE
import app.morphe.patches.youtube.shared.YouTubeActivityOnCreateFingerprint
import app.rlx.patches.youtube.settings.RLX_CUSTOMIZATIONS_SCREEN

private const val EXTENSION_PACKAGE = "app.rlx.extension.shared.island"
private const val EXTENSION_CLASS = "Lapp/rlx/extension/shared/island/DynamicIsland;"

/**
 * The window of the island needs `SYSTEM_ALERT_WINDOW`, which the manifest of YouTube already has.
 */
@Suppress("unused")
val dynamicIslandPatch = patch(
    name = "Dynamic Island",
    description = "Adds an option to show the video that plays in the background in an island around the camera, " +
            "with playback controls. Works on every phone and with every package name.",
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)

    dependsOn(
        sharedExtensionPatch,
        settingsPatch,
        addResourcesPatch,
        mediaSessionHookPatch,
    )

    execute {
        RLX_CUSTOMIZATIONS_SCREEN.addPreferences(
            PreferenceScreenPreference(
                key = "rlx_dynamic_island_screen",
                titleKey = "morphe_dynamic_island_screen_title",
                summaryKey = "morphe_dynamic_island_screen_summary",
                sorting = PreferenceScreenPreference.Sorting.UNSORTED,
                preferences = setOf(
                    noTitleUnsortedPreferenceCategory(
                        SwitchPreference(
                            "morphe_dynamic_island",
                            summary = true,
                            tag = "$EXTENSION_PACKAGE.IslandSwitchPreference",
                        ),
                        NonInteractivePreference(
                            "morphe_dynamic_island_permission",
                            summaryKey = null,
                            tag = "$EXTENSION_PACKAGE.IslandPermissionPreference",
                            selectable = true,
                        ),
                    ),
                    noTitleUnsortedPreferenceCategory(
                        NonInteractivePreference(
                            "morphe_dynamic_island_placement",
                            tag = "$EXTENSION_PACKAGE.IslandPlacementPreference",
                            selectable = true,
                        ),
                        ListPreference("morphe_dynamic_island_indicator"),
                        SwitchPreference("morphe_dynamic_island_hide_landscape", summary = true),
                        seekBarPreference("morphe_dynamic_island_paused_seconds", selectable = true),
                    ),
                    noTitleUnsortedPreferenceCategory(
                        bulletPointPreference("morphe_dynamic_island_usage"),
                    ),
                ),
            ),
        )

        // Knows from the start which screens of the app are open.
        YouTubeActivityOnCreateFingerprint.method.addInstruction(
            0,
            "invoke-static/range { p0 .. p0 }, $EXTENSION_CLASS->initialize(Landroid/app/Activity;)V",
        )

        addSetMetadataWithSessionHook(
            "$EXTENSION_CLASS->onSetMetadata(Landroid/media/session/MediaSession;Landroid/media/MediaMetadata;)V"
        )
        addSetPlaybackStateHook("$EXTENSION_CLASS->onSetPlaybackState(Landroid/media/session/PlaybackState;)V")
    }
}
