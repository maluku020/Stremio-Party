import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    kotlin("jvm") version "2.1.20"
    id("org.jetbrains.compose") version "1.7.3"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.20"
}

group = "com.maluku.luku"
version = "1.0.0"

dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation(compose.materialIconsExtended)
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.9.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.json:json:20240303")
    // Video: VLC (zit in de installatie)
    implementation("uk.co.caprica:vlcj:4.8.2")
    // Nieuwere JNA: oudere versies crashen op Macs met Apple-chip bij terugroepen vanuit VLC
    implementation("net.java.dev.jna:jna:5.17.0")
    implementation("net.java.dev.jna:jna-platform:5.17.0")
    // Plaatjes
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")
    // Torrent-motor (zelfde als op Android) + de Windows-dll
    implementation("org.libtorrent4j:libtorrent4j:2.1.0-39")
    // De juiste dll/dylib voor het systeem waarop gebouwd wordt (Windows of Mac)
    val os = System.getProperty("os.name").lowercase()
    implementation(if (os.contains("mac")) "org.libtorrent4j:libtorrent4j-macos:2.1.0-39" else "org.libtorrent4j:libtorrent4j-windows:2.1.0-39")
}

kotlin {
    jvmToolchain(21)
}

compose.desktop {
    application {
        mainClass = "com.maluku.luku.MainKt"
        jvmArgs += listOf("-Xmx2g", "-Dfile.encoding=UTF-8")
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Dmg)
            packageName = "Teyfey Luku"
            // Elke build een hoger nummer, anders installeert de MSI niet over de oude heen
            packageVersion = "1.0.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"
            macOS {
                bundleID = "com.maluku.teyfeyluku"
                iconFile.set(project.file("icon.icns"))
                // Mac-versienummers moeten met 1 of hoger beginnen; zelfde schema als Windows
                packageVersion = "1.0.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"
                dmgPackageVersion = "1.0.${System.getenv("GITHUB_RUN_NUMBER") ?: "0"}"
            }
            vendor = "MALUKU"
            description = "Teyfey Luku: films en series kijken, ook samen"
            includeAllModules = true
            // VLC (libvlc + plugins) wordt hier door de GitHub-workflow in gezet
            appResourcesRootDir.set(project.layout.projectDirectory.dir("appresources"))
            windows {
                iconFile.set(project.file("icon.ico"))
                menu = true
                menuGroup = "Teyfey Luku"
                shortcut = true
                dirChooser = true
                perUserInstall = true
                upgradeUuid = "3f1c9a52-7d4e-4b8a-9e21-5c6d7a8b9f10"
            }
        }
    }
}
