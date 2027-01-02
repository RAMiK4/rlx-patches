/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.instagram.video

import app.crimera.patches.instagram.misc.settings.SettingsStatusLoadFingerprint
import app.crimera.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.smali.ExternalLabel
import app.rlx.patches.instagram.bridge
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EXTENSION_CLASS = "$VIDEO_PACKAGE/FeedTap;"

/**
 * Plays or pauses the video of the feed, with the reason for a pause. Its class plays the videos of one feed, and also
 * listens to the volume keys.
 */
internal object FeedPlayOrPauseFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(STRING, "Z"),
    filters = listOf(string("start")),
    custom = { _, classDef ->
        classDef.interfaces.contains("Landroid/view/View\$OnKeyListener;") &&
            classDef.fields.any { it.type == playerTypes.player }
    },
)

@Suppress("unused")
val feedTapPatch = patch(
    name = "Tap to pause feed videos",
    description = "Adds an option to pause and play the videos in the feed with a tap in the middle.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(videoPlayerPatch)

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(0, "invoke-static {}, $EXTENSION_CLASS->enable()V")

        val controller = FeedPlayOrPauseFingerprint.classDef
        val playOrPause = FeedPlayOrPauseFingerprint.originalMethod
        bridge(EXTENSION_CLASS, "setPlaying", 3, """
            check-cast p0, ${controller.type}
            const-string v0, "tapped"
            invoke-virtual {p0, v0, p1}, $playOrPause
            return-void
        """)

        val video = controller.methods.filter { it.parameterTypes.isEmpty() && it.returnType.startsWith("L") }
            .only("the video of the feed") { method ->
                classDefByOrNull(method.returnType)?.methods?.any { it.name == "getTypeName" } == true
            }
        bridge(EXTENSION_CLASS, "video", 1, """
            check-cast p0, ${controller.type}
            invoke-virtual {p0}, $video
            move-result-object p0
            return-object p0
        """)

        // Also when the feed has only moved.
        controller.methods.only("the start of the feed") {
            it.isStatic && it.returnType == "V" &&
                it.hasParameters(controller.type, STRING, "Z", "Z", "Z", "Z")
        }.returnEarlyIf("invoke-static/range {p0 .. p0}, $EXTENSION_CLASS->staysPaused($OBJECT)Z")

        // Every time the feed gets a player.
        val player = controller.instanceFields.only("the player of the feed") { it.type == playerTypes.player }
        controller.methods.forEach { method ->
            val changes = method.implementation?.instructions?.withIndex()?.filter { (_, instruction) ->
                instruction.opcode == Opcode.IPUT_OBJECT && instruction.getReference<FieldReference>() == player
            }?.map { it.index }.orEmpty()
            changes.reversed().forEach { index ->
                val change = method.getInstruction<TwoRegisterInstruction>(index)
                method.addInstruction(
                    index + 1,
                    "invoke-static {v${change.registerB}, v${change.registerA}}, " +
                        "$EXTENSION_CLASS->onController($OBJECT$OBJECT)V",
                )
            }
        }

        // For a tap with a screen reader, Instagram also saves in the post that its video is paused.
        val setPaused = controller.methods.flatMap { method ->
            val instructions = method.implementation?.instructions?.toList().orEmpty()
            instructions.zipWithNext().mapNotNull { (call, next) ->
                if (call.getReference<MethodReference>()?.toString() != playOrPause.toString()) return@mapNotNull null
                next.getReference<MethodReference>()?.takeIf {
                    it.returnType == "V" && it.parameterTypes.map(CharSequence::toString) == listOf("Z")
                }
            }
        }.distinctBy { it.toString() }.only("the paused state of a post")
        bridge(EXTENSION_CLASS, "setPaused", 2, """
            check-cast p0, ${setPaused.definingClass}
            invoke-virtual {p0, p1}, $setPaused
            return-void
        """)

        val (touch, post, media) = postTouch()
        val state = classDefBy(post.type).instanceFields.only("the state of a post") { it.type == setPaused.definingClass }
        Fingerprint(
            definingClass = touch,
            name = "onSingleTapConfirmed",
            returnType = "Z",
            parameters = listOf(MOTION_EVENT),
        ).method.apply {
            addInstructions(
                0,
                """
                    move-object/from16 v2, p0
                    iget-object v2, v2, $post
                    iget-object v0, v2, $media
                    iget-object v2, v2, $state
                    move-object/from16 v1, p1
                    invoke-static {v0, v1, v2}, $EXTENSION_CLASS->onTap($VIEW$MOTION_EVENT$OBJECT)Z
                    move-result v0
                    if-eqz v0, :instagram
                    return v0
                """.trimIndent(),
                ExternalLabel("instagram", getInstruction(0)),
            )
        }
    }
}
