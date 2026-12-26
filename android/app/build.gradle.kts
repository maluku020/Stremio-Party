plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
val sleutelBestand = System.getenv("TEYFEYLUKU_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
val sleutelWachtwoord = System.getenv("TEYFEYLUKU_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }

android {
    namespace = "com.maluku.luku"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.maluku.teyfeyluku"
        minSdk = 26
        targetSdk = 34
        versionCode = buildNumber
        versionName = "0.1.$buildNumber"
        ndk {
            // Chromecast met Google TV en telefoons
            abiFilters += listOf("armeabi-v7a", "arm64-v8a")
        }
    }

    // De installatiesleutel staat NIET in de code, maar in GitHub Secrets (zie testbank/sleutel.sh).
    // Zonder sleutel komt er alleen een app zonder handtekening uit; die kan niemand installeren en die gaat niet online.
    signingConfigs {
        if (sleutelBestand != null && sleutelWachtwoord != null) create("luku") {
            storeFile = file(sleutelBestand)
            storeType = "PKCS12"
            storePassword = sleutelWachtwoord
            keyAlias = "teyfeyluku"
            keyPassword = sleutelWachtwoord
        }
    }

    buildTypes {
        release {
            // Code verkleinen en optimaliseren: maakt de app merkbaar sneller (vooral op de Chromecast)
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("luku")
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
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Speler: ExoPlayer + FFmpeg voor AC3/E-AC3/DTS-geluid
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-ui:1.5.1")
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.5.0+1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")
    // Installeert de voorgecompileerde "snelle paden" van Compose ook als de app niet uit de Play Store komt
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    implementation("com.google.zxing:core:3.5.3") // QR-code van de testuitslag
    // Torrent-motor
    implementation("org.libtorrent4j:libtorrent4j:2.1.0-39")
    implementation("org.libtorrent4j:libtorrent4j-android-arm:2.1.0-39")
    implementation("org.libtorrent4j:libtorrent4j-android-arm64:2.1.0-39")
}
