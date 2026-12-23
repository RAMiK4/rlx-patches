// RLX: checks that the imported sources (rlx/sources.lock) build with the Morphe patcher and patches
// library of RLX (gradle/libs.versions.toml). Applied from rlx/patches.gradle.kts; the patches of
// the sources and the patches project are only compiled after the check passed.
//
// A patches file is built with one patcher, so a source written for another one may not compile, or
// may compile and fail while patching. Rules:
// - app sources (their patches are bundled): the same major and minor version as RLX,
// - libraries (built by RLX for an app source): the same major version, not newer than RLX.
// - data (files an app source reads, such as Piko's mappings): not checked.
// A source that upstream still builds with older versions passes if its "testedWith" in the lock (the versions RLX
// built it with and patched the apps with, in the Apps check) meets the same rule.
// -PrlxSkipSourcesCheck=true skips the check, for trying out a new patcher version.

import groovy.json.JsonSlurper

val sourcesCatalog = the<VersionCatalogsExtension>().named("libs")
val rlxVersions = mapOf(
    "morphePatcher" to sourcesCatalog.findVersion("morphe-patcher").get().requiredVersion,
    "morphePatchesLibrary" to sourcesCatalog.findVersion("morphe-patches-library").get().requiredVersion,
)
val skipSourcesCheck = providers.gradleProperty("rlxSkipSourcesCheck").map(String::toBoolean).getOrElse(false)

val rlxSourcesCheck = tasks.register("rlxSourcesCheck") {
    description = "Checks the Morphe versions of the imported sources against the versions RLX builds with"
    group = "verification"

    val lockFile = rootProject.file("rlx/sources.lock")
    val skip = skipSourcesCheck
    inputs.file(lockFile)
    inputs.property("rlxVersions", rlxVersions)
    inputs.property("skip", skip)

    doLast {
        fun parts(version: String) = version.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        fun compare(a: List<Int>, b: List<Int>) =
            (0 until maxOf(a.size, b.size)).map { a.getOrElse(it) { 0 }.compareTo(b.getOrElse(it) { 0 }) }
                .firstOrNull { it != 0 } ?: 0

        @Suppress("UNCHECKED_CAST")
        val sources = (JsonSlurper().parse(lockFile) as Map<String, Any>)["sources"] as Map<String, Map<String, Any?>>
        val problems = mutableListOf<String>()
        sources.forEach { (name, source) ->
            val kind = source["kind"] as String
            // Data (Piko's mappings) is not built.
            if (kind == "data") return@forEach
            @Suppress("UNCHECKED_CAST")
            val tested = source["testedWith"] as Map<String, Any?>? ?: emptyMap()
            rlxVersions.forEach { (key, rlxVersion) ->
                val version = source[key] as String? ?: return@forEach
                fun compatible(version: String): Boolean {
                    val (sourceParts, rlxParts) = parts(version) to parts(rlxVersion)
                    return when (kind) {
                        "app" -> sourceParts.take(2) == rlxParts.take(2)
                        else -> sourceParts.first() == rlxParts.first() && compare(sourceParts, rlxParts) <= 0
                    }
                }
                if (!compatible(version) && (tested[key] as String?)?.let(::compatible) != true) {
                    problems += "$name ${source["version"]} ($kind) is built with $key $version, RLX with $rlxVersion"
                }
            }
        }
        if (problems.isEmpty()) {
            logger.lifecycle("Imported sources match Morphe ${rlxVersions.values.joinToString(" / ")}")
        } else {
            val message = "The imported sources do not match the Morphe versions of RLX:\n" +
                problems.joinToString("\n") { "  - $it" } +
                "\nSync the source (rlx/scripts/import_source.py) or update Morphe first, or record the versions RLX " +
                "tested the source with (testedWith in the lock), see rlx/README.md."
            if (skip) logger.warn("$message\nIgnored (-PrlxSkipSourcesCheck=true).") else throw GradleException(message)
        }
    }
}

// Before the patches of the sources and the patches project are compiled.
rootProject.allprojects {
    if (path == ":patches" || path.startsWith(":apps:")) {
        tasks.matching { it.name == "compileKotlin" }.configureEach { dependsOn(rlxSourcesCheck) }
    }
}
