/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.piko

import app.morphe.patcher.patch.Patch

/**
 * Morphe's universal *Disable Play Store updates* patch, which the settings patches of Piko's
 * Instagram and X depend on, so these apps always get it (as Morphe's Reddit settings patch does).
 * A universal patch cannot be selected by default, and the patch is in the patches project, which
 * the imported sources cannot compile against: it is looked up in the patches file, where both are.
 */
val disablePlayStoreUpdatesPatch: Patch by lazy {
    Class.forName("app.morphe.patches.all.misc.updates.DisablePlayStoreUpdatesPatchKt")
        .getMethod("getDisablePlayStoreUpdatesPatch")
        .invoke(null) as Patch
}
