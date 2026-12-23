/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.newx.viewcount

import app.crimera.patches.newx.misc.featureflags.featureFlagPatch
import app.crimera.patches.newx.utils.Constants.COMPATIBILITY_NEW_X
import app.crimera.patches.newx.utils.setNewXFeatureFlag
import app.crimera.patches.newx.utils.unsupportedOnMount
import app.morphe.patcher.patch.patch

/**
 * X can show a Grok button in the place of the view count of posts in the timelines (a server feature switch,
 * read only where Grok's timeline analysis is on, which Piko's quality-of-life flags turn on). The switch is
 * turned off, so the view count stays; Grok's analysis stays in the menus of the posts.
 */
@Suppress("unused")
val newXShowViewCountPatch = patch(
    name = "NewX: Show view count",
    description = "Keeps the view count in the action bar of posts, where X can show a Grok button instead.",
    default = true,
) {
    unsupportedOnMount()
    compatibleWith(COMPATIBILITY_NEW_X)
    category("NewX patches")
    dependsOn(featureFlagPatch)

    execute {
        setNewXFeatureFlag("android_grok_replaces_view_count_enabled", enabled = false)
    }
}
