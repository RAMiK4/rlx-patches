/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.newx.glass

import app.crimera.patches.newx.settings.Categories
import app.crimera.patches.newx.settings.newXSettings
import app.crimera.patches.settings.SettingsGroupBuilder
import app.crimera.patches.settings.SettingsGroupMetadata
import app.crimera.patches.settings.TextInputSettingDefinition
import app.crimera.patches.settings.group
import app.crimera.patches.settings.input
import app.crimera.patches.settings.settingStrings
import app.morphe.patcher.patch.PatchBuilder

/** Appearance -> Glass effect: the glass navigation bar and the glass menus each add a section to it. */
private val GLASS_EFFECT =
    SettingsGroupMetadata(
        id = "newx.appearance.glass",
        titleResourceName = "piko_newx_rlx_glass_title",
        summaryResourceName = "piko_newx_rlx_glass_summary",
        iconResourceName = "ic_vector_paintbrush_box",
        order = 110,
    )

/**
 * A section of the page of the glass effect. The settings show a group with an ID that ends with `_section` in the
 * page of its parent, below a header, and its first switch turns the other settings of the section on.
 */
internal fun <T> PatchBuilder<*>.glassSection(
    name: String,
    titleResourceName: String,
    order: Int,
    block: SettingsGroupBuilder.() -> T,
): T =
    newXSettings {
        category(Categories.APPEARANCE) {
            group(GLASS_EFFECT) {
                group(
                    id = "${GLASS_EFFECT.id}.${name}_section",
                    titleResourceName = titleResourceName,
                    order = order,
                    block = block,
                )
            }
        }
    }

/**
 * A slider: a text setting whose validator is a range of `GlassSettings` in the extension, with the same ID and
 * default value.
 */
internal fun SettingsGroupBuilder.glassSlider(
    id: String,
    title: String,
    order: Int,
    defaultValue: Int,
    range: String,
    rebootApp: Boolean = false,
): TextInputSettingDefinition =
    input(
        id = id,
        strings = settingStrings(title),
        order = order,
        defaultValue = defaultValue.toString(),
        rebootApp = rebootApp,
        validatorClassDescriptor = "Lapp/rlx/extension/newx/glass/GlassSettings\$$range;",
    )
