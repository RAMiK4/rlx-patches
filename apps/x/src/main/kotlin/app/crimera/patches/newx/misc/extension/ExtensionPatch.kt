package app.crimera.patches.newx.misc.extension

import app.rlx.patches.piko.sharedExtensionPatch

internal val newXExtensionPatch =
    sharedExtensionPatch(
        listOf("piko-shared", "newx"),
        newXInitHook,
    )
