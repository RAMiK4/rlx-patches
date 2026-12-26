/*
 * Copyright 2026 RLX Patches (https://github.com/RAMiK4/rlx-patches).
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.rlx.patches.youtube.misc.sharelog

import app.morphe.patcher.patch.patch
import app.morphe.patches.all.misc.resources.addResourcesPatch
import app.morphe.patches.shared.misc.proto.hookElement
import app.morphe.patches.shared.misc.settings.preference.NonInteractivePreference
import app.morphe.patches.youtube.misc.extension.sharedExtensionPatch
import app.morphe.patches.youtube.misc.proto.elementProtoParserHookPatch
import app.morphe.patches.youtube.misc.proto.entityPayloadHookPatch
import app.morphe.patches.youtube.misc.proto.hookEntityPayload
import app.morphe.patches.youtube.misc.settings.PreferenceScreen
import app.morphe.patches.youtube.misc.settings.settingsPatch
import app.morphe.patches.youtube.shared.Constants.COMPATIBILITY_YOUTUBE

private const val EXTENSION_PACKAGE = "app.rlx.extension.youtube.sharelog"
private const val EXTENSION_CLASS = "Lapp/rlx/extension/youtube/sharelog/ShareCountLogPatch;"

@Suppress("unused")
val shareCountLogPatch = patch(
    name = "Share count log",
    description = "Test only: logs what the server sends for the share button of videos and Shorts, " +
            "to find out if it includes a share count. Changes nothing in the app.",
) {
    dependsOn(
        sharedExtensionPatch,
        settingsPatch,
        addResourcesPatch,
        elementProtoParserHookPatch,
        entityPayloadHookPatch,
    )

    compatibleWith(COMPATIBILITY_YOUTUBE)

    execute {
        PreferenceScreen.MISC.addPreferences(
            NonInteractivePreference(
                "rlx_share_log",
                tag = "$EXTENSION_PACKAGE.CopyShareLogPreference",
                selectable = true,
            ),
        )

        // Before the hooks that hide or change buttons, to log the element as the server sent it.
        hookElement("$EXTENSION_CLASS->onElementLoaded", beforeOtherHooks = true)
        hookEntityPayload("$EXTENSION_CLASS->onEntityLoaded")
    }
}
