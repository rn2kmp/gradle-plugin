package dev.rn2kmp.gradle

import com.google.devtools.ksp.gradle.KspExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.tasks.Exec
import org.gradle.kotlin.dsl.create
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.register
import org.gradle.process.ExecOperations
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

    }
}
