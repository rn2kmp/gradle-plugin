package dev.rn2kmp.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.Framework
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget

abstract class Rn2kmpPlugin : Plugin<Project> {
    private val rn2kmpVersion = "0.1.0"

    override fun apply(project: Project) {
        project.pluginManager.apply("com.google.devtools.ksp")
        project.configureExtensions()
        project.configureKspProcessor()
        project.afterEvaluate {
            project.configureTasks()
        }
    }

    private fun Project.configureExtensions() {
        val extension = extensions.create<Rn2kmpExtension>("rn2kmp")
        extension.packageName.convention("react-native-${name.toKebabCase()}")
        extension.moduleName.convention(extension.packageName.map { "Native" + it.removeScope().removePrefix("react-native-").toPascalCase() })
        extension.codegenName.convention(extension.packageName.map { it.removeScope().toPascalCase() + "Spec" })
        extension.androidNamespace.convention(extension.packageName.map { packageName ->
            val suffix = packageName.removeScope().filter { it.isLetterOrDigit() }.lowercase()
            listOf(group.toString(), suffix).filter { it.isNotEmpty() }.joinToString(".")
        })
        extension.frameworkName.convention(provider { frameworkBaseName() ?: name.toPascalCase() })
        extension.podName.convention(name)
        extension.sharedPackageName.convention(extension.packageName.map { "$it-shared" })
        extension.packageDirectory.convention(layout.buildDirectory.dir("generated/rn2kmp/package"))
        extension.mavenRepositoryDirectory.convention(layout.buildDirectory.dir("react-native-kmp-maven"))
        extension.publishTasks.convention(listOf("publishAllPublicationsToReactNativeKmpRepository", "exportAndroidArtifacts"))
    }

    /** Base name of the first Kotlin/Native framework, which prefixes every Objective-C name of the KMP project. */
    private fun Project.frameworkBaseName(): String? =
        extensions.findByType(KotlinMultiplatformExtension::class.java)
            ?.targets?.withType<KotlinNativeTarget>()
            ?.flatMap { it.binaries.withType<Framework>() }
            ?.firstOrNull()
            ?.baseName

    private fun Project.getKspConfig(): KspConfig {
        return if (plugins.hasPlugin("org.jetbrains.kotlin.multiplatform")) KspConfig(
            apiConfigurationName = "commonMainApi",
            kspConfigurationName = "kspCommonMainMetadata",
            taskName = "kspCommonMainKotlinMetadata"
        ) else KspConfig(
            apiConfigurationName = "api",
            kspConfigurationName = "ksp",
            taskName = "kspKotlin"
        )
    }

    private fun Project.configureKspProcessor() {
        val kspConfig = getKspConfig()

        dependencies {
            add(kspConfig.apiConfigurationName, "dev.rn2kmp:annotations:$rn2kmpVersion")
            add(kspConfig.kspConfigurationName, "dev.rn2kmp:frontend-ksp:$rn2kmpVersion")
        }
    }

    private fun Project.configureTasks() {
        val extension = extensions.getByType<Rn2kmpExtension>()
        val kspConfig = getKspConfig()
        // Captured here: inside the task configuration, `name`, `path` and `group` are the task's.
        val project = this

        val generateBindings = tasks.register(
            "generateReactNativeBindings",
            GenerateBindingsTask::class.java,
        ) {
            group = "rn2kmp"
            description = "Generates React Native bindings from the RN2KMP registry"

            dependsOn(kspConfig.taskName)

            registryFile.set(layout.buildDirectory.file("generated/ksp/metadata/commonMain/resources/rn2kmp/registry.json"))
            packageName.set(extension.packageName)
            packageVersion.set(provider { project.version.toString().takeUnless { it == Project.DEFAULT_VERSION } ?: "0.0.0" })
            moduleName.set(extension.moduleName)
            codegenName.set(extension.codegenName)
            androidNamespace.set(extension.androidNamespace)
            frameworkName.set(extension.frameworkName)
            podName.set(extension.podName)
            sharedPackageName.set(extension.sharedPackageName)
            // The root publication of a KMP project resolves to its Android variant through Gradle module metadata.
            kmpArtifact.set(provider { "${project.group}:${project.name}:${project.version}" })
            kmpProjectPath.set(project.path)
            publishTasks.set(extension.publishTasks)
            kmpRootDirectory.set(project.rootProject.layout.projectDirectory)
            kmpProjectDirectory.set(project.layout.projectDirectory)
            mavenRepositoryDirectory.set(extension.mavenRepositoryDirectory)
            packageDirectory.set(extension.packageDirectory)
            androidMainDirectory.set(layout.buildDirectory.dir("generated/rn2kmp/kotlin/androidMain"))
            iosMainDirectory.set(layout.buildDirectory.dir("generated/rn2kmp/kotlin/iosMain"))
        }

        // The common source set is not used: KSP reads it to build the registry, so it cannot depend on the bindings.
        extensions.configure<KotlinMultiplatformExtension> {
            sourceSets.configureEach {
                when (name) {
                    "androidMain" -> kotlin.srcDir(generateBindings.flatMap { it.androidMainDirectory })
                    "iosMain" -> kotlin.srcDir(generateBindings.flatMap { it.iosMainDirectory })
                }
            }
        }
    }

    private fun String.removeScope() = substringAfter('/')

    private fun String.toPascalCase() = split('-', '_', '.', ' ', '/', '@')
        .filter { it.isNotEmpty() }
        .joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }

    private fun String.toKebabCase() = replace(Regex("([a-z0-9])([A-Z])"), "$1-$2").lowercase()
}
