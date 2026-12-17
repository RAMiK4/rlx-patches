/*
 * Copyright 2026 RLX Patches.
 * https://github.com/RAMiK4/rlx-patches
 *
 * See the included NOTICE file for GPLv3 Section 7 terms that apply to this code.
 */

package app.rlx.patches

import app.morphe.patcher.patch.PatchLoader
import app.morphe.patcher.patch.mostCommonCompatibleVersions
import java.io.File

/**
 * Writes the app version to patch for each app of a patches file, one line per app:
 * `<package> <version>`. It is the version most patches selected by default are compatible with, counted
 * as Morphe counts them for the recommended version; on a tie, the newest one. Apps without version
 * targets are left out.
 *
 * Usage: RlxRecommendedVersionsKt <patches.mpp> <output.txt>
 */
fun main(arguments: Array<String>) {
    require(arguments.size == 2) { "Usage: RlxRecommendedVersionsKt <patches.mpp> <output.txt>" }
    val bundle = File(arguments[0]).canonicalFile
    require(bundle.isFile) { "Patches file does not exist: $bundle" }

    val patches = PatchLoader.Jar(setOf(bundle)).toSet()
    val lines = patches.mostCommonCompatibleVersions(countUnusedPatches = false).toSortedMap()
        .mapNotNull { (packageName, versions) ->
            val most = versions.values.maxOrNull() ?: return@mapNotNull null
            val version = versions.filterValues { it == most }.keys.maxWithOrNull(VersionComparator)
            "$packageName $version"
        }
    File(arguments[1]).apply { parentFile.mkdirs() }.writeText(lines.joinToString("\n", postfix = "\n"))
    lines.forEach(::println)
}

/** Compares versions such as 21.35.448, 12.47.0-prod.01 and 456.0.0.53.78 by their numbers. */
private object VersionComparator : Comparator<String> {
    private fun numbers(version: String) = Regex("\\d+").findAll(version).map { it.value.toLong() }.toList()

    override fun compare(a: String, b: String): Int {
        val (x, y) = numbers(a) to numbers(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val result = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (result != 0) return result
        }
        return 0
    }
}
