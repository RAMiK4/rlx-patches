// RLX: X patches of Piko (crimera/piko), the patches of the new X app (NewX) only, imported by
// rlx/scripts/import_source.py (rlx/sources.lock). This build file is RLX's: the upstream build files
// are not imported.

plugins {
    kotlin("jvm")
    // Fails the build if patch code uses JDK APIs that do not exist on Android.
    alias(libs.plugins.animalsniffer)
}

apply(from = rootProject.file("rlx/apps.gradle.kts"))

dependencies {
    "implementation"(project(":apps:piko-common"))
}

// Patches left out of RLX. Their files stay as imported, so syncs with Piko never conflict.
the<SourceSetContainer>().named("main") {
    (extensions.getByName("kotlin") as SourceDirectorySet).exclude(
        // Twitter name and logo.
        "app/crimera/patches/newx/misc/bringbacktwitter/**", // NewX: Restore Twitter branding
    )
}
tasks.named<ProcessResources>("processResources") {
    exclude("newx/bringbacktwitter/**") // Only for the patch left out above.
}
