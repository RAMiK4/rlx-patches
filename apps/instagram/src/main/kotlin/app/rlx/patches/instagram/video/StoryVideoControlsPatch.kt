/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.instagram.video

import app.crimera.patches.instagram.misc.settings.SettingsStatusLoadFingerprint
import app.crimera.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.rlx.patches.instagram.bridge
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val EXTENSION_CLASS = "$VIDEO_PACKAGE/StoryVideo;"
private const val STORIES_CLASS = "Linstagram/features/stories/fragment/ReelViewerFragment;"
private const val STORY_CLASS = "Lcom/instagram/model/reels/ReelItem;"

/**
 * A progress bar that can be dragged and a speed button over the videos of stories. The story viewer only knows an
 * interface of its player, with two implementations: the calls go through it.
 */
@Suppress("unused")
val storyVideoControlsPatch = patch(
    name = "Story video controls",
    description = "Adds options for a progress bar that can be dragged and a speed button (1x, 1.5x, 2x) for the " +
        "videos in stories.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(videoPlayerPatch)

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(0, "invoke-static {}, $EXTENSION_CLASS->enable()V")

        val stories = mutableClassDefBy(STORIES_CLASS)
        val playerField = stories.fields.only("the player of the stories") { it.name == "mVideoPlayer" }
        val player = classDefBy(playerField.type)

        val types = playerTypes
        val implementations = buildList {
            classDefForEach { if (player.type in it.interfaces) add(it) }
        }
        // One of them is around the player of the feed, which tells what the numbers are.
        val implementation = implementations.only("the player of a story") { classDef ->
            classDef.fields.any { it.type == types.player }
        }

        fun Method.calls(method: Method) =
            references<MethodReference>().any { it.definingClass == method.definingClass && it.name == method.name }

        fun find(what: String, returnType: String, vararg parameters: String, predicate: (Method) -> Boolean = { true }) =
            player.methods.only(what) { method ->
                method.returnType == returnType && method.hasParameters(*parameters) &&
                    predicate(implementation.methods.single {
                        it.name == method.name && it.returnType == returnType && it.hasParameters(*parameters)
                    })
            }

        val position = find("the position of a story", "I") { it.calls(types.position) }
        // Kept in a field when the video is ready.
        val durationField = implementation.methods.flatMap { method ->
            val instructions = method.implementation?.instructions?.toList().orEmpty()
            instructions.windowed(3).filter { (call, _, put) ->
                put.opcode == Opcode.IPUT && call.getReference<MethodReference>()?.let {
                    it.definingClass == types.player && it.name == types.duration.name && it.parameterTypes.isEmpty()
                } == true
            }.map { it[2].getReference<FieldReference>()!!.toString() }
        }.distinct().only("the field of the duration")
        val duration = find("the duration of a story", "I") { method ->
            method.references<FieldReference>().map { it.toString() } == listOf(durationField)
        }
        // The other one starts at the position of the video.
        val seek = find("the seek of a story", "V", "I") { method ->
            method.implementation!!.instructions.none { it.opcode == Opcode.ADD_INT || it.opcode == Opcode.ADD_INT_2ADDR }
        }
        val pause = find("the pause of a story", "V", STRING) { method ->
            method.references<StringReference>().any { it.string == "fragment_paused" }
        }
        val resume = find("the start of a story", "V", STRING, "Z")
        val speed = find("the speed of a story", "V", "F")
        val view = find("the video of a story", VIEW)

        bridge(EXTENSION_CLASS, "player", 1, """
            check-cast p0, $STORIES_CLASS
            iget-object p0, p0, $playerField
            return-object p0
        """)
        fun get(name: String, call: Method, result: String) = bridge(EXTENSION_CLASS, name, 1, """
            check-cast p0, ${player.type}
            invoke-interface {p0}, $call
            move-result$result p0
            return$result p0
        """)
        get("view", view, "-object")
        get("position", position, "")
        get("duration", duration, "")
        fun set(name: String, call: Method) = bridge(EXTENSION_CLASS, name, 2, """
            check-cast p0, ${player.type}
            invoke-interface {p0, p1}, $call
            return-void
        """)
        set("seek", seek)
        set("pause", pause)
        set("setSpeed", speed)
        bridge(EXTENSION_CLASS, "resume", 3, """
            check-cast p0, ${player.type}
            const/4 v0, 0x1
            invoke-interface {p0, p1, v0}, $resume
            return-void
        """)

        // A video is ready or goes on.
        stories.methods.only("the start of a video in the stories") {
            val parameters = it.parameterTypes.map(CharSequence::toString)
            it.returnType == "V" && parameters.size == 4 && parameters[0] == STORY_CLASS &&
                parameters.drop(2) == listOf("Z", "Z")
        }.addInstruction(0, "invoke-static/range {p0 .. p1}, $EXTENSION_CLASS->onVideo($OBJECT$OBJECT)V")

        // Instagram's own gestures end with the normal speed.
        implementations.forEach { classDef ->
            mutableClassDefBy(classDef.type).methods.single {
                it.name == speed.name && it.returnType == "V" && it.hasParameters("F")
            }.addInstructions(
                0,
                """
                    invoke-static {p1}, $EXTENSION_CLASS->speed(F)F
                    move-result p1
                """.trimIndent(),
            )
        }
    }
}
