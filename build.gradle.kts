// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    id("com.android.application") version "9.5.3" apply false
    id("com.android.kotlin.multiplatform.library") version "9.5.3" apply false
    id("org.jetbrains.kotlin.multiplatform") version "2.4.21" apply false
    id("org.jetbrains.kotlin.jvm") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.21" apply false
    id("org.jetbrains.compose") version "1.13.0" apply false
}

/*
 * Compose compiler reports, for finding unstable parameters and composables
 * that cannot skip. Off by default — they slow the compile and are only read by
 * hand — and switched on for one build with
 *
 *   ./gradlew :app:compileDevReleaseKotlin -Pchordplay.composeReports=true
 *
 * which writes `<module>/build/compose_compiler/` (the `*-composables.txt`,
 * `*-classes.txt` and `*-module.json` metrics).
 */
subprojects {
    plugins.withId("org.jetbrains.kotlin.plugin.compose") {
        extensions.configure<org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension> {
            // See the file for which types it declares stable and why.
            stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("compose_stability.conf"))
            if (providers.gradleProperty("chordplay.composeReports").orNull == "true") {
                reportsDestination.set(layout.buildDirectory.dir("compose_compiler"))
                metricsDestination.set(layout.buildDirectory.dir("compose_compiler"))
            }
        }
    }
}
