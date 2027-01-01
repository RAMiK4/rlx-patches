/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.instagram.video

import app.crimera.patches.instagram.misc.settings.SettingsStatusLoadFingerprint
import app.crimera.patches.instagram.misc.settings.settingsPatch
import app.crimera.patches.instagram.misc.distractionFree.doubleTap.ReelOnDoubleTapFingerprint
import app.crimera.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel

private const val SKIP_CLASS = "$VIDEO_PACKAGE/ReelSkip;"
private const val EDGE_CLASS = "$VIDEO_PACKAGE/ReelEdgeSwipes;"
private const val MOTION_EVENT = "Landroid/view/MotionEvent;"

/**
 * The layout around the pages of Reels. Redex keeps the name of the class.
 */
internal object ReelsLayoutTouchFingerprint : Fingerprint(
    definingClass = "Linstagram/features/clips/viewer/ui/ClipsSwipeRefreshLayout;",
    name = "dispatchTouchEvent",
    returnType = "Z",
    parameters = listOf(MOTION_EVENT),
)

@Suppress("unused")
val reelsDoubleTapSkipPatch = patch(
    name = "Double tap to skip in Reels",
    description = "Adds an option to go 10 seconds back or forward with a double tap on the left or right side of a " +
        "reel. In the middle it is still a like.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(videoPlayerPatch)

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(0, "invoke-static {}, $SKIP_CLASS->enable()V")
    }

    // Before Piko's option that turns off the like, which ends the method.
    finalize {
        val view = ReelOnDoubleTapFingerprint.originalClassDef.instanceFields.only("the view of a reel") { it.type == VIEW }
        ReelOnDoubleTapFingerprint.method.apply {
            addInstructions(
                0,
                """
                    move-object/from16 v0, p0
                    iget-object v0, v0, $view
                    move-object/from16 v1, p1
                    invoke-static {v0, v1}, $SKIP_CLASS->onDoubleTap($VIEW$MOTION_EVENT)Z
                    move-result v0
                    if-eqz v0, :like
                    return v0
                """.trimIndent(),
                ExternalLabel("like", getInstruction(0)),
            )
        }
    }
}

@Suppress("unused")
val reelsEdgeSwipesPatch = patch(
    name = "Edge swipes in Reels",
    description = "Adds options to change the brightness with a swipe at the left edge of Reels, and the volume with " +
        "a swipe at the right edge.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(0, "invoke-static {}, $EDGE_CLASS->enable()V")

        ReelsLayoutTouchFingerprint.method.apply {
            addInstructions(
                0,
                """
                    invoke-static {p0, p1}, $EDGE_CLASS->onTouch(Landroid/view/ViewGroup;$MOTION_EVENT)Z
                    move-result v0
                    if-eqz v0, :instagram
                    return v0
                """.trimIndent(),
                ExternalLabel("instagram", getInstruction(0)),
            )
        }
    }
}
