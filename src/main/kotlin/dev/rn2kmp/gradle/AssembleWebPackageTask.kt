package dev.rn2kmp.gradle

import dev.rn2kmp.backend.typescript.WebPackageAssembler
import org.gradle.api.DefaultTask
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.work.DisableCachingByDefault

@DisableCachingByDefault(because = "Assembly copies local build outputs")
abstract class AssembleWebPackageTask : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val bindingsDirectory: DirectoryProperty

    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val browserFiles: ConfigurableFileCollection

    @get:Input
    abstract val mainFileName: Property<String>

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val kotlinManifest: RegularFileProperty

    @get:OutputDirectory
    abstract val packageDirectory: DirectoryProperty

    @TaskAction
    fun assemble() {
        WebPackageAssembler().assemble(
            bindingsDirectory.get().asFile,
            browserFiles.files,
            mainFileName.get(),
            kotlinManifest.get().asFile,
            packageDirectory.get().asFile,
        )
    }
}
