import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Chave de assinatura definitiva: fica fora do projeto. O caminho do arquivo com a senha vem de
// local.properties (chave.arquivo=...). Sem ela, o APK sai com a chave de depuração, só para testes.
val chave = Properties().apply {
    val local = Properties()
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { local.load(it) }
    local.getProperty("chave.arquivo")?.let { c -> file(c).inputStream().use { load(it) } }
}

android {
    namespace = "com.navegador.offline"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.navegador.offline"
        minSdk = 23
        targetSdk = 35
        versionCode = 7
        versionName = "0.3.3"
        ndk { 
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
            // só para testar no emulador: gradle assembleRelease -Pemulador
            if (project.hasProperty("emulador")) abiFilters += "x86_64"
        }
    }

    if (!chave.isEmpty) signingConfigs.create("definitiva") {
        storeFile = file(chave.getProperty("storeFile"))
        storePassword = chave.getProperty("storePassword")
        keyAlias = chave.getProperty("keyAlias")
        keyPassword = chave.getProperty("keyPassword")
        enableV1Signing = true
        enableV2Signing = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName(if (chave.isEmpty) "debug" else "definitiva")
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
