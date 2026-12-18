plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.garza.tortilleriaerp"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.garza.tortilleriaerp"
        minSdk = 26
        targetSdk = 34
        // Cada compilación de Actions es una versión más nueva que la
        // anterior (el workflow pasa el número de corrida). Así Android
        // nunca la rechaza por "versión igual o menor" y en
        // Ajustes > Apps > Garza ERP se ve qué compilación tiene
        // instalada cada tablet, por ejemplo 1.0-ventas-61.
        val numeroCompilacion =
            System.getenv("GARZA_VERSION_CODE")?.toIntOrNull() ?: 1
        versionCode = numeroCompilacion
        versionName = "1.0-ventas-$numeroCompilacion"

        // Tablets de mostrador: algunas económicas (Android Go) corren
        // sistema de 32 bits aunque el procesador sea de 64. Se incluyen
        // las dos arquitecturas ARM para que el mismo APK instale en
        // todas; sin esto una tablet de 32 bits puede decir
        // "No se instaló la app" aunque en el celular sí instale.
        ndk {
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
    }

    packaging {
        jniLibs {
            // Extraer las librerías nativas al instalar, como hacían
            // las versiones anteriores de Android: es lo más compatible
            // con tablets económicas.
            useLegacyPackaging = true
        }
    }

    // Firma fija de Garza: en GitHub Actions el workflow restaura
    // app/garza.p12 desde el secreto GARZA_KEYSTORE_BASE64 antes de compilar.
    // La llave nunca va en el repositorio (es publico); solo vive en Secrets.
    // Sin el archivo (compilacion local) se usa la firma de depuracion normal.
    signingConfigs {
        val garzaKeystore = file("garza.p12")
        if (garzaKeystore.exists()) {
            create("garza") {
                storeFile = garzaKeystore
                storePassword = "garza-erp"
                keyAlias = "garza"
                keyPassword = "garza-erp"
                storeType = "PKCS12"
            }
        }
    }

    buildTypes {
        debug {
            if (file("garza.p12").exists()) {
                signingConfig = signingConfigs.getByName("garza")
            }
        }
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
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")

    val composeBom = platform("androidx.compose:compose-bom:2024.09.03")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
}
