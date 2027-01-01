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

        val pause = playerTypes.pauseInner
        mutableClassDefBy(pause.definingClass).methods.single {
            it.name == pause.name && it.returnType == "V" && it.hasParameters(STRING)
        }.apply {
            addInstructions(
                0,
                """
                    invoke-static {p0, p1}, $EXTENSION_CLASS->keepPlaying($OBJECT$STRING)Z
                    move-result v0
                    if-eqz v0, :pause
                    return-void
                """.trimIndent(),
                ExternalLabel("pause", getInstruction(0)),
            )
        }
    }
}
