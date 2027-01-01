/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.instagram.video

import app.crimera.patches.instagram.misc.settings.SettingsStatusLoadFingerprint
import app.crimera.patches.instagram.misc.settings.settingsPatch
import app.crimera.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val EXTENSION_CLASS = "$VIDEO_PACKAGE/VideoQuality;"
private const val PRODUCT_TYPE = "Lcom/instagram/model/mediatype/ProductType;"

/**
 * What the player gets to know about a video: its addresses, and a list of its qualities.
 */
internal object VideoSourceConstructorFingerprint : Fingerprint(
    name = "<init>",
    returnType = "V",
    custom = { method, _ ->
        val parameters = method.parameterTypes.map(CharSequence::toString)
        PRODUCT_TYPE in parameters && OBJECT in parameters && parameters.count { it == STRING } >= 10
    },
)

@Suppress("unused")
val videoQualityPatch = patch(
    name = "Default video quality",
    description = "Adds an option to choose the quality of videos. If the connection is too slow, the next lower " +
        "quality is played.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(0, "invoke-static {}, $EXTENSION_CLASS->enable()V")

        // The list is a text or, when Instagram has it only compressed, an object that unpacks it.
        Fingerprint(
            definingClass = VideoSourceConstructorFingerprint.originalClassDef.type,
            returnType = STRING,
            parameters = listOf(),
            custom = { method, _ ->
                method.implementation?.instructions?.any {
                    it.opcode == Opcode.INSTANCE_OF && it.getReference<TypeReference>()?.type == STRING
                } == true
            },
        ).method.apply {
            instructions.indices.filter { instructions[it].opcode == Opcode.RETURN_OBJECT }.reversed().forEach { index ->
                val register = getInstruction<OneRegisterInstruction>(index).registerA
                addInstructionsAtControlFlowLabel(
                    index,
                    """
                        invoke-static {v$register}, $EXTENSION_CLASS->filter($STRING)$STRING
                        move-result-object v$register
                    """.trimIndent(),
                )
            }
        }
    }
}
