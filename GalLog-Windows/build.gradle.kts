import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.kotlin.multiplatform") version "2.0.21" apply false
    id("org.jetbrains.compose") version "1.7.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21"
}

group = "com.gallog"
version = "1.4.5"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

composeCompiler {
    stabilityConfigurationFile.set(rootProject.layout.projectDirectory.file("../GalLog-Shared/compose_stability.conf"))
}

dependencies {
    implementation(project(":shared"))

    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}

tasks.test {
    useJUnit()
    dependsOn(":shared:jvmTest")
}

compose.desktop {
    application {
        mainClass = "com.gallog.desktop.MainKt"

        jvmArgs += listOf(
            "-Dfile.encoding=UTF-8",
            "-Dsun.java2d.dpiaware=true"
        )

        buildTypes.release.proguard {
            version.set("7.6.0")
            isEnabled.set(true)
            optimize.set(false)
            obfuscate.set(false)
            configurationFiles.from(project.file("compose-desktop.pro"))
        }

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "GalLog"
            packageVersion = "1.4.5"
            description = "GalLog - Galgame Playtime & Route Manager"
            vendor = "GalLog"
            copyright = "Copyright (c) 2026 GalLog"

            // Minimal jdeps-verified JRE modules (drops ~35MB jdk.localedata + unused JMX/XML/JNDI modules)
            modules(
                "java.base",
                "java.desktop",
                "java.logging",
                "jdk.crypto.ec",
                "jdk.unsupported"
            )

            windows {
                iconFile.set(project.file("src/main/resources/icon.ico"))
                menu = true
                menuGroup = "GalLog"
                shortcut = true
                perUserInstall = true
                upgradeUuid = "7E6A94D1-4B2C-4C3A-9D8E-2F1A6C5B8E90"
            }
        }
    }
}

val packagePortableZip by tasks.registering(Zip::class) {
    group = "compose desktop"
    description = "Packages the ProGuard-shrunk standalone Windows GalLog app image into a portable ZIP archive."
    dependsOn("createReleaseDistributable")
    archiveBaseName.set("GalLog")
    archiveVersion.set(project.version.toString())
    archiveClassifier.set("Windows-Portable")
    destinationDirectory.set(layout.buildDirectory.dir("portable"))
    entryCompression = ZipEntryCompression.DEFLATED
    from(layout.buildDirectory.dir("compose/binaries/main-release/app"))
}
