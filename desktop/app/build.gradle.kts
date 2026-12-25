import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(21)
    // The liquid-glass material (tokens, palette tint, contrast maths) is the Android app's own
    // :design-system source, compiled in here rather than copied, so both apps draw one material.
    // Only that folder: the rest of :design-system is an Android/iOS multiplatform module.
    sourceSets.named("main") {
        kotlin.srcDir("../../core/design-system/src/commonMain/kotlin/com/ozyern/exhale/designsystem/glass")
        // The lyrics engine, likewise: the Android app's shared lyrics modules (sources, matching,
        // scoring, the engine and its disk cache), compiled in so both apps run one engine. Their
        // one expect/actual pair (Unicode decomposition) is replaced by DesktopTextNormalization.kt.
        kotlin.srcDir("../../feature/lyrics/domain/src/commonMain/kotlin")
        kotlin.srcDir("../../feature/lyrics/data/src/commonMain/kotlin")
        kotlin.srcDir("../../feature/lyrics/data/src/jvmMain/kotlin")
        // How search reads titles and orders results: the Android app's own ranking.
        kotlin.srcDir("../../feature/search/domain/src/commonMain/kotlin")
        // Where a song's best part is: the Android app's own arithmetic, without its Android half.
        kotlin.srcDir("../../app/src/main/kotlin/com/ozyern/exhale/bestpart")
        // Where and how two songs are mixed: the Android app's own AutoMix planner and fade curves.
        kotlin.srcDir("../../feature/playback/domain/src/commonMain/kotlin/com/ozyern/exhale/playback")
        kotlin.exclude(
            "audio/**", "dj/**", "Playback*.kt", "AppearanceSettings.kt", "AudioStreamResolver.kt",
            "Equalizer*.kt", "PlayerCustomization.kt", "ShuffleOrderPolicy.kt", "TrackAnalysisGenerator.kt",
        )
        kotlin.exclude("**/BestParts.kt")
        kotlin.exclude("**/search/SearchHistory*.kt", "**/search/SearchSuggestionPolicy.kt", "**/providers/TextNormalization.kt", "**/providers/TextNormalization.jvm.kt")
    }
}

val onnxruntimeAll: Configuration = configurations.create("onnxruntimeAll") { isTransitive = false }

/** Copies a jar, leaving out the native libraries of every platform but Windows. */
abstract class SlimNatives : DefaultTask() {
    @get:InputFiles abstract val source: ConfigurableFileCollection
    @get:OutputFile abstract val slim: RegularFileProperty

    @TaskAction
    fun copy() {
        ZipOutputStream(slim.get().asFile.outputStream().buffered()).use { out ->
            ZipFile(source.singleFile).use { jar ->
                for (entry in jar.entries()) {
                    val name = entry.name
                    val foreign = "/native/" in name && "/native/win-x64/" !in name
                    if (entry.isDirectory || foreign || name.startsWith("_manifest/") || name.endsWith(".pdb") || name.endsWith(".lib")) continue
                    out.putNextEntry(ZipEntry(name))
                    jar.getInputStream(entry).use { it.copyTo(out) }
                    out.closeEntry()
                }
            }
        }
    }
}
val slimOnnxruntime = tasks.register<SlimNatives>("slimOnnxruntime") {
    source.from(onnxruntimeAll)
    slim.set(layout.buildDirectory.file("onnxruntime/onnxruntime-win-x64.jar"))
}

val jbrApiSealed: Configuration = configurations.create("jbrApiSealed") { isTransitive = false }

/**
 * Copies a jar with its packages unsealed. Some JetBrains Runtime builds already define com.jetbrains
 * themselves, and a sealed jar of the same package then stops the app before its window opens
 * ("sealing violation: can't seal package com.jetbrains: already defined"). Unsealed, the two coexist.
 */
abstract class Unseal : DefaultTask() {
    @get:InputFiles abstract val source: ConfigurableFileCollection
    @get:OutputFile abstract val unsealed: RegularFileProperty

    @TaskAction
    fun copy() {
        ZipOutputStream(unsealed.get().asFile.outputStream().buffered()).use { out ->
            ZipFile(source.singleFile).use { jar ->
                for (entry in jar.entries()) {
                    if (entry.isDirectory) continue
                    out.putNextEntry(ZipEntry(entry.name))
                    val bytes = jar.getInputStream(entry).use { it.readBytes() }
                    if (entry.name == "META-INF/MANIFEST.MF") {
                        val lines = String(bytes, Charsets.UTF_8).lines().filterNot { it.trim().startsWith("Sealed:", ignoreCase = true) }
                        out.write(lines.joinToString("\r\n").toByteArray(Charsets.UTF_8))
                    } else {
                        out.write(bytes)
                    }
                    out.closeEntry()
                }
            }
        }
    }
}
val unsealedJbrApi = tasks.register<Unseal>("unsealedJbrApi") {
    source.from(jbrApiSealed)
    unsealed.set(layout.buildDirectory.file("jbr-api/jbr-api-unsealed.jar"))
}
// Compose brings the sealed jar in for itself. With both on the classpath the installed app, whose class
// archive has already defined the package, fails on the sealed one before its window opens.
listOf("compileClasspath", "runtimeClasspath").forEach { name ->
    configurations.named(name) { exclude(group = "org.jetbrains.runtime", module = "jbr-api") }
}

dependencies {
    implementation(project(":innertube"))
    // Same lyrics sources as the Android app.
    implementation(project(":lrclib"))
    // The FLAC page's catalogue, shared with the Android app.
    implementation(project(":openflac"))
    implementation(project(":connect"))
    implementation(project(":betterlyrics"))
    implementation(project(":simpmusic"))
    implementation(project(":kugou"))
    // Moving covers: the Android app's Apple Music and Tidal motion-artwork lookups.
    implementation(project(":canvas"))
    // Integrations, the same modules as the Android app.
    implementation(project(":lastfm"))
    implementation(project(":kizzy"))
    // The Last.fm module's calls return ktor responses.
    implementation(libs.ktor.client.core)
    // The online lyrics sources shared with the Android app: JSON replies and Genius's pages.
    implementation(libs.ktor.serialization.json)
    implementation(libs.jsoup)
    // What the shared lyrics engine needs beyond the above.
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation("com.fleeksoft.ksoup:ksoup:0.2.6")
    // The Android app's Material 3 colour generator (pure Java), for accents and artwork theming.
    implementation("com.github.Kyant0:m3color:2026.1")

    implementation(compose.desktop.currentOs)
    implementation(libs.compose.desktop.material3)
    implementation(libs.compose.desktop.icons.core)
    // Kyant's liquid glass — the same library as the Android app; it ships a desktop target.
    implementation(libs.backdrop.desktop)
    implementation(libs.kotlinx.coroutines.swing)
    implementation(libs.coil)
    implementation(libs.coil.network.okhttp)
    implementation(libs.okhttp)
    implementation(libs.jna)
    // Reading GitHub's release list for the updates page.
    implementation(libs.json)
    // JetBrains Runtime API: a custom title bar that keeps Windows' own drag, snap and resize.
    // Does nothing on other JDKs, where the window falls back to undecorated.
    jbrApiSealed("org.jetbrains.runtime:jbr-api:1.9.0")
    implementation(files(unsealedJbrApi.flatMap { it.unsealed }))
    // Chromium for the YouTube Music sign-in window. Natives (~100 MB) download on first sign-in.
    implementation("me.friwi:jcefmaven:146.0.10")

    // The beat tracker AutoMix listens with. Its jar carries every platform's library, a hundred
    // megabytes of them; only Windows' own is kept.
    onnxruntimeAll("com.microsoft.onnxruntime:onnxruntime:1.22.0")
    implementation(files(slimOnnxruntime.flatMap { it.slim }))

    testImplementation(libs.junit)
}

// Writes the runtime classpath so Exhale can be started straight from Java without a Gradle daemon
// holding gigabytes for as long as the app is open.
tasks.register("writeRunClasspath") {
    // Locals only: the configuration cache can't serialize references back to the build script.
    val classpath = files(sourceSets.main.map { it.runtimeClasspath })
    val out = layout.buildDirectory.file("run-classpath.txt")
    inputs.files(classpath)
    outputs.file(out)
    doLast { out.get().asFile.writeText(classpath.files.joinToString(File.pathSeparator)) }
}

// The commit a build came from, for About → Information. Read through Gradle's providers so the
// configuration cache tracks it, and shipped as a resource so the installed app has it too.
val gitCommit = providers.exec {
    commandLine("git", "rev-parse", "--short", "HEAD")
    isIgnoreExitValue = true
}.standardOutput.asText.map { it.trim() }
// One version for both apps: Windows installers ride on the same GitHub releases (and tags) as the
// Android APK, and the updater compares the tag against this, so it is the Android versionName
// (version.properties is the single source for that on this branch).
val appVersion = Properties().run {
    rootProject.file("../version.properties").inputStream().use { load(it) }
    listOf("VERSION_MAJOR", "VERSION_MINOR", "VERSION_PATCH").joinToString(".") {
        getProperty(it) ?: throw GradleException("$it not found in version.properties")
    }
}
val buildInfoDir = layout.buildDirectory.dir("generated/build-info")
val writeBuildInfo = tasks.register("writeBuildInfo") {
    val out = buildInfoDir.map { it.file("exhale-build.properties") }
    val commit = gitCommit
    val version = appVersion
    inputs.property("commit", commit)
    inputs.property("version", version)
    outputs.file(out)
    doLast {
        out.get().asFile.apply {
            parentFile.mkdirs()
            writeText("commit=${commit.get()}\nversion=$version\n")
        }
    }
}
sourceSets.main { resources.srcDir(buildInfoDir) }
tasks.named<ProcessResources>("processResources") {
    // The Android app's own beat and vocal models, read from its assets rather than kept twice.
    from("../../app/src/main/assets") {
        include("beat_this_u8.onnx", "uvr_mdxnet_9482.onnx")
        into("mix")
    }
    dependsOn(writeBuildInfo)
    // The settings icons and theme pictures are the Android app's own files, so the two never drift apart.
    val android = rootProject.file("../app/src/main/res")
    from(android.resolve("drawable")) {
        include("glyph_*.xml")
        into("glyphs")
    }
    from(android.resolve("drawable-nodpi")) {
        include("settings_*.png", "exhale_about_card.webp", "exhale_about_card_doomsday.webp", "splash_exhale.png", "theme_icon_dark.webp", "welcome_icon_doomsday.webp", "welcome_icon_fruitcake.webp", "fruitcake_mark.webp")
        into("artwork")
    }
    // Photographs of songs' own pressings, for the record deck.
    from(android.resolve("drawable-nodpi")) {
        include("*_vinyl.webp")
        into("vinyl")
    }
}

tasks.test {
    // The smoke test hits YouTube and plays audio (muted); opt in with EXHALE_SMOKE=1, or with
    // -PexhaleSmoke=1 — a long-lived daemon keeps the environment it was started with, so a variable
    // exported in the shell afterwards never reaches the test.
    environment("EXHALE_SMOKE", (findProperty("exhaleSmoke") as String?) ?: System.getenv("EXHALE_SMOKE") ?: "0")
    // Which video a probe should use, when the default isn't the one being looked into.
    (findProperty("exhaleVideoId") as String?)?.let { environment("EXHALE_VIDEO_ID", it) }
    // Which album track a lossless probe should look up on its own (OpenFlacAlbumProbe).
    (findProperty("exhaleOnlyTitle") as String?)?.let { environment("EXHALE_ONLY_TITLE", it) }
    // Tests that build a DesktopPlayer save a queue, history and listens like the app does, so they
    // never get the real settings folder: a throwaway one under build/, or a copy given with
    // -PexhaleAppData=<folder>.
    val testAppData = (findProperty("exhaleAppData") as String?) ?: layout.buildDirectory.dir("test-appdata/roaming").get().asFile.absolutePath
    environment("APPDATA", testAppData)
    systemProperty("compose.application.resources.dir", rootProject.file("resources/windows").absolutePath)
    environment("LOCALAPPDATA", layout.buildDirectory.dir("test-appdata/local").get().asFile.absolutePath)
    (findProperty("exhaleMpvLog") as String?)?.let { environment("EXHALE_MPV_LOG", it) }
    (findProperty("exhaleSeed") as String?)?.let { systemProperty("exhale.seed", it) }
    (findProperty("exhaleRenderDir") as String?)?.let { environment("EXHALE_RENDER_DIR", it) }
    testLogging { showStandardStreams = true }
}

// Last.fm keys come from the same place as the Android build: local.properties, or the environment.
val localProperties = Properties().apply {
    val file = rootProject.file("../local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}
fun secret(name: String): String = localProperties.getProperty(name) ?: System.getenv(name) ?: ""

compose.desktop {
    application {
        mainClass = "com.ozyern.exhale.desktop.MainKt"
        // The installer bundles a JetBrains Runtime (with jpackage and jmods) so the installed app keeps
        // the custom title bar. EXHALE_PACKAGE_JDK points elsewhere; ~/.jdks/jbrsdk-21.0.13.1 is the default.
        val packagingJdk = System.getenv("EXHALE_PACKAGE_JDK") ?: "${System.getProperty("user.home")}/.jdks/jbrsdk-21.0.13.1"
        if (File(packagingJdk, "bin/jpackage.exe").exists() || File(packagingJdk, "bin/jpackage").exists()) javaHome = packagingJdk
        jvmArgs += listOf(
            // G1 with a short pause target. ZGC's pauses were shorter still, but it mapped the heap several
            // times over and held on to it — over a gigabyte of memory for a music player. G1 keeps pauses
            // well inside a frame, gives idle memory back to Windows, and dedupes the many repeated strings
            // YouTube responses carry.
            "-XX:+UseG1GC",
            "-XX:MaxGCPauseMillis=8",
            "-XX:G1PeriodicGCInterval=20000",
            "-XX:+UseStringDeduplication",
            // Something under the app calls System.gc() (the JDK does, to reclaim direct buffers): by
            // default that's a full, stop-everything collection — a 75 ms freeze in the middle of a
            // scroll. This makes it an ordinary concurrent cycle instead.
            "-XX:+ExplicitGCInvokesConcurrent",
            "-Xms96m",
            "-Xmx1g",
            // Direct buffers (network, audio) capped: past this the JDK collects to reclaim them
            // instead of letting native memory grow unchecked.
            "-XX:MaxDirectMemorySize=256m",
            // Hand an emptied heap back to Windows sooner; matters most on PCs with little memory.
            "-XX:MinHeapFreeRatio=10",
            "-XX:MaxHeapFreeRatio=30",
            // Compile hot code after a third of the usual calls, so the first scroll through Home and
            // the first open of the player stop running interpreted sooner.
            "-XX:CompileThresholdScaling=0.33",
            // The class archives are recorded by scripts/build-installer.ps1 and shipped, and it names the
            // app's own in Exhale.cfg. Not -XX:+AutoCreateSharedArchive: recording it on the PC made the first
            // launch after every install take ~14 s instead of ~2 s (measured), and setup replaces the app
            // folder on each update, so that slow launch came back every time.
            "-Dfile.encoding=UTF-8",
            "-Dexhale.lastfm.key=${secret("LASTFM_API_KEY")}",
            "-Dexhale.lastfm.secret=${secret("LASTFM_SECRET")}",
            // The "Desktop app" client of Exhale's Google Cloud project, for Sound Chem's copy in Google
            // Drive; see docs/google-cloud-sync.md. Without it the sign-in is left out.
            "-Dexhale.google.client=${secret("GOOGLE_DESKTOP_CLIENT_ID")}",
            "-Dexhale.google.secret=${secret("GOOGLE_DESKTOP_CLIENT_SECRET")}",
            "-Dexhale.jamendo.id=${secret("JAMENDO_CLIENT_ID")}",
            "-Dexhale.version=$appVersion",
        )

        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "Exhale"
            // MSI versions are MAJOR.MINOR.BUILD with MAJOR <= 255.
            packageVersion = appVersion
            vendor = "ozyern"
            // Shown as the app's name in Task Manager and Installed apps, so just the name.
            description = "Exhale"

            // resources/windows/libmpv-2.dll ships next to the app; see scripts/fetch-libmpv.ps1.
            appResourcesRootDir.set(rootProject.layout.projectDirectory.dir("resources"))
            modules("java.management", "java.naming", "java.sql", "jdk.crypto.ec", "jdk.management", "jdk.unsupported")

            windows {
                iconFile.set(rootProject.layout.projectDirectory.file("icons/exhale.ico"))
                menuGroup = "Exhale"
                perUserInstall = true
                dirChooser = true
                shortcut = true
                // Never change: Windows uses it to recognise a newer MSI as an upgrade.
                upgradeUuid = "7b3f2c1e-5a4d-4e8b-9c6f-2d1a0e9b8c47"
            }
        }
    }
}

// Listen Together speaks the Android app's own protocol: its message classes are compiled in from
// the shared module rather than copied, so the two apps can never drift apart on the wire.
// ServerClock is left out: it needs atomicfu, and the desktop client keeps its own simpler clock.
kotlin.sourceSets.named("main") {
    kotlin.srcDir("../../feature/listen-together/domain/src/commonMain/kotlin/com/ozyern/exhale/listentogether")
    kotlin.exclude("**/ServerClock.kt")
}
