/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.instagram

import app.morphe.patcher.Fingerprint
import com.android.tools.smali.dexlib2.iface.value.StringEncodedValue

/**
 * The fragment of Instagram's own settings screens, found by the class name Redex keeps for it.
 * Its view gets a Piko settings row at the top of Instagram's own settings (hook in Piko's SettingsPatch).
 */
internal object SettingsScreenFragmentOnCreateViewFingerprint : Fingerprint(
    name = "onCreateView",
    returnType = "Landroid/view/View;",
    parameters = listOf("Landroid/view/LayoutInflater;", "Landroid/view/ViewGroup;", "Landroid/os/Bundle;"),
    custom = { _, classDef ->
        classDef.staticFields.any { field ->
            field.name == "__redex_internal_original_name" &&
                (field.initialValue as? StringEncodedValue)?.value == "SettingsScreenFragment"
        }
    },
)
