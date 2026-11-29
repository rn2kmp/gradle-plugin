# rn2kmp Gradle plugin

Use Kotlin Multiplatform code and Compose Multiplatform screens from a React Native app, so you can migrate it to
KMP one component at a time.

You annotate Kotlin declarations in a KMP project. The plugin runs the [rn2kmp compiler](https://github.com/rn2kmp/compiler)
on them and generates an npm package. The React Native app installs that package like any other: Kotlin functions
become TypeScript functions, and `@Composable` functions become React components.

## Requirements

- A Kotlin Multiplatform module with an Android target (`com.android.kotlin.multiplatform.library`) and iOS targets.
- Compose Multiplatform, for components.
- A `group` and a `version` on the KMP project: they are the Maven coordinates the React Native Android build
  depends on.
- A React Native app on the New Architecture (React Native 0.82 or later). With Expo, use a development build:
  Expo Go cannot load native code.

## Setup

The steps below assume this layout, with the KMP module named `shared`:

```
my-app/
├── kmp/               KMP Gradle project
│   └── shared/        KMP module
└── react-native/      React Native app
```

### 1. Apply the plugin

At the top of `kmp/shared/build.gradle.kts`:

```kotlin
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    id("dev.rn2kmp") version "0.1.0"
}
```

The plugin resolves its annotations and KSP processor from the project repositories, so `mavenCentral()` must be
declared. If you use a local build of the plugin and compiler, add `mavenLocal()` to `pluginManagement` and
`dependencyResolutionManagement` in `settings.gradle.kts`.

You can name the generated package in the same file. Every setting is optional:

```kotlin
rn2kmp {
    packageName = "react-native-kmp"                 // npm name, default: react-native-<module name>
    moduleName = "NativeKmp"                         // TurboModule name
    codegenName = "ReactNativeKmpSpec"               // React Native codegen library name
    androidNamespace = "com.example.reactnativekmp"  // JVM package of the Android library
}
```

The plugin also sets up the rest of the module:

- the KSP processor and the `dev.rn2kmp:annotations` dependency in `commonMain`;
- `maven-publish`, with an `rn2kmp` repository in `build/generated/rn2kmp/maven`, and an `exportAndroidArtifacts`
  task that copies the Android dependencies there;
- the Kotlin CocoaPods plugin, which writes the module's podspec. Your `cocoapods { }` settings are kept, the plugin
  only fills the ones you leave empty.

### 2. Annotate the Kotlin code

In `commonMain`:

```kotlin
import dev.rn2kmp.annotations.ReactNativeComponent
import dev.rn2kmp.annotations.ReactNativeFunction

@ReactNativeFunction
fun sayHello(to: String): String = "Hello, $to!"

@ReactNativeComponent
@Composable
fun GreetingView(greeting: String, onTap: () -> Unit, modifier: Modifier = Modifier) {
    Button(onClick = onTap, modifier = modifier) {
        Text(greeting)
    }
}
```

Classes, objects, data classes, enums, suspend functions and callbacks can be exported too. See the
[compiler README](https://github.com/rn2kmp/compiler#annotations) for every annotation and how each Kotlin type is
exposed to JavaScript.

### 3. Generate the package

From `kmp/`:

```sh
./gradlew :shared:generateReactNativeBindings
```

This writes:

- the npm package, in `kmp/shared/build/generated/rn2kmp/package`;
- the view hosts, in `build/generated/rn2kmp/kotlin`, added to the androidMain and iosMain source sets (your
  sources are not touched);
- `package.json` and `shared.podspec`, next to `build.gradle.kts`;
- a placeholder iOS framework, so CocoaPods can install before the first Xcode build. A real framework is kept.

Run it again when the exported Kotlin API changes. Changing the implementation only needs a rebuild of the app.

### 4. Install the package in the app

From `react-native/`:

```sh
npm install ../kmp/shared/build/generated/rn2kmp/package
```

npm links the package rather than copying it, so the app sees each new generation without reinstalling. The package
depends on the KMP module itself (`kmp/shared`), which is how React Native autolinking finds its podspec.

### 5. Run the app

```sh
npm run android   # expo run:android
npm run ios       # expo run:ios
```

Without Expo, use `npx react-native run-android` and `npx react-native run-ios`.

The Android build runs `:shared:publishAllPublicationsToRn2kmpRepository` and `:shared:exportAndroidArtifacts` in
the KMP project first, then depends on the published artifact. The iOS build compiles the Kotlin framework from
Xcode through the module's podspec.

### 6. Use it

```tsx
import { GreetingView, sayHello } from 'react-native-kmp';

export default function Screen() {
  return <GreetingView style={{ flex: 1 }} greeting={sayHello('React Native')} onTap={() => console.log('tap')} />;
}
```

## Settings

| Setting | Default |
| --- | --- |
| `packageName` | `react-native-<module name>` |
| `moduleName` | `Native` + package name in PascalCase, without `react-native-` |
| `codegenName` | package name in PascalCase + `Spec` |
| `androidNamespace` | project group + package name |
| `frameworkName` | base name of the CocoaPods framework |
| `podName` | `cocoapods { name }`, the module name by default |
| `sharedPackageName` | `<packageName>-shared`, the npm name of the KMP module |
| `packageDirectory` | `build/generated/rn2kmp/package` (cleaned on each generation) |
| `mavenRepositoryDirectory` | `build/generated/rn2kmp/maven` |
| `publishTasks` | `publishAllPublicationsToRn2kmpRepository`, `exportAndroidArtifacts` |

## Tasks

| Task | Role |
| --- | --- |
| `generateReactNativeBindings` | Generates the package and the view hosts. Depends on KSP, `exportAndroidArtifacts`, `podspec` and `generateDummyFramework` |
| `exportAndroidArtifacts` | Copies the Android runtime dependencies, with their POM and module metadata, into the rn2kmp Maven repository |
| `publishAllPublicationsToRn2kmpRepository` | Publishes the module into the same repository (from `maven-publish`) |

## Development

The plugin depends on the compiler artifacts (`dev.rn2kmp:ir`, `frontend-ksp`, `backend-*`). To try local changes,
run `./gradlew publishToMavenLocal` in the compiler, then in this repository, and use `mavenLocal()` in the KMP
project as described above.
