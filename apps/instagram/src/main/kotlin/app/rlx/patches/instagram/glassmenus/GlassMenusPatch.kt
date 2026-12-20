/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.instagram.glassmenus

import app.crimera.patches.instagram.misc.settings.SettingsStatusLoadFingerprint
import app.crimera.patches.instagram.misc.settings.settingsPatch
import app.crimera.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resourceLiteral
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val EXTENSION_CLASS = "Lapp/rlx/extension/instagram/glassmenus/GlassMenus;"

/**
 * Instagram's bottom sheet. Redex keeps the name of the class.
 */
internal object BottomSheetFragmentOnViewCreatedFingerprint : Fingerprint(
    definingClass = "Lcom/instagram/igds/components/bottomsheet/BottomSheetFragment;",
    name = "onViewCreated",
    returnType = "V",
    parameters = listOf("Landroid/view/View;", "Landroid/os/Bundle;"),
)

/**
 * The context menu of a long press, a popup window ({@code IgdsContextMenu}), found by the name it logs a failed
 * show with.
 */
internal object IgdsContextMenuFingerprint : Fingerprint(
    strings = listOf("IgdsContextMenu_BadTokenException"),
    custom = { _, classDef -> classDef.superclass == "Landroid/widget/PopupWindow;" },
)

/**
 * The view of Reels: the text of the comment box at the bottom, {@code comment_composer_text_view}.
 */
internal object ReelsCommentBoxFingerprint : Fingerprint(
    name = "onViewCreated",
    parameters = listOf("Landroid/view/View;", "Landroid/os/Bundle;"),
    returnType = "V",
    filters = listOf(
        resourceLiteral(ResourceType.ID, "comment_composer_text_view"),
        methodCall(
            smali = "Landroid/view/View;->requireViewById(I)Landroid/view/View;",
            location = MatchAfterImmediately(),
        ),
        opcode(Opcode.MOVE_RESULT_OBJECT, location = MatchAfterImmediately()),
        fieldAccess(
            definingClass = "this",
            type = "Landroid/view/View;",
            opcode = Opcode.IPUT_OBJECT,
            location = MatchAfterImmediately(),
        ),
        resourceLiteral(ResourceType.ID, "clips_viewer_cta_button_stub"),
    ),
)

@Suppress("unused")
val glassMenusPatch = patch(
    name = "Glass menus",
    description = "Adds an option to show the bottom sheets, context menus and Piko dialogs as frosted glass, " +
        "with the content behind them blurred, and the Reels comment box as a glass pill. " +
        "Needs Android 12 or newer.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, $EXTENSION_CLASS->enable()V",
        )

        BottomSheetFragmentOnViewCreatedFingerprint.method.addInstruction(
            0,
            "invoke-static {p1}, $EXTENSION_CLASS->onBottomSheetView(Landroid/view/View;)V",
        )

        ReelsCommentBoxFingerprint.let {
            val register = it.method.getInstruction<OneRegisterInstruction>(it.instructionMatches[2].index).registerA
            // After the view is stored, so the code Hide Reels comment bar looks for stays as it is.
            it.method.addInstruction(
                it.instructionMatches[3].index + 1,
                "invoke-static {v$register}, $EXTENSION_CLASS->onReelsCommentBox(Landroid/view/View;)V",
            )
        }

        // The constructor sets the content view of the menu and returns at more than one place.
        val constructor = IgdsContextMenuFingerprint.classDef.methods.singleOrNull { method ->
            val parameters = method.parameterTypes.map(CharSequence::toString)
            method.name == "<init>" &&
                parameters.size == 4 &&
                parameters[0] == "Landroid/content/Context;" &&
                parameters[2] == "Ljava/lang/Integer;" &&
                parameters[3] == "Z"
        } ?: throw PatchException("Constructor of the context menu not found")

        constructor.implementation!!.instructions
            .withIndex()
            .filter { (_, instruction) -> instruction.opcode == Opcode.RETURN_VOID }
            .map { (index, _) -> index }
            .reversed()
            .forEach { index ->
                // At the label of the return, so the branches to it call the extension too.
                constructor.addInstructionsAtControlFlowLabel(
                    index,
                    "invoke-static {p0}, $EXTENSION_CLASS->onContextMenu(Landroid/widget/PopupWindow;)V",
                )
            }
    }
}
