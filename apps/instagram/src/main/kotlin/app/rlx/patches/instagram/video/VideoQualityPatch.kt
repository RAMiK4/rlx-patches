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
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.rlx.patches.instagram.bridge
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val EXTENSION_CLASS = "$VIDEO_PACKAGE/VideoQuality;"
private const val CONFIGURATION =
    "Lcom/facebook/exoplayer/formatevaluator/configuration/AbrContextAwareConfiguration;"

/**
 * The part of the player that chooses the next quality, for the video and for its sound:
 * formats in the 7th parameter, and how much is loaded in the 11th.
 */
internal object ChooseQualityFingerprint : Fingerprint(
    returnType = "V",
    filters = listOf(string("video/mp4")),
    custom = { method, classDef ->
        classDef.fields.any { it.type == CONFIGURATION } && method.parameterTypes.map(CharSequence::toString).let {
            it.size == 12 && it[6].startsWith("[L") && it[6] == it[7] && it.drop(8) == listOf("F", "J", "J", "J")
        }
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

        val chooser = ChooseQualityFingerprint.originalClassDef
        val type = chooser.type
        val choose = ChooseQualityFingerprint.originalMethod
        val formats = choose.parameterTypes[6].toString()
        val format = formats.drop(1)

        // The first part, which is loaded before the video is shown.
        val preload = Fingerprint(
            definingClass = type,
            custom = { method, _ -> method.parameterTypes.size == 7 && method.parameterTypes[6].toString() == formats },
        )
        val pinned = chooser.instanceFields.only("the fixed quality") {
            it.type == STRING && AccessFlags.VOLATILE.isSet(it.accessFlags)
        }
        val configuration = chooser.instanceFields.only("the configuration") { it.type == CONFIGURATION }

        // If one of the qualities is the fixed one: nothing else of them is used there.
        val id = chooser.methods.only("the question for the fixed quality") { method ->
            method.returnType == "Z" && method.parameterTypes.isEmpty() &&
                method.references<FieldReference>().any { it.toString() == pinned.toString() }
        }.references<FieldReference>().filter { it.definingClass == format }.distinctBy { it.toString() }
            .only("the id of a quality")
        // It looks for a video in portrait format, and its preload for the first one that is not too large.
        val chooseInstructions = choose.implementation!!.instructions.toList()
        val portrait = chooseInstructions.indexOfFirst {
            it.getReference<StringReference>()?.string == "video/mp4"
        }
        val (width, height) = chooseInstructions.drop(portrait).mapNotNull { it.getReference<FieldReference>() }
            .filter { it.definingClass == format && it.type == "I" }
        val bitrate = preload.originalMethod.references<FieldReference>()
            .first { it.definingClass == format && it.type == "I" }

        // The speed of the connection: the first one that the constructor gets is for the video.
        val constructor = chooser.methods.only("the constructor") { it.name == "<init>" }
        val calls = classDefBy(constructor.parameterTypes[1].toString()).methods.only("the speed of the connection") {
            it.name == "getBandwidthEstimate" && it.parameterTypes.isEmpty()
        }
        val meter = constructor.implementation!!.instructions.filter { it.opcode == Opcode.IPUT_OBJECT }
            .mapNotNull { it.getReference<FieldReference>() }.first { it.type == calls.definingClass }

        fun read(name: String, owner: String, field: FieldReference, kind: String) = bridge(EXTENSION_CLASS, name, 1, """
            check-cast p0, $owner
            iget$kind p0, p0, $field
            return$kind p0
        """)
        read("id", format, id, "-object")
        read("width", format, width, "")
        read("height", format, height, "")
        read("bitrate", format, bitrate, "")
        read("pinned", type, pinned, "-object")
        bridge(EXTENSION_CLASS, "pin", 2, """
            check-cast p0, $type
            iput-object p1, p0, $pinned
            return-void
        """)
        bridge(EXTENSION_CLASS, "isOther", 2, """
            check-cast p0, $type
            iget-object p0, p0, $configuration
            iget-boolean v0, p0, $CONFIGURATION->isThumbnail:Z
            iget-boolean p0, p0, $CONFIGURATION->isLive:Z
            or-int/2addr p0, v0
            return p0
        """)
        bridge(EXTENSION_CLASS, "bandwidth", 6, """
            check-cast p0, $type
            iget-object v0, p0, $meter
            invoke-interface {v0}, $calls
            move-result-object v0
            const-wide/16 v1, 0x0
            if-eqz v0, :unknown
            const/16 v3, 0x32
            const/4 v4, 0x0
            invoke-interface/range {v0 .. v4}, ${calls.returnType}->getEstimatedBitrate(JI$STRING)J
            move-result-wide v1
            :unknown
            return-wide v1
        """)

        ChooseQualityFingerprint.method.addInstructions(
            0,
            """
                move-object/from16 v0, p0
                move-object/from16 v1, p7
                move-wide/from16 v2, p12
                invoke-static {v0, v1, v2, v3}, $EXTENSION_CLASS->choose($OBJECT[${OBJECT}J)V
            """.trimIndent(),
        )
        preload.method.addInstructions(
            0,
            """
                move-object/from16 v0, p0
                move-object/from16 v1, p7
                invoke-static {v0, v1}, $EXTENSION_CLASS->preload($OBJECT[$OBJECT)[$OBJECT
                move-result-object v0
                check-cast v0, $formats
                move-object/from16 p7, v0
            """.trimIndent(),
        )
    }
}
