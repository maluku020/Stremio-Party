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
    implementation("com.google.zxing:core:3.5.3") // QR-code van de testuitslag
    // Plaatjes
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")
    // Torrent-motor (zelfde als op Android) + de Windows-dll
    implementation("org.libtorrent4j:libtorrent4j:2.1.0-39")
    // Testrobot (src/test), zie .github/workflows/robot.yml
    testImplementation("junit:junit:4.13.2")
    @OptIn(org.jetbrains.compose.ExperimentalComposeLibrary::class)
    testImplementation(compose.uiTest)
    // De juiste dll/dylib voor het systeem waarop gebouwd wordt (Windows of Mac)
    val os = System.getProperty("os.name").lowercase()
    implementation(if (os.contains("mac")) "org.libtorrent4j:libtorrent4j-macos:2.1.0-39" else "org.libtorrent4j:libtorrent4j-windows:2.1.0-39")
}

kotlin {
    jvmToolchain(21)
}

// De testrobot heeft een eigen lege thuismap (nooit jouw login) en geen echt internet
tasks.withType<Test>().configureEach {
    val thuis = layout.buildDirectory.dir("testthuis").get().asFile
    doFirst { thuis.deleteRecursively(); thuis.mkdirs() }
    outputs.upToDateWhen { false }
    maxHeapSize = "2g"
    systemProperty("user.home", thuis.absolutePath)
    systemProperty("luku.foto", layout.buildDirectory.dir("fotos").get().asFile.absolutePath)
    systemProperty("luku.video", System.getenv("TESTVIDEO") ?: "")
    systemProperty("luku.repo", rootDir.parentFile.absolutePath)
    for (s in listOf("http", "https")) { systemProperty("$s.proxyHost", "127.0.0.1"); systemProperty("$s.proxyPort", "9") }
    systemProperty("http.nonProxyHosts", "127.0.0.1|localhost")
    testLogging {
        events("passed", "failed", "standardOut")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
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
