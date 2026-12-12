plugins {
    id("com.android.library")
}

// Native DSP kernels (Rust). Same toolchain layout as :spotify. When the toolchain is
// missing the build task is skipped, no .so is packaged, and NativeDsp.available is false:
// every caller then runs its Kotlin path, so the app works either way.
val nativeJniOut = layout.buildDirectory.dir("generated/jniLibs")

android {
    namespace = "com.ozyern.exhale.dsp"
    sourceSets { getByName("main") { jniLibs.srcDir(file("build/generated/jniLibs")) } }
    compileSdk = 37
    defaultConfig {
        minSdk = 26
        consumerProguardFiles("consumer-rules.pro")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

kotlin { jvmToolchain(21) }

val cargoHome = rootProject.file(".tools/cargo")
val rustupHome = rootProject.file(".tools/rustup")
val cargoExe = File(cargoHome, "bin/cargo.exe").takeIf { it.exists() } ?: File(cargoHome, "bin/cargo")
val androidSdk = System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
    ?: File(System.getProperty("user.home"), "AppData/Local/Android/Sdk").path
val ndkDir = File(androidSdk, "ndk").listFiles()?.filter { it.isDirectory }?.maxByOrNull { it.name }
val nativePath = (listOf(File(cargoHome, "bin").path) + System.getenv("PATH").orEmpty().split(File.pathSeparator))
    .joinToString(File.pathSeparator)
val buildDspNative = tasks.register<Exec>("buildDspNative") {
    enabled = cargoExe.exists() && File(cargoHome, "bin/cargo-ndk.exe").exists() && ndkDir != null
    workingDir = file("native")
    inputs.dir("native/src")
    inputs.files("native/Cargo.toml")
    outputs.dir(nativeJniOut)
    environment("PATH", nativePath)
    environment("CARGO_HOME", cargoHome.path)
    environment("RUSTUP_HOME", rustupHome.path)
    environment("ANDROID_NDK_HOME", ndkDir?.path ?: "")
    commandLine(cargoExe.path, "ndk", "-t", "arm64-v8a", "-o", nativeJniOut.get().asFile.path, "build", "--release")
}
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("JniLibFolders") }.configureEach { dependsOn(buildDspNative) }
