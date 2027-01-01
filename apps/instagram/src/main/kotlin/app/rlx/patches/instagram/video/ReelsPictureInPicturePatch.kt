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
import app.crimera.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EXTENSION_CLASS = "$VIDEO_PACKAGE/ReelsPip;"
private const val SMALL_WINDOW_CLASS = "$VIDEO_PACKAGE/SmallWindow;"

/** The narrowest and the widest window that Android allows. */
private val NARROWEST = 0.41841.toRawBits()
private val WIDEST = 2.39.toRawBits()

/**
 * If a reel can be played in the small window: the server has to allow it, and its shape has to fit.
 */
internal object ReelFitsPipFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf(USER_SESSION_CLASS, "L"),
    filters = listOf(literal(NARROWEST), literal(WIDEST)),
)

/** Asks for the sound for the videos of a page. The small window does it by itself. */
internal object RequestSoundFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/media/AudioManager\$OnAudioFocusChangeListener;"),
    filters = listOf(methodCall(definingClass = "Landroid/media/AudioManager;", name = "requestAudioFocus")),
)

@Suppress("unused")
val reelsPictureInPicturePatch = patch(
    name = "Picture-in-picture for Reels",
    description = "Adds an option to turn on the small window of Instagram for Reels, which only some accounts " +
        "have. Needs Android 12 or newer.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch, videoPlayerPatch)

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(0, "invoke-static {}, $EXTENSION_CLASS->enable()V")

        // The setting of the user, which is off and not shown to every account.
        Fingerprint(
            definingClass = ReelFitsPipFingerprint.originalClassDef.type,
            returnType = "Z",
            parameters = listOf(USER_SESSION_CLASS, "Z"),
        ).method.apply {
            addInstructions(
                0,
                """
                    invoke-static {}, $EXTENSION_CLASS->isOn()Z
                    move-result v0
                    if-eqz v0, :instagram
                    return v0
                """.trimIndent(),
                ExternalLabel("instagram", getInstruction(0)),
            )
        }

        // The page below the small window must not take the sound from it.
        RequestSoundFingerprint.method.returnEarlyIf("invoke-static {}, $SMALL_WINDOW_CLASS->keepsSound()Z")

        // Every reel whose shape fits.
        ReelFitsPipFingerprint.method.apply {
            val reel = instructions.indexOfFirst { it.opcode == Opcode.IGET_OBJECT }
            // The object with the size is the first one that is asked for in the answer of the server, by a number.
            val size = instructions.indexOfFirst {
                it.opcode == Opcode.INVOKE_INTERFACE && it.getReference<MethodReference>()!!.let { call ->
                    call.returnType == call.definingClass && call.parameterTypes.map(CharSequence::toString) == listOf("I")
                }
            } - 1
            if (reel < 0 || size < reel || getInstruction(size).opcode != Opcode.CONST) throw PatchException("Could not find the shape of a reel")
            val register = getInstruction<TwoRegisterInstruction>(reel).registerA
            if (register == 0) throw PatchException("No free register for the small window")
            addInstructions(
                reel + 1,
                """
                    invoke-static {}, $EXTENSION_CLASS->isOn()Z
                    move-result v0
                    if-nez v0, :size
                """.trimIndent(),
                ExternalLabel("size", getInstruction(size)),
            )
        }
    }
}
