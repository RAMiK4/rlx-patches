/*
 * Copyright 2026 Morphe.
 * https://github.com/MorpheApp/morphe-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.morphe.patches.music.layout.subscriptions

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.morphe.patches.music.misc.androidauto.PhoneBrowseRequestCallsFingerprint
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

/**
 * Identifies the browse id field in the diagnostic string of the browse request.
 * The request is the one [PhoneBrowseRequestCallsFingerprint] creates.
 */
internal object BrowseRequestIdFingerprint : Fingerprint(
    definingClass = { PhoneBrowseRequestCallsFingerprint.instructionMatches.first().methodReference.returnType },
    returnType = "Ljava/lang/String;",
    parameters = emptyList(),
    filters = listOf(
        string("browseId"),
        fieldAccess(
            opcode = Opcode.IGET_OBJECT,
            type = "Ljava/lang/String;",
            location = MatchAfterWithin(2)
        ),
        string("continuation")
    )
)

/**
 * Sends a request for other rows of an open page. The parameters are the request,
 * the reader of the rows ([ContinuationRowsReaderFingerprint]) and the callback.
 */
internal object ContinuationRequestFingerprint : Fingerprint(
    definingClass = {
        PhoneBrowseRequestCallsFingerprint.instructionMatches.first().methodReference.definingClass
    },
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("L", "L", "L"),
    filters = listOf(
        // The request.
        opcode(Opcode.CHECK_CAST),
        // Wraps the callback.
        opcode(Opcode.NEW_INSTANCE)
    )
)

/** Reads the rows of the response, and adds them to the response. */
internal object ContinuationRowsReaderFingerprint : Fingerprint(
    definingClass = { ContinuationRequestFingerprint.originalMethod.parameterTypes[1].toString() },
    isStatic = false,
    returnType = "V",
    parameters = listOf("Ljava/lang/Object;")
)

/** Hands the response to the callback of the request. */
internal object ContinuationCallbackFingerprint : Fingerprint(
    definingClass = {
        ContinuationRequestFingerprint.instructionMatches.last().instruction
            .getReference<TypeReference>()!!.type
    },
    returnType = "V",
    parameters = listOf("Ljava/lang/Object;"),
    filters = listOf(
        methodCall(
            opcode = Opcode.INVOKE_INTERFACE,
            parameters = listOf("Ljava/lang/Object;"),
            returnType = "V"
        )
    )
)
