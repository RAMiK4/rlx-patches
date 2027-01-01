package app.crimera.patches.common.semantic

import app.crimera.bytecode.Block
import app.crimera.bytecode.insertHook
import app.crimera.patches.common.requireAtMostOne
import app.crimera.patches.common.requireExactlyOne
import app.crimera.patches.common.scopedMatchAll
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.Match
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.p0Register
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val OBJECT_DESCRIPTOR = "Ljava/lang/Object;"

fun Fingerprint.requireSingle(target: String): Match {
    val matches = scopedMatchAll()
    return requireExactlyOne("$target", matches)
}

fun ClassDef.hasToStringString(literal: String): Boolean =
    methods.any { method ->
        method.name == "toString" &&
            method.parameterTypes.isEmpty() &&
            method.implementation?.instructions?.any { instruction ->
                instruction.getReference<StringReference>()?.string == literal
            } == true
    }

fun ClassDef.requireSingleInstanceField(
    type: String,
    semanticName: String,
): FieldReference {
    val matches = fields.filter { field ->
        field.type == type && !AccessFlags.STATIC.isSet(field.accessFlags)
    }
    return requireExactlyOne("$semanticName field of type $type in $this", matches)
}

fun MutableClass.requirePublicFields(fields: List<FieldReference>) {
    fields.forEach { field ->
        val definition = requireExactlyOne(
            "model field definition $field in $this",
            this.fields.filter { candidate -> candidate.toString() == field.toString() },
        )
        if (AccessFlags.PUBLIC.isSet(definition.accessFlags)) return@forEach
        throw PatchException(
            "generated bridge requires a public model field: $field in $this",
        )
    }
}

data class ModelFieldAccessor(
    val field: FieldReference,
    val getter: MethodReference?,
)

/**
 * Resolves release-specific model access at patch time.
 *
 * Models may expose fields through generated getters or public fields. Resolve the available
 * representation once so generated bridges can use the same model contract.
 */
fun MutableClass.resolveFieldAccessor(
    field: FieldReference,
    semanticName: String,
): ModelFieldAccessor {
    val suffix = field.name.replaceFirstChar { character -> character.uppercaseChar() }
    val getterNames =
        if (field.type == "Z") listOf(field.name, "is$suffix", "get$suffix").distinct()
        else listOf("get$suffix")
    val getterMatches = methods.filter { method ->
        !AccessFlags.STATIC.isSet(method.accessFlags) &&
            method.name in getterNames &&
            method.parameterTypes.isEmpty() &&
            method.returnType == field.type &&
            isTrivialFieldGetter(method, field)
    }
    // Prefer a generated getter when the model exposes one.
    val getter = requireAtMostOne("$semanticName getter for $field in $this", getterMatches)
    if (getter != null) {
        return ModelFieldAccessor(field, getter)
    }
    // Otherwise require the field to be public before emitting a direct read.
    val definition = requireAtMostOne(
        "$semanticName field definition $field in $this",
        fields.filter { candidate -> candidate.toString() == field.toString() },
    )
    if (definition != null && AccessFlags.PUBLIC.isSet(definition.accessFlags)) {
        return ModelFieldAccessor(field, null)
    }
    throw PatchException("$semanticName has neither a getter nor a public field: $field in $this")
}

private fun isTrivialFieldGetter(method: Method, field: FieldReference): Boolean {
    val impl = method.implementation ?: return false
    val ops = impl.instructions.filter { it.opcode != Opcode.NOP }
    if (ops.size != 2) return false
    val read = ops[0]
    val ret = ops[1]
    val expectedIget = when (field.type) {
        "Z" -> Opcode.IGET_BOOLEAN
        "J", "D" -> Opcode.IGET_WIDE
        "B" -> Opcode.IGET_BYTE
        "S" -> Opcode.IGET_SHORT
        "C" -> Opcode.IGET_CHAR
        "I", "F" -> Opcode.IGET
        else -> Opcode.IGET_OBJECT
    }
    val expectedReturn = when (field.type) {
        "J", "D" -> Opcode.RETURN_WIDE
        "Z", "B", "S", "C", "I", "F" -> Opcode.RETURN
        else -> Opcode.RETURN_OBJECT
    }
    if (read.opcode != expectedIget || ret.opcode != expectedReturn) return false
    if (read !is TwoRegisterInstruction || ret !is OneRegisterInstruction) return false
    val ref = read.getReference<FieldReference>() ?: return false
    return ref.definingClass == field.definingClass &&
        ref.name == field.name &&
        ref.type == field.type &&
        read.registerB == method.p0Register &&
        read.registerA == ret.registerA
}

fun MutableClass.requireGetter(
    field: FieldReference,
    semanticName: String,
): MethodReference = resolveFieldAccessor(field, semanticName).getter
    ?: throw PatchException("$semanticName has no getter: $field in $this")

/** The wide accessor bodies keep their result in `v0`, the lowest local the release stub reserves. */
private const val WIDE_RESULT_REGISTER = 0

/**
 * Emits the model read the replaced smali strings hard-coded: the generated getter when the model
 * exposes one, otherwise a direct field access.
 *
 * [ModelFieldAccessor.field]'s type picks both operands - `iget-object`/`iget-boolean`/`iget-wide`
 * and `move-result-object`/`move-result`/`move-result-wide` - so the read follows the resolved
 * release field instead of a spelling a caller could get wrong. [destination] defaults to
 * [receiver] because every replaced accessor read into the register it read from; only the wide
 * bodies used [WIDE_RESULT_REGISTER].
 */
fun Block.readModelAccessor(
    accessor: ModelFieldAccessor,
    receiver: Int,
    destination: Int = receiver,
) {
    val getter = accessor.getter
    if (getter == null) {
        iget(destination, receiver, accessor.field)
        return
    }
    invokeVirtual(getter, receiver)
    moveResult(destination, accessor.field.type)
}

fun MutableClass.patchObjectFieldGetter(
    name: String,
    ownerDescriptor: String,
    field: FieldReference,
    returnType: String = OBJECT_DESCRIPTOR,
) {
    val bridge = requireBridge(name, OBJECT_DESCRIPTOR, returnType)
    bridge.patchBridge {
        val receiver = bridge.p0Register
        checkCast(receiver, ownerDescriptor)
        iget(receiver, receiver, field)
        returnObject(receiver)
    }
}

fun MutableClass.patchObjectMethodGetter(
    name: String,
    ownerDescriptor: String,
    getter: MethodReference,
    returnType: String = OBJECT_DESCRIPTOR,
) {
    val bridge = requireBridge(name, OBJECT_DESCRIPTOR, returnType)
    bridge.patchBridge {
        val receiver = bridge.p0Register
        checkCast(receiver, ownerDescriptor)
        invokeVirtual(getter, receiver)
        moveResult(receiver, getter.returnType)
        returnObject(receiver)
    }
}

fun MutableClass.patchObjectAccessorGetter(
    name: String,
    ownerDescriptor: String,
    accessor: ModelFieldAccessor,
    returnType: String = OBJECT_DESCRIPTOR,
) {
    val bridge = requireBridge(name, OBJECT_DESCRIPTOR, returnType)
    bridge.patchBridge {
        val receiver = bridge.p0Register
        checkCast(receiver, ownerDescriptor)
        readModelAccessor(accessor, receiver)
        returnObject(receiver)
    }
}

fun MutableClass.patchBooleanFieldGetter(
    name: String,
    ownerDescriptor: String,
    field: FieldReference,
) {
    val bridge = requireBridge(name, OBJECT_DESCRIPTOR, "Z")
    bridge.patchBridge {
        val receiver = bridge.p0Register
        checkCast(receiver, ownerDescriptor)
        iget(receiver, receiver, field)
        returnValue(receiver)
    }
}

fun MutableClass.patchBooleanMethodGetter(
    name: String,
    ownerDescriptor: String,
    getter: MethodReference,
) {
    val bridge = requireBridge(name, OBJECT_DESCRIPTOR, "Z")
    bridge.patchBridge {
        val receiver = bridge.p0Register
        checkCast(receiver, ownerDescriptor)
        invokeVirtual(getter, receiver)
        moveResult(receiver, getter.returnType)
        returnValue(receiver)
    }
}

fun MutableClass.patchBooleanAccessorGetter(
    name: String,
    ownerDescriptor: String,
    accessor: ModelFieldAccessor,
) {
    val bridge = requireBridge(name, OBJECT_DESCRIPTOR, "Z")
    bridge.patchBridge {
        val receiver = bridge.p0Register
        checkCast(receiver, ownerDescriptor)
        readModelAccessor(accessor, receiver)
        returnValue(receiver)
    }
}

fun MutableClass.patchWideFieldGetter(
    name: String,
    ownerDescriptor: String,
    field: FieldReference,
) {
    val bridge = requireBridge(name, OBJECT_DESCRIPTOR, "J")
    bridge.patchBridge {
        val receiver = bridge.p0Register
        checkCast(receiver, ownerDescriptor)
        iget(WIDE_RESULT_REGISTER, receiver, field)
        returnWide(WIDE_RESULT_REGISTER)
    }
}

fun MutableClass.patchWideMethodGetter(
    name: String,
    ownerDescriptor: String,
    getter: MethodReference,
) {
    val bridge = requireBridge(name, OBJECT_DESCRIPTOR, "J")
    bridge.patchBridge {
        val receiver = bridge.p0Register
        checkCast(receiver, ownerDescriptor)
        invokeVirtual(getter, receiver)
        moveResult(WIDE_RESULT_REGISTER, getter.returnType)
        returnWide(WIDE_RESULT_REGISTER)
    }
}

fun MutableClass.patchWideAccessorGetter(
    name: String,
    ownerDescriptor: String,
    accessor: ModelFieldAccessor,
) {
    val bridge = requireBridge(name, OBJECT_DESCRIPTOR, "J")
    bridge.patchBridge {
        val receiver = bridge.p0Register
        checkCast(receiver, ownerDescriptor)
        readModelAccessor(accessor, receiver, WIDE_RESULT_REGISTER)
        returnWide(WIDE_RESULT_REGISTER)
    }
}

/**
 * Resolves the single bridge method the extension declares as `name(parameters)returnType`.
 *
 * The compiled extension fixes the stub's register layout, so a caller resolves the bridge first
 * and addresses its parameters through [MutableMethod.p0Register] - the absolute register the
 * release body's `p0` alias refers to.
 */
fun MutableClass.requireBridge(
    name: String,
    parameters: String,
    returnType: String,
): MutableMethod {
    val matches = methods.filter { method ->
        method.name == name &&
            method.parameterTypes.joinToString("") == parameters &&
            method.returnType == returnType
    }
    return requireExactlyOne("bridge $name($parameters)$returnType in $this", matches)
}

/**
 * Replaces the whole body of a resolved bridge stub.
 *
 * The block is inserted in front of the stub's first instruction, keeping the previous prepend
 * emission's semantics: the release body stays behind it as dead code and a branch to the method
 * head keeps skipping the bridge, because [insertHook] leaves the labels that sit on that first
 * instruction in place (`relocateBranchTargets = false`).
 */
fun MutableMethod.patchBridge(block: Block.() -> Unit) {
    insertHook(index = 0, relocateBranchTargets = false, block = block)
}

fun MethodReference.resolveCurrentMethod(label: String): Method {
    val owner = classDefByOrNull(definingClass)
        ?: throw PatchException("$label owner was not found: $definingClass")
    val matches = owner.methods.filter { method -> matches(method) }
    return requireExactlyOne("$label matching $this in $owner", matches)
}

fun MethodReference.resolveMutableMethodOwner(
    label: String,
): Pair<MutableClass, MutableMethod> {
    val owner = mutableClassDefBy(definingClass)
    val matches = owner.methods.filter { method -> matches(method) }
    return owner to requireExactlyOne("$label matching $this in $owner", matches)
}

private fun MethodReference.matches(method: Method): Boolean =
    method.name == name &&
        method.returnType == returnType &&
        method.parameterTypes.map(CharSequence::toString) == parameterTypes.map(CharSequence::toString)
