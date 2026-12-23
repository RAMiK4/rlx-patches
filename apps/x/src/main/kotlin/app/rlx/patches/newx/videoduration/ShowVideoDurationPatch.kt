/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.newx.videoduration

import app.crimera.patches.newx.misc.featureflags.featureFlagPatch
import app.crimera.patches.newx.utils.Constants.COMPATIBILITY_NEW_X
import app.crimera.patches.newx.utils.setNewXFeatureFlag
import app.crimera.patches.newx.utils.unsupportedOnMount
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val COMPOSER = "Landroidx/compose/runtime/Composer;"
private const val MODIFIER = "Landroidx/compose/ui/Modifier;"

/** The video overlay of the players (12.53: `com.x.media.playback.ui.g0.b`), which draws the remaining time. */
private fun MethodReference.isVideoOverlay(): Boolean {
    val parameters = parameterTypes.map(CharSequence::toString)
    return returnType == "V" && parameters.size == 12 && parameters[2] == MODIFIER &&
        parameters.subList(4, 9).all { it == "Z" } && parameters[9] == COMPOSER &&
        parameters[10] == "I" && parameters[11] == "I"
}

/**
 * The media of a post in the timelines (12.53: `com.x.urt.items.post.media.n0.e`): a static composable that takes
 * three flags, the media key, the aspect ratio and two callbacks, and draws the video overlay once.
 */
private fun Method.isTimelineMedia(): Boolean {
    if (!AccessFlags.STATIC.isSet(accessFlags) || returnType != "V") return false
    val parameters = parameterTypes.map(CharSequence::toString)
    return parameters.size >= 9 && parameters.subList(2, 5).all { it == "Z" } &&
        parameters[5] == "Ljava/lang/String;" && parameters[6] == "Ljava/lang/Float;" &&
        parameters[7] == "Lkotlin/jvm/functions/Function1;" && parameters[8] == "Lkotlin/jvm/functions/Function0;" &&
        COMPOSER in parameters
}

/**
 * X shows the remaining time of a video in the timelines only on posts with several photos or videos: the media of a
 * post passes "has several media" as the overlay's time flag. The flag is set for every post, and X's feature switch
 * that hides the remaining time of videos shorter than five minutes is turned off.
 */
@Suppress("unused")
val newXShowVideoDurationPatch = patch(
    name = "NewX: Show video duration",
    description = "Shows the remaining time on videos in the timelines, also on posts with a single video, as the " +
        "remaining time alone.",
    default = true,
) {
    unsupportedOnMount()
    compatibleWith(COMPATIBILITY_NEW_X)
    category("NewX patches")
    dependsOn(featureFlagPatch)

    execute {
        setNewXFeatureFlag("android_media_playback_hide_short_video_countdown_enabled", enabled = false)

        val found = mutableListOf<Pair<String, String>>()
        classDefForEach { classDef ->
            if (!classDef.type.startsWith("Lcom/x/")) return@classDefForEach
            classDef.methods.forEach { method ->
                if (!method.isTimelineMedia()) return@forEach
                val overlayCalls = method.implementation?.instructions?.count { instruction ->
                    instruction.opcode == Opcode.INVOKE_VIRTUAL_RANGE &&
                        ((instruction as ReferenceInstruction).reference as? MethodReference)?.isVideoOverlay() == true
                } ?: 0
                if (overlayCalls == 1) found += classDef.type to method.toString()
            }
        }
        val (type, signature) = found.singleOrNull()
            ?: throw PatchException("Expected one media of a post in the timelines, found ${found.size}: $found")

        val media = mutableClassDefBy(type).methods.first { it.toString() == signature }
        val index = media.instructions.indexOfFirst { instruction ->
            instruction.opcode == Opcode.INVOKE_VIRTUAL_RANGE &&
                ((instruction as ReferenceInstruction).reference as MethodReference).isVideoOverlay()
        }
        val call = media.instructions[index] as RegisterRangeInstruction
        // Arguments: the overlay object, then its parameters; the time flag is the fourth boolean (parameter 7).
        val timeRegister = call.startRegister + 8
        if (timeRegister > 15) throw PatchException("The time flag of the video overlay is in v$timeRegister")
        media.addInstructionsAtControlFlowLabel(index, "const/4 v$timeRegister, 0x1")

        // The time is shown as the remaining time alone ("0:58"), not as "0:00 / 0:58": the format of the time
        // display (12.53: `com.x.media.playback.timedisplay.e.a`) always reads as REMAINING.
        var timeFormat: Pair<String, String>? = null
        val formatMethods = mutableListOf<Pair<String, String>>()
        classDefForEach { classDef ->
            if (!classDef.type.startsWith("Lcom/x/media/playback/")) return@classDefForEach
            val names = classDef.staticFields.map { it.name }
            if ("REMAINING" in names && "ELAPSED_AND_TOTAL" in names) timeFormat = classDef.type to "REMAINING"
        }
        val formatType = timeFormat?.first ?: throw PatchException("The format of the video time display was not found")
        classDefForEach { classDef ->
            if (!classDef.type.startsWith("Lcom/x/media/playback/")) return@classDefForEach
            classDef.methods.forEach { method ->
                if (AccessFlags.STATIC.isSet(method.accessFlags) && method.returnType == formatType &&
                    method.parameterTypes.map(CharSequence::toString) == listOf(COMPOSER)
                ) formatMethods += classDef.type to method.toString()
            }
        }
        val (formatOwner, formatSignature) = formatMethods.singleOrNull()
            ?: throw PatchException("Expected one reader of the video time format, found ${formatMethods.size}")
        val reader = mutableClassDefBy(formatOwner).methods.first { it.toString() == formatSignature }
        reader.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_OBJECT }.reversed().forEach { (i, ret) ->
            val register = (ret as OneRegisterInstruction).registerA
            reader.addInstructionsAtControlFlowLabel(i, "sget-object v$register, $formatType->REMAINING:$formatType")
        }
    }
}
