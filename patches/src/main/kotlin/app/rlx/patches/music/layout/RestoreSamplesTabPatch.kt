/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.music.layout

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patches.music.layout.buttons.navigation.navigationBarPatch
import app.morphe.patches.music.misc.settings.PreferenceScreen
import app.morphe.patches.music.shared.Constants.COMPATIBILITY_YOUTUBE_MUSIC
import app.morphe.patches.shared.misc.settings.preference.SwitchPreference
import app.rlx.patches.shared.addSettingAfter
import app.rlx.patches.shared.rlxLogger
import com.android.tools.smali.dexlib2.AccessFlags

private const val EXTENSION_CLASS = "Lapp/rlx/extension/music/samples/RestoreSamplesTabPatch;"

/** Morphe's extension of the Navigation bar patch, which adds the navigation buttons. */
private const val MORPHE_NAVIGATION_CLASS = "Lapp/morphe/extension/music/patches/NavigationBarPatch;"

private const val SETTING_KEY = "morphe_music_rlx_restore_samples_tab"

/** Morphe's "Hide Samples button" of Navigation bar > Buttons, which the RLX setting comes right after. */
private const val MORPHE_HIDE_SAMPLES_KEY = "morphe_music_hide_navigation_bar_samples_button"

/**
 * YouTube Music removed the Samples tab of the navigation bar on the server in November 2026: the guide response no
 * longer has it. The app still has the tab and the server still serves its feed, so the tab is added back.
 *
 * No fingerprint of its own: Morphe's Navigation bar patch already hooks the list of navigation buttons (for its
 * Downloads and Settings buttons) and creates buttons with the factory of the app. The RLX extension is called first
 * in Morphe's `addNavigationButtons`, and creates the tab with Morphe's `createNavigationButton`.
 */
@Suppress("unused")
val restoreSamplesTabPatch = patch(
    name = "Restore Samples tab",
    description = "RLX Patches feature: brings back the Samples tab that YouTube Music removed from the navigation " +
        "bar, between Home and Search. Setting in Navigation bar > Buttons.",
) {
    dependsOn(navigationBarPatch)

    compatibleWith(COMPATIBILITY_YOUTUBE_MUSIC)

    execute {
        // Next to Morphe's "Hide Samples button", which wins over it.
        val setting = SwitchPreference(SETTING_KEY, summary = true)
        if (!addSettingAfter(PreferenceScreen.NAVIGATION, MORPHE_HIDE_SAMPLES_KEY, setting)) {
            rlxLogger.warning("Restore Samples tab: $MORPHE_HIDE_SAMPLES_KEY not found, the setting is added to Navigation")
            PreferenceScreen.NAVIGATION.addPreferences(setting)
        }

        val morpheClass = mutableClassDefBy(MORPHE_NAVIGATION_CLASS)

        // Morphe's factory of navigation buttons is private; the RLX extension calls it.
        val factory = morpheClass.methods.singleOrNull { it.name == "createNavigationButton" }
            ?: throw PatchException("createNavigationButton not found in $MORPHE_NAVIGATION_CLASS")
        factory.accessFlags = (factory.accessFlags and AccessFlags.PRIVATE.value.inv()) or AccessFlags.PUBLIC.value

        mutableClassDefBy(EXTENSION_CLASS).methods.single { it.name == "createNavigationButton" }.addInstructions(
            0,
            """
                invoke-static { p0, p1, p2, p3 }, $factory
                move-result-object p0
                return-object p0
            """,
        )

        // First in addNavigationButtons, so Morphe's order of the buttons and its hiding also apply to the tab.
        val addButtons = morpheClass.methods.singleOrNull {
            it.name == "addNavigationButtons" && it.parameterTypes.size == 2
        } ?: throw PatchException("addNavigationButtons not found in $MORPHE_NAVIGATION_CLASS")
        addButtons.addInstructions(
            0,
            """
                invoke-static { p0, p1 }, $EXTENSION_CLASS->addSamplesTab(Ljava/lang/Object;Ljava/util/List;)Ljava/util/List;
                move-result-object p1
            """,
        )
    }
}
