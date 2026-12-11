import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Firma para Google Play: se lee de keystore.properties (no se sube a ningún sitio). Ver PLAY_STORE.md.
val keyProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

android {
    namespace = "com.lluvia.nocturna"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.lluvia.nocturna"
        minSdk = 26
        targetSdk = 36
        versionCode = 7
        versionName = "2.5"
    }

    signingConfigs {
        if (keyProps.isNotEmpty()) create("release") {
            storeFile = rootProject.file(keyProps.getProperty("storeFile"))
            storePassword = keyProps.getProperty("storePassword")
            keyAlias = keyProps.getProperty("keyAlias")
            keyPassword = keyProps.getProperty("keyPassword")
        }
    }

    /*
     * Dos versiones del mismo código:
     *  - play: la de Google Play, con Plus y propinas por Google Play Billing (src/play).
     *  - foss: la libre (APK de GitHub, F-Droid), sin bibliotecas de Google y con Plus incluido (src/foss).
     */
    flavorDimensions += "store"
    productFlavors {
        create("play") { dimension = "store" }
        create("foss") { dimension = "store" }
    }

    buildTypes {
        release {
            // R8: achica el APK y quita código sin usar. Las reglas propias van en proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (keyProps.isNotEmpty()) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    "playImplementation"("com.android.billingclient:billing:9.2.1")
    testImplementation("junit:junit:4.13.2")
    // org.json real para los tests (en los tests locales el de Android viene vacío).
    testImplementation("org.json:json:20240303")
}
