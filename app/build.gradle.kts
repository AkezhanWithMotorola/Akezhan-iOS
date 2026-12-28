import java.util.Properties
import java.net.URI
import java.io.FileInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.lormusic.app"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.akezhan.akehook"
        minSdk = 26
        targetSdk = 35
        // The same server as in the desktop app. It is a temporary tunnel: pass -PlorraineEndpoint=… when it moves.
        val lorraineEndpoint = providers.gradleProperty("lorraineEndpoint").orNull
            ?: "https://january-temporal-sapphire-guided.trycloudflare.com/v1/chat/completions"
        require(lorraineEndpoint.isEmpty() || URI(lorraineEndpoint).let {
            it.scheme == "https" && it.host != null && it.userInfo == null && it.query == null && it.fragment == null
        }) { "lorraineEndpoint must be an HTTPS URL without credentials or query parameters" }
        buildConfigField("String", "LORRAINE_ENDPOINT", "\"$lorraineEndpoint\"")
        // The site which gives the badges, server/verify; the author can also enter it in the app.
        val verifySite = providers.gradleProperty("akehook.verify").orNull.orEmpty()
        require(verifySite.isEmpty() || Regex("https://[a-z0-9.-]+").matches(verifySite)) { "akehook.verify must be an address like https://name.vercel.app" }
        buildConfigField("String", "VERIFY_SITE", "\"$verifySite\"")
        versionCode = 144
        versionName = "2.14.0"
    }

    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystoreProps = Properties().apply {
        if (keystorePropsFile.exists()) {
            load(FileInputStream(keystorePropsFile))
        }
    }

    signingConfigs {
        create("release") {
            storeFile = file("akehook.keystore")
            storePassword = keystoreProps.getProperty("STORE_PASSWORD", System.getenv("STORE_PASSWORD") ?: "")
            keyAlias = keystoreProps.getProperty("KEY_ALIAS", System.getenv("KEY_ALIAS") ?: "")
            keyPassword = keystoreProps.getProperty("KEY_PASSWORD", System.getenv("KEY_PASSWORD") ?: "")
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("release")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("release")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // The voice of the radio is read where it lies in the app: 80 MB on the heap are too much.
    androidResources.noCompress += listOf("radio/voice.onnx", "radio/host.onnx")

    packaging {
        // Packed, or the app would be twice as large. Only for phones and tablets: an emulator goes without the ears, and AutoMix hears the beat the simpler way there.
        jniLibs.useLegacyPackaging = true
        jniLibs.excludes += listOf("lib/x86/libonnxruntime*.so", "lib/x86_64/libonnxruntime*.so", "lib/x86_64/liblitertlm*.so", "lib/x86/libffmpegJNI.so", "lib/x86_64/libffmpegJNI.so")
    }
    compileOptions {
        // The FFmpeg decoder asks for it.
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// The screens in src/main/swift, what draws them, in src/main/swiftui, and the player in src/main/media: buildSrc translates all of it to Java.
androidComponents.onVariants { variant ->
    for ((name, folder, target) in listOf(Triple("Swift", "swift", "com.akezhan.screens"), Triple("SwiftUi", "swiftui", "com.akezhan.ui"), Triple("Media", "media", "com.akezhan.media"))) {
        val translate = tasks.register<swift2java.TranslateSwift>("translate$name" + variant.name.replaceFirstChar { it.uppercase() }) {
            from = layout.projectDirectory.dir("src/main/$folder")
            packageName = target
        }
        variant.sources.java?.addGeneratedSourceDirectory(translate, swift2java.TranslateSwift::to)
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        freeCompilerArgs.add("-Xcontext-parameters")
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("com.microsoft.onnxruntime:onnxruntime:1.23.2")
    implementation("androidx.core:core-ktx:1.19.0")
    implementation("androidx.customview:customview:1.1.0") // what a screen reader is told about a view which draws itself
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.4")
    implementation("androidx.activity:activity-compose:1.13.0")

    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")

    implementation("androidx.compose.material3:material3:1.4.0-alpha10")
    implementation("androidx.compose.material:material-icons-extended:1.7.1")

    implementation("dev.chrisbanes.haze:haze:1.7.2")

    implementation("androidx.navigation:navigation-compose:2.10.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.4")

    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-session:1.4.1")
    implementation("androidx.media3:media3-common:1.4.1")

    // FFmpeg as a decoder for ALAC, E-AC-3 (Dolby Atmos) and TrueHD (GPL-3). Built for Media3 1.3.1; it uses nothing that 1.4.1 has changed.
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.3.1+2") { isTransitive = false }
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

    // Runs mixingbyakezhan.onnx, the ears of AutoMix.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.23.2")

    // Runs Gemma, which leads the radio; its weights are loaded when the listener wants them.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.21.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
}


// The tests read the sounds and networks of the app; new ones have to be tested, too.
tasks.withType<Test>().configureEach { inputs.dir("src/main/assets").withPathSensitivity(PathSensitivity.RELATIVE) }
