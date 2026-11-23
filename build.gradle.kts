import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.KotlinJvm
import com.vanniktech.maven.publish.SourcesJar

plugins {
    `kotlin-dsl`
    id("com.gradle.plugin-publish") version "1.2.1"
    id("com.google.devtools.ksp") version "2.3.12"
    id("com.vanniktech.maven.publish") version "0.37.0"
}

repositories {
    gradlePluginPortal()
    mavenCentral()
    mavenLocal()
}

kotlin {
    jvmToolchain(21)
    dependencies {
        implementation("org.jetbrains.kotlin:kotlin-gradle-plugin:2.4.20")
        implementation("com.google.devtools.ksp:com.google.devtools.ksp.gradle.plugin:2.3.12")
        implementation("dev.rn2kmp:frontend-ksp:0.1.0")
    }
}

group = "dev.rn2kmp"
version = "0.1.0"

gradlePlugin {
    website = "https://github.com/rn2kmp/gradle-plugin"
    vcsUrl = "https://github.com/rn2kmp/gradle-plugin.git"

    plugins {
        create("rn2kmp-gradle-plugin") {
            id = "dev.rn2kmp"
            implementationClass = "dev.rn2kmp.gradle.Rn2kmpPlugin"
            displayName = "Rn2kmp"
            description = "Migrate from React Native to Kotlin Multiplatform, one component at a time."
            tags = listOf("kmp", "react-native", "ksp")
        }
    }
}

mavenPublishing {
    configure(KotlinJvm(javadocJar = JavadocJar.Empty(), sourcesJar = SourcesJar.Sources()))
    publishToMavenCentral()
    signAllPublications()
    pom {
        name.set("rn2kmp-gradle-plugin")
        description.set("Migrate from React Native to Kotlin Multiplatform, one component at a time.")
        url.set("https://github.com/rn2kmp/gradle-plugin")
        licenses {
            license {
                name.set("Apache 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
            }
        }
        developers {
            developer {
                id.set("nathanfallet")
                name.set("Nathan Fallet")
                email.set("contact@nathanfallet.me")
                url.set("https://www.nathanfallet.me")
            }
        }
        scm {
            url.set("https://github.com/rn2kmp/gradle-plugin.git")
        }
    }
}
