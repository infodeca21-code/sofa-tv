plugins { id("com.android.application") }

android {
    namespace = "tv.sofa.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "tv.sofa.app"
        minSdk = 24          // Nvidia Shield y Xiaomi (Android TV 8+)
        targetSdk = 34
        versionCode = 13
        versionName = "2.2"
    }
    compileOptions {
        isCoreLibraryDesugaringEnabled = true   // requerido por la librería de WireGuard
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")   // firma de depuración: se instala sin cuenta
        }
    }
    buildFeatures { buildConfig = true }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
    lint { abortOnError = false }
}

dependencies {
    implementation("androidx.core:core:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("com.google.android.material:material:1.12.0")

    // Reproductor
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-datasource:1.4.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.4.1")
    implementation("androidx.media3:media3-datasource-cronet:1.4.1")
    implementation("com.google.android.gms:play-services-cronet:18.1.0")
    implementation("androidx.media3:media3-database:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    // VPN dentro de la app (Surfshark como conexión manual WireGuard)
    implementation("com.wireguard.android:tunnel:1.0.20230706")

    // Código QR para la configuración desde el móvil
    implementation("com.google.zxing:core:3.5.3")

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.3")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
