package dev.rn2kmp.gradle

import org.gradle.testfixtures.ProjectBuilder
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class GenerateBindingsTaskTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun `generates the native package and refreshes only generated directories`() {
        val root = temporary.newFolder("fixture")
        val shared = root.resolve("shared").apply { mkdirs() }
        val packageDir = root.resolve("react-native/packages/shared").apply { mkdirs() }
        val staleFile = packageDir.resolve("obsolete.txt").apply { writeText("obsolete") }
        val source = shared.resolve("Existing.kt").apply { writeText("package fixture") }
        val registry = shared.resolve("registry.json").apply {
            writeText("""{"functions":[],"components":[],"types":[],"properties":[],"flows":[]}""")
        }
        val androidMain = shared.resolve("build/generated/androidMain")
        val iosMain = shared.resolve("build/generated/iosMain")
        val project = ProjectBuilder.builder().withProjectDir(shared).build()
        val task = project.tasks.register("generateBindings", GenerateBindingsTask::class.java).get().apply {
            registryFile.set(registry)
            packageName.set("react-native-fixture")
            packageVersion.set("1.0.0")
            moduleName.set("NativeFixture")
            codegenName.set("ReactNativeFixtureSpec")
            androidNamespace.set("fixture.shared")
            frameworkName.set("Shared")
            podName.set("shared")
            sharedPackageName.set("fixture-shared")
            kmpArtifact.set("fixture:shared:1.0.0")
            kmpProjectPath.set(":shared")
            publishTasks.set(listOf("publishAllPublicationsToRn2kmpRepository"))
            kmpRootDirectory.set(root)
            kmpProjectDirectory.set(shared)
            mavenRepositoryDirectory.set(shared.resolve("build/generated/maven"))
            packageDirectory.set(packageDir)
            androidMainDirectory.set(androidMain)
            iosMainDirectory.set(iosMain)
        }

        task.generate()

        assertFalse(staleFile.exists())
        assertTrue(source.isFile)
        assertContains(packageDir.resolve("package.json").readText(), "\"name\": \"react-native-fixture\"")
        assertContains(packageDir.resolve("package.json").readText(), "file:../../../shared")
        assertTrue(packageDir.resolve("src/NativeFixture.ts").isFile)
        assertTrue(packageDir.resolve("android/src/main/java/fixture/shared/NativeFixtureModule.kt").isFile)
        assertTrue(packageDir.resolve("ios/RCTNativeFixture.mm").isFile)
        assertTrue(androidMain.resolve("dev/rn2kmp/generated/Rn2KmpRuntime.kt").isFile)
        assertTrue(iosMain.resolve("dev/rn2kmp/generated/Rn2KmpRuntime.kt").isFile)
    }
}
