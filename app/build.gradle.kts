import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// The Kotlin-native app version. The release workflow reads these two values.
val appVersionName = "1.0.15"
val appVersionCode = 10015

val releaseKeystore: String? = System.getenv("MYMUSIC_KEYSTORE")

android {
    namespace = "com.myplayer.music"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.myplayer.music"
        minSdk = 29
        targetSdk = 35
        versionCode = appVersionCode
        versionName = appVersionName
    }

    // Signing is opt-in. CI decodes the release keystore secret into a temporary
    // file and sets MYMUSIC_KEYSTORE; a local clone without secrets still
    // builds a debug APK. Never commit a keystore or password.
    if (!releaseKeystore.isNullOrBlank()) {
        signingConfigs {
            create("release") {
                storeFile = file(releaseKeystore)
                storePassword = System.getenv("MYMUSIC_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("MYMUSIC_KEY_ALIAS")
                keyPassword = System.getenv("MYMUSIC_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (!releaseKeystore.isNullOrBlank()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation(files("libs/tsnet-android-0.3.0.aar"))

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // In-app QR pairing scanner: CameraX preview + ZXing QR decoding.
    implementation("androidx.camera:camera-core:1.4.2")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("com.google.zxing:core:3.5.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}

// tsnet-android v0.3.0 is a vendored binary. Fail the build if it ever differs
// from the SHA-256 published with that release.
val verifyTsnetAar = tasks.register("verifyTsnetAar") {
    val aar = layout.projectDirectory.file("libs/tsnet-android-0.3.0.aar").asFile
    val expected = "35cf82309c50cdf44157d481900492aa50755f111ab9c4ea3380aa176cbb7cae"
    inputs.file(aar)
    doLast {
        val actual = MessageDigest.getInstance("SHA-256")
            .digest(aar.readBytes())
            .joinToString("") { "%02x".format(it) }
        if (actual != expected) {
            throw GradleException("tsnet-android AAR SHA-256 mismatch: expected $expected, got $actual")
        }
    }
}

tasks.configureEach {
    if (name == "preBuild") dependsOn(verifyTsnetAar)
}
