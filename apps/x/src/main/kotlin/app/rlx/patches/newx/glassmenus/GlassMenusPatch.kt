/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.newx.glassmenus

import app.crimera.patches.common.requireExactlyOne
import app.crimera.patches.newx.misc.extension.newXExtensionPatch
import app.crimera.patches.newx.misc.extension.newXInitHook
import app.crimera.patches.newx.utils.Constants.COMPATIBILITY_NEW_X
import app.crimera.patches.newx.utils.unsupportedOnMount
import app.crimera.patches.settings.settingStrings
import app.crimera.patches.settings.toggle
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resourceLiteral
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.rlx.patches.newx.glass.glassSection
import app.rlx.patches.newx.glass.glassSlider
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EXTENSION_CLASS = "Lapp/rlx/extension/newx/glassmenus/GlassMenus;"
private const val FUNCTION0 = "Lkotlin/jvm/functions/Function0;"
private const val MODIFIER = "Landroidx/compose/ui/Modifier;"
private const val TRAY_PACKAGE = "Lcom/x/xds/tray/"
private const val COMPOSER = "Landroidx/compose/runtime/Composer;"
private const val COMPOSE_CORE_PACKAGE = "Lcom/x/compose/core/"
private const val VIEW = "Landroid/view/View;"
private const val XDS_PACKAGE = "Lcom/x/xds/"

/** The kinds of menus with a switch of their own: the menus of a post, the share sheet, other sheets, Piko. */
private val MENU_KINDS = listOf("trays", "share", "sheets", "dialogs")

/** Floats of the surface of the tray of X: its top corners round off over the first 112dp of a drag (1.25 times). */
private val TRAY_SURFACE_FLOAT_BITS = listOf(112.0f, 1.25f).map { java.lang.Float.floatToRawIntBits(it) }

/**
 * The window of a bottom sheet of Material 3 ({@code ModalBottomSheetDialogWrapper}): its constructor gives the
 * dialog the theme {@code EdgeToEdgeFloatingDialogWindowTheme}.
 */
internal object SheetDialogConstructorFingerprint : Fingerprint(
    name = "<init>",
    returnType = "V",
    filters = listOf(resourceLiteral(ResourceType.STYLE, "EdgeToEdgeFloatingDialogWindowTheme")),
)

/**
 * The content of a bottom sheet of Material 3 ({@code ModalBottomSheetContent}): it names the pane of the sheet
 * for accessibility, and draws the sheet with its container color and content color, two Compose colors (longs)
 * in a row among its parameters.
 */
internal object SheetContentFingerprint : Fingerprint(
    returnType = "V",
    filters = listOf(resourceLiteral(ResourceType.STRING, "m3c_bottom_sheet_pane_title")),
    custom = { method, _ -> AccessFlags.STATIC.isSet(method.accessFlags) },
)

private fun Method.parameterTypeNames() = parameterTypes.map(CharSequence::toString)

/** If it is a composable of X (a static method without a result) whose first parameter has this type. */
private fun Method.takes(type: String) =
    AccessFlags.STATIC.isSet(accessFlags) && returnType == "V" && parameterTypes.firstOrNull()?.toString() == type

private fun Method.takesTraySettings() =
    parameterTypes.firstOrNull()?.toString()?.let { it.startsWith(TRAY_PACKAGE) && takes(it) } == true

private fun Method.code(): List<Instruction> = implementation?.instructions?.toList().orEmpty()

private fun Instruction.methodReferenceOrNull(): MethodReference? =
    (this as? ReferenceInstruction)?.reference as? MethodReference

private fun Instruction.isSurfaceColorRead(fields: Set<String>): Boolean =
    opcode == Opcode.IGET_WIDE &&
        ((this as ReferenceInstruction).reference as? FieldReference)?.let {
            "${it.definingClass}->${it.name}" in fields
        } == true

private fun Instruction.floatBitsOrNull(): Int? =
    if (opcode == Opcode.CONST_HIGH16 || opcode == Opcode.CONST) (this as? NarrowLiteralInstruction)?.narrowLiteral else null

/** {@code Modifier.background(color, shape)} of Compose: a static method (Modifier, long, shape) to Modifier. */
private fun Instruction.isBackgroundCall(): Boolean {
    if (opcode != Opcode.INVOKE_STATIC && opcode != Opcode.INVOKE_STATIC_RANGE) return false
    val reference = (this as ReferenceInstruction).reference as? MethodReference ?: return false
    val parameters = reference.parameterTypes.map(CharSequence::toString)
    return reference.returnType == MODIFIER && parameters.size == 3 && parameters[0] == MODIFIER && parameters[1] == "J"
}

/**
 * @return The first register of the color (a long) given to a background call.
 */
private fun Instruction.backgroundColorRegister(): Int = when (this) {
    is RegisterRangeInstruction -> startRegister + 1
    is FiveRegisterInstruction -> registerD
    else -> throw PatchException("Unexpected background call: $this")
}

private fun registerSize(type: String) = if (type == "J" || type == "D") 2 else 1

/**
 * @return The register of the parameter at [index] of a static method.
 */
private fun MutableMethod.parameterRegister(index: Int): Int {
    val types = parameterTypeNames()
    val parameterRegisters = types.sumOf(::registerSize)
    val first = implementation!!.registerCount - parameterRegisters
    return first + types.take(index).sumOf(::registerSize)
}

@Suppress("unused")
val newXGlassMenusPatch = patch(
    name = "NewX: Glass menus",
    description = "Adds an option to show the bottom sheets of X and the sheets and dialogs of Piko as frosted " +
        "glass, with the content behind them blurred. Needs Android 12 or newer.",
    default = true,
) {
    unsupportedOnMount()
    compatibleWith(COMPATIBILITY_NEW_X)
    category("NewX patches")
    dependsOn(newXExtensionPatch)

    glassSection("menus", "piko_newx_rlx_glass_menus_title", order = 200) {
        toggle(
            id = "newx.appearance.glass_menus",
            strings = settingStrings("piko_newx_rlx_glass_menus_title", summary = "piko_newx_rlx_glass_menus_summary"),
            order = 110,
            defaultValue = true,
        )
        MENU_KINDS.forEachIndexed { index, kind ->
            toggle(
                id = "newx.appearance.glass_menus_$kind",
                strings = settingStrings("piko_newx_rlx_glass_${kind}_title", summary = "piko_newx_rlx_glass_${kind}_summary"),
                order = 120 + index,
                defaultValue = true,
            )
        }
        glassSlider(
            id = "newx.appearance.glass_menus_blur",
            title = "piko_newx_rlx_glass_blur_title",
            order = 130,
            defaultValue = 30,
            range = "MenuBlur",
        )
        glassSlider(
            id = "newx.appearance.glass_menus_tint",
            title = "piko_newx_rlx_glass_tint_title",
            order = 140,
            defaultValue = 50,
            range = "MenuTint",
        )
    }

    execute {
        newXInitHook.fingerprint.method.addInstruction(
            0,
            "invoke-static {}, $EXTENSION_CLASS->enable()V",
        )

        // The window of the sheet, before the sheet is drawn.
        SheetDialogConstructorFingerprint.method.let { constructor ->
            constructor.implementation!!.instructions
                .withIndex()
                .filter { (_, instruction) -> instruction.opcode == Opcode.RETURN_VOID }
                .map { (index, _) -> index }
                .reversed()
                .forEach { index ->
                    // At the label of the return, so the branches to it call the extension too.
                    constructor.addInstructionsAtControlFlowLabel(
                        index,
                        "invoke-static/range {p0 .. p0}, $EXTENSION_CLASS->onSheetDialog(Landroid/app/Dialog;)V",
                    )
                }
        }

        // The container color of the sheet: the first of the two colors in a row.
        val content = SheetContentFingerprint.method
        val types = content.parameterTypeNames()
        val colorIndex = (0 until types.size - 1).firstOrNull { types[it] == "J" && types[it + 1] == "J" }
            ?: throw PatchException("Colors of the bottom sheet not found")
        val color = content.parameterRegister(colorIndex)
        content.addInstructions(
            0,
            """
                invoke-static/range {v$color .. v${color + 1}}, $EXTENSION_CLASS->sheetColor(J)J
                move-result-wide v$color
            """,
        )

        // The tray of X (the menu of a post and the other menus of X) draws its own surface in the sheet, whose
        // container is transparent: the color of the background of the surface. From X 12.54 the compiler puts the
        // method in a class of another package, but it still takes the settings of the tray first.
        val trays = buildList {
            classDefForEach { classDef ->
                classDef.methods.forEach { method ->
                    if (!classDef.type.startsWith(TRAY_PACKAGE) && !method.takesTraySettings()) return@forEach
                    val code = method.code()
                    if (TRAY_SURFACE_FLOAT_BITS.all { bits -> code.any { it.floatBitsOrNull() == bits } } &&
                        code.count { it.isBackgroundCall() } == 1
                    ) {
                        add(classDef.type to method)
                    }
                }
            }
        }
        val (trayClass, trayMethod) = requireExactlyOne("X tray surface", trays)
        mutableClassDefBy(trayClass).methods.first { it.toString() == trayMethod.toString() }.let { tray ->
            val index = tray.instructions.indexOfFirst { it.isBackgroundCall() }
            val colorRegister = tray.instructions[index].backgroundColorRegister()
            tray.addInstructions(
                index,
                """
                    invoke-static/range {v$colorRegister .. v${colorRegister + 1}}, $EXTENSION_CLASS->trayColor(J)J
                    move-result-wide v$colorRegister
                """,
            )
        }

        // A tray of a fixed height (the share sheet) is drawn by another method, which the compiler moved out of the
        // tray classes: it takes the same settings and reads the same color of the theme for its surface.
        val trayConfig = trayMethod.parameterTypeNames().firstOrNull()
            ?: throw PatchException("X tray settings not found")
        val surfaceColors = trayMethod.code()
            .filter { it.opcode == Opcode.IGET_WIDE }
            .mapNotNull { ((it as ReferenceInstruction).reference as? FieldReference) }
            .filter { it.type == "J" && it.definingClass.startsWith(XDS_PACKAGE) }
            .map { "${it.definingClass}->${it.name}" }
            .toSet()
        val fixedTrays = buildList {
            classDefForEach { classDef ->
                classDef.methods.forEach { method ->
                    if (method.toString() == trayMethod.toString()) return@forEach
                    if (!AccessFlags.STATIC.isSet(method.accessFlags) || method.returnType != "V") return@forEach
                    if (method.parameterTypeNames().firstOrNull() != trayConfig) return@forEach
                    if (method.code().any { it.isSurfaceColorRead(surfaceColors) }) add(classDef.type to method)
                }
            }
        }
        fixedTrays.forEach { (type, method) ->
            val mutable = mutableClassDefBy(type).methods.first { it.toString() == method.toString() }
            mutable.instructions.withIndex()
                .filter { (_, it) -> it.isSurfaceColorRead(surfaceColors) }
                .reversed()
                .forEach { (index, instruction) ->
                    val register = (instruction as TwoRegisterInstruction).registerA
                    mutable.addInstructions(
                        index + 1,
                        """
                            invoke-static/range {v$register .. v${register + 1}}, $EXTENSION_CLASS->shareColor(J)J
                            move-result-wide v$register
                        """,
                    )
                }
        }
        java.util.logging.Logger.getLogger("NewX: Glass menus").info("Trays of a fixed height: ${fixedTrays.size}")

        // X shows most trays, such as the menu of a post, over the screen in the window of the activity, where nothing
        // can draw the content behind them blurred. The host of those trays (it holds the root view of the screen)
        // is left out, so the trays open in the window of a sheet of Material 3, as X does without the host.
        val hostReads = buildList {
            classDefForEach { classDef ->
                classDef.methods.forEach { method ->
                    if (!classDef.type.startsWith(TRAY_PACKAGE) && !method.takes(trayConfig)) return@forEach
                    method.code().forEachIndexed { index, instruction ->
                        val reference = instruction.methodReferenceOrNull() ?: return@forEachIndexed
                        if ((instruction.opcode == Opcode.INVOKE_STATIC ||
                                instruction.opcode == Opcode.INVOKE_STATIC_RANGE) &&
                            reference.definingClass.startsWith(COMPOSE_CORE_PACKAGE) &&
                            reference.returnType.startsWith(COMPOSE_CORE_PACKAGE) &&
                            reference.parameterTypes.map(CharSequence::toString) == listOf(COMPOSER)
                        ) {
                            add(Triple(classDef.type, method, index to reference.returnType))
                        }
                    }
                }
            }
        }.filter { (_, _, read) ->
            mutableClassDefBy(read.second).instanceFields.any { it.type == VIEW }
        }
        if (hostReads.isEmpty()) throw PatchException("X tray host was not found")
        hostReads.groupBy { (type, method, _) -> type to method.toString() }.forEach { (key, reads) ->
            val method = mutableClassDefBy(key.first).methods.first { it.toString() == key.second }
            reads.sortedByDescending { it.third.first }.forEach { (_, _, read) ->
                val (index, hostType) = read
                val moveResult = method.instructions[index + 1]
                if (moveResult.opcode != Opcode.MOVE_RESULT_OBJECT) return@forEach
                val register = (moveResult as OneRegisterInstruction).registerA
                method.addInstructions(
                    index + 2,
                    """
                        invoke-static/range {v$register .. v$register}, $EXTENSION_CLASS->trayHost(Ljava/lang/Object;)Ljava/lang/Object;
                        move-result-object v$register
                        check-cast v$register, $hostType
                    """,
                )
            }
            // The kind of the tray, before the host is read.
            if (method.takes(trayConfig)) {
                method.addInstruction(
                    0,
                    "invoke-static/range {p0 .. p0}, $EXTENSION_CLASS->onTray(Ljava/lang/Object;)V",
                )
            }
        }

        // The scrim of the sheet, in the class of the content: (color, onDismissRequest, visible, ...).
        val scrim = requireExactlyOne(
            "Material 3 bottom sheet scrim",
            SheetContentFingerprint.classDef.methods.filter { method ->
                val parameters = method.parameterTypeNames()
                AccessFlags.STATIC.isSet(method.accessFlags) &&
                    method.returnType == "V" &&
                    parameters.size >= 4 &&
                    parameters.subList(0, 4) == listOf("J", FUNCTION0, "Z", "Z")
            },
        )
        val visible = scrim.parameterRegister(2)
        scrim.addInstruction(
            0,
            "invoke-static/range {v$visible .. v$visible}, $EXTENSION_CLASS->onSheetScrim(Z)V",
        )
    }
}
