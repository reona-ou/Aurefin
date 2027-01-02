import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.targets.jvm.KotlinJvmTarget
import org.jetbrains.kotlin.compose.compiler.gradle.ComposeCompilerGradlePluginExtension

plugins {
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.compose.multiplatform) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.sqldelight) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
}

val aurefinVersion = providers.gradleProperty("aurefinVersion").orElse("0.4.3")

val enableComposeReports = providers.gradleProperty("composeCompilerReports")
    .map { it.equals("true", ignoreCase = true) }
    .orElse(false)

subprojects {
    group = "dev.aurefin"
    version = aurefinVersion.get()

    plugins.withId("org.jetbrains.kotlin.jvm") {
        val safeModuleName = "aurefin_" + project.path.removePrefix(":").replace(":", "_")
        extensions.configure<KotlinJvmProjectExtension> {
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_21)
                moduleName.set(safeModuleName)
                freeCompilerArgs.addAll(
                    "-Xjsr305=strict",
                )
            }
        }
        tasks.withType<JavaCompile>().configureEach {
            sourceCompatibility = "21"
            targetCompatibility = "21"
        }
    }

    plugins.withId("org.jetbrains.kotlin.multiplatform") {
        val safeModuleName = "aurefin_" + project.path.removePrefix(":").replace(":", "_")
        extensions.configure<KotlinMultiplatformExtension> {
            compilerOptions {
                freeCompilerArgs.addAll(
                    "-Xjsr305=strict",
                )
            }
            // Desktop JVM target shares JVM 21 bytecode config with the remaining kotlin.jvm shell modules.
            targets.withType<KotlinJvmTarget>().configureEach {
                compilerOptions {
                    jvmTarget.set(JvmTarget.JVM_21)
                    moduleName.set(safeModuleName)
                }
            }
        }
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }

    plugins.withId("org.jetbrains.kotlin.plugin.compose") {
        extensions.configure<ComposeCompilerGradlePluginExtension> {
            stabilityConfigurationFiles.add(
                rootProject.layout.projectDirectory.file("compose-stability.conf"),
            )
            if (enableComposeReports.get()) {
                val reportDir = layout.buildDirectory.dir("compose_compiler")
                reportsDestination.set(reportDir)
                metricsDestination.set(reportDir)
            }
        }
    }
}
