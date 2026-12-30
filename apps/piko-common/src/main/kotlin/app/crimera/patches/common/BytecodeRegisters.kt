/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.crimera.patches.common

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private fun CharSequence.registerWidth(): Int = if (this == "J" || this == "D") 2 else 1

private fun MutableMethod.declaredParameterWidth(): Int =
    parameterTypes.sumOf { type -> type.registerWidth() }

fun parameterRegisterStart(method: MutableMethod): Int {
    val implementation =
        method.implementation
            ?: throw PatchException("${method.definingClass}->${method.name} has no implementation")
    val receiverWidth = if (AccessFlags.STATIC.isSet(method.accessFlags)) 0 else 1
    val start = implementation.registerCount - method.declaredParameterWidth() - receiverWidth
    if (start < 0) {
        throw PatchException(
            "Invalid register count for ${method.definingClass}->${method.name}",
        )
    }
    return start
}

fun declaredParameterRegister(
    method: MutableMethod,
    parameterIndex: Int,
): Int {
    if (parameterIndex !in method.parameterTypes.indices) {
        throw PatchException(
            "Invalid parameter index $parameterIndex for ${method.definingClass}->${method.name}",
        )
    }
    val receiverWidth = if (AccessFlags.STATIC.isSet(method.accessFlags)) 0 else 1
    return parameterRegisterStart(method) + receiverWidth +
        method.parameterTypes.take(parameterIndex).sumOf { type -> type.registerWidth() }
}

/**
 * Returns the register carrying argument [parameterIndex] of an invoke instruction targeting
 * [reference], accounting for the implicit receiver word on non-static invokes and wide (`J`/`D`)
 * register pairs.
 */
fun Instruction.callArgumentRegister(
    reference: MethodReference,
    parameterIndex: Int,
): Int? {
    if (parameterIndex !in reference.parameterTypes.indices) return null
    val registers = registersUsed
    var word = if (opcode == Opcode.INVOKE_STATIC || opcode == Opcode.INVOKE_STATIC_RANGE) 0 else 1
    reference.parameterTypes.take(parameterIndex).forEach { parameter ->
        word += parameter.registerWidth()
    }
    return registers.getOrNull(word)
}

/**
 * Returns the argument registers for every parameter of [reference] whose descriptor equals
 * [typeDescriptor], independent of parameter position or arity. Prefer this over positional
 * `parameterTypes.firstOrNull()` / `registersUsed.firstOrNull()` lookups that break under R8
 * parameter reordering.
 */
fun Instruction.argumentRegistersByType(
    reference: MethodReference,
    typeDescriptor: String,
): List<Int> =
    reference.parameterTypes.indices.mapNotNull { index ->
        if (reference.parameterTypes[index].toString() != typeDescriptor) return@mapNotNull null
        callArgumentRegister(reference, index)
    }
