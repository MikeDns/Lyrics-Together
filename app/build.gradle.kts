import java.net.URI
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipFile

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Clé de signature locale, jamais versionnée : sans elle, l'APK release n'est pas signé.
val signature = Properties().apply {
    rootProject.file("signature.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

// Moteur de transcription (sherpa-onnx, licence Apache 2.0), pris à sa version publiée et vérifié.
val engineVersion = "2.0.4"
val engineAbis = listOfNotNull("arm64-v8a", "x86_64".takeIf { project.hasProperty("emulateur") })
val engineDir = layout.buildDirectory.dir("moteur").get().asFile
val engine = tasks.register("moteur") {
    val files = listOf(
        Triple("moteur.aar", "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$engineVersion/sherpa-onnx-$engineVersion.aar", "1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc"),
        Triple("c-api.h", "https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/v$engineVersion/sherpa-onnx/c-api/c-api.h", "584fab7e0a2e5efc2655fcf181f5949bf2fb506fbec0994c042cdf57b3ed277b"))
    val dir = engineDir
    val abis = engineAbis
    inputs.property("version", engineVersion); inputs.property("abis", abis); outputs.dir(dir)
    doLast {
        for ((name, url, sha) in files) {
            val f = File(dir, name)
            URI(url).toURL().openStream().use { i -> f.outputStream().use { i.copyTo(it) } }
            val sum = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
            if (sum != sha) { f.delete(); throw GradleException("$name : empreinte inattendue") }
        }
        // Une construction pour émulateur laisserait sinon ses bibliothèques dans la version suivante.
        File(dir, "jniLibs").deleteRecursively()
        ZipFile(File(dir, "moteur.aar")).use { z ->
            for (abi in abis) for (lib in listOf("libonnxruntime.so", "libsherpa-onnx-c-api.so")) {
                val out = File(dir, "jniLibs/$abi/$lib").apply { parentFile.mkdirs() }
                z.getInputStream(z.getEntry("jni/$abi/$lib")).use { i -> out.outputStream().use { i.copyTo(it) } }
            }
        }
    }
}
tasks.configureEach { if (name.startsWith("configureCMake") || name.endsWith("JniLibFolders") || name.startsWith("generateJsonModel")) dependsOn(engine) }

android {
    namespace = "com.lyricpilote.app"
    compileSdk = 36
    ndkVersion = "27.2.12479018"
    externalNativeBuild.cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" }
    sourceSets["main"].jniLibs.srcDir(File(engineDir, "jniLibs"))
    defaultConfig {
        applicationId = "com.lyricpilote.app"
        minSdk = 21
        targetSdk = 36
        versionCode = 8
        versionName = "0.6.2"
        // Seul le pont est limité aux 64 bits : filtrer l'appli entière l'interdirait aux vieux téléphones.
        externalNativeBuild.cmake { abiFilters += engineAbis; arguments += "-DMOTEUR=$engineDir" }
    }
    if (signature.isNotEmpty()) signingConfigs.create("release") {
        storeFile = rootProject.file(signature.getProperty("storeFile"))
        storePassword = signature.getProperty("storePassword")
        keyAlias = signature.getProperty("keyAlias")
        keyPassword = signature.getProperty("keyPassword")
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        all { it.maxHeapSize = "2g"; it.setForkEvery(1); it.maxParallelForks = 3; it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            System.getenv("LYRIC_ENGINE_LIB")?.let { d -> it.systemProperty("java.library.path", d) } }
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.media3:media3-exoplayer:1.6.1")
    implementation("androidx.media3:media3-session:1.6.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.robolectric:robolectric:4.16")
    testImplementation(platform("androidx.compose:compose-bom:2025.05.01"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.50.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.50.0")
}
