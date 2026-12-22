// RLX: Instagram patches of Piko (crimera/piko), imported by rlx/scripts/import_source.py
// (rlx/sources.lock). This build file is RLX's: the upstream build files are not imported.

plugins {
    kotlin("jvm")
    // Fails the build if patch code uses JDK APIs that do not exist on Android.
    alias(libs.plugins.animalsniffer)
}

apply(from = rootProject.file("rlx/apps.gradle.kts"))

dependencies {
    "implementation"(project(":apps:piko-common"))
}

// The recommended flags of each supported Instagram version (Recommended flags patch), from Piko's mappings
// (the piko-mappings source of rlx/sources.lock), bundled where the patch reads them, as Piko bundles them.
tasks.named<ProcessResources>("processResources") {
    from(rootProject.file("docs/mappings/recommended_flags")) {
        include("*.json")
        into("instagram/recommended_flags")
    }
}
