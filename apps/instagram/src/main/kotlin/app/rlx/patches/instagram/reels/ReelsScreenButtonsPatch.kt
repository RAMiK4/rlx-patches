/*
 * RLX Patches
 * https://github.com/RAMiK4/rlx-patches
 *
 * Based on Morphe Patches. See the included NOTICE file for the GPLv3 Section 7 terms.
 */

package app.rlx.patches.instagram.reels

import app.crimera.patches.common.semantic.fieldForToStringLabel
import app.crimera.patches.instagram.entity.decoder.MEDIA_CLASS_NAME
import app.crimera.patches.instagram.misc.download.ReelSaveButtonRenderFingerprint
import app.crimera.patches.instagram.misc.download.reelButtonCopyPatch
import app.crimera.patches.instagram.misc.download.reelSaveBuilderFingerprint
import app.crimera.patches.instagram.misc.download.requireOne
import app.crimera.patches.instagram.misc.overflowMenuButton.reels.ClipsItemStateToStringFingerprint
import app.crimera.patches.instagram.misc.settings.SettingsStatusLoadFingerprint
import app.crimera.patches.instagram.misc.settings.settingsPatch
import app.crimera.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.crimera.patches.instagram.utils.Constants.DOWNLOAD_DESCRIPTOR
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import app.rlx.patches.instagram.bridge
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EXTENSION_CLASS = "Lapp/rlx/extension/instagram/reels/ReelButtons;"
private const val FILL_CLASS = "Lapp/rlx/extension/instagram/reels/ReelFill;"
private const val CLEAN_SCREEN_CLASS = "Lapp/rlx/extension/instagram/reels/CleanScreen;"
private const val REEL_DOWNLOAD_CLASS = "$DOWNLOAD_DESCRIPTOR/ReelDownload;"

private const val OBJECT = "Ljava/lang/Object;"
private const val VIDEO_LAYOUT_CLASS = "Lcom/instagram/ui/simplevideolayout/SimpleVideoLayout;"
private const val FULLSCREEN_STATE = ", isFullscreenViewActive="
private const val FUNCTION0 = "Lkotlin/jvm/functions/Function0;"
private const val FUNCTION1 = "Lkotlin/jvm/functions/Function1;"

/** The hooks of the download button in the render method of the save button, which the extension takes over. */
private val RENDER_HOOKS =
    setOf("begin", "end", "icon", "click", "longClick", "description", "viewId", "selected")

/**
 * The layout around the video of a post or a reel. Redex keeps the name of the class.
 */
internal object SimpleVideoLayoutConstructorFingerprint : Fingerprint(
    definingClass = VIDEO_LAYOUT_CLASS,
    name = "<init>",
    parameters = listOf("Landroid/content/Context;", "Landroid/util/AttributeSet;", "I"),
)

/** If a video gets a SurfaceView and not a TextureView. */
internal object UseSurfaceViewFingerprint : Fingerprint(
    returnType = "Z",
    parameters = listOf(),
    filters = listOf(
        methodCall(opcode = Opcode.INVOKE_INTERFACE, name = "getEnforceTextureView"),
        methodCall(opcode = Opcode.INVOKE_STATIC, returnType = "Z"),
    ),
)

/**
 * Two buttons in the action column of Reels, below the download button: one enlarges the video until it covers the
 * whole screen and back, the other one opens Instagram's own fullscreen view, which hides everything but the video.
 * Instagram leaves that view with every reel; the extension keeps it for the next ones.
 *
 * The column is a Litho layout, so the buttons are copies of the save button like Piko's download button (see
 * {@code ReelDownloadButtonPatch}): its hooks go through the extension, which draws its own copies and passes all
 * others on.
 */
@Suppress("unused")
val reelsScreenButtonsPatch = patch(
    name = "Reels screen buttons",
    description = "Adds two buttons to Reels, each with its own option: one enlarges the video until it covers the " +
        "whole screen and back, or turns a wide one to the side, the other one hides everything except the video.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch, reelButtonCopyPatch)

    execute {
        SettingsStatusLoadFingerprint.method.addInstruction(
            0,
            "invoke-static {}, $EXTENSION_CLASS->enable()V",
        )

        val render = ReelSaveButtonRenderFingerprint.method
        val componentType = render.definingClass
        takeOverRenderHooks(render)

        val columnType = reelSaveBuilderFingerprint(componentType).originalMethod.definingClass
        addButtons(columnType)
        keepCleanScreen(bridgeCleanScreen(columnType, componentType))

        chooseVideoView()
        // The other constructors call this one.
        SimpleVideoLayoutConstructorFingerprint.method.apply {
            implementation!!.instructions.withIndex()
                .filter { (_, instruction) -> instruction.opcode == Opcode.RETURN_VOID }
                .map { (index, _) -> index }
                .reversed()
                .forEach { index ->
                    addInstruction(
                        index,
                        "invoke-static/range {p0 .. p0}, $FILL_CLASS->onVideoLayout(Landroid/view/View;)V",
                    )
                }
        }
    }
}

/** Only some videos have a view that can be turned to the side, so the extension has the last word on that. */
private fun chooseVideoView() {
    val method = UseSurfaceViewFingerprint.method
    val instructions = method.implementation!!.instructions.toList()
    val module = requireOne(
        "screen of the video in $method",
        instructions.filter { it.opcode == Opcode.IGET_OBJECT }.mapNotNull { it.getReference<FieldReference>() }
            .filter { it.type == "Ljava/lang/String;" }.distinctBy { it.toString() },
    )
    instructions.withIndex().filter { it.value.opcode == Opcode.RETURN }.reversed().forEach { (index, instruction) ->
        val result = instruction.registersUsed.single()
        // Nothing else is needed anymore at the end.
        val free = if (result == 0) 1 else 0
        method.addInstructionsAtControlFlowLabel(
            index,
            """
                iget-object v$free, p0, $module
                invoke-static {v$result, v$free}, $FILL_CLASS->useSurface(ZLjava/lang/String;)Z
                move-result v$result
            """.trimIndent(),
        )
    }
}

private fun takeOverRenderHooks(render: MutableMethod) {
    val hooks = render.implementation!!.instructions.toList().withIndex().mapNotNull { (index, instruction) ->
        val reference = instruction.getReference<MethodReference>()
        if (reference?.definingClass != REEL_DOWNLOAD_CLASS) return@mapNotNull null
        if (reference.name !in RENDER_HOOKS) throw PatchException("Unknown hook $reference in $render")
        index to reference
    }
    if (hooks.map { it.second.name }.toSet() != RENDER_HOOKS) {
        throw PatchException("Missing hooks in $render: ${hooks.map { it.second.name }}")
    }

    hooks.forEach { (index, reference) ->
        val instruction = render.getInstruction(index)
        val registers = instruction.registersUsed
        val operands = when {
            registers.isEmpty() -> "{}"
            instruction.opcode == Opcode.INVOKE_STATIC_RANGE -> "{v${registers.first()} .. v${registers.last()}}"
            else -> registers.joinToString(prefix = "{", postfix = "}") { "v$it" }
        }
        val parameters = reference.parameterTypes.joinToString("")
        render.replaceInstruction(
            index,
            "${instruction.opcode.name} $operands, " +
                "$EXTENSION_CLASS->${reference.name}($parameters)${reference.returnType}",
        )
    }
}

/**
 * Builds two more copies of the save button after each copy of the download button, with the registers that one uses.
 */
private fun addButtons(columnType: String) {
    fun isDownloadCheck(reference: MethodReference?) =
        reference?.definingClass == REEL_DOWNLOAD_CLASS && reference.name == "isEnabled"

    val column = requireOne(
        "action column of Reels in $columnType",
        mutableClassDefBy(columnType).methods.filter { method ->
            method.implementation?.instructions.orEmpty().any { isDownloadCheck(it.getReference<MethodReference>()) }
        },
    )
    val instructions = column.implementation!!.instructions.toList()

    instructions.indices.filter { isDownloadCheck(instructions[it].getReference<MethodReference>()) }
        .reversed()
        .forEach { index ->
            val call = instructions[index + 3]
            val builder = call.getReference<MethodReference>()
            val copy = instructions[index + 4]
            val collectorMove = instructions[index + 7]
            val add = instructions[index + 8]
            val addReference = add.getReference<MethodReference>()
            // The end of the copy, reached also when the download button is off.
            val end = index + 9
            if (builder?.definingClass != columnType || call.opcode.name.startsWith("invoke-static") ||
                copy.opcode != Opcode.MOVE_RESULT_OBJECT ||
                collectorMove.opcode != Opcode.MOVE_OBJECT_FROM16 ||
                add.opcode != Opcode.INVOKE_VIRTUAL || addReference == null ||
                instructions[end].opcode != Opcode.NOP
            ) throw PatchException("Unexpected copy of the save button in $column")

            val callRegisters = call.registersUsed
            val operands = if (call.opcode.name.endsWith("/range")) {
                "{v${callRegisters.first()} .. v${callRegisters.last()}}"
            } else {
                callRegisters.joinToString(prefix = "{", postfix = "}") { "v$it" }
            }
            val (list, collector) = collectorMove.registersUsed
            val button = copy.registersUsed.single()

            // The first button last, as each one goes right after the download button.
            listOf("Clean", "Fill").forEach { name ->
                column.addInstructions(
                    end + 1,
                    """
                        invoke-static {}, $EXTENSION_CLASS->is${name}Enabled()Z
                        move-result v$button
                        if-eqz v$button, :next_button
                        ${call.opcode.name} $operands, $builder
                        move-result-object v$button
                        if-eqz v$button, :next_button
                        move-object/from16 v$list, v${callRegisters.first()}
                        invoke-static {v$button, v$list}, $EXTENSION_CLASS->register$name($OBJECT$OBJECT)Z
                        move-result v$list
                        if-eqz v$list, :next_button
                        move-object/from16 v$list, v$collector
                        invoke-virtual {v$list, v$button}, $addReference
                    """.trimIndent(),
                    ExternalLabel("next_button", column.getInstruction(end + 1)),
                )
            }
        }
}

/** The types of Instagram's fullscreen view: a reel, its state, and the enum of what enters or leaves the view. */
private class CleanScreenTypes(
    val reel: String,
    val state: String,
    val isFullscreen: FieldReference,
    val source: FieldReference,
)

/**
 * Instagram's own fullscreen view of a reel, which its three dots menu opens too. The toggle of the menu leads to the
 * controller of the viewer, the action column holds the object that has the controller.
 */
private fun bridgeCleanScreen(columnType: String, componentType: String): CleanScreenTypes {
    val itemState = ClipsItemStateToStringFingerprint.originalMethod
    val stateType = itemState.definingClass
    val isFullscreen = itemState.fieldForToStringLabel(FULLSCREEN_STATE)

    // The button holds the item of the viewer: the reel (which has the media) and its state.
    val (item, reel, state) = requireOne(
        "reel item of $componentType",
        classDefBy(componentType).instanceFields.flatMap { item ->
            val fields = classDefByOrNull(item.type)?.instanceFields?.toList() ?: emptyList()
            val reels = fields.filter { field ->
                classDefByOrNull(field.type)?.instanceFields?.any { it.type == MEDIA_CLASS_NAME } == true
            }
            fields.filter { it.type == stateType }.flatMap { state -> reels.map { Triple(item, it, state) } }
        },
    )

    val toggle = Fingerprint(
        isStatic = false,
        parameters = listOf(reel.type, stateType),
        returnType = "V",
        filters = listOf(
            methodCall(opcode = Opcode.INVOKE_INTERFACE, parameters = emptyList(), returnType = "L"),
            fieldAccess(opcode = Opcode.IGET_BOOLEAN, definingClass = stateType, name = isFullscreen.name),
            fieldAccess(opcode = Opcode.SGET_OBJECT),
            methodCall(opcode = Opcode.INVOKE_VIRTUAL, parameters = listOf(reel.type, "L"), returnType = "V"),
            fieldAccess(opcode = Opcode.IGET_OBJECT, type = FUNCTION1),
            methodCall(smali = "$FUNCTION1->invoke($OBJECT)$OBJECT"),
        ),
    ).instructionMatches
    val controller = toggle[0].methodReference
    val source = toggle[2].fieldReference
    val leave = toggle[3].methodReference
    val enter = toggle[4].fieldReference
    if (controller.returnType != leave.definingClass || controller.returnType != enter.definingClass) {
        throw PatchException("Unexpected fullscreen view controller $controller")
    }

    val owner = requireOne(
        "object with $controller in $columnType",
        classDefBy(columnType).instanceFields.filter { it.type.hasInterface(controller.definingClass) },
    )
    bridge("cleanScreen", 2, """
        check-cast p0, $columnType
        iget-object v0, p0, $owner
        invoke-interface {v0}, $controller
        move-result-object v0
        return-object v0
    """)
    bridge("isCleanScreen", 2, """
        check-cast p0, $componentType
        iget-object v0, p0, $item
        iget-object v0, v0, $state
        iget-boolean v0, v0, $isFullscreen
        return v0
    """)
    bridge("enterCleanScreen", 3, """
        check-cast p0, ${enter.definingClass}
        iget-object v0, p0, $enter
        if-eqz v0, :none
        sget-object v1, $source
        invoke-interface {v0, v1}, $FUNCTION1->invoke($OBJECT)$OBJECT
        const/4 v0, 1
        return v0
        :none
        const/4 v0, 0
        return v0
    """)
    bridge("leaveCleanScreen", 4, """
        check-cast p0, ${leave.definingClass}
        check-cast p1, $componentType
        iget-object v0, p1, $item
        iget-object v0, v0, $reel
        sget-object v1, $source
        invoke-virtual {p0, v0, v1}, $leave
        return-void
    """)
    return CleanScreenTypes(reel.type, stateType, isFullscreen, source)
}

/**
 * The two methods of the viewer that enter and leave the fullscreen view report to the extension, which can keep the
 * view when the reel is swiped away. They also have everything that is needed to do the same for the next reel: the
 * pages of the viewer, and the store with the states of the reels.
 */
private fun keepCleanScreen(types: CleanScreenTypes) {
    val sourceType = types.source.type
    val enter = Fingerprint(
        isStatic = true,
        parameters = listOf(sourceType, "L"),
        returnType = "V",
        filters = listOf(
            fieldAccess(opcode = Opcode.IGET_OBJECT, type = FUNCTION0),
            methodCall(opcode = Opcode.INVOKE_INTERFACE, parameters = emptyList(), returnType = types.reel),
            fieldAccess(opcode = Opcode.IGET_OBJECT, type = FUNCTION0),
            methodCall(opcode = Opcode.INVOKE_INTERFACE, parameters = listOf(types.reel, "Z"), returnType = "V"),
            methodCall(smali = "Landroid/view/Window;->setFlags(II)V"),
            methodCall(opcode = Opcode.INVOKE_VIRTUAL, parameters = emptyList(), returnType = "I"),
            methodCall(opcode = Opcode.INVOKE_VIRTUAL, parameters = listOf("I"), returnType = "Landroid/view/View;"),
        ),
    )
    val enterCalls = enter.instructionMatches
    val handlerType = enter.originalMethod.parameterTypes[1].toString()
    val getPages = enterCalls[0].fieldReference
    val pagesType = enterCalls[1].methodReference.definingClass
    val getStore = enterCalls[2].fieldReference
    val setState = enterCalls[3].methodReference

    val leave = Fingerprint(
        definingClass = handlerType,
        isStatic = true,
        parameters = listOf(types.reel, sourceType, handlerType),
        returnType = "V",
        filters = listOf(
            fieldAccess(opcode = Opcode.IGET_OBJECT, type = FUNCTION1),
            fieldAccess(opcode = Opcode.IGET_BOOLEAN, definingClass = types.state, name = types.isFullscreen.name),
            methodCall(smali = "Landroid/view/Window;->clearFlags(I)V"),
        ),
    )
    val getState = leave.instructionMatches[0].fieldReference
    if (listOf(getPages, getStore, getState).any { it.definingClass != handlerType }) {
        throw PatchException("Unexpected fullscreen view in $handlerType")
    }

    // The viewer calls its pages by their class, the bridges by their interface.
    val pagesMethods = classDefBy(pagesType).methods
    fun pagesMethod(like: MethodReference) = requireOne(
        "$like in $pagesType",
        pagesMethods.filter {
            it.name == like.name && it.returnType == like.returnType && it.parameterTypes == like.parameterTypes
        },
    )
    val getIndex = pagesMethod(enterCalls[5].methodReference)
    val getPage = pagesMethod(enterCalls[6].methodReference)
    val getReel = requireOne(
        "reel by its position in $pagesType",
        pagesMethods.filter { it.returnType == types.reel && it.parameterTypes.map(CharSequence::toString) == listOf("I") },
    )

    enter.method.addInstruction(
        0,
        "invoke-static/range {p0 .. p1}, $CLEAN_SCREEN_CLASS->onEnter($OBJECT$OBJECT)V",
    )
    leave.method.addInstructions(
        0,
        """
            invoke-static/range {p0 .. p2}, $CLEAN_SCREEN_CLASS->onLeave($OBJECT$OBJECT$OBJECT)Z
            move-result v0
            if-eqz v0, :leave
            return-void
        """.trimIndent(),
        ExternalLabel("leave", leave.method.getInstruction(0)),
    )

    fun bridge(name: String, registers: Int, body: String) = bridge(CLEAN_SCREEN_CLASS, name, registers, body)
    bridge("pages", 2, """
        check-cast p0, $handlerType
        iget-object v0, p0, $getPages
        invoke-interface {v0}, $FUNCTION0->invoke()$OBJECT
        move-result-object v0
        return-object v0
    """)
    bridge("index", 2, """
        check-cast p0, $pagesType
        invoke-interface {p0}, $getIndex
        move-result v0
        return v0
    """)
    bridge("reel", 3, """
        check-cast p0, $pagesType
        invoke-interface {p0, p1}, $getReel
        move-result-object v0
        return-object v0
    """)
    bridge("page", 3, """
        check-cast p0, $pagesType
        invoke-interface {p0, p1}, $getPage
        move-result-object v0
        return-object v0
    """)
    bridge("isClean", 3, """
        check-cast p0, $handlerType
        iget-object v0, p0, $getState
        invoke-interface {v0, p1}, $FUNCTION1->invoke($OBJECT)$OBJECT
        move-result-object v0
        check-cast v0, ${types.state}
        iget-boolean v0, v0, ${types.isFullscreen}
        return v0
    """)
    bridge("setClean", 4, """
        check-cast p0, $handlerType
        check-cast p1, ${types.reel}
        iget-object v0, p0, $getStore
        invoke-interface {v0}, $FUNCTION0->invoke()$OBJECT
        move-result-object v0
        check-cast v0, ${setState.definingClass}
        invoke-interface {v0, p1, p2}, $setState
        return-void
    """)
    bridge("enter", 2, """
        check-cast p0, $handlerType
        sget-object v0, ${types.source}
        invoke-static {v0, p0}, ${enter.originalMethod}
        return-void
    """)
    bridge("leave", 3, """
        check-cast p0, ${types.reel}
        check-cast p1, $handlerType
        sget-object v0, ${types.source}
        invoke-static {p0, v0, p1}, ${leave.originalMethod}
        return-void
    """)
}

private fun String.hasInterface(type: String): Boolean =
    this == type || classDefByOrNull(this)?.let { classDef: ClassDef ->
        classDef.interfaces.any { it.hasInterface(type) }
    } == true

/** Fills in a method of the extension that needs types only the patch knows. */
private fun bridge(name: String, registers: Int, body: String) = bridge(EXTENSION_CLASS, name, registers, body)
