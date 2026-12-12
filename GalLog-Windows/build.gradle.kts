import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm") version "2.0.21"
    id("org.jetbrains.compose") version "1.7.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21"
    id("org.jetbrains.kotlin.plugin.serialization") version "2.0.21"
}

group = "com.gallog"
version = "1.4.1"

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.18.1")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.8.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}

tasks.test {
    useJUnit()
}

compose.desktop {
    application {
        mainClass = "com.gallog.desktop.MainKt"

        jvmArgs += listOf(
            "-Dfile.encoding=UTF-8",
            "-Dsun.java2d.dpiaware=true"
        )

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "GalLog"
            packageVersion = "1.4.1"
            description = "GalLog - Galgame Playtime & Route Manager"
            vendor = "GalLog"
            copyright = "Copyright (c) 2026 GalLog"

            modules(
                "java.base",
                "java.desktop",
                "java.instrument",
                "java.logging",
                "java.management",
                "java.naming",
                "java.net.http",
                "java.xml",
                "jdk.crypto.cryptoki",
                "jdk.crypto.ec",
                "jdk.localedata",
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

val stagePortableJars by tasks.registering(Sync::class) {
    dependsOn(tasks.jar)
    from(tasks.jar.flatMap { it.archiveFile })
    from(configurations.runtimeClasspath)
    into(layout.buildDirectory.dir("portable/input"))
}

val packagePortableApp by tasks.registering(Exec::class) {
    group = "compose desktop"
    description = "Creates a standalone self-contained Windows GalLog.exe app image without requiring WiX."
    dependsOn(stagePortableJars, "createRuntimeImage")

    val inputDir = layout.buildDirectory.dir("portable/input")
    val destDir = layout.buildDirectory.dir("portable/app")
    val runtimeImageDir = layout.buildDirectory.dir("compose/tmp/main/runtime")
    val mainJarName = tasks.jar.flatMap { it.archiveFileName }
    val iconFile = layout.projectDirectory.file("src/main/resources/icon.ico")
    val jpackageBin = File(System.getProperty("java.home"), "bin/jpackage.exe")

    inputs.dir(inputDir)
    inputs.dir(runtimeImageDir)
    inputs.file(iconFile)
    outputs.dir(destDir.map { it.dir("GalLog") })

    doFirst {
        val outAppDir = destDir.get().dir("GalLog").asFile
        if (outAppDir.exists()) {
            outAppDir.deleteRecursively()
        }
        destDir.get().asFile.mkdirs()

        commandLine(
            jpackageBin.absolutePath,
            "--type", "app-image",
            "--name", "GalLog",
            "--app-version", project.version.toString(),
            "--vendor", "GalLog",
            "--description", "GalLog - Galgame Playtime & Route Manager",
            "--icon", iconFile.asFile.absolutePath,
            "--input", inputDir.get().asFile.absolutePath,
            "--main-jar", mainJarName.get(),
            "--main-class", "com.gallog.desktop.MainKt",
            "--runtime-image", runtimeImageDir.get().asFile.absolutePath,
            "--dest", destDir.get().asFile.absolutePath,
            "--java-options", "-Dfile.encoding=UTF-8",
            "--java-options", "-Dsun.java2d.dpiaware=true"
        )
    }
}

val packagePortableZip by tasks.registering(Zip::class) {
    group = "compose desktop"
    description = "Packages the standalone Windows GalLog app image into a portable ZIP archive."
    dependsOn(packagePortableApp)
    archiveBaseName.set("GalLog")
    archiveVersion.set(project.version.toString())
    archiveClassifier.set("Windows-Portable")
    destinationDirectory.set(layout.buildDirectory.dir("portable"))
    from(layout.buildDirectory.dir("portable/app"))
}
