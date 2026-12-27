plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ciBuildNumber = (project.findProperty("ciBuildNumber") as? String)?.toIntOrNull() ?: 0
val permanentKeystoreFile = file("coloros17-dialer-signing.jks")

android {
    namespace = "com.example.coloros17dialer"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.coloros17dialer"
        minSdk = 29
        targetSdk = 35
        versionCode = 50340 + ciBuildNumber
        versionName = if (ciBuildNumber > 0) "6.0.$ciBuildNumber" else "6.0.0"
        vectorDrawables.useSupportLibrary = true
    }

    signingConfigs {
        create("permanent") {
            storeFile = permanentKeystoreFile
            storePassword = System.getenv("KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() } ?: "coloros17update"
            keyAlias = System.getenv("KEY_ALIAS")?.takeIf { it.isNotBlank() } ?: "coloros17key"
            keyPassword = System.getenv("KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: "coloros17update"
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
            if (permanentKeystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("permanent")
            }
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            if (!project.hasProperty("android.injected.signing.store.file") && permanentKeystoreFile.exists()) {
                signingConfig = signingConfigs.getByName("permanent")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = false
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.dynamicanimation:dynamicanimation:1.0.0")
    // Ghi âm hai chiều qua Shizuku (không bắt buộc cài; thiếu Shizuku app vẫn chạy bình thường).
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}


// Mặc định test lỗi không chặn build APK. CI chạy bước test riêng với -PstrictTests
// để báo lỗi rõ ràng (xem .github/workflows/build-apk.yml).
tasks.withType<Test>().configureEach {
    ignoreFailures = !project.hasProperty("strictTests")
}
