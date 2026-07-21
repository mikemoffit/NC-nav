plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.mikemoffit.ncnav"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mikemoffit.ncnav"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets {
        getByName("main") {
            // The HTML design concept doubles as the phone-side UI.
            assets.srcDir(rootProject.file("concept"))
        }
    }
}

dependencies {
    implementation("androidx.car.app:app:1.4.0")
}
