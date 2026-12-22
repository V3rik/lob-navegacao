import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.navegador.offline"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.navegador.offline"
        minSdk = 23
        targetSdk = 35
        versionCode = 6
        versionName = "0.3.2"
        ndk { 
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
            // só para testar no emulador: gradle assembleRelease -Pemulador
            if (project.hasProperty("emulador")) abiFilters += "x86_64"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Assinado com a chave de depuração para instalar direto na multimídia (sem Play Store).
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    androidResources { noCompress += listOf("pbf", "onnx") }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

dependencies {
    // Mapa vetorial 3D offline (OpenGL ES, roda em multimídias antigas)
    implementation("org.maplibre.gl:android-sdk-opengl:13.8.0")
    // Motor da voz neural Cadu (sherpa-onnx, https://github.com/k2-fsa/sherpa-onnx, Apache 2.0)
    implementation(files("libs/sherpa-onnx-static-link-onnxruntime-1.13.8.aar"))
}
