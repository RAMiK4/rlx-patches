/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.shared.island

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceXml
import app.morphe.patcher.util.matchAllMethodIndicesForEach
import app.morphe.patches.all.misc.resources.addResourcesPatch
import app.morphe.patches.shared.misc.mediasession.addSetMetadataWithSessionHook
import app.morphe.patches.shared.misc.mediasession.addSetPlaybackStateHook
import app.morphe.patches.shared.misc.mediasession.mediaSessionHookPatch
import app.morphe.patches.shared.misc.settings.preference.BasePreferenceScreen
import app.morphe.patches.shared.misc.settings.preference.ListPreference
import app.morphe.patches.shared.misc.settings.preference.NonInteractivePreference
import app.morphe.patches.shared.misc.settings.preference.PreferenceScreenPreference
import app.morphe.patches.shared.misc.settings.preference.SwitchPreference
import app.morphe.patches.shared.misc.settings.preference.bulletPointPreference
import app.morphe.patches.shared.misc.settings.preference.noTitleUnsortedPreferenceCategory
import app.morphe.patches.shared.misc.settings.preference.seekBarPreference
import app.morphe.util.fiveRegisters
import app.rlx.patches.shared.writeResource

private const val EXTENSION_PACKAGE = "app.rlx.extension.shared.island"
private const val EXTENSION_CLASS = "Lapp/rlx/extension/shared/island/DynamicIsland;"
private const val EXTENSION_ACCESSIBILITY_CLASS = "Lapp/rlx/extension/shared/island/IslandAccessibility;"
private const val ACCESSIBILITY_MANAGER = "Landroid/view/accessibility/AccessibilityManager;"
private const val ACCESSIBILITY_STATE_CHANGE_LISTENER =
    $$"Landroid/view/accessibility/AccessibilityManager$AccessibilityStateChangeListener;"
private const val OVERLAY_PERMISSION = "android.permission.SYSTEM_ALERT_WINDOW"

/**
 * @param preferenceScreen Screen the settings of the island are added to.
 */
internal fun baseDynamicIslandPatch(
    compatibility: Compatibility,
    preferenceScreen: BasePreferenceScreen.Screen,
    mainActivityOnCreateFingerprint: Fingerprint,
    vararg dependencies: Patch,
) = patch(
    name = "Dynamic Island",
    description = "Adds an option to show what plays in the background in an island around the camera, " +
            "with playback controls. Works on every phone and with every package name.",
) {
    compatibleWith(compatibility)

    dependsOn(
        *dependencies,
        addResourcesPatch,
        mediaSessionHookPatch,
    )

    execute {
        preferenceScreen.addPreferences(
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
                            "morphe_dynamic_island_service",
                            summaryKey = null,
                            tag = "$EXTENSION_PACKAGE.IslandServicePreference",
                            selectable = true,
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
                        SwitchPreference("morphe_dynamic_island_lock_screen", summary = true),
                        SwitchPreference("morphe_dynamic_island_hide_landscape", summary = true),
                        seekBarPreference("morphe_dynamic_island_paused_seconds", selectable = true),
                    ),
                    noTitleUnsortedPreferenceCategory(
                        bulletPointPreference("morphe_dynamic_island_usage"),
                    ),
                ),
            ),
        )

        // YouTube has the permission already, YouTube Music does not.
        resourceXml("AndroidManifest.xml").use { manifest ->
            if (manifest.elements("uses-permission").none { it.attribute("android:name") == OVERLAY_PERMISSION }) {
                manifest.root.appendChild("uses-permission") {
                    setAttribute("android:name", OVERLAY_PERMISSION)
                }
            }
        }

        // Knows from the start which screens of the app are open.
        mainActivityOnCreateFingerprint.method.addInstruction(
            0,
            "invoke-static/range { p0 .. p0 }, $EXTENSION_CLASS->initialize(Landroid/app/Activity;)V",
        )

        addSetMetadataWithSessionHook(
            "$EXTENSION_CLASS->onSetMetadata(Landroid/media/session/MediaSession;Landroid/media/MediaMetadata;)V"
        )
        addSetPlaybackStateHook("$EXTENSION_CLASS->onSetPlaybackState(Landroid/media/session/PlaybackState;)V")
    }
}

/**
 * Declares the accessibility service whose window is above the status bar. A patch of its own that is off by default,
 * because Google Play Protect can block the installation of apps with an accessibility service.
 *
 * @param label Name of the service in the settings of Android.
 */
internal fun baseDynamicIslandServicePatch(
    compatibility: Compatibility,
    label: String,
    dynamicIslandPatch: Patch,
) = patch(
    name = "Dynamic Island above the status bar",
    description = "Lets the Dynamic Island cover the icons of the status bar, with an accessibility service that " +
            "cannot read the screen. Google Play Protect can block the installation of apps with such a service.",
    default = false,
) {
    compatibleWith(compatibility)

    dependsOn(dynamicIslandPatch)

    execute {
        writeResource("res/xml/rlx_dynamic_island_service.xml", "rlx/island/service.xml")

        resourceXml("AndroidManifest.xml").use { manifest ->
            manifest.elements("application").first().appendChild("service") {
                setAttribute("android:name", "$EXTENSION_PACKAGE.IslandService")
                setAttribute("android:label", label)
                // Android itself can use the service anyway.
                setAttribute("android:exported", "false")
                setAttribute("android:permission", "android.permission.BIND_ACCESSIBILITY_SERVICE")
                appendChild("intent-filter") {
                    appendChild("action") {
                        setAttribute("android:name", "android.accessibilityservice.AccessibilityService")
                    }
                }
                appendChild("meta-data") {
                    setAttribute("android:name", "android.accessibilityservice")
                    setAttribute("android:resource", "@xml/rlx_dynamic_island_service")
                }
            }
        }

        // The app changes for screen readers if any accessibility service is on, such as the player of YouTube.
        // Every question of the app about them is answered without the service of the island.
        listOf(
            Triple("isEnabled", "", "Z"),
            Triple("isTouchExplorationEnabled", "", "Z"),
            Triple("getEnabledAccessibilityServiceList", "I", "Ljava/util/List;"),
            Triple("addAccessibilityStateChangeListener", ACCESSIBILITY_STATE_CHANGE_LISTENER, "Z"),
            Triple("removeAccessibilityStateChangeListener", ACCESSIBILITY_STATE_CHANGE_LISTENER, "Z"),
        ).forEach { (name, parameter, returnType) ->
            Fingerprint(
                filters = listOf(
                    methodCall(definingClass = ACCESSIBILITY_MANAGER, name = name),
                ),
                custom = { _, classDef ->
                    !classDef.type.startsWith("Lapp/rlx/extension") && !classDef.type.startsWith("Lapp/morphe/extension")
                },
            ).matchAllMethodIndicesForEach { index ->
                replaceInstruction(
                    index,
                    "invoke-static { ${fiveRegisters(index)} }, " +
                            "$EXTENSION_ACCESSIBILITY_CLASS->$name($ACCESSIBILITY_MANAGER$parameter)$returnType",
                )
            }
        }
    }
}
