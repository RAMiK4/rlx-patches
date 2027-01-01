/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.instagram.feedsound

import app.crimera.patches.instagram.misc.settings.SettingsStatusLoadFingerprint
import app.crimera.patches.instagram.misc.settings.settingsPatch
import app.crimera.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.checkCast
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val EXTENSION_CLASS = "Lapp/rlx/extension/instagram/feedsound/FeedSound;"
private const val BOOLEAN = "Ljava/lang/Boolean;"

/**
 * The sound of the videos in the feed: the audio focus listener that mutes them for the music of a post.
 */
internal object FeedAudioControllerFingerprint : Fingerprint(
    filters = listOf(string("paused_for_music_audio_off")),
    custom = { _, classDef -> classDef.interfaces.contains("Landroid/media/AudioManager\$OnAudioFocusChangeListener;") },
)

/** What the sound icon in the corner of a video is for. */
private object SoundIconFingerprint : Fingerprint(
    name = "<clinit>",
    filters = listOf(string("SOUND_ON"), string("SOUND_OFF"), string("NO_SOUND"), string("ZERO_RATING_NUX")),
)

@Suppress("unused")
val feedSoundPatch = patch(
    name = "Start feed videos with sound",
    description = "Adds an option to start the videos in the feed with the sound on and without the sound icon. " +
        "In silent and vibrate mode they still start muted.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, $EXTENSION_CLASS->enable()V",
        )

        // If the next video of the feed starts with sound: what the user chose since the app was opened, saved in an
        // object of the session, or the default of the feed if nothing was chosen yet.
        val startsWithSound = Fingerprint(
            definingClass = FeedAudioControllerFingerprint.originalClassDef.type,
            parameters = listOf("L"),
            returnType = "Z",
            filters = listOf(
                fieldAccess(opcode = Opcode.IGET_OBJECT, type = BOOLEAN),
                methodCall(smali = "$BOOLEAN->booleanValue()Z", location = MatchAfterWithin(2)),
            ),
        )
        val choice = startsWithSound.instructionMatches.first().fieldReference

        // The same question of the other parts of the feed, such as the sound icon, with their default as parameter.
        val isSoundOn = Fingerprint(
            definingClass = choice.definingClass,
            parameters = listOf("Z"),
            returnType = "Z",
            filters = listOf(
                fieldAccess(opcode = Opcode.IGET_OBJECT, definingClass = "this", name = choice.name, type = BOOLEAN),
                methodCall(smali = "$BOOLEAN->booleanValue()Z", location = MatchAfterWithin(2)),
            ),
        )

        listOf(startsWithSound, isSoundOn).forEach { fingerprint ->
            val index = fingerprint.instructionMatches.first().index
            fingerprint.method.apply {
                val register = getInstruction<TwoRegisterInstruction>(index).registerA
                addInstructions(
                    index + 1,
                    """
                        invoke-static {v$register}, $EXTENSION_CLASS->choice($BOOLEAN)$BOOLEAN
                        move-result-object v$register
                    """.trimIndent(),
                )
            }
        }

        // The component with the icon draws nothing when the sound is on.
        val icon = SoundIconFingerprint.originalClassDef.type
        Fingerprint(
            returnType = "L",
            parameters = listOf("L"),
            filters = listOf(
                checkCast(icon),
                fieldAccess(opcode = Opcode.SGET_OBJECT, definingClass = icon, type = icon, location = MatchAfterWithin(2)),
                methodCall(smali = "Ljava/lang/Enum;->ordinal()I"),
            ),
        ).apply {
            val (cast, other) = instructionMatches
            method.apply {
                val state = getInstruction<OneRegisterInstruction>(cast.index).registerA
                // Written by the next instruction.
                val free = getInstruction<OneRegisterInstruction>(other.index).registerA
                addInstructions(
                    cast.index + 1,
                    """
                        invoke-static {v$state}, $EXTENSION_CLASS->hidesIcon(Ljava/lang/Object;)Z
                        move-result v$free
                        if-eqz v$free, :icon
                        const/4 v$free, 0x0
                        return-object v$free
                    """.trimIndent(),
                    ExternalLabel("icon", getInstruction(cast.index + 1)),
                )
            }
        }
    }
}
