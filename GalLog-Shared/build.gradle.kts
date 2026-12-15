import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
}

group = "com.gallog"
version = "1.4.5"

// Isolate KMP build outputs inside each host rootProject's build directory
// so Android and Windows Gradle builds never contend on the same output folder.
layout.buildDirectory.set(rootProject.layout.buildDirectory.dir("shared-kmp"))

kotlin {
    jvm {
        testRuns["test"].executionTask.configure {
            useJUnit()
        }
    }

    sourceSets {
        val commonMain by getting {
            dependencies {
                api("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
                api("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.8.1")
            }
        }
        val jvmMain by getting {
            dependencies {
                api("com.squareup.okhttp3:okhttp:4.12.0")
                api("org.jsoup:jsoup:1.18.1")
            }
        }
        val jvmTest by getting {
            dependencies {
                implementation("junit:junit:4.13.2")
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
                implementation("com.squareup.okhttp3:mockwebserver:4.12.0")
            }
        }
    }
}

tasks.withType<KotlinJvmCompile>().configureEach {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
