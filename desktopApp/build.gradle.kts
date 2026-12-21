import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    jvm("desktop") {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        val desktopMain by getting {
            dependencies {
                implementation(project(":shared"))
                implementation(compose.desktop.currentOs)
                implementation(libs.kotlinx.coroutines.swing)
            }
        }
        val desktopTest by getting {
            dependencies {
                implementation(libs.junit)
                implementation(libs.kotlinx.coroutines.test)
            }
        }
    }
}

val syncDesktopChangelog by tasks.registering(Copy::class) {
    from(rootProject.file("CHANGELOG.md"))
    into(layout.buildDirectory.dir("generated/resources/desktopMain"))
}

kotlin.sourceSets.named("desktopMain") {
    resources.srcDir(syncDesktopChangelog.map { it.destinationDir })
}

compose.desktop {
    application {
        mainClass = "com.auraplayer.desktop.MainKt"

        nativeDistributions {
            targetFormats(
                TargetFormat.Dmg,
                TargetFormat.Msi,
                TargetFormat.Exe,
                TargetFormat.Deb
            )

            packageName = "AuraPlayer"
            packageVersion = "1.5.1"
            description = "Offline local music player with real-time PCM sound visualizer"
            vendor = "Aura Player"

            modules(
                "java.desktop",
                "java.logging",
                "java.naming",
                "java.sql",
                "jdk.unsupported"
            )

            linux {
                packageName = "aura-player"
                debMaintainer = "sanixmon@users.noreply.github.com"
                menuGroup = "AudioVideo"
                appCategory = "AudioVideo"
                iconFile.set(project.file("src/desktopMain/resources/icons/aura_player.png"))
            }

            windows {
                menuGroup = "Aura Player"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "c7d49a1e-84c2-4d3b-9b7a-63f1e5d8420a"
                iconFile.set(project.file("src/desktopMain/resources/icons/aura_player.ico"))
            }
        }
    }
}
