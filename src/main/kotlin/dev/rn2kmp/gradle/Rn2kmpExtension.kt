package dev.rn2kmp.gradle

import org.gradle.api.file.DirectoryProperty
import org.gradle.api.provider.ListProperty
import org.gradle.api.provider.Property

/**
 * Names of the generated React Native package.
 *
 * Every property has a convention derived from the KMP project, so the block is optional:
 *
 * ```kotlin
 * rn2kmp {
 *     packageName = "react-native-kmp"
 *     moduleName = "NativeKmp"
 *     codegenName = "ReactNativeKmpSpec"
 *     androidNamespace = "me.nathanfallet.reactnativekmp"
 * }
 * ```
 */
interface Rn2kmpExtension {
    /** npm name of the generated package. Defaults to `react-native-<project name>`. */
    val packageName: Property<String>

    /** Name of the TurboModule. Defaults to `Native` followed by the package name in PascalCase, without `react-native-`. */
    val moduleName: Property<String>

    /** Name of the React Native codegen library. Defaults to the package name in PascalCase followed by `Spec`. */
    val codegenName: Property<String>

    /** JVM package of the generated Android library. Defaults to the project group followed by the package name. */
    val androidNamespace: Property<String>

    /** Base name of the Kotlin/Native framework. Defaults to the one of the CocoaPods framework, else of the first framework binary, else the project name. */
    val frameworkName: Property<String>

    /** CocoaPods name of the KMP project. Defaults to the `cocoapods { name }` of the Kotlin CocoaPods plugin. */
    val podName: Property<String>

    /** npm name of the package wrapping the KMP project for autolinking. Defaults to `<packageName>-shared`. */
    val sharedPackageName: Property<String>

    /** Directory of the generated React Native package. Defaults to `build/generated/rn2kmp/package`. It is cleaned on each generation. */
    val packageDirectory: DirectoryProperty

    /**
     * Local Maven repository the Android artifacts of the KMP project are published to, declared as the `rn2kmp`
     * publishing repository and filled with the dependencies by `exportAndroidArtifacts`. Defaults to `build/generated/rn2kmp/maven`.
     */
    val mavenRepositoryDirectory: DirectoryProperty

    /**
     * Tasks of this project that fill [mavenRepositoryDirectory], run by the generated Android library before its build.
     * Defaults to `publishAllPublicationsToRn2kmpRepository` and `exportAndroidArtifacts`.
     */
    val publishTasks: ListProperty<String>
}
