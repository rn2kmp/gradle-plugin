package dev.rn2kmp.gradle

import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.ExtensionAware
import org.gradle.api.publish.PublishingExtension
import org.gradle.kotlin.dsl.*
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import org.jetbrains.kotlin.gradle.plugin.cocoapods.CocoapodsExtension
import org.jetbrains.kotlin.gradle.plugin.mpp.Framework
import org.jetbrains.kotlin.gradle.plugin.mpp.KotlinNativeTarget
import org.jetbrains.kotlin.gradle.targets.js.dsl.KotlinJsBinaryMode
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinBrowserJsIr
import org.jetbrains.kotlin.gradle.targets.js.ir.KotlinJsIrTarget
import org.jetbrains.kotlin.gradle.targets.js.npm.PublicPackageJsonTask

abstract class Rn2kmpPlugin : Plugin<Project> {
    private val rn2kmpVersion = "0.3.0-web-SNAPSHOT"

    override fun apply(project: Project) {
        project.pluginManager.apply("com.google.devtools.ksp")
        project.configureExtensions()
        project.configureKspProcessor()
        // The Android artifact is published to a local repository read by the generated Android library,
        // and the generated pod depends on the pod of the KMP project.
        project.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            project.pluginManager.apply("maven-publish")
            project.pluginManager.apply("org.jetbrains.kotlin.native.cocoapods")
        }
        project.afterEvaluate {
            project.configurePublishing()
            project.configureCocoapods()
            project.configureTasks()
        }
    }

    private fun Project.configureExtensions() {
        val extension = extensions.create<Rn2kmpExtension>("rn2kmp")
        extension.packageName.convention("react-native-${name.toKebabCase()}")
        extension.moduleName.convention(extension.packageName.map {
            "Native" + it.removeScope().removePrefix("react-native-").toPascalCase()
        })
        extension.codegenName.convention(extension.packageName.map { it.removeScope().toPascalCase() + "Spec" })
        extension.androidNamespace.convention(extension.packageName.map { packageName ->
            val suffix = packageName.removeScope().filter { it.isLetterOrDigit() }.lowercase()
            listOf(group.toString(), suffix).filter { it.isNotEmpty() }.joinToString(".")
        })
        extension.frameworkName.convention(provider { frameworkBaseName() ?: name.toPascalCase() })
        extension.podName.convention(provider { cocoapods()?.name ?: name })
        extension.sharedPackageName.convention(extension.packageName.map { "$it-shared" })
        extension.packageDirectory.convention(layout.buildDirectory.dir("generated/rn2kmp/package"))
        extension.mavenRepositoryDirectory.convention(layout.buildDirectory.dir("generated/rn2kmp/maven"))
        extension.publishTasks.convention(listOf(PUBLISH_TASK, EXPORT_TASK))
    }

    /**
     * Base name of the framework the pod ships, which prefixes every Objective-C name of the KMP project:
     * the CocoaPods one (binaries named `pod*`), else the first framework.
     */
    private fun Project.frameworkBaseName(): String? {
        val frameworks = extensions.findByType(KotlinMultiplatformExtension::class.java)
            ?.targets?.withType<KotlinNativeTarget>()
            ?.flatMap { it.binaries.withType<Framework>() }
            .orEmpty()
        return (frameworks.firstOrNull { it.name.startsWith("pod") } ?: frameworks.firstOrNull())?.baseName
    }

    private fun Project.cocoapods(): CocoapodsExtension? =
        (extensions.findByType(KotlinMultiplatformExtension::class.java) as? ExtensionAware)
            ?.extensions?.findByType(CocoapodsExtension::class.java)

    /** Adds the local repository the Android library resolves the KMP artifact from, and the task filling its dependencies. */
    private fun Project.configurePublishing() {
        val extension = extensions.getByType<Rn2kmpExtension>()
        val publishing = extensions.findByType(PublishingExtension::class.java) ?: return
        publishing.repositories.maven {
            name = REPOSITORY_NAME
            url = extension.mavenRepositoryDirectory.get().asFile.toURI()
        }
        tasks.register(EXPORT_TASK, ExportAndroidArtifactsTask::class.java) {
            group = "rn2kmp"
            description = "Copies the Android runtime dependencies into the rn2kmp Maven repository"
            configurationName.convention("androidRuntimeClasspath")
            repositoryDirectory.set(extension.mavenRepositoryDirectory)
        }
    }

    /** Fills what the podspec needs when the build script does not, without overriding it. */
    private fun Project.configureCocoapods() {
        val cocoapods = cocoapods() ?: return
        if (cocoapods.summary == null) cocoapods.summary =
            "Kotlin Multiplatform project $name, linked to React Native by rn2kmp"
        if (cocoapods.homepage == null) cocoapods.homepage = "https://github.com/rn2kmp/compiler"
        // Same minimum as the generated React Native pod, which depends on this one.
        if (cocoapods.ios.deploymentTarget == null) cocoapods.ios.deploymentTarget = "15.1"
    }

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

        val webTarget = extensions.getByType<KotlinMultiplatformExtension>()
            .targets.withType<KotlinJsIrTarget>().filter {
                it.wasmTargetType == null && it.subTargets.withType<KotlinBrowserJsIr>().isNotEmpty()
            }.let { targets ->
                require(targets.size <= 1) { "[RN2KMP] Only one Kotlin/JS browser target can supply the generated package" }
                targets.singleOrNull()
            }
        val generateBindings = tasks.register(
            if (webTarget == null) "generateReactNativeBindings" else "generateReactNativeSources",
            GenerateBindingsTask::class.java,
        ) {
            if (webTarget == null) group = "rn2kmp"
            description = "Generates React Native bindings from the RN2KMP registry"

            dependsOn(kspConfig.taskName)
            // The generated package is usable as is: the Android dependencies are exported, the KMP podspec is written,
            // and CocoaPods finds a framework (a dummy one until the first Xcode build, a valid one is kept).
            if (webTarget == null) {
                dependsOn(project.tasks.matching { it.name in setOf(EXPORT_TASK, "podspec", "generateDummyFramework") })
            }

            registryFile.set(layout.buildDirectory.file("generated/ksp/metadata/commonMain/resources/rn2kmp/registry.json"))
            packageName.set(extension.packageName)
            packageVersion.set(provider {
                project.version.toString().takeUnless { it == Project.DEFAULT_VERSION } ?: "0.0.0"
            })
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
            if (webTarget == null) {
                packageDirectory.set(extension.packageDirectory)
            } else {
                val main = webTarget.compilations.getByName("main")
                webResourceOutputs.from(project.tasks.named(main.processResourcesTaskName))
                installedPackageDirectory.set(extension.packageDirectory)
                packageDirectory.set(layout.buildDirectory.dir("generated/rn2kmp/package-staging"))
                jsMainDirectory.set(layout.buildDirectory.dir("generated/rn2kmp/kotlin/${webTarget.name}Main"))
            }
            androidMainDirectory.set(layout.buildDirectory.dir("generated/rn2kmp/kotlin/androidMain"))
            iosMainDirectory.set(layout.buildDirectory.dir("generated/rn2kmp/kotlin/iosMain"))
        }

        if (webTarget != null) {
            val main = webTarget.compilations.getByName("main")
            main.defaultSourceSet.kotlin.srcDir(generateBindings.flatMap { it.jsMainDirectory })
            // Supply the ESM convention when RN2KMP is creating the target's browser library.
            if (webTarget.binaries.isEmpty() && webTarget.subTargets.size == 1) webTarget.useEsModules()
            val library = webTarget.binaries.library().single { it.mode == KotlinJsBinaryMode.PRODUCTION }
            val publicManifest = tasks.named("${webTarget.name}PublicPackageJson", PublicPackageJsonTask::class.java)
            tasks.register<AssembleWebPackageTask>("generateReactNativeBindings") {
                group = "rn2kmp"
                description = "Generates the React Native package with the Kotlin/JS browser bindings"
                dependsOn(project.tasks.matching { it.name in setOf(EXPORT_TASK, "podspec", "generateDummyFramework") })
                bindingsDirectory.set(generateBindings.flatMap { it.packageDirectory })
                browserFiles.from(library.linkSyncTask)
                mainFileName.set(library.mainFileName)
                kotlinManifest.fileProvider(publicManifest.map { it.packageJsonFile })
                packageDirectory.set(extension.packageDirectory)
            }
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

    private companion object {
        const val REPOSITORY_NAME = "rn2kmp"
        const val PUBLISH_TASK = "publishAllPublicationsToRn2kmpRepository"
        const val EXPORT_TASK = "exportAndroidArtifacts"
    }

    private fun String.removeScope() = substringAfter('/')

    private fun String.toPascalCase() = split('-', '_', '.', ' ', '/', '@')
        .filter { it.isNotEmpty() }
        .joinToString("") { it.replaceFirstChar(Char::uppercaseChar) }

    private fun String.toKebabCase() = replace(Regex("([a-z0-9])([A-Z])"), "$1-$2").lowercase()
}
