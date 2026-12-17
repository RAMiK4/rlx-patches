/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.music.layout

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resource.hasResourceId
import app.morphe.patcher.resource.resourceId
import app.morphe.patcher.resourceLiteral
import app.morphe.patcher.util.matchAllMethodIndicesForEach
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val HEADER_EXTENSION_CLASS = "Lapp/morphe/extension/music/patches/ChangeHeaderPatch;"

/**
 * YouTube Music 9.50 and later can show a header of the icon alone (action_bar_logo_ringo3, picked by a server
 * flag) in place of the logo with "Music" (action_bar_logo_ringo2), which is the one Morphe's Change header patch
 * replaces. The header is the logo with the name again, so the original and the chosen header logo are shown.
 */
internal val rlxMusicHeaderLogoPatch = patch {
    execute {
        if (!hasResourceId(ResourceType.DRAWABLE, "action_bar_logo_ringo3")) return@execute
        val logo = resourceId(ResourceType.DRAWABLE, "action_bar_logo_ringo2").toInt()

        resourceLiteral(ResourceType.DRAWABLE, "action_bar_logo_ringo3").matchAllMethodIndicesForEach { index ->
            val register = getInstruction<OneRegisterInstruction>(index).registerA
            addInstructions(
                index + 1,
                """
                    const v$register, $logo
                    invoke-static { v$register }, $HEADER_EXTENSION_CLASS->getHeaderDrawableId(I)I
                    move-result v$register
                """
            )
        }
    }
}
