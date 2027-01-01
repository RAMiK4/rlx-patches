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
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.document
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import org.w3c.dom.Element

private const val EXTENSION_CLASS = "$VIDEO_PACKAGE/BackgroundPlayback;"
private const val SERVICE = "app.rlx.extension.instagram.video.PlaybackService"

private val PERMISSIONS = listOf(
    "android.permission.FOREGROUND_SERVICE",
    "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
    "android.permission.WAKE_LOCK",
)

/** The notification of a video in the background belongs to a service. */
private val playbackServicePatch = patch(
    description = "Adds the service of the background playback.",
) {
    execute {
        document("AndroidManifest.xml").use { document ->
            val permissions = document.getElementsByTagName("uses-permission").let { nodes ->
                (0 until nodes.length).map { (nodes.item(it) as Element).getAttribute("android:name") }
            }
            val application = document.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application")
            (PERMISSIONS - permissions.toSet()).forEach { permission ->
                val element = document.createElement("uses-permission")
                element.setAttribute("android:name", permission)
                document.documentElement.insertBefore(element, application)
            }
            application.appendChild(document.createElement("service").apply {
                setAttribute("android:name", SERVICE)
                setAttribute("android:exported", "false")
                setAttribute("android:foregroundServiceType", "mediaPlayback")
            })
        }
    }
}

/**
 * Instagram pauses the video when its screen is left. The player still does, but the player inside it goes on.
 */
@Suppress("unused")
val backgroundPlaybackPatch = patch(
    name = "Background playback",
    description = "Adds an option to keep the sound of Reels and feed videos playing when you leave Instagram or " +
        "turn the screen off, with a notification to stop it.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(videoPlayerPatch, playbackServicePatch)

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(0, "invoke-static {}, $EXTENSION_CLASS->enable()V")

        fun MethodReference.keep(call: String) = mutableClassDefBy(definingClass).methods.single {
            it.name == name && it.returnType == "V" &&
                it.hasParameters(*parameterTypes.map(CharSequence::toString).toTypedArray())
        }.apply {
            addInstructions(
                0,
                """
                    $call
                    move-result v0
                    if-eqz v0, :instagram
                    return-void
                """.trimIndent(),
                ExternalLabel("instagram", getInstruction(0)),
            )
        }
        playerTypes.pauseInner.keep("invoke-static {p0, p1}, $EXTENSION_CLASS->keepPlaying($OBJECT$STRING)Z")
        playerTypes.resetInner.keep("""
            const/4 v1, 0x0
            invoke-static {p0, v1, v1}, $EXTENSION_CLASS->keepPlayer(${OBJECT}ZZ)Z
        """.trimIndent())
        playerTypes.releaseInner.keep("""
            const/4 v1, 0x1
            move-object/from16 v0, p0
            move/from16 v2, p1
            invoke-static {v0, v1, v2}, $EXTENSION_CLASS->keepPlayer(${OBJECT}ZZ)Z
        """.trimIndent())
    }
}
