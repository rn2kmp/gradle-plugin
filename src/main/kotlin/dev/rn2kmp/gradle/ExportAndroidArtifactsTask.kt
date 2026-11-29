package dev.rn2kmp.gradle

import org.gradle.api.DefaultTask
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault

/**
 * Copies the external Android runtime dependencies of the KMP project into the local Maven repository,
 * with their POM and Gradle module metadata, so the React Native Android build resolves them from there
 * whatever repositories the KMP project uses (mavenLocal, private ones...).
 *
 * The artifact of the KMP project itself is published there by `maven-publish`.
 */
@DisableCachingByDefault(because = "It copies files resolved from the dependency cache, copying is cheaper than caching")
abstract class ExportAndroidArtifactsTask : DefaultTask() {
    /** Resolvable configuration holding the Android runtime dependencies. */
    @get:Input
    abstract val configurationName: Property<String>

    /** Shared with the `maven-publish` repository, so it is not an output of this task alone. */
    @get:Internal
    abstract val repositoryDirectory: DirectoryProperty

    init {
        notCompatibleWithConfigurationCache("It resolves the POM and module metadata of each dependency at execution time")
        // Nothing tells whether the repository is still complete (it is also written by `maven-publish`).
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun export() {
        val repository = repositoryDirectory.get().asFile
        val configuration = project.configurations.getByName(configurationName.get())

        // Project dependencies are skipped: resolving their files here would need their build.
        val artifacts = configuration.incoming
            .artifactView { componentFilter { it is ModuleComponentIdentifier } }
            .artifacts
            .artifacts

        val modules = mutableSetOf<ModuleComponentIdentifier>()
        artifacts.forEach { artifact ->
            val id = artifact.id.componentIdentifier as ModuleComponentIdentifier
            modules += id
            val source = artifact.file
            source.copyTo(id.directoryIn(repository).resolve("${id.module}-${id.version}.${source.extension}"), overwrite = true)
        }

        modules.forEach { id ->
            for (extension in listOf("pom", "module")) {
                val metadata = project.configurations.detachedConfiguration(
                    project.dependencies.create("${id.group}:${id.module}:${id.version}@$extension")
                ).apply { isTransitive = false }
                try {
                    metadata.resolve().single().copyTo(
                        id.directoryIn(repository).resolve("${id.module}-${id.version}.$extension"),
                        overwrite = true,
                    )
                } catch (e: Exception) {
                    // Modules published without Gradle metadata only have a POM.
                    logger.info("[RN2KMP] No $extension for $id: ${e.message}")
                }
            }
        }

        logger.lifecycle("[RN2KMP] Exported ${modules.size} Android dependencies to $repository")
    }

    private fun ModuleComponentIdentifier.directoryIn(repository: java.io.File) =
        repository.resolve("${group.replace('.', '/')}/$module/$version").apply { mkdirs() }
}
