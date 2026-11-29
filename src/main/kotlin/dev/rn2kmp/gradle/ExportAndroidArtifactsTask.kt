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

        // Metadata is also needed for modules without artifacts of their own: the root module of a multiplatform
        // dependency is what other modules reference, and its Gradle metadata redirects to the Android or JVM module.
        modules += configuration.incoming.resolutionResult.allComponents
            .mapNotNull { it.id as? ModuleComponentIdentifier }

        // Parent POMs are not part of the dependency graph, but Gradle reads them for modules that only have a POM.
        val pending = ArrayDeque(modules.map { Coordinates(it.group, it.module, it.version) })
        val exported = mutableSetOf<Coordinates>()
        while (pending.isNotEmpty()) {
            val coordinates = pending.removeFirst()
            if (!exported.add(coordinates)) continue
            for (extension in listOf("pom", "module")) {
                val file = copyMetadata(coordinates, extension, repository) ?: continue
                if (extension == "pom") parentOf(file)?.let(pending::addLast)
            }
        }

        logger.lifecycle("[RN2KMP] Exported ${exported.size} Android dependency modules to $repository")
    }

    private data class Coordinates(val group: String, val module: String, val version: String)

    /** Copies the POM or Gradle module metadata of a module, from whichever repository of the project has it. */
    private fun copyMetadata(coordinates: Coordinates, extension: String, repository: java.io.File): java.io.File? {
        val (group, module, version) = coordinates
        val metadata = project.configurations.detachedConfiguration(
            project.dependencies.create("$group:$module:$version@$extension")
        ).apply { isTransitive = false }
        return try {
            val directory = repository.resolve("${group.replace('.', '/')}/$module/$version").apply { mkdirs() }
            metadata.resolve().single().copyTo(directory.resolve("$module-$version.$extension"), overwrite = true)
        } catch (e: Exception) {
            // Modules published without Gradle metadata only have a POM, parent POMs only have a POM.
            logger.info("[RN2KMP] No $extension for $group:$module:$version: ${e.message}")
            null
        }
    }

    /** The `<parent>` of a POM, which inherits its group and version when they are not repeated. */
    private fun parentOf(pom: java.io.File): Coordinates? = try {
        val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
            // POMs come from remote repositories: no external entities.
            setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
        }
        val root = factory.newDocumentBuilder().parse(pom).documentElement
        val parent = root.childElements().firstOrNull { it.tagName == "parent" }
        parent?.let { element ->
            fun text(name: String) = element.childElements().firstOrNull { it.tagName == name }?.textContent?.trim()
            val group = text("groupId"); val module = text("artifactId"); val version = text("version")
            if (group != null && module != null && version != null) Coordinates(group, module, version) else null
        }
    } catch (e: Exception) {
        logger.info("[RN2KMP] Could not read the parent of $pom: ${e.message}")
        null
    }

    private fun org.w3c.dom.Element.childElements(): List<org.w3c.dom.Element> =
        (0 until childNodes.length).mapNotNull { childNodes.item(it) as? org.w3c.dom.Element }

    private fun ModuleComponentIdentifier.directoryIn(repository: java.io.File) =
        repository.resolve("${group.replace('.', '/')}/$module/$version").apply { mkdirs() }
}
