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
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string

private const val EXTENSION_CLASS = "$VIDEO_PACKAGE/FeedSeekBar;"

/**
 * The progress of the video that plays in the feed: position and duration.
 */
internal object FeedVideoProgressFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("I", "I", "Z"),
    filters = listOf(string("IgFeedVideoPlayer: Persistent Visible Cover Image")),
)

@Suppress("unused")
val feedVideoSeekBarPatch = patch(
    name = "Progress bar for feed videos",
    description = "Adds an option for a progress bar that can be dragged at the lower end of the videos in the feed.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(videoPlayerPatch)

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(0, "invoke-static {}, $EXTENSION_CLASS->enable()V")

        val player = FeedVideoProgressFingerprint.originalClassDef.instanceFields
            .only("the player of the feed") { it.type == playerTypes.player }
        FeedVideoProgressFingerprint.method.addInstructions(
            0,
            """
                move-object/from16 v0, p0
                iget-object v0, v0, $player
                move/from16 v1, p1
                move/from16 v2, p2
                invoke-static {v0, v1, v2}, $EXTENSION_CLASS->onProgress(${OBJECT}II)V
            """.trimIndent(),
        )
    }
}
