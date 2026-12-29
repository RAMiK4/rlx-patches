/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.newx.misc.featureflags

import app.crimera.patches.common.requireExactlyOne
import app.crimera.patches.common.scopedMatchAll
import app.crimera.patches.newx.misc.extension.newXExtensionPatch
import app.crimera.patches.newx.utils.Constants.COMPATIBILITY_NEW_X
import app.crimera.patches.newx.utils.Constants.EXTENSION_PACKAGE
import app.crimera.patches.newx.utils.setNewXFeatureFlag
import app.crimera.patches.newx.utils.unsupportedOnMount
import app.crimera.patches.settings.settingStrings
import app.crimera.patches.settings.toggle
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefForEach
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.rlx.patches.newx.glass.glassSection
import app.rlx.patches.newx.glass.glassSlider
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.iface.value.FloatEncodedValue

private const val GLASS_PACKAGE = "Lcom/x/ui/common/glass/"
private const val HAZE_GLASS_PACKAGE = "Ldev/chrisbanes/haze/glass/"
private const val EXPANSION_ANIMATION_LABEL = "GlassBottomBarExpansion"
private const val GLASS_NAVIGATION_BAR_DESCRIPTOR = "$EXTENSION_PACKAGE/misc/GlassNavigationBar;"
private const val GLASS_BOTTOM_NAV_FEATURE_SWITCH = "android_x_lite_glass_bottom_nav_enabled"

// RLX: from X 12.53 the glass bottom bar composable has no animation label. It picks the transition of its tab
// indicator by manufacturer, the one string it has.
private const val BAR_MANUFACTURER_STRING = "samsung"

/**
 * RLX: performance switches of X 12.53 that draw the glass with fewer layers or at a quarter of the resolution, so
 * that it looks patchy. The patch turns them off.
 */
private val GLASS_QUALITY_FEATURE_SWITCHES =
    listOf(
        "x_android_performance_lean_glass_bottom_bar_layers_enabled",
        "x_android_performance_lean_clear_glass_enabled",
        "x_android_performance_lean_home_header_and_pill_haze_enabled",
        "x_android_performance_quarter_res_chrome_haze_enabled",
        "x_lite_infra_haze_adaptive_performance_enabled",
    )

/** The feature switch accessor that reads the glass bottom navigation switch. */
private object GlassBottomNavFeatureSwitchFingerprint : Fingerprint(
    strings = listOf(GLASS_BOTTOM_NAV_FEATURE_SWITCH),
)

/** Stock expanded bar height (dp). */
private val STOCK_HEIGHT_BITS = java.lang.Float.floatToRawIntBits(62.0f)

/** RLX: stock collapsed bar height (dp), a static field next to the expanded height from X 12.53. */
private val STOCK_COLLAPSED_HEIGHT_BITS = java.lang.Float.floatToRawIntBits(56.0f)

/** Stock tint alphas of the glass styles: 0.75 for the primary style, 0.5 and 0.4 for the dock styles. */
private val STOCK_TINT_ALPHA_BITS =
    setOf(0.75f, 0.5f, 0.4f).map { java.lang.Float.floatToRawIntBits(it) }.toSet()

/** RLX: stock blur radius of the glass styles (dp). */
private val STOCK_BLUR_BITS = java.lang.Float.floatToRawIntBits(16.0f)

private const val COMPOSE_UNIT_PACKAGE = "Landroidx/compose/ui/unit/"

private fun Method.code(): List<Instruction> = implementation?.instructions?.toList().orEmpty()

private fun Instruction.floatLiteralBitsOrNull(): Int? =
    if (opcode == Opcode.CONST_HIGH16 || opcode == Opcode.CONST) {
        (this as? NarrowLiteralInstruction)?.narrowLiteral
    } else {
        null
    }

private fun Instruction.methodReferenceOrNull(): MethodReference? =
    (this as? ReferenceInstruction)?.reference as? MethodReference

private fun Instruction.isMathMaxFloat(): Boolean =
    opcode == Opcode.INVOKE_STATIC &&
        methodReferenceOrNull()?.let {
            it.definingClass == "Ljava/lang/Math;" && it.name == "max" &&
                it.parameterTypes.map(CharSequence::toString) == listOf("F", "F") && it.returnType == "F"
        } == true

private fun Instruction.isString(value: String): Boolean =
    (opcode == Opcode.CONST_STRING || opcode == Opcode.CONST_STRING_JUMBO) &&
        ((this as ReferenceInstruction).reference as? StringReference)?.string == value

/** `invoke-static` that keeps working for registers that the 35c form cannot encode. */
private fun invokeWithRegister(
    register: Int,
    descriptor: String,
) = if (register <= 15) {
    "invoke-static {v$register}, $descriptor"
} else {
    "invoke-static/range {v$register .. v$register}, $descriptor"
}

private fun mutableMethodOf(
    classType: String,
    method: Method,
): MutableMethod =
    mutableClassDefBy(classType).methods.first {
        it.name == method.name &&
            it.returnType == method.returnType &&
            it.parameterTypes.map(CharSequence::toString) == method.parameterTypes.map(CharSequence::toString)
    }

/** Routes the glass bottom navigation feature switch through the on/off setting. */
private fun MutableMethod.overrideFeatureSwitch() {
    val code = instructions
    val keyIndex = code.indexOfFirst { it.isString(GLASS_BOTTOM_NAV_FEATURE_SWITCH) }
    val readIndex =
        (keyIndex + 1 until code.size).firstOrNull { index ->
            code[index].methodReferenceOrNull()?.let { it.returnType == "Z" && it.parameterTypes.isNotEmpty() } == true
        } ?: throw PatchException("Glass bottom navigation feature switch read was not found")
    val moveResult = code[readIndex + 1]
    if (moveResult.opcode != Opcode.MOVE_RESULT) {
        throw PatchException("Unexpected instruction after glass bottom navigation feature switch read: $moveResult")
    }
    val register = (moveResult as OneRegisterInstruction).registerA
    addInstructions(
        readIndex + 2,
        """
            ${invokeWithRegister(register, "$GLASS_NAVIGATION_BAR_DESCRIPTOR->isEnabled(Z)Z")}
            move-result v$register
        """,
    )
}

/** Replaces each `const` of the stock bar height with the patched height. */
private fun MutableMethod.replaceHeightLiterals(
    bits: Int = STOCK_HEIGHT_BITS,
    getter: String = "getHeight",
): Int {
    val indices =
        instructions.withIndex().filter { (_, it) -> it.floatLiteralBitsOrNull() == bits }
    indices.reversed().forEach { (index, instruction) ->
        val register = (instruction as OneRegisterInstruction).registerA
        replaceInstruction(index, "invoke-static {}, $GLASS_NAVIGATION_BAR_DESCRIPTOR->$getter()F")
        addInstructions(index + 1, "move-result v$register")
    }
    return indices.size
}

/** RLX: `lerp(Float, Int, Int): Int` of Compose, with which X 12.53 grows the bar from collapsed to expanded. */
private fun Instruction.isIntLerp(): Boolean =
    (opcode == Opcode.INVOKE_STATIC || opcode == Opcode.INVOKE_STATIC_RANGE) &&
        methodReferenceOrNull()?.let {
            it.returnType == "I" && it.parameterTypes.map(CharSequence::toString) == listOf("F", "I", "I")
        } == true

/**
 * Replaces each read of a field that holds the stock bar height with the patched height. From X 12.53 the height
 * is a static field of the glass classes, read where it was a literal before.
 */
private fun MutableMethod.replaceHeightFieldReads(
    heightFields: Set<String>,
    getter: String = "getHeight",
): Int {
    val indices =
        instructions.withIndex().filter { (_, it) ->
            it.opcode == Opcode.SGET &&
                ((it as ReferenceInstruction).reference as FieldReference).let { field ->
                    "${field.definingClass}->${field.name}" in heightFields
                }
        }
    indices.reversed().forEach { (index, instruction) ->
        val register = (instruction as OneRegisterInstruction).registerA
        replaceInstruction(index, "invoke-static {}, $GLASS_NAVIGATION_BAR_DESCRIPTOR->$getter()F")
        addInstructions(index + 1, "move-result v$register")
    }
    return indices.size
}

/** Routes the stock tint alphas of the glass styles through the extension. */
private fun MutableMethod.scaleTintAlphaLiterals(): Int {
    val indices =
        instructions.withIndex().filter { (_, it) ->
            it.floatLiteralBitsOrNull()?.let { bits -> bits in STOCK_TINT_ALPHA_BITS } == true
        }
    indices.reversed().forEach { (index, instruction) ->
        val register = (instruction as OneRegisterInstruction).registerA
        addInstructions(
            index + 1,
            """
                ${invokeWithRegister(register, "$GLASS_NAVIGATION_BAR_DESCRIPTOR->scaleTintAlpha(F)F")}
                move-result v$register
            """,
        )
    }
    return indices.size
}

/**
 * RLX: routes the stock blur radius of the glass styles through the extension. The holder of the styles builds them
 * with a method of two colors, whose lambda gives the radius: the one 16dp of that lambda.
 */
private fun replaceBlur(stylesHolder: ClassDef) {
    fun Instruction.isHolderCall() = methodReferenceOrNull()?.let {
        it.definingClass == stylesHolder.type && it.returnType.startsWith(HAZE_GLASS_PACKAGE) &&
            it.parameterTypes.map(CharSequence::toString) == listOf("J", "J")
    } == true

    val factories = stylesHolder.methods.first { it.name == "<clinit>" }.code()
        .filter { it.isHolderCall() }
        .map { it.methodReferenceOrNull()!!.name }
        .toSet()
    val lambdas = stylesHolder.methods
        .filter { it.name in factories && it.returnType.startsWith(HAZE_GLASS_PACKAGE) }
        .flatMap { it.code() }
        .filter { it.opcode == Opcode.NEW_INSTANCE }
        .map { ((it as ReferenceInstruction).reference as TypeReference).type }
        .toSet()
    val radii = buildList {
        classDefForEach { classDef ->
            if (classDef.type !in lambdas) return@classDefForEach
            classDef.methods.forEach { method ->
                val code = method.code()
                code.forEachIndexed { index, instruction ->
                    if (instruction.floatLiteralBitsOrNull() == STOCK_BLUR_BITS &&
                        code.getOrNull(index + 1)?.methodReferenceOrNull()?.let {
                            it.name == "<init>" && it.definingClass.startsWith(COMPOSE_UNIT_PACKAGE)
                        } == true
                    ) {
                        add(Triple(classDef.type, method, index))
                    }
                }
            }
        }
    }
    val (type, method, index) = requireExactlyOne("Glass style blur radius", radii)
    mutableMethodOf(type, method).apply {
        val register = (instructions[index] as OneRegisterInstruction).registerA
        addInstructions(
            index + 1,
            """
                ${invokeWithRegister(register, "$GLASS_NAVIGATION_BAR_DESCRIPTOR->getBlur(F)F")}
                move-result v$register
            """,
        )
    }
}

/** Adds the extra distance to the bar's bottom padding (`max(4dp, navigation inset)`). */
private fun MutableMethod.adjustBottomPadding() {
    val maxIndex =
        instructions.withIndex().singleOrNull { (_, it) -> it.isMathMaxFloat() }?.index
            ?: throw PatchException("Glass bottom bar padding was not found")
    val moveResult = instructions[maxIndex + 1]
    if (moveResult.opcode != Opcode.MOVE_RESULT) {
        throw PatchException("Unexpected instruction after glass bottom bar padding: $moveResult")
    }
    val register = (moveResult as OneRegisterInstruction).registerA
    addInstructions(
        maxIndex + 2,
        """
            ${invokeWithRegister(register, "$GLASS_NAVIGATION_BAR_DESCRIPTOR->adjustBottomPadding(F)F")}
            move-result v$register
        """,
    )
}

/** Lets every return of the expansion-state getter report an expanded bar when Keep expanded is on. */
private fun MutableMethod.overrideExpandedState() {
    val returns = instructions.withIndex().filter { (_, it) -> it.opcode == Opcode.RETURN }
    if (returns.isEmpty()) throw PatchException("Glass bottom bar expansion state has no return")
    returns.reversed().forEach { (index, instruction) ->
        val register = (instruction as OneRegisterInstruction).registerA
        // A return is often a branch target: keep the branch landing on the override.
        addInstructionsAtControlFlowLabel(
            index,
            """
                ${invokeWithRegister(register, "$GLASS_NAVIGATION_BAR_DESCRIPTOR->isExpanded(Z)Z")}
                move-result v$register
            """.trimIndent(),
        )
    }
}

/**
 * The method of the bar's bottom padding (`max(4dp, navigation inset)`): the glass bottom bar composable itself,
 * or, from X 12.50, a helper of the glass classes that it calls (X uses the helper elsewhere too, so that what is
 * placed above the bar moves up with it).
 */
private fun bottomPaddingMethod(
    glassClasses: List<ClassDef>,
    barClass: ClassDef,
    barMethod: Method,
): Pair<ClassDef, Method> {
    if (barMethod.code().count { it.isMathMaxFloat() } == 1) return barClass to barMethod
    return barMethod
        .code()
        .filter { it.opcode == Opcode.INVOKE_STATIC }
        .mapNotNull { it.methodReferenceOrNull() }
        .filter { it.definingClass.startsWith(GLASS_PACKAGE) && it.returnType == "F" }
        .firstNotNullOfOrNull { reference ->
            val classDef = glassClasses.firstOrNull { it.type == reference.definingClass } ?: return@firstNotNullOfOrNull null
            classDef.methods
                .firstOrNull { method ->
                    method.name == reference.name &&
                        method.returnType == "F" &&
                        method.parameterTypes.map(CharSequence::toString) ==
                        reference.parameterTypes.map(CharSequence::toString) &&
                        method.code().count { it.isMathMaxFloat() } == 1
                }?.let { classDef to it }
        } ?: throw PatchException("Glass bottom bar padding was not found")
}

/** The glass bottom bar composable: it animates the bar expansion under a fixed label. */
private fun ClassDef.expansionMethodOrNull(): Method? =
    methods.firstOrNull { method -> method.code().any { it.isString(EXPANSION_ANIMATION_LABEL) } }

/** RLX: the glass bottom bar composable of X 12.53, which has no animation label. */
private fun ClassDef.barMethodOrNull(): Method? =
    methods.firstOrNull { method -> method.code().any { it.isString(BAR_MANUFACTURER_STRING) } }

/**
 * The no-argument boolean getter whose result targets the expansion animation. RLX: from X 12.53 it is the first
 * such getter of the composable, read where the expansion animation is created.
 */
private fun Method.expansionStateGetter(): MethodReference {
    val code = code()
    val labelIndex = code.indexOfFirst { it.isString(EXPANSION_ANIMATION_LABEL) }
    val getters =
        (if (labelIndex >= 0) code.subList(0, labelIndex) else code)
            .mapNotNull { it.methodReferenceOrNull()?.takeIf { _ -> it.opcode == Opcode.INVOKE_VIRTUAL } }
            .filter {
                it.definingClass.startsWith(GLASS_PACKAGE) && it.parameterTypes.isEmpty() && it.returnType == "Z"
            }
    return (if (labelIndex >= 0) getters.lastOrNull() else getters.firstOrNull())
        ?: throw PatchException("Glass bottom bar expansion state was not found")
}

/** The glass styles holder: its static initializer builds the Haze glass styles. */
private fun ClassDef.isGlassStylesHolder(): Boolean =
    methods.firstOrNull { it.name == "<clinit>" }?.code()?.count { instruction ->
        instruction.opcode == Opcode.SPUT_OBJECT &&
            ((instruction as ReferenceInstruction).reference as FieldReference).type.startsWith(HAZE_GLASS_PACKAGE)
    }?.let { it >= 4 } == true

@Suppress("unused")
val newXGlassNavigationBarPatch =
    patch(
        default = true, // RLX: selected by default (Piko: false)
        name = "NewX: Glass navigation bar",
        description = "Adds an option to use the translucent, blurred glass bottom navigation bar.",
    ) {
        unsupportedOnMount() // RLX: default (Piko: default = false)
        compatibleWith(COMPATIBILITY_NEW_X)
        category("NewX patches")
        dependsOn(newXExtensionPatch, featureFlagPatch) // RLX: featureFlagPatch for the quality switches

        // RLX: in Appearance -> Glass effect with the settings of its look (Piko: two switches in Navigation).
        glassSection("navigation", "piko_newx_rlx_glass_navigation_title", order = 100) {
            toggle(
                id = "newx.navigation.glass_navigation_bar",
                strings = settingStrings("piko_newx_glass_navigation_bar_title", summary = "piko_newx_glass_navigation_bar_summary"),
                order = 120,
                defaultValue = true,
                rebootApp = true,
            )
            toggle(
                id = "newx.navigation.glass_navigation_bar_keep_expanded",
                strings = settingStrings("piko_newx_glass_navigation_bar_keep_expanded_title", summary = "piko_newx_glass_navigation_bar_keep_expanded_summary"),
                order = 130,
                defaultValue = true,
                rebootApp = true,
            )
            glassSlider(
                id = "newx.navigation.glass_navigation_bar_blur",
                title = "piko_newx_rlx_glass_blur_title",
                order = 140,
                defaultValue = 16,
                range = "NavigationBlur",
                rebootApp = true,
            )
            glassSlider(
                id = "newx.navigation.glass_navigation_bar_tint",
                title = "piko_newx_rlx_glass_tint_title",
                order = 150,
                defaultValue = 25,
                range = "NavigationTint",
                rebootApp = true,
            )
            glassSlider(
                id = "newx.navigation.glass_navigation_bar_height",
                title = "piko_newx_rlx_glass_navigation_height_title",
                order = 160,
                defaultValue = 50,
                range = "NavigationHeight",
                rebootApp = true,
            )
            glassSlider(
                id = "newx.navigation.glass_navigation_bar_gap",
                title = "piko_newx_rlx_glass_navigation_gap_title",
                order = 170,
                defaultValue = 8,
                range = "NavigationGap",
                rebootApp = true,
            )
        }

        execute {
            requireExactlyOne(
                "NewX glass bottom navigation feature switch read",
                GlassBottomNavFeatureSwitchFingerprint.scopedMatchAll(),
            ).method.overrideFeatureSwitch()

            val glassClasses = buildList { classDefForEach { if (it.type.startsWith(GLASS_PACKAGE)) add(it) } }
            if (glassClasses.isEmpty()) throw PatchException("NewX glass UI classes were not found")

            // Compact bar: its minimum height, measure policy and collapse offset all use the stock 62dp.
            var heightLiterals = 0
            glassClasses.forEach { classDef ->
                classDef.methods
                    .filter { method -> method.code().any { it.floatLiteralBitsOrNull() == STOCK_HEIGHT_BITS } }
                    .forEach { method ->
                        heightLiterals += mutableMethodOf(classDef.type, method).replaceHeightLiterals()
                    }
            }
            // RLX: from X 12.53 the height is a static field, read instead of the literal.
            val heightFields = glassClasses.flatMap { classDef ->
                classDef.staticFields
                    .filter { field ->
                        field.type == "F" &&
                            (field.initialValue as? FloatEncodedValue)?.value?.let {
                                java.lang.Float.floatToRawIntBits(it) == STOCK_HEIGHT_BITS
                            } == true
                    }
                    .map { "${classDef.type}->${it.name}" }
            }.toSet()
            if (heightFields.isNotEmpty()) {
                glassClasses.forEach { classDef ->
                    classDef.methods
                        .filter { method ->
                            method.code().any { instruction ->
                                instruction.opcode == Opcode.SGET &&
                                    ((instruction as ReferenceInstruction).reference as FieldReference).let {
                                        "${it.definingClass}->${it.name}" in heightFields
                                    }
                            }
                        }
                        .forEach { method ->
                            heightLiterals += mutableMethodOf(classDef.type, method).replaceHeightFieldReads(heightFields)
                        }
                }
            }
            if (heightLiterals == 0) throw PatchException("Glass bottom bar height was not found")

            // RLX: the collapsed height of X 12.53 shrinks with the expanded height, so the bar never grows when it
            // collapses.
            val heightClasses = heightFields.map { it.substringBefore("->") }.toSet()
            val collapsedFields = glassClasses.filter { it.type in heightClasses }.flatMap { classDef ->
                classDef.staticFields
                    .filter { field ->
                        field.type == "F" &&
                            (field.initialValue as? FloatEncodedValue)?.value?.let {
                                java.lang.Float.floatToRawIntBits(it) == STOCK_COLLAPSED_HEIGHT_BITS
                            } == true
                    }
                    .map { "${classDef.type}->${it.name}" }
            }.toSet()
            if (collapsedFields.isNotEmpty()) {
                glassClasses.forEach { classDef ->
                    classDef.methods
                        .filter { method ->
                            method.code().any { instruction ->
                                instruction.opcode == Opcode.SGET &&
                                    ((instruction as ReferenceInstruction).reference as FieldReference).let {
                                        "${it.definingClass}->${it.name}" in collapsedFields
                                    }
                            }
                        }
                        .forEach { method ->
                            mutableMethodOf(classDef.type, method)
                                .replaceHeightFieldReads(collapsedFields, "getCollapsedHeight")
                        }
                }
            }

            // RLX: X 12.53 also has both heights as literals in the layout of the tab indicator, a lambda that the
            // compiler moved out of the glass classes. Left there, the bar keeps 62dp around a 50dp indicator.
            if (collapsedFields.isNotEmpty()) {
                val pairs = buildList {
                    classDefForEach { classDef ->
                        if (classDef.type.startsWith(GLASS_PACKAGE)) return@classDefForEach
                        classDef.methods.forEach { method ->
                            val code = method.code()
                            if (code.any { it.floatLiteralBitsOrNull() == STOCK_HEIGHT_BITS } &&
                                code.any { it.floatLiteralBitsOrNull() == STOCK_COLLAPSED_HEIGHT_BITS } &&
                                code.any { it.isIntLerp() }
                            ) {
                                add(classDef.type to method)
                            }
                        }
                    }
                }
                pairs.forEach { (type, method) ->
                    mutableMethodOf(type, method).apply {
                        replaceHeightLiterals()
                        replaceHeightLiterals(STOCK_COLLAPSED_HEIGHT_BITS, "getCollapsedHeight")
                    }
                }
                java.util.logging.Logger.getLogger("NewX: Glass navigation bar")
                    .info("Glass bottom bar height literals outside the glass classes: ${pairs.size}")
            }

            // RLX: full quality glass, see GLASS_QUALITY_FEATURE_SWITCHES.
            GLASS_QUALITY_FEATURE_SWITCHES.forEach { setNewXFeatureFlag(it, enabled = false) }

            // Bottom offset and scroll collapse: both live in the glass bottom bar composable.
            // RLX: X 12.53 no longer labels the expansion animation; there the composable is found by its string.
            val bar =
                glassClasses.firstNotNullOfOrNull { classDef ->
                    classDef.expansionMethodOrNull()?.let { classDef to it }
                } ?: glassClasses.firstNotNullOfOrNull { classDef ->
                    classDef.barMethodOrNull()?.let { classDef to it }
                }
            if (bar == null) {
                java.util.logging.Logger.getLogger("NewX: Glass navigation bar").warning(
                    "Glass bottom bar composable was not found: bottom offset and Keep expanded are not applied",
                )
            } else {
                val (barClass, barMethod) = bar
                val expansionGetter = barMethod.expansionStateGetter()
                val (paddingClass, paddingMethod) = bottomPaddingMethod(glassClasses, barClass, barMethod)
                mutableMethodOf(paddingClass.type, paddingMethod).adjustBottomPadding()

                val stateClass =
                    glassClasses.firstOrNull { it.type == expansionGetter.definingClass }
                        ?: throw PatchException("Glass bottom bar state class was not found")
                val stateGetter =
                    stateClass.methods.first {
                        it.name == expansionGetter.name && it.parameterTypes.isEmpty() && it.returnType == "Z"
                    }
                mutableMethodOf(stateClass.type, stateGetter).overrideExpandedState()
            }

            // Lighter glass: tint alphas of the glass styles.
            val stylesHolder = glassClasses.singleOrNull { it.isGlassStylesHolder() }
                ?: throw PatchException("Glass styles holder was not found")
            val clinit = stylesHolder.methods.first { it.name == "<clinit>" }
            if (mutableMethodOf(stylesHolder.type, clinit).scaleTintAlphaLiterals() == 0) {
                throw PatchException("Glass style tint alphas were not found")
            }
            replaceBlur(stylesHolder) // RLX
        }
    }
