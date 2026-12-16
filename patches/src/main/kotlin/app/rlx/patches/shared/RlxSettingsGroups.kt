/*
 * RLX Patches
 * https://github.com/Ramik4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.shared

import app.morphe.patches.shared.misc.settings.preference.BasePreference
import app.morphe.patches.shared.misc.settings.preference.BasePreferenceScreen

/** Key of Morphe's "App" section of the settings root, which RLX shows first. */
internal const val RLX_APP_GROUP_KEY = "morphe_settings_group_app"

/** Key of Morphe's "Content" section of the settings root. */
internal const val RLX_CONTENT_GROUP_KEY = "morphe_settings_group_content"

/*
 * Morphe keeps the screens, sections and categories of its settings private. RLX reads them by reflection to put its
 * screens into Morphe's sections; if Morphe changes how it keeps them, a warning is logged and the Morphe order is kept.
 */

@Suppress("UNCHECKED_CAST")
private fun <T> BasePreferenceScreen.privateList(name: String): MutableList<T>? = try {
    BasePreferenceScreen::class.java.getDeclaredField(name).apply { isAccessible = true }.get(this) as MutableList<T>
} catch (e: Exception) {
    rlxLogger.warning("RLX settings layout: $name of the settings not found, Morphe order kept ($e)")
    null
}

private fun BasePreferenceScreen.groups() = privateList<BasePreferenceScreen.Group>("declaredGroups")

private fun BasePreferenceScreen.screens() = privateList<BasePreferenceScreen.Screen>("declaredScreens")

/** Every screen of [this] settings, in the order they are declared. */
internal fun BasePreferenceScreen.allScreens(): List<BasePreferenceScreen.Screen> = screens()?.toList().orEmpty()

/** The section of the settings root with the [key], or null if Morphe has none. */
internal fun BasePreferenceScreen.rlxGroup(key: String): BasePreferenceScreen.Group? =
    groups()?.firstOrNull { it.key == key }
        ?: null.also { rlxLogger.warning("RLX settings layout: section $key not found") }

/**
 * Puts [screen] into the section [groupKey] of the settings root, as its first screen if [first], else as its last.
 * Called before the screen has settings.
 */
internal fun BasePreferenceScreen.putIntoGroup(screen: BasePreferenceScreen.Screen, groupKey: String, first: Boolean) {
    val group = rlxGroup(groupKey) ?: return
    try {
        BasePreferenceScreen.Screen::class.java.getDeclaredField("group")
            .apply { isAccessible = true }
            .set(screen, group)
    } catch (e: Exception) {
        rlxLogger.warning("RLX settings layout: ${screen.key} not put into $groupKey ($e)")
        return
    }
    // A section shows its screens in the order they are declared.
    val screens = screens() ?: return
    screens.remove(screen)
    if (first) screens.add(0, screen) else screens.add(screen)
}

/** Leaves [screen] out of the settings, after its settings were moved to another screen. */
internal fun BasePreferenceScreen.removeScreen(screen: BasePreferenceScreen.Screen) {
    screens()?.remove(screen)
}

/** Shows the section [groupKey] first in the settings root. */
internal fun BasePreferenceScreen.showGroupFirst(groupKey: String) {
    val groups = groups() ?: return
    val group = groups.firstOrNull { it.key == groupKey } ?: return
    groups.remove(group)
    groups.add(0, group)
}

/** The categories of [screen] (also those without settings yet). */
@Suppress("UNCHECKED_CAST")
internal fun categoriesOf(screen: BasePreferenceScreen.Screen): List<BasePreferenceScreen.BasePreferenceCollection> =
    try {
        BasePreferenceScreen.Screen::class.java.getDeclaredField("declaredCategories")
            .apply { isAccessible = true }
            .get(screen) as List<BasePreferenceScreen.BasePreferenceCollection>
    } catch (e: Exception) {
        rlxLogger.warning("RLX settings layout: categories of ${screen.key} not found ($e)")
        emptyList()
    }

/** All preferences of [screen] and its categories (the sets they are kept in). */
internal fun preferenceSetsOf(screen: BasePreferenceScreen.Screen): List<MutableSet<BasePreference>> =
    listOf(screen.preferences) + categoriesOf(screen).map { it.preferences }

/**
 * Screens that are in no section of the settings root, such as *Updates* of the YT Morphe builds, go to the end of
 * the *App* section (Morphe would show them above all sections).
 */
internal fun BasePreferenceScreen.putOrphanScreensIntoAppGroup() {
    allScreens()
        .filter { it.group == null && it.parent == null && it.key?.startsWith("morphe_rlx_") != true }
        .forEach { putIntoGroup(it, RLX_APP_GROUP_KEY, first = false) }
}
