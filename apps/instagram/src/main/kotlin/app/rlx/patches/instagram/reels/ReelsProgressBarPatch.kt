/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.instagram.reels

import app.crimera.patches.instagram.misc.settings.SettingsStatusLoadFingerprint
import app.crimera.patches.instagram.misc.settings.settingsPatch
import app.crimera.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resourceLiteral
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val EXTENSION_CLASS = "Lapp/rlx/extension/instagram/reels/ReelProgressBar;"
private const val VIEW = "Landroid/view/View;"

/**
 * The fragment of the Reels viewer makes its layout.
 */
internal object ReelsScreenFingerprint : Fingerprint(
    name = "onCreateView",
    parameters = listOf("Landroid/view/LayoutInflater;", "Landroid/view/ViewGroup;", "Landroid/os/Bundle;"),
    returnType = VIEW,
    filters = listOf(
        resourceLiteral(ResourceType.LAYOUT, "layout_clips_viewer_fragment"),
        methodCall(
            parameters = listOf("Landroid/view/LayoutInflater;", "Landroid/view/ViewGroup;", "I", "Z"),
            returnType = VIEW,
        ),
        opcode(Opcode.MOVE_RESULT_OBJECT, location = MatchAfterImmediately()),
    ),
)

@Suppress("unused")
val reelsProgressBarPatch = patch(
    name = "Raise Reels progress bar",
    description = "Adds an option to keep the progress bar of Reels a little above the bottom of the screen, where " +
        "dragging it can switch to another app.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, $EXTENSION_CLASS->enable()V",
        )

        val index = ReelsScreenFingerprint.instructionMatches.last().index
        ReelsScreenFingerprint.method.apply {
            val register = getInstruction<OneRegisterInstruction>(index).registerA
            addInstruction(
                index + 1,
                "invoke-static/range {v$register .. v$register}, $EXTENSION_CLASS->onScreen($VIEW)V",
            )
        }
    }
}
