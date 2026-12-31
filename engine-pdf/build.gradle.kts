plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "dev.offlineoffice.pdf"
    compileSdk = 36

    defaultConfig { minSdk = 31 }
    // Stage PDFium using scripts/engines.py, then compile the modified bridge via scripts/bridge.sh.
    sourceSets["main"].jniLibs.srcDir(rootDir.resolve("third_party/pdf-prebuilt/jniLibs"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { jvmToolchain(17) }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    testImplementation(libs.junit)
}
