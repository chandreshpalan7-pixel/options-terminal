plugins {
    id("com.android.application")
}

android {
    namespace = "com.cachandreshpalan.optionsterminal"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.cachandreshpalan.optionsterminal"
        minSdk = 24
        targetSdk = 36
        versionCode = 67
        versionName = "6.7"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
}

dependencies {
    implementation(platform("org.jetbrains.kotlin:kotlin-bom:1.8.22"))
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.core:core:1.15.0")
    implementation("androidx.webkit:webkit:1.12.1")
}
