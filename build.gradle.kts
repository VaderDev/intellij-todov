import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.intellij.platform")
}

group = "com.github.vaderdev"
version = "1.0.0"

// scripts/sandbox-gradlew.sh sets it, so a host build in the same checkout keeps the default directory.
providers.gradleProperty("todov.buildDir").orNull?.let { layout.buildDirectory.set(file(it)) }

kotlin {
    jvmToolchain(21)
    compilerOptions {
        // The oldest supported IDE (2025.1) bundles Kotlin 2.1. Newer API or language features fail there at runtime.
        apiVersion.set(KotlinVersion.KOTLIN_2_1)
        languageVersion.set(KotlinVersion.KOTLIN_2_1)
        // Default interface methods instead of DefaultImpls bridges. A bridge in a class overrides and calls every
        // default method of a platform interface, which the Plugin Verifier reports as use of internal API.
        jvmDefault.set(JvmDefaultMode.NO_COMPATIBILITY)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")

    intellijPlatform {
        // Compile against the oldest supported platform. The plugin uses only platform APIs, so it runs in CLion.
        intellijIdeaCommunity("2025.1.7.2")
        testFramework(TestFrameworkType.Platform)
    }
}

intellijPlatform {
    // The index makes only the settings page text searchable. Building it starts a full IDE, which fails in the container.
    buildSearchableOptions = false

    pluginConfiguration {
        ideaVersion {
            sinceBuild = "251"
            untilBuild = provider { null }
        }
    }

    pluginVerification {
        ides {
            recommended()
        }
    }

    // A token from https://plugins.jetbrains.com/author/me/tokens. The first upload goes through the Marketplace website.
    publishing {
        token = providers.environmentVariable("PUBLISH_TOKEN")
    }
}
