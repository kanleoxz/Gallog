import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val localKeystoreProps = Properties().apply {
    val propFile = rootProject.file("keystore/keystore.properties")
    if (propFile.isFile) {
        propFile.readText(Charsets.UTF_8).trimStart('\uFEFF').reader().use { load(it) }
    }
}

android {
    namespace = "com.gallog.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.gallog.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 13
        versionName = "1.4.5"

        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        val ksPath = System.getenv("GALLOG_KEYSTORE_PATH")
            ?.takeIf { it.isNotBlank() }
            ?: localKeystoreProps.getProperty("storeFile")?.takeIf { it.isNotBlank() }
                ?.let { rootProject.file(it).absolutePath }
        val ksPass = System.getenv("GALLOG_KEYSTORE_PASSWORD")
            ?.takeIf { it.isNotBlank() }
            ?: localKeystoreProps.getProperty("storePassword")
        val keyAliasEnv = System.getenv("GALLOG_KEY_ALIAS")
            ?.takeIf { it.isNotBlank() }
            ?: localKeystoreProps.getProperty("keyAlias")
        val keyPassEnv = System.getenv("GALLOG_KEY_PASSWORD")
            ?.takeIf { it.isNotBlank() }
            ?: localKeystoreProps.getProperty("keyPassword")

        if (!ksPath.isNullOrBlank() && !ksPass.isNullOrBlank() && !keyAliasEnv.isNullOrBlank() && !keyPassEnv.isNullOrBlank() && file(ksPath).isFile) {
            create("releaseCustom") {
                storeFile = file(ksPath)
                storePassword = ksPass
                keyAlias = keyAliasEnv
                keyPassword = keyPassEnv
            }
        }
    }

    buildTypes {
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = signingConfigs.findByName("releaseCustom")
                ?: signingConfigs.getByName("debug")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

composeCompiler {
    stabilityConfigurationFile.set(rootProject.layout.projectDirectory.file("../GalLog-Shared/compose_stability.conf"))
}

dependencies {
    implementation(project(":shared"))

    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.6")
    implementation("androidx.activity:activity-compose:1.9.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")

    debugImplementation("androidx.compose.ui:ui-tooling")
}

tasks.matching { it.name == "testDebugUnitTest" || it.name == "testReleaseUnitTest" }.configureEach {
    dependsOn(":shared:jvmTest")
}
