/*
 * Copyright 2025 Morphe.
 * https://github.com/MorpheApp/morphe-patches-library
 *
 * Original code hard forked from:
 * https://github.com/ReVanced/revanced-patches/commit/724e6d61b2ecd868c1a9a37d465a688e83a74799
 *
 * File-Specific License Notice (GPLv3 Section 7 Terms)
 *
 * This file is part of the Morphe project and is licensed under
 * the GNU General Public License version 3 (GPLv3), with the Additional
 * Terms under Section 7 described in the LICENSE file.
 *
 * https://www.gnu.org/licenses/gpl-3.0.html
 *
 * Section 7b: Notice Preservation
 * -------------------------------
 * This entire comment block must be preserved in all copies,
 * distributions, and derivative works of this file, in both
 * original and modified source forms.
 *
 * Portions of this software are provided "AS IS" by the Morphe software project.
 * Any express or implied warranties, including the implied warranties of
 * merchantability and fitness for a particular purpose, are disclaimed.
 */

package app.rlx.patches.piko

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.returnEarly
import app.morphe.patches.all.misc.extension.ExtensionHook
import app.morphe.patches.all.misc.extension.SHARED_UTILS_EXTENSION_CLASS
import com.android.tools.smali.dexlib2.AccessFlags
import java.net.URLDecoder
import java.util.jar.JarFile

/**
 * `sharedExtensionPatch` of the Morphe patches library for the apps of Piko, without the extension `shared`.
 *
 * The library always adds `extensions/shared.mpe` first, which in Piko is Piko's own shared extension. In RLX it is
 * Morphe's, with a newer Morphe extensions library than the one Piko's extensions are built with (`piko-shared.mpe`),
 * and its classes would win over the same classes of `piko-shared.mpe`: methods Piko calls would be missing in the app.
 *
 * @param extensionNames The extensions to add, with the shared extension of Piko among them.
 * @param hooks The hooks that give the application context to the extension.
 */
fun sharedExtensionPatch(
    extensionNames: List<String>,
    vararg hooks: ExtensionHook,
) = patch(default = false) {
    extensionNames.forEach { extendWith("extensions/$it.mpe") }

    execute {
        // Verify the extension class exists.
        classDefBy(SHARED_UTILS_EXTENSION_CLASS)
    }

    finalize {
        // In finalize, so the context is hooked before any other patches.
        hooks.forEach { hook -> hook(SHARED_UTILS_EXTENSION_CLASS) }

        PatchesReleaseVersionFingerprint.method.returnEarly(patchesVersion())
    }
}

private object PatchesReleaseVersionFingerprint : Fingerprint(
    definingClass = SHARED_UTILS_EXTENSION_CLASS,
    name = "getPatchesReleaseVersion",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC),
    returnType = "Ljava/lang/String;",
    parameters = listOf(),
)

/** The version in the manifest of the patches file this class is in. */
private fun patchesVersion(): String {
    val classFile = PatchesReleaseVersionFingerprint::class.java
    val url = classFile.classLoader?.getResource(classFile.name.replace('.', '/') + ".class")?.toString()
    check(url != null && url.startsWith("jar:file:")) { "Not running from inside a patches file." }
    val path = URLDecoder.decode(url.substring("jar:file:".length, url.lastIndexOf('!')), "UTF-8")

    return JarFile(path).use { it.manifest.mainAttributes.getValue("Version") ?: "Unknown" }
}
