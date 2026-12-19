// Plugins are declared here once (not applied) so every module shares one version.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
}

// Optional, machine-local: put build outputs outside the checkout.
// Needed when the checkout is on exFAT, where macOS writes "._*" metadata files
// into build/ that break Android resource processing. Set it in your
// user-level ~/.gradle/gradle.properties, never in this repo:
//   invoiceTracker.buildRoot=/absolute/path/on/an/APFS/disk
providers.gradleProperty("invoiceTracker.buildRoot").orNull?.let { buildRoot ->
    allprojects {
        layout.buildDirectory.set(file("$buildRoot/${project.name}"))
    }
}
