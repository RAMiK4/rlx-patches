/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.extension.shared;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;

import androidx.annotation.Nullable;

import org.json.JSONArray;
import org.json.JSONObject;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.patches.MicroGSupportPatch;
import app.morphe.extension.shared.settings.Setting;
import app.morphe.extension.shared.settings.SharedYouTubeSettings;
import app.morphe.extension.shared.spoof.MicroGStreamSpoofingPatch;
import app.morphe.extension.shared.spoof.MicroGStreamSpoofingPatch.MicroGStreamSpoofing;

/**
 * RLX and Morphe MicroG; see rlx/README.md.
 * <ul>
 * <li>The update button of Morphe's "MicroG is outdated" dialog downloads the MicroG file
 * without launcher icon for the ABI of the device ({@code microg-<version>-noicon-arm64-v8a.apk}),
 * when MicroG cannot update itself, instead of the universal file with icon.
 * Hooked in {@code MicroGSupportPatch}.
 * <li>Morphe MicroG stream spoofing only uses the tokens MicroG makes on the device. The tokens of the
 * Morphe API are a private service of the official Morphe patches, which forks such as RLX may not use.
 * The local tokens do not work in YouTube Music, and MicroG only gives them to apps with a package name
 * that starts with {@code app.morphe.}. Any other app uses 'Spoof video streams'.
 * Hooked in {@code MicroGStreamSpoofingPatch} and {@code SharedYouTubeSettings}.
 * </ul>
 */
@SuppressWarnings("unused")
public final class RlxMicroG {
    /** Download link of the file for this device, from the latest release, or null. */
    @Nullable
    private static volatile String updateDownloadUrl;

    /**
     * Setting of the external PoToken provider (PotHelper), which Morphe 2.8.0-dev.5 replaced.
     */
    private static final String OLD_POTOKEN_PROVIDER_KEY = "morphe_external_potoken_provider";

    /**
     * The service of MicroG that makes the tokens on the device, {@link MicroGStreamSpoofing#LOCAL}.
     */
    private static final String LOCAL_TOKEN_SERVICE = "app.morphe.microg.local.potokens.service.START";

    private RlxMicroG() {
    }

    /**
     * Called when the settings are loaded, before Morphe checks which kind of stream spoofing is used.
     */
    public static void migrateStreamSpoofing() {
        try {
            // Settings exported from Morphe can have the API.
            if (SharedYouTubeSettings.MICROG_STREAM_SPOOFING.get() == MicroGStreamSpoofing.API) {
                SharedYouTubeSettings.MICROG_STREAM_SPOOFING.resetToDefault();
                spoofVideoStreamsWithoutMicroG();
            }

            // The provider only worked with 'Spoof video streams' off. Without both, playback stops after a minute.
            SharedPreferences preferences = Setting.preferences.preferences;
            if (preferences.contains(OLD_POTOKEN_PROVIDER_KEY)) {
                final boolean providerUsed = preferences.getBoolean(OLD_POTOKEN_PROVIDER_KEY, false);
                preferences.edit().remove(OLD_POTOKEN_PROVIDER_KEY).apply();
                if (providerUsed) spoofVideoStreamsWithoutMicroG();
            }
        } catch (Exception ex) {
            Logger.printException(() -> "migrateStreamSpoofing failure", ex);
        }
    }

    /**
     * Called when "Restore RLX default settings" has set the stream spoofing back to its defaults: MicroG with
     * local tokens in YouTube, 'Spoof video streams' (with the TV client) in YouTube Music. With an installed
     * MicroG that has no local tokens, YouTube uses 'Spoof video streams' too.
     */
    static void onSettingsReset(Context context) {
        if (!MicroGStreamSpoofingPatch.useMicroGSpoofing()) return;

        if (MicroGSupportPatch.hasService(context, LOCAL_TOKEN_SERVICE)) {
            // Always off while MicroG is used, see SharedYouTubeSettings.
            SharedYouTubeSettings.SPOOF_VIDEO_STREAMS.save(false);
        } else {
            SharedYouTubeSettings.MICROG_STREAM_SPOOFING.save(MicroGStreamSpoofing.DISABLED);
            SharedYouTubeSettings.SPOOF_VIDEO_STREAMS.save(true);
        }
    }

    private static void spoofVideoStreamsWithoutMicroG() {
        if (!SharedYouTubeSettings.MICROG_STREAM_SPOOFING.isAvailable()) {
            SharedYouTubeSettings.SPOOF_VIDEO_STREAMS.save(true);
        }
    }

    /**
     * Called with the latest MicroG release that Morphe fetched for its update check
     * ({@code microg-release.json} of Morphe MicroG, or a release of the GitHub API).
     */
    public static void setLatestRelease(@Nullable JSONObject release) {
        updateDownloadUrl = release == null ? null : findDownload(release.optJSONArray("assets"));
    }

    /**
     * @return The download link of the update for this device, or Morphe's link if the release has no such file.
     */
    public static String updateDownload(String morpheDownload) {
        String url = updateDownloadUrl;
        return url != null ? url : morpheDownload;
    }

    @Nullable
    private static String findDownload(@Nullable JSONArray assets) {
        if (assets == null) return null;
        // The files without icon: one per ABI, then the universal one.
        String[] abis = Build.SUPPORTED_ABIS;
        for (String suffix : abis == null ? new String[0] : abis) {
            String url = findAsset(assets, "-noicon-" + suffix + ".apk");
            if (url != null) return url;
        }
        return findAsset(assets, "-noicon.apk");
    }

    @Nullable
    private static String findAsset(JSONArray assets, String nameSuffix) {
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.optJSONObject(i);
            if (asset == null) continue;
            String name = asset.optString("name");
            // microg-release.json names the link download_url, the GitHub API browser_download_url.
            String url = asset.optString("download_url", asset.optString("browser_download_url"));
            if (name.endsWith(nameSuffix) && url.startsWith("https://github.com/")) {
                return url;
            }
        }
        return null;
    }
}
