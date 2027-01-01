package app.crimera.patches.common.semantic

import app.crimera.patches.common.requireExactlyOne
import app.morphe.patcher.Match
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

/**
 * Resolves the model field whose value directly follows [label] in the text a `toString()` builds.
 *
 * R8 outlines any run of `append` calls into shared static helpers, so the label and its value may
 * be appended on different sides of a call. Helpers are followed in call order. A call that touches
 * the text but cannot be followed counts as unknown text: a label in front of it fails instead of
 * resolving to a later field.
 */
fun Method.fieldForToStringLabel(label: String): FieldReference =
    fieldForToStringLabelOrNull(label)
        ?: throw PatchException("model label '$label' was not found in $this")

fun Match.fieldForToStringLabel(label: String): FieldReference =
    originalMethod.fieldForToStringLabel(label)

/** Like [fieldForToStringLabel], but null when the text has no such [label]. */
fun Method.fieldForToStringLabelOrNull(label: String): FieldReference? =
    ToStringWalk(this, label, ::classDefByOrNull).fieldAfter("label '$label'") { it == label }

/** Resolves a field by its Kotlin name, whether it is the first (`Model(name=`) or a later one (`, name=`). */
fun Method.fieldForToStringName(fieldName: String): FieldReference =
    fieldForToStringNameOrNull(fieldName)
        ?: throw PatchException("model field '$fieldName' was not found in $this")

/** Like [fieldForToStringName], but null when the text does not name the field. */
fun Method.fieldForToStringNameOrNull(fieldName: String): FieldReference? =
    ToStringWalk(this, "$fieldName=", ::classDefByOrNull).fieldAfter("field '$fieldName'") {
        it == ", $fieldName=" || it.endsWith("($fieldName=")
    }

fun Match.fieldForBooleanToStringLabel(label: String): FieldReference =
    fieldForToStringLabel(label).also { field ->
        if (field.type != "Z") throw PatchException("model field after '$label' is not a boolean: $field")
    }

/**
 * Evaluates the string building of [root].
 *
 * @param target text every wanted label contains; a formatter without it is treated as opaque formatting
 * @param findClass looks up the classes that declare helpers
 */
internal class ToStringWalk(
    private val root: Method,
    private val target: String,
    private val findClass: (String) -> ClassDef?,
) {
    private sealed interface Piece {
        data class Text(val value: String) : Piece
        data class Field(val reference: FieldReference) : Piece
        data object Unknown : Piece
    }

    private sealed interface Value {
        data object This : Value
        data object Unknown : Value
        data class Text(val value: String) : Value
        data class Field(val reference: FieldReference) : Value
        class Builder : Value {
            val pieces = mutableListOf<Piece>()
        }
        class Built(val pieces: List<Piece>) : Value
    }

    private val builders = mutableListOf<Value.Builder>()

    fun fieldAfter(description: String, matches: (String) -> Boolean): FieldReference? {
        val body = root.implementation ?: throw PatchException("toString has no implementation: $root")
        val registers = arrayOfNulls<Value>(body.registerCount)
        registers[body.registerCount - 1] = Value.This
        val texts = when (val result = walk(root, registers, depth = 0)) {
            is Value.Built -> listOf(result.pieces)
            is Value.Builder -> listOf(result.pieces)
            // The result went through something unknown. Keep the texts apart: one does not continue another.
            else -> builders.map(Value.Builder::pieces)
        }
        val following = texts.flatMap { pieces ->
            pieces.mapIndexedNotNull { index, piece ->
                if (piece is Piece.Text && matches(piece.value)) pieces.getOrElse(index + 1) { Piece.Unknown } else null
            }
        }
        if (following.isEmpty()) return null
        val next = requireExactlyOne("toString $description in $root", following)
        return (next as? Piece.Field)?.reference
            ?: throw PatchException("toString $description in $root is not followed by a model field, but by $next")
    }

    private fun walk(method: Method, arguments: Array<Value?>, depth: Int): Value {
        val code = method.implementation!!.instructions.toList()
        if (!method.isStraightLine()) {
            throw PatchException("toString label proof requires a straight-line body: $method")
        }
        val registers = Array(arguments.size) { arguments[it] ?: Value.Unknown }
        var pending: Value = Value.Unknown
        var returned: Value = Value.Unknown

        for (instruction in code) {
            val opcode = instruction.opcode
            val result = pending
            pending = Value.Unknown
            when (opcode) {
                Opcode.CONST_STRING, Opcode.CONST_STRING_JUMBO ->
                    registers.write(instruction, Value.Text(instruction.getReference<StringReference>()!!.string))
                in FIELD_READS -> {
                    val read = instruction as TwoRegisterInstruction
                    val field = instruction.getReference<FieldReference>()!!
                    val ofModel = registers[read.registerB] === Value.This && field.definingClass == root.definingClass
                    registers.write(instruction, if (ofModel) Value.Field(field) else Value.Unknown)
                }
                in MOVES -> registers.write(instruction, registers[(instruction as TwoRegisterInstruction).registerB])
                Opcode.MOVE_RESULT, Opcode.MOVE_RESULT_OBJECT, Opcode.MOVE_RESULT_WIDE ->
                    registers.write(instruction, result)
                Opcode.NEW_INSTANCE -> {
                    val isBuilder = instruction.getReference<TypeReference>()!!.type == STRING_BUILDER
                    registers.write(instruction, if (isBuilder) Value.Builder().also(builders::add) else Value.Unknown)
                }
                // A cast keeps the value, although it counts as a register write.
                Opcode.CHECK_CAST -> Unit
                Opcode.RETURN_OBJECT -> returned = registers[(instruction as OneRegisterInstruction).registerA]
                else -> {
                    val call = instruction.getReference<MethodReference>()
                    if (call != null) pending = call(instruction, call, registers, depth)
                    else if (opcode.setsRegister()) registers.write(instruction, Value.Unknown)
                }
            }
        }
        return returned
    }

    private fun call(instruction: Instruction, call: MethodReference, registers: Array<Value>, depth: Int): Value {
        val used = instruction.registersUsed
        val static = instruction.opcode == Opcode.INVOKE_STATIC || instruction.opcode == Opcode.INVOKE_STATIC_RANGE
        val types = call.parameterTypes.map(CharSequence::toString)
        val arguments = ArrayList<Value>(types.size + 1)
        var word = 0
        if (!static) arguments += registers[used[word++]]
        types.forEach { type ->
            arguments += registers[used[word]]
            word += width(type)
        }

        return (if (static) callStatic(call, types, arguments, depth) else callInstance(call, types, arguments))
            ?: Value.Unknown.also {
                // The call may have appended anything to a builder it received.
                arguments.forEach { (it as? Value.Builder)?.pieces?.add(Piece.Unknown) }
            }
    }

    /** Returns null for a call with unknown effects. */
    private fun callInstance(call: MethodReference, types: List<String>, arguments: List<Value>): Value? {
        val receiver = arguments[0]
        return when {
            receiver is Value.Builder && call.definingClass == STRING_BUILDER -> when {
                call.name == "<init>" && (types.isEmpty() || types == listOf("I")) -> Value.Unknown
                call.name == "<init>" && types == listOf(STRING) -> {
                    receiver.pieces += piecesOf(arguments[1])
                    Value.Unknown
                }
                call.name == "append" && types.size == 1 -> receiver.also { it.pieces += piecesOf(arguments[1]) }
                call.name == "toString" -> Value.Built(receiver.pieces.toList())
                else -> null
            }
            call.definingClass == STRING && call.name == "concat" ->
                Value.Built(piecesOf(receiver) + piecesOf(arguments[1]))
            // Formatting a field still shows that field.
            call.name == "toString" && types.isEmpty() && receiver is Value.Field -> receiver
            else -> null
        }
    }

    /** Returns null for a call with unknown effects. */
    private fun callStatic(call: MethodReference, types: List<String>, arguments: List<Value>, depth: Int): Value? {
        if (call.definingClass in FORMATTERS) {
            return arguments.singleOrNull()?.takeIf { call.name == "valueOf" || call.name == "toString" }
        }
        if (call.returnType != STRING && call.returnType != STRING_BUILDER && arguments.none { it is Value.Builder }) {
            return null
        }
        val helper = findClass(call.definingClass)?.methods?.firstOrNull { method ->
            method.name == call.name && method.returnType == call.returnType &&
                method.parameterTypes.map(CharSequence::toString) == types
        } ?: return null
        val body = helper.implementation ?: return null
        if (!AccessFlags.STATIC.isSet(helper.accessFlags)) return null

        val buildsTarget = body.instructions.any {
            it.getReference<StringReference>()?.string?.contains(target) == true
        }
        if (!buildsTarget) {
            val formatted = (arguments.singleOrNull() as? Value.Field)?.takeIf { call.returnType == STRING }
            if (formatted != null) return formatted
            if (!helper.isStraightLine()) return null
        }
        if (depth == MAX_DEPTH) return null

        val registers = arrayOfNulls<Value>(body.registerCount)
        var register = body.registerCount - types.sumOf(::width)
        types.forEachIndexed { index, type ->
            registers[register] = arguments[index]
            register += width(type)
        }
        return walk(helper, registers, depth + 1)
    }

    private fun piecesOf(value: Value): List<Piece> = when (value) {
        is Value.Text -> listOf(Piece.Text(value.value))
        is Value.Field -> listOf(Piece.Field(value.reference))
        is Value.Built -> value.pieces
        is Value.Builder -> value.pieces.toList()
        Value.This, Value.Unknown -> listOf(Piece.Unknown)
    }

    private fun Array<Value>.write(instruction: Instruction, value: Value) {
        val register = (instruction as OneRegisterInstruction).registerA
        this[register] = value
        if (instruction.opcode.setsWideRegister()) this[register + 1] = Value.Unknown
    }

    private fun Method.isStraightLine(): Boolean = implementation!!.let { body ->
        body.tryBlocks.isEmpty() && body.instructions.none { it is OffsetInstruction }
    }

    private companion object {
        const val MAX_DEPTH = 4
        const val STRING = "Ljava/lang/String;"
        const val STRING_BUILDER = "Ljava/lang/StringBuilder;"

        /** Classes whose static `valueOf` and `toString` format their only argument. */
        val FORMATTERS = setOf(
            STRING, "Ljava/lang/Boolean;", "Ljava/lang/Byte;", "Ljava/lang/Short;", "Ljava/lang/Character;",
            "Ljava/lang/Integer;", "Ljava/lang/Long;", "Ljava/lang/Float;", "Ljava/lang/Double;",
            "Ljava/util/Arrays;", "Ljava/util/Objects;",
        )
        val FIELD_READS = setOf(
            Opcode.IGET, Opcode.IGET_WIDE, Opcode.IGET_OBJECT, Opcode.IGET_BOOLEAN,
            Opcode.IGET_BYTE, Opcode.IGET_CHAR, Opcode.IGET_SHORT,
        )
        val MOVES = setOf(
            Opcode.MOVE, Opcode.MOVE_FROM16, Opcode.MOVE_16,
            Opcode.MOVE_WIDE, Opcode.MOVE_WIDE_FROM16, Opcode.MOVE_WIDE_16,
            Opcode.MOVE_OBJECT, Opcode.MOVE_OBJECT_FROM16, Opcode.MOVE_OBJECT_16,
        )

        fun width(type: String): Int = if (type == "J" || type == "D") 2 else 1
    }
}
