/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.youtube.settings

import app.morphe.patches.shared.misc.settings.preference.BasePreference
import app.morphe.patches.shared.misc.settings.preference.PreferenceScreenPreference
import app.morphe.patches.shared.misc.settings.preference.PreferenceScreenPreference.Sorting
import app.morphe.patches.shared.misc.settings.preference.noTitleUnsortedPreferenceCategory
import app.morphe.patches.youtube.misc.settings.PreferenceScreen
import app.rlx.patches.shared.RLX_APP_GROUP_KEY
import app.rlx.patches.shared.RLX_CONTENT_GROUP_KEY
import app.rlx.patches.shared.putOrphanScreensIntoAppGroup
import app.rlx.patches.shared.removeScreen
import app.rlx.patches.shared.putIntoGroup
import app.rlx.patches.shared.showGroupFirst
import app.rlx.patches.shared.takeSetting

/**
 * "Downloads" of the RLX settings, in the *Content* section: the download settings of Morphe (moved here from
 * Morphe's *Downloads* screen and *Feed*), then Save to device, which its patch adds here.
 */
val RLX_DOWNLOADS_SCREEN = PreferenceScreen.Screen(
    key = "morphe_rlx_downloads_screen",
    titleKey = "rlx_downloads_screen_title",
    summaryKey = null,
    icon = "@drawable/rlx_settings_screen_downloads",
    iconBold = "@drawable/rlx_settings_screen_downloads_bold",
    layout = "@layout/preference_with_icon",
    sorting = Sorting.UNSORTED,
)

/** Key of the screen in *Video → Audio* that holds both voice over translations. */
private const val VOICE_OVER_TRANSLATION_KEY = "morphe_vot_screen_rlx"

/**
 * The RLX layout of the settings root (YouTube), on top of Morphe's sections: the *App* section first, with
 * RLX Customizations as its first screen and screens in no section (such as *Updates* of YT Morphe) at its end,
 * and Downloads at the end of *Content* (RlxSettingsGroups.kt). Called with the RLX Customizations
 * right before the settings are written. Keys and settings do not change: a Morphe screen is moved as it is, so it is
 * still found by its key (search, links into the settings).
 */
internal fun applyRlxSettingsLayout() {
    PreferenceScreen.showGroupFirst(RLX_APP_GROUP_KEY)
    PreferenceScreen.putIntoGroup(RLX_CUSTOMIZATIONS_SCREEN, RLX_APP_GROUP_KEY, first = true)
    PreferenceScreen.putIntoGroup(RLX_DOWNLOADS_SCREEN, RLX_CONTENT_GROUP_KEY, first = false)
    PreferenceScreen.putOrphanScreensIntoAppGroup()
    groupDownloads()
    groupVoiceOverTranslation()
}

/**
 * Downloads: the settings of Morphe's *Downloads* screen and *Download post images* (from *Feed*), then what RLX
 * patches added (Save to device), directly on the screen so it keeps its toolbar. Morphe's screen is not shown.
 */
private fun groupDownloads() {
    val morphe = PreferenceScreen.DOWNLOADS.transform().preferences
    PreferenceScreen.removeScreen(PreferenceScreen.DOWNLOADS)
    val postImages = takeSetting(PreferenceScreen.FEED, "morphe_post_image_download")
    val own = RLX_DOWNLOADS_SCREEN.preferences.toList()

    val preferences = buildList<BasePreference> {
        morphe.takeIf { it.isNotEmpty() }?.let { add(noTitleUnsortedPreferenceCategory(it)) }
        postImages?.let { add(noTitleUnsortedPreferenceCategory(it)) }
        addAll(own)
    }
    if (preferences.isEmpty()) return
    RLX_DOWNLOADS_SCREEN.preferences.clear()
    RLX_DOWNLOADS_SCREEN.addPreferences(*preferences.toTypedArray())
}

/**
 * Video → Audio → Voice over translation: Yandex (RLX) and Morphe's translation of the captions, which keeps its key
 * and settings and gets a title that tells the two apart. Without the RLX patch, which is not selected by default,
 * Morphe's translation stays as it is.
 */
private fun groupVoiceOverTranslation() {
    val yandex = takeSetting(PreferenceScreen.VIDEO, "rlx_yandex_vot_screen") ?: return
    val morphe = (takeSetting(PreferenceScreen.VIDEO, "morphe_vot_screen") as? PreferenceScreenPreference)?.let {
        PreferenceScreenPreference(
            key = it.key,
            titleKey = "rlx_vot_morphe_title",
            summaryKey = it.summaryKey,
            // The key already has the sort type of the screen, which UNSORTED keeps as it is.
            sorting = Sorting.UNSORTED,
            preferences = it.preferences,
        )
    }
    val screens = listOfNotNull(yandex, morphe)

    PreferenceScreen.VIDEO_AUDIO.addPreferences(
        PreferenceScreenPreference(
            key = VOICE_OVER_TRANSLATION_KEY,
            titleKey = "rlx_vot_screen_title",
            summaryKey = null,
            sorting = Sorting.UNSORTED,
            preferences = screens.toSet(),
        ),
    )
}
