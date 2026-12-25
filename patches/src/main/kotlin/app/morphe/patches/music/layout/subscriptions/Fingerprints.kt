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
import app.morphe.patcher.string
import app.morphe.patches.music.misc.androidauto.PhoneBrowseRequestCallsFingerprint
import com.android.tools.smali.dexlib2.Opcode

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
