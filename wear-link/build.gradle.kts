// Exhale on a phone and Exhale on a Wear OS watch: the paths, keys and commands both apps agree on,
// and the lyric parsing the watch shows. Plain JVM Kotlin, so the phone and the watch build one copy.
plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    testImplementation(libs.junit)
}
