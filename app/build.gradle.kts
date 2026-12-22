plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.duaco.pinguino"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.duaco.pinguino"
        minSdk = 31
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0.$versionCode"
        buildConfigField("String", "UPDATE_URL", "\"${System.getenv("UPDATE_URL") ?: "https://github.com/duaco/pinguinolauncher/releases/download/ultima/"}\"")
    }
    signingConfigs {
        // Llave de desarrollo fija: así cada compilación actualiza a la anterior sin desinstalar.
        // Para usar una llave propia, define KEYSTORE_FILE / KEYSTORE_PASS / KEY_ALIAS en el CI.
        create("fija") {
            storeFile = file(System.getenv("KEYSTORE_FILE") ?: "debug.keystore")
            storePassword = System.getenv("KEYSTORE_PASS") ?: "android"
            keyAlias = System.getenv("KEY_ALIAS") ?: "androiddebugkey"
            keyPassword = System.getenv("KEYSTORE_PASS") ?: "android"
        }
    }
    buildTypes {
        debug { signingConfig = signingConfigs["fija"] }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs["fija"]
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { buildConfig = true }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxHeapSize = "2g" } } }
    lint { disable += setOf("SetTextI18n", "HardcodedText"); abortOnError = true }
}

dependencies { // La app no lleva ninguna dependencia; estas son solo de pruebas.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.mockito:mockito-core:5.14.2")
}
