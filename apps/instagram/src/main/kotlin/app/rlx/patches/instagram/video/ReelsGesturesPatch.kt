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
import app.morphe.patcher.literal
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val MEDIA_LAYOUT = "Lcom/instagram/ui/widget/framelayout/MediaFrameLayout;"
private const val SKIP_CLASS = "$VIDEO_PACKAGE/ReelSkip;"
private const val EDGE_CLASS = "$VIDEO_PACKAGE/ReelEdgeSwipes;"
private const val HOLD_CLASS = "$VIDEO_PACKAGE/ReelHold;"
internal const val MOTION_EVENT = "Landroid/view/MotionEvent;"

/**
 * The layout around the pages of Reels. Redex keeps the name of the class.
 */
internal object ReelsLayoutTouchFingerprint : Fingerprint(
    definingClass = "Linstagram/features/clips/viewer/ui/ClipsSwipeRefreshLayout;",
    name = "dispatchTouchEvent",
    returnType = "Z",
    parameters = listOf(MOTION_EVENT),
)

/** A double tap on the photo or video of a post, which has its view in an object of its own. */
internal object PostOnDoubleTapFingerprint : Fingerprint(
    name = "onDoubleTap",
    returnType = "Z",
    parameters = listOf(MOTION_EVENT),
    custom = { method, classDef ->
        classDef.superclass == "Landroid/view/GestureDetector\$SimpleOnGestureListener;" &&
            method.references<FieldReference>().any { it.type == MEDIA_LAYOUT }
    },
)

/** The taps on a post: their class, its field with the parts of the post, and the field in there with the view. */
internal fun postTouch(): Triple<String, FieldReference, FieldReference> {
    val fields = PostOnDoubleTapFingerprint.originalMethod.references<FieldReference>()
    val touch = PostOnDoubleTapFingerprint.originalClassDef.type
    val post = fields.first { it.definingClass == touch }
    return Triple(touch, post, fields.first { it.definingClass == post.type && it.type == MEDIA_LAYOUT })
}

/** If a held finger is at the left or right edge of a reel, which then plays at 2x speed. */
internal object ReelHoldAtEdgeFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf("L", "F"),
    filters = listOf(literal(150f.toRawBits().toLong())),
    custom = { method, classDef -> method.isStatic && method.parameterTypes.first().toString() == classDef.type },
)

@Suppress("unused")
val reelsDoubleTapSkipPatch = patch(
    name = "Double tap to skip in Reels",
    description = "Adds an option to go 10 seconds back or forward with a double tap on the left or right side of a " +
        "reel. In the middle it is still a like. Also for the videos of a profile.",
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
        PostOnDoubleTapFingerprint.method.apply {
            val (_, post, media) = postTouch()
            addInstructions(
                0,
                """
                    move-object/from16 v0, p0
                    iget-object v0, v0, $post
                    iget-object v0, v0, $media
                    move-object/from16 v1, p1
                    invoke-static {v0, v1}, $SKIP_CLASS->onPostDoubleTap($VIEW$MOTION_EVENT)Z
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
val reelsHoldAtRightEdgePatch = patch(
    name = "Hold for 2x speed at the right edge of Reels",
    description = "Adds an option to play a reel at 2x speed also while the finger is held next to the buttons at the " +
        "right edge, where Instagram opens a menu.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(0, "invoke-static {}, $HOLD_CLASS->enable()V")

        ReelHoldAtEdgeFingerprint.method.addInstructions(
            0,
            """
                invoke-static/range {p1 .. p1}, $HOLD_CLASS->edge(F)F
                move-result p1
            """.trimIndent(),
        )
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
