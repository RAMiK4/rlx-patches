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
 * service of the official Morphe patches. The local tokens do not work in YouTube Music, which uses
 * 'Spoof video streams'. The same rule as `RlxMicroG` and `MicroGStreamSpoofingPatch` in the extension.
 */
internal fun rlxHasMicroGStreamSpoofing(originalPackageName: String) =
    originalPackageName == "com.google.android.youtube"
