package dev.rn2kmp.gradle

import kotlinx.serialization.json.*
import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.FileSystemOperations
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.*
import org.gradle.work.DisableCachingByDefault
import javax.inject.Inject

@DisableCachingByDefault(because = "Assembly copies local build outputs")
abstract class AssembleWebPackageTask @Inject constructor(
    private val fileSystem: FileSystemOperations,
) : DefaultTask() {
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
        val root = packageDirectory.get().asFile
        val main = mainFileName.get()
        if (!main.endsWith(".mjs")) {
            throw GradleException("[RN2KMP] The Kotlin/JS browser target must use ES modules. Add useEsModules() in js {}.")
        }
        fileSystem.sync {
            from(bindingsDirectory)
            from(browserFiles) {
                into("web/kotlin")
            }
            into(root)
        }
        bindingsDirectory.get().file(".gitignore").asFile.copyTo(root.resolve(".gitignore"), overwrite = true)
        val code = root.resolve("web/kotlin")
        check(code.resolve(main).isFile) { "[RN2KMP] Kotlin/JS output $main is missing from the generated package" }
        val module = JsonPrimitive("./$main")
        code.resolve("bridge.mjs").writeText("export { rn2kmpCall, rn2kmpMount, rn2kmpSetEmitter } from $module;\n")

        val manifest = root.resolve("package.json")
        val own = Json.parseToJsonElement(manifest.readText()).jsonObject
        val kotlin = Json.parseToJsonElement(kotlinManifest.get().asFile.readText()).jsonObject
        val merged = buildJsonObject {
            own.forEach { (key, value) -> put(key, value) }
            for (key in listOf("dependencies", "optionalDependencies", "peerDependencies")) {
                val dependencies = kotlin[key]?.jsonObject.orEmpty()
                if (dependencies.isNotEmpty()) put(key, JsonObject(dependencies + own[key]?.jsonObject.orEmpty()))
            }
        }
        manifest.writeText(Json { prettyPrint = true }.encodeToString(merged) + "\n")
    }
}
