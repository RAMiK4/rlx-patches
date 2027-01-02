/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.instagram.video

import app.crimera.patches.instagram.misc.settings.settingsPatch
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.literal
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.rlx.patches.instagram.bridge
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

internal const val VIDEO_PACKAGE = "Lapp/rlx/extension/instagram/video"
internal const val VIDEO_PLAYER_CLASS = "$VIDEO_PACKAGE/VideoPlayer;"
internal const val OBJECT = "Ljava/lang/Object;"
internal const val STRING = "Ljava/lang/String;"
internal const val VIEW = "Landroid/view/View;"

/** The reason for a pause when the screen of the video is left. */
private const val SCREEN_LEFT = "fragment_paused"

/** A day: the longest position of a live video. */
private const val MAX_LIVE_POSITION = 86_400_000L

/**
 * Starts the video of the player that the feed, Reels and a part of the stories have in common.
 */
internal object PlayerPlayFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(STRING, "Z"),
    filters = listOf(string("play_with_null_video")),
)

/** Starts it after that, and also a video that was prepared to start by itself, as in the feed. */
internal object PlayerStartFingerprint : Fingerprint(
    returnType = "V",
    filters = listOf(string("IgVideoPlayerImpl.playInternal playAfterSeek: ")),
    custom = { method, classDef -> method.isStatic && method.hasParameters(classDef.type, STRING, "Z", "Z") },
)

/** The types and members of the player, see {@code VideoPlayer} of the extension. */
internal class PlayerTypes(
    val player: String,
    /** The player inside it, which the stories also use without the other one. */
    val inner: FieldReference,
    val pauseInner: MethodReference,
    val playInner: Method,
    /** Takes the video away from the inner player. */
    val resetInner: MethodReference,
    /** Gives the inner player back. */
    val releaseInner: MethodReference,
    val setInnerVolume: MethodReference,
    val position: Method,
    val duration: Method,
)

private var types: PlayerTypes? = null
internal val playerTypes get() = types ?: throw PatchException("The video player was not found")

internal val Method.isStatic get() = AccessFlags.STATIC.isSet(accessFlags)

internal inline fun <reified T : com.android.tools.smali.dexlib2.iface.reference.Reference> Method.references() =
    implementation?.instructions?.mapNotNull { it.getReference<T>() }.orEmpty()

internal fun <T> Iterable<T>.only(what: String, predicate: (T) -> Boolean = { true }): T =
    filter(predicate).let { it.singleOrNull() ?: throw PatchException("Found ${it.size} times: $what") }

/**
 * Lets the extension follow and control the videos. Does nothing by itself.
 */
internal val videoPlayerPatch = patch(
    description = "Gives the extension access to the video player of Instagram.",
) {
    dependsOn(settingsPatch)

    execute {
        val player = PlayerPlayFingerprint.originalClassDef
        val type = player.type
        val methods = player.methods.filterNot { it.isStatic }

        // It passes the pause on to the inner player.
        val pause = Fingerprint(
            definingClass = type,
            returnType = "V",
            parameters = listOf(STRING),
            filters = listOf(string(SCREEN_LEFT), string("single_tap_paused")),
        ).originalMethod
        val fieldTypes = player.instanceFields.associateBy { it.type }
        val pauseInner = pause.references<MethodReference>().filter {
            it.definingClass in fieldTypes && it.parameterTypes.map(CharSequence::toString) == listOf(STRING) &&
                it.returnType == "V"
        }.distinctBy { it.toString() }.only("the pause of the inner player")
        val inner = player.instanceFields.only("the inner player") { it.type == pauseInner.definingClass }
        val playInner = Fingerprint(
            definingClass = inner.type,
            returnType = "V",
            parameters = listOf(STRING, "Z"),
            filters = listOf(string("seek_force_pause")),
        ).originalMethod

        fun innerCall(method: Method, what: String, vararg parameters: String) =
            method.references<MethodReference>().filter {
                it.definingClass == inner.type && it.returnType == "V" &&
                    it.parameterTypes.map(CharSequence::toString) == parameters.toList()
            }.distinctBy { it.toString() }.only(what)
        // The player forgets the inner one after that.
        val release = methods.only("the release") { method ->
            method.returnType == "V" && method.hasParameters(STRING) && method.implementation?.instructions?.any {
                it.opcode == Opcode.IPUT_OBJECT && it.getReference<FieldReference>() == inner
            } == true
        }
        val stop = methods.only("the stop") { method ->
            method.returnType == "V" && method.hasParameters(STRING, "Z") &&
                method.references<StringReference>().any { it.string == SCREEN_LEFT }
        }

        val position = Fingerprint(
            definingClass = type,
            returnType = "I",
            parameters = listOf(),
            filters = listOf(literal(MAX_LIVE_POSITION)),
        ).originalMethod
        val innerPosition = position.references<MethodReference>().only("the position of the inner player") {
            it.definingClass == inner.type && it.returnType == "I" && it.parameterTypes.isEmpty()
        }
        // Of the other numbers, only the duration is kept in an object that changes.
        val duration = methods.only("the duration") { method ->
            method.returnType == "I" && method.parameterTypes.isEmpty() && method.name != position.name &&
                method.references<MethodReference>().any {
                    it.definingClass == "Ljava/util/concurrent/atomic/AtomicReference;" && it.name == "get"
                } && method.references<FieldReference>().any { it.type == "J" }
        }

        val stateType = pause.implementation!!.instructions.filter { it.opcode == Opcode.SGET_OBJECT }
            .map { it.getReference<FieldReference>()!!.type }.distinct().only("the state of the player")
        val state = methods.only("the state") { it.returnType == stateType && it.parameterTypes.isEmpty() }
        val view = methods.only("the video") { it.returnType == VIEW && it.parameterTypes.isEmpty() }
        val seek = methods.only("the seek") { it.hasParameters("I", "Z") && it.returnType == "V" }
        val setVolume = methods.only("the volume") { it.hasParameters("F", "I") && it.returnType == "V" }
        val volume = setVolume.implementation!!.instructions.filter { it.opcode == Opcode.IPUT }
            .mapNotNull { it.getReference<FieldReference>() }.only("the field of the volume") { it.type == "F" }
        // For its place on the page, which changes with the small window.
        val resizeInner = Fingerprint(
            definingClass = inner.type,
            returnType = "V",
            parameters = listOf(),
            filters = listOf(string("IgGrootPlayer.resizeVideo")),
        ).originalMethod
        // The name of the screen is the only text that changes with the video on the main thread.
        val module = player.instanceFields.only("the screen of the video") {
            it.type == STRING && it.accessFlags and (AccessFlags.FINAL.value or AccessFlags.VOLATILE.value) == 0
        }

        // What the player was made for, which never changes.
        val tag = player.instanceFields.only("the tag of the player") {
            it.type == STRING && AccessFlags.FINAL.isSet(it.accessFlags)
        }

        types = PlayerTypes(
            type, inner, pauseInner, playInner, innerCall(stop, "the reset of the inner player"),
            innerCall(release, "the release of the inner player", "Z"),
            innerCall(setVolume, "the volume of the inner player", "F"), position, duration,
        )

        fun get(name: String, call: Method, result: String) = bridge(VIDEO_PLAYER_CLASS, name, 1, """
            check-cast p0, $type
            invoke-virtual {p0}, $call
            move-result$result p0
            return$result p0
        """)
        get("position", position, "")
        get("duration", duration, "")
        get("view", view, "-object")
        get("state", state, "-object")
        bridge(VIDEO_PLAYER_CLASS, "seek", 3, """
            check-cast p0, $type
            const/4 v0, 0x1
            invoke-virtual {p0, p1, v0}, $seek
            return-void
        """)
        fun read(name: String, field: FieldReference, kind: String) = bridge(VIDEO_PLAYER_CLASS, name, 1, """
            check-cast p0, $type
            iget$kind p0, p0, $field
            return$kind p0
        """)
        read("volume", volume, "")
        read("module", module, "-object")
        read("tag", tag, "-object")
        read("inner", inner, "-object")
        bridge(VIDEO_PLAYER_CLASS, "play", 3, """
            check-cast p0, $type
            const/4 v0, 0x0
            invoke-virtual {p0, p1, v0}, ${PlayerPlayFingerprint.originalMethod}
            return-void
        """)
        bridge(VIDEO_PLAYER_CLASS, "pause", 2, """
            check-cast p0, $type
            invoke-virtual {p0, p1}, $pause
            return-void
        """)
        bridge(VIDEO_PLAYER_CLASS, "setVolume", 3, """
            check-cast p0, $type
            const/4 v0, 0x0
            invoke-virtual {p0, p1, v0}, $setVolume
            return-void
        """)
        bridge(VIDEO_PLAYER_CLASS, "innerPosition", 1, """
            check-cast p0, ${inner.type}
            invoke-virtual {p0}, $innerPosition
            move-result p0
            return p0
        """)
        bridge(VIDEO_PLAYER_CLASS, "resetInner", 1, """
            check-cast p0, ${inner.type}
            invoke-virtual {p0}, ${playerTypes.resetInner}
            return-void
        """)
        bridge(VIDEO_PLAYER_CLASS, "releaseInner", 2, """
            check-cast p0, ${inner.type}
            invoke-virtual {p0, p1}, ${playerTypes.releaseInner}
            return-void
        """)
        bridge(VIDEO_PLAYER_CLASS, "pauseInner", 2, """
            check-cast p0, ${inner.type}
            invoke-virtual {p0, p1}, $pauseInner
            return-void
        """)
        bridge(VIDEO_PLAYER_CLASS, "playInner", 3, """
            check-cast p0, ${inner.type}
            const/4 v0, 0x0
            invoke-virtual {p0, p1, v0}, $playInner
            return-void
        """)

        bridge(VIDEO_PLAYER_CLASS, "resizeInner", 1, """
            check-cast p0, ${inner.type}
            invoke-virtual {p0}, $resizeInner
            return-void
        """)

        // A video of the feed goes on in Reels: the inner player can play already when the player gets it.
        mutableClassDefBy(type).methods.only("the change of the inner player") { method ->
            !method.isStatic && method.returnType == "V" && method.parameterTypes.size > 1 &&
                method.parameterTypes.any { it.toString() == inner.type } &&
                method.implementation?.instructions?.any {
                    it.opcode == Opcode.IPUT_OBJECT && it.getReference<FieldReference>() == inner
                } == true
        }.apply {
            implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_VOID }
                .map { it.index }.reversed().forEach { index ->
                    addInstructionsAtControlFlowLabel(
                        index,
                        "invoke-static/range {p0 .. p0}, $VIDEO_PLAYER_CLASS->onInnerPlayer($OBJECT)V",
                    )
                }
        }

        // Before Instagram changes anything, as the state of the player is the first thing that changes.
        listOf(pause, stop, release).forEach { end ->
            mutableClassDefBy(type).methods.single {
                it.name == end.name && it.returnType == end.returnType && it.parameterTypes == end.parameterTypes
            }.addInstruction(0, "invoke-static/range {p0 .. p0}, $VIDEO_PLAYER_CLASS->onEnd($OBJECT)V")
        }

        listOf(PlayerPlayFingerprint, PlayerStartFingerprint).forEach {
            it.method.returnEarlyIf("invoke-static/range {p0 .. p0}, $VIDEO_PLAYER_CLASS->onPlay($OBJECT)Z")
        }
    }
}

/** Skips the method when the extension says so. */
internal fun MutableMethod.returnEarlyIf(call: String) = addInstructions(
    0,
    """
        $call
        move-result v0
        if-eqz v0, :instagram
        return-void
    """.trimIndent(),
    ExternalLabel("instagram", getInstruction(0)),
)

internal fun Method.hasParameters(vararg types: String) = parameterTypes.map(CharSequence::toString) == types.toList()
