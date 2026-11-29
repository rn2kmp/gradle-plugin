package dev.rn2kmp.gradle

import dev.rn2kmp.backend.android.AndroidBackend
import dev.rn2kmp.backend.android.AndroidBackendConfiguration
import dev.rn2kmp.backend.ios.IosBackend
import dev.rn2kmp.backend.ios.IosBackendConfiguration
import dev.rn2kmp.backend.typescript.TypeScriptBackend
import dev.rn2kmp.backend.typescript.TypeScriptBackendConfiguration
import dev.rn2kmp.ir.backends.BackendConfiguration
import dev.rn2kmp.ir.backends.FileDestination
import dev.rn2kmp.ir.registry.Registry
import kotlinx.serialization.json.Json
import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*

abstract class GenerateBindingsTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val registryFile: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:Input
    abstract val moduleName: Property<String>

    @get:Input
    abstract val codegenName: Property<String>

    @get:Input
    abstract val androidNamespace: Property<String>

    @get:Input
    abstract val frameworkName: Property<String>

    @get:OutputDirectory
    abstract val packageDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val commonMainDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val androidMainDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val iosMainDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val registry = Json.decodeFromString<Registry>(
            registryFile.get().asFile.readText()
        )

        val configuration = BackendConfiguration(
            packageName = packageName.get(),
            moduleName = moduleName.get(),
            codegenName = codegenName.get(),
        )

        val files = buildList {
            addAll(
                TypeScriptBackend().generate(
                    registry,
                    TypeScriptBackendConfiguration(
                        common = configuration,
                    ),
                )
            )
            addAll(
                AndroidBackend().generate(
                    registry,
                    AndroidBackendConfiguration(
                        common = configuration,
                        androidNamespace = androidNamespace.get(),
                    ),
                )
            )
            addAll(
                IosBackend().generate(
                    registry,
                    IosBackendConfiguration(
                        common = configuration,
                        frameworkName = frameworkName.get(),
                    ),
                )
            )
        }

        val destinations = mapOf(
            FileDestination.REACT_NATIVE_PACKAGE to packageDirectory.get().asFile,
            FileDestination.KMP_COMMON_MAIN to commonMainDirectory.get().asFile,
            FileDestination.KMP_ANDROID_MAIN to androidMainDirectory.get().asFile,
            FileDestination.KMP_IOS_MAIN to iosMainDirectory.get().asFile,
        )

        // Remove obsolete generated files.
        destinations.values.forEach { directory ->
            directory.deleteRecursively()
            directory.mkdirs()
        }
        files.forEach { generatedFile ->
            val directory = destinations.getValue(generatedFile.destination)
            val file = directory.resolve(generatedFile.relativePath)
            file.parentFile.mkdirs()
            file.writeText(generatedFile.content)
            logger.info("[RN2KMP] Generated ${file.path}")
        }

        logger.lifecycle(
            "[RN2KMP] Generated ${files.size} files"
        )
    }
}
