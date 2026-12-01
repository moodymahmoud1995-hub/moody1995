plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// مفتاح التوقيع بييجي من GitHub Secrets (عشان التحديثات تتسطّب فوق القديم). لو مش موجود: توقيع debug.
val ksPath: String? = System.getenv("BW_KEYSTORE")
val ksPass: String? = System.getenv("BW_KS_PASS")

android {
    namespace = "com.bawsala.mobile"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.bawsala.mobile"
        minSdk = 26
        targetSdk = 34
        versionCode = 2
        versionName = "10.0.0"
    }

    signingConfigs {
        create("release") {
            if (ksPath != null && ksPass != null) {
                storeFile = file(ksPath)
                storePassword = ksPass
                keyAlias = "bawsala"
                keyPassword = ksPass
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (ksPath != null && ksPass != null) signingConfigs.getByName("release")
                            else signingConfigs.getByName("debug")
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
        buildConfig = true
    }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0")
    implementation("com.google.zxing:core:3.5.3")
}
