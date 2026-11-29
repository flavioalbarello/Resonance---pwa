plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.bassstudio"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.bassstudio"
        minSdk = 26
        targetSdk = 36
        // Versione dall'ora dell'ultimo commit: cresce sempre, uguale ovunque.
        val t = providers.exec { commandLine("git", "log", "-1", "--format=%ct"); isIgnoreExitValue = true }
            .standardOutput.asText.map { it.trim().toLongOrNull() ?: (System.currentTimeMillis() / 1000) }.get()
        versionCode = ((t - 1_767_225_600L) / 60).toInt().coerceAtLeast(1)
        versionName = "0.1." + versionCode
    }

    // La chiave di firma non sta mai nel repository: arriva dall'ambiente.
    val ks = System.getenv("BASS_KEYSTORE")?.let { file(it) }?.takeIf { it.exists() }
    signingConfigs {
        if (ks != null) create("bass") {
            storeFile = ks
            storePassword = System.getenv("BASS_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("BASS_KEY_ALIAS") ?: "bass"
            keyPassword = System.getenv("BASS_KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("bass")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all { it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2") }
        }
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.serialization.json)
    implementation(libs.coroutines.android)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test)
    debugImplementation(libs.compose.ui.test.manifest)
}
