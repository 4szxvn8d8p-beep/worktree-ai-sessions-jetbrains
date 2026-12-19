import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm") version "2.5.0"
    id("org.jetbrains.intellij.platform")
}

group = "worktree"
version = providers.gradleProperty("pluginVersion").get()

// Bytecode for Java 21: runs in every IDE from 2024.3 on, also when it is built with a newer JDK.
java {
    sourceCompatibility = JavaVersion.VERSION_21
    targetCompatibility = JavaVersion.VERSION_21
}
kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_21
        // No bridge methods for interface defaults: otherwise every default of ToolWindowFactory (getIcon, getAnchor,
        // manage, …) is compiled into SessionsToolWindowFactory, and the plugin verifier reports it as internal API usage.
        jvmDefault = org.jetbrains.kotlin.gradle.dsl.JvmDefaultMode.NO_COMPATIBILITY
    }
}

dependencies {
    intellijPlatform {
        val localIde = providers.gradleProperty("platformLocalPath").orNull
        if (!localIde.isNullOrBlank()) {
            local(localIde)
        } else {
            intellijIdea(providers.gradleProperty("platformVersion"))
        }
        bundledPlugin("org.jetbrains.plugins.terminal")
    }
    testImplementation("junit:junit:4.13.2")
}

intellijPlatform {
    pluginConfiguration {
        version = providers.gradleProperty("pluginVersion")
        ideaVersion {
            sinceBuild = providers.gradleProperty("pluginSinceBuild")
            untilBuild = provider { null }
        }
        // "What's new" on the Marketplace: the section of this version in CHANGELOG.md, as simple HTML.
        val notesVersion = providers.gradleProperty("pluginVersion").get()
        changeNotes = providers.fileContents(layout.projectDirectory.file("CHANGELOG.md")).asText.map { markdown ->
            // The "## <version> …" section as HTML: list items and plain lines. Inline here (no script function),
            // so the configuration cache can store it.
            val lines = markdown.lines()
            val start = lines.indexOfFirst { it.startsWith("## ") && it.removePrefix("## ").trim().startsWith(notesVersion) }
            val body = if (start < 0) emptyList()
                else lines.drop(start + 1).takeWhile { !it.startsWith("## ") }.map { it.trim() }.filter { it.isNotEmpty() }
            val inline = { t: String ->
                t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                    .replace(Regex("`([^`]+)`"), "<code>$1</code>").replace(Regex("\\*\\*([^*]+)\\*\\*"), "<b>$1</b>")
            }
            val items = body.filter { it.startsWith("- ") }.joinToString("") { "<li>${inline(it.removePrefix("- "))}</li>" }
            val text = body.filterNot { it.startsWith("- ") }.joinToString("") { "<p>${inline(it)}</p>" }
            text + if (items.isNotEmpty()) "<ul>$items</ul>" else ""
        }
    }
    buildSearchableOptions = false

    // Secrets only from the environment, never from files in the repository.
    signing {
        certificateChain = providers.environmentVariable("CERTIFICATE_CHAIN")
        privateKey = providers.environmentVariable("PRIVATE_KEY")
        password = providers.environmentVariable("PRIVATE_KEY_PASSWORD")
    }
    publishing {
        token = providers.environmentVariable("PUBLISH_TOKEN")
    }

    // ./gradlew verifyPlugin checks compatibility with the oldest and newest supported IDEs (downloads them).
    pluginVerification {
        ides {
            create(org.jetbrains.intellij.platform.gradle.IntelliJPlatformType.IntellijIdeaCommunity, "2024.3.6")
            recommended()
        }
    }
}
