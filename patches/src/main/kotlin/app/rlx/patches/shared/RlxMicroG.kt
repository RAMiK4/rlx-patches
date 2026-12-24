/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.shared

/**
 * If the patched app can use 'Morphe MicroG stream spoofing', so its setting is added.
 *
 * RLX only uses the tokens Morphe MicroG makes on the device: the tokens of the Morphe API are a private
 * service of the official Morphe patches. The local tokens do not work in YouTube Music, and MicroG only
 * gives them to apps with a package name of Morphe. All other apps use 'Spoof video streams'.
 * The same rules as `RlxMicroG` and `MicroGStreamSpoofingPatch` in the extension.
 */
internal fun rlxHasMicroGStreamSpoofing(packageName: String, originalPackageName: String) =
    originalPackageName == "com.google.android.youtube" && packageName.startsWith("app.morphe.")
