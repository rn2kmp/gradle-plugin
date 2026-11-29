package dev.rn2kmp.gradle

import com.google.devtools.ksp.gradle.KspExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.gradle.process.ExecOperations
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension
import java.io.File
import javax.inject.Inject

abstract class Rn2kmpPlugin : Plugin<Project> {
    @get:Inject
    abstract val execOperations: ExecOperations

    private val rn2kmpVersion = "0.1.0"

    override fun apply(project: Project) {
        val outputPath = project.file("build/rn2kmp")

        project.pluginManager.apply("com.google.devtools.ksp")
        project.configureExtensions()
        project.configureKspProcessor()
        project.afterEvaluate {
            project.configureKspArgs(outputPath)
            project.configureTasks(outputPath)
        }
    }

    private fun Project.configureExtensions() {
        val extension = extensions.create<Rn2kmpExtension>("rn2kmp")
        //extension.....convention(true)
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

    private fun Project.configureKspArgs(outputPath: File) {
        val extension = extensions.getByType<Rn2kmpExtension>()

        plugins.withId("com.google.devtools.ksp") {
            extensions.getByType<KspExtension>().apply {
                //arg("...", extension....get().toString())
            }
        }
    }

    private fun Project.configureTasks(outputPath: File) {
        val extension = extensions.getByType<Rn2kmpExtension>()
        val kspConfig = getKspConfig()

        val generateBindings = project.tasks.register(
            "generateReactNativeBindings",
            GenerateBindingsTask::class.java,
        ) {
            group = "rn2kmp"
            description = "Generates React Native bindings from the RN2KMP registry"

            dependsOn("kspCommonMainKotlinMetadata")

            registryFile.set(project.layout.buildDirectory.file("generated/ksp/metadata/commonMain/resources/rn2kmp/registry.json"))
            packageName.set("react-native-kmp")
            moduleName.set("NativeKmp")
            codegenName.set("ReactNativeKmpSpec")
            androidNamespace.set("me.nathanfallet.reactnativekmp")
            frameworkName.set("Shared")
            packageDirectory.set(project.layout.buildDirectory.dir("generated/rn2kmp/package"))
            commonMainDirectory.set(project.layout.buildDirectory.dir("generated/rn2kmp/kotlin/commonMain"))
            androidMainDirectory.set(project.layout.buildDirectory.dir("generated/rn2kmp/kotlin/androidMain"))
            iosMainDirectory.set(project.layout.buildDirectory.dir("generated/rn2kmp/kotlin/iosMain"))
        }

        project.extensions.configure<KotlinMultiplatformExtension> {
            sourceSets.configureEach {
                when (name) {
                    "androidMain" -> kotlin.srcDir(generateBindings.flatMap { it.androidMainDirectory })
                    "iosMain" -> kotlin.srcDir(generateBindings.flatMap { it.iosMainDirectory })
                }
            }
        }
    }
}
