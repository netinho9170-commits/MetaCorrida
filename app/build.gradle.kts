plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "br.com.metacorrida"
    compileSdk = 35

    defaultConfig {
        applicationId = "br.com.metacorrida"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    // Chave fixa: assim cada versão nova instala por cima da anterior, sem desinstalar
    signingConfigs {
        create("meta") {
            storeFile = file("metacorrida.keystore")
            storePassword = "metacorrida"
            keyAlias = "metacorrida"
            keyPassword = "metacorrida"
        }
    }

    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("meta") }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("meta")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    // Leitura de texto na imagem da tela (roda no celular, sem internet)
    implementation("com.google.mlkit:text-recognition:16.0.0")
}
