package dev.rn2kmp.gradle

import dev.rn2kmp.backend.android.AndroidBackend
import dev.rn2kmp.backend.android.AndroidBackendConfiguration
import dev.rn2kmp.backend.ios.IosBackend
import dev.rn2kmp.backend.ios.IosBackendConfiguration
import dev.rn2kmp.backend.typescript.TypeScriptBackend
import dev.rn2kmp.backend.typescript.TypeScriptBackendConfiguration
import dev.rn2kmp.backend.typescript.WebPackageAssembler
import dev.rn2kmp.ir.backends.BackendConfiguration
import dev.rn2kmp.ir.backends.FileDestination
import dev.rn2kmp.ir.backends.GeneratedFile
import dev.rn2kmp.ir.registry.Registry
import kotlinx.serialization.json.Json
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.work.DisableCachingByDefault
import java.io.File

@DisableCachingByDefault(because = "It also writes files into the KMP project directory, which is not a tracked output")
abstract class GenerateBindingsTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val registryFile: RegularFileProperty

    @get:Input
    abstract val packageName: Property<String>

    @get:Input
    abstract val packageVersion: Property<String>

    @get:Input
    abstract val moduleName: Property<String>

    @get:Input
    abstract val codegenName: Property<String>

    @get:Input
    abstract val androidNamespace: Property<String>

    @get:Input
    abstract val frameworkName: Property<String>

    @get:Input
    abstract val podName: Property<String>

    @get:Input
    abstract val sharedPackageName: Property<String>

    /** Maven coordinates of the Android artifact of the KMP project. */
    @get:Input
    abstract val kmpArtifact: Property<String>

    /** Gradle path of the KMP project. */
    @get:Input
    abstract val kmpProjectPath: Property<String>

    @get:Input
    abstract val publishTasks: ListProperty<String>

    /** Gradle root of the KMP project, where `gradlew` lives. */
    @get:Internal
    abstract val kmpRootDirectory: DirectoryProperty

    /** The KMP project itself. Only the files of [FileDestination.KMP_PROJECT] are written there, it is never cleaned. */
    @get:Internal
    abstract val kmpProjectDirectory: DirectoryProperty

    @get:Internal
    abstract val mavenRepositoryDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val packageDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val androidMainDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val iosMainDirectory: DirectoryProperty

    @get:Internal
    abstract val installedPackageDirectory: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val webResourceOutputs: ConfigurableFileCollection

    @get:Optional
    @get:OutputDirectory
    abstract val jsMainDirectory: DirectoryProperty

    /** Paths written in the generated package are relative to it, so it keeps working when moved with the project. */
    @get:Input
    val relativePaths: Map<String, String>
        get() = mapOf(
            "kmpRoot" to relativeToPackage(kmpRootDirectory),
            "kmpProject" to relativeToPackage(kmpProjectDirectory),
            "mavenRepository" to relativeToPackage(mavenRepositoryDirectory),
        )

    private fun relativeToPackage(directory: DirectoryProperty): String {
        val from = installedPackageDirectory.orElse(packageDirectory).get().asFile.toPath().toAbsolutePath().normalize()
        val to = directory.get().asFile.toPath().toAbsolutePath().normalize()
        return from.relativize(to).toString().replace(File.separatorChar, '/').ifEmpty { "." }
    }

    @TaskAction
    fun generate() {
        val registry = Json.decodeFromString<Registry>(registryFile.get().asFile.readText())
        val paths = relativePaths

        val configuration = BackendConfiguration(
            packageName = packageName.get(),
            packageVersion = packageVersion.get(),
            moduleName = moduleName.get(),
            codegenName = codegenName.get(),
            androidNamespace = androidNamespace.get(),
            sharedPackageName = sharedPackageName.get(),
            kmpProjectDirectory = paths.getValue("kmpProject"),
        )

        val files = buildList {
            addAll(
                TypeScriptBackend().generate(
                    registry,
                    TypeScriptBackendConfiguration(
                        common = configuration,
                        web = jsMainDirectory.isPresent,
                        webResources = WebPackageAssembler.hasComposeResources(webResourceOutputs.files),
                    ),
                )
            )
            addAll(
                AndroidBackend().generate(
                    registry,
                    AndroidBackendConfiguration(
                        common = configuration,
                        kmpArtifact = kmpArtifact.get(),
                        kmpRootDirectory = paths.getValue("kmpRoot"),
                        kmpProjectPath = kmpProjectPath.get(),
                        mavenRepositoryDirectory = paths.getValue("mavenRepository"),
                        publishTasks = publishTasks.get(),
                    ),
                )
            )
            addAll(
                IosBackend().generate(
                    registry,
                    IosBackendConfiguration(
                        common = configuration,
                        frameworkName = frameworkName.get(),
                        podName = podName.get(),
                    ),
                )
            )
        }

        // Directories only holding generated files are cleaned, to remove obsolete ones.
        val generatedDirectories = mapOf(
            FileDestination.REACT_NATIVE_PACKAGE to packageDirectory.get().asFile,
            FileDestination.KMP_ANDROID_MAIN to androidMainDirectory.get().asFile,
            FileDestination.KMP_IOS_MAIN to iosMainDirectory.get().asFile,
        ) + jsMainDirectory.orNull?.let { mapOf(FileDestination.KMP_JS_MAIN to it.asFile) }.orEmpty()
        val destinations = generatedDirectories + (FileDestination.KMP_PROJECT to kmpProjectDirectory.get().asFile)

        generatedDirectories.values.forEach { directory ->
            directory.deleteRecursively()
            directory.mkdirs()
        }

        files.checkNoConflicts().forEach { generatedFile ->
            val directory = destinations[generatedFile.destination] ?: throw GradleException(
                "[RN2KMP] ${generatedFile.relativePath} targets ${generatedFile.destination}, which this plugin does not support. " +
                        "The common source set is read by KSP, so bindings cannot be generated into it."
            )
            val file = directory.resolve(generatedFile.relativePath)
            file.parentFile.mkdirs()
            if (generatedFile.destination == FileDestination.KMP_PROJECT && file.exists() && file.readText() == generatedFile.content) {
                return@forEach
            }
            file.writeText(generatedFile.content)
            logger.info("[RN2KMP] Generated ${file.path}")
        }

        logger.lifecycle("[RN2KMP] Generated ${files.size} files")
    }

    /** Backends may emit the same file (e.g. a shared runtime); it is written once, and only if they agree on its content. */
    private fun List<GeneratedFile>.checkNoConflicts(): Collection<GeneratedFile> =
        groupBy { it.destination to it.relativePath }.map { (key, duplicates) ->
            if (duplicates.distinctBy { it.content }.size > 1) {
                throw GradleException("[RN2KMP] Backends generated different contents for ${key.second} in ${key.first}")
            }
            duplicates.first()
        }
}
