plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.yvgui.mediafilter"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.yvgui.mediafilter"
        minSdk = 26
        targetSdk = 35
        versionCode = 16
        versionName = "0.5.5"
    }

    signingConfigs {
        val releaseStoreFile = providers.gradleProperty("MEDIAFILTER_RELEASE_STORE_FILE").orNull
        if (releaseStoreFile != null) {
            create("release") {
                storeFile = file(releaseStoreFile)
                storePassword = providers.gradleProperty("MEDIAFILTER_RELEASE_STORE_PASSWORD").orNull
                keyAlias = providers.gradleProperty("MEDIAFILTER_RELEASE_KEY_ALIAS").orNull
                keyPassword = providers.gradleProperty("MEDIAFILTER_RELEASE_KEY_PASSWORD").orNull
            }
        }
    }

    // The bundled Chinese OCR model and FFmpegKit native libraries make a universal
    // APK large. Publish one package per common ABI plus the universal fallback.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // 发布签名只从本机 Gradle 属性读取；未配置时输出未签名包。
            signingConfigs.findByName("release")?.let { signingConfig = it }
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
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")

    // Real backdrop blur for the liquid-glass islands (RenderEffect on API 31+,
    // translucent fallback below). 1.1.1 is the last build on Compose 1.7 / Kotlin 2.0.
    implementation("dev.chrisbanes.haze:haze:1.1.1")

    implementation("androidx.media3:media3-transformer:1.5.1")
    implementation("androidx.media3:media3-effect:1.5.1")
    implementation("androidx.media3:media3-common:1.5.1")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")

    implementation("com.google.mediapipe:tasks-vision:0.10.14")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Offline Chinese OCR. The bundled model keeps recognition working on devices
    // without Google Play services (the target market); it adds ~15-20 MB to the APK.
    implementation("com.google.mlkit:text-recognition-chinese:16.0.1")

    // FFmpegKitNext maintained fork, Free tier (LGPL-3.0), arm64-v8a only.
    implementation(files("../libs/ffmpeg-kit-free-71-7.1.5.aar"))
    implementation("com.arthenica:smart-exception-java:0.2.1")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
