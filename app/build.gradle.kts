plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.ultimate"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    // Local AI: a small JNI bridge to Cactus Needle. The engine is fetched by scripts/fetch-needle.sh; without it the
    // bridge builds as a stub and the feature says so.
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt"); version = "3.22.1" } }

    // Screens are drawn in a simulated Android in unit tests, which needs the merged manifest and resources.
    testOptions { unitTests { isIncludeAndroidResources = true } }

    defaultConfig {
        applicationId = "app.ultimate"
        minSdk = 29
        targetSdk = 36
        // Google Play and newer phones need native code that also loads with 16 KB memory pages; this NDK only builds it that way when asked.
        externalNativeBuild { cmake { arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON" } }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // CI companion builds supply their own increasing code; local builds stay above every companion default.
        versionCode = System.getenv("COMPANION_VERSION_CODE")?.toIntOrNull() ?: 323
        versionName = "4.15.0"
    }

    // One codebase, several apps. Each edition switches tools on with HAS_* flags; constants let R8 drop the others entirely.
    // A single-tool edition makes that tool its own home screen.
    // Build one with e.g. `gradle :app:assembleSqueezeRelease`. Add an edition by copying a block and its src/<edition>/ folder.
    flavorDimensions += "edition"
    productFlavors {
        create("ultimate") {
            dimension = "edition"
            applicationId = "app.ultimate"
            externalNativeBuild { cmake { arguments += listOf("-DWITH_NEEDLE=ON", "-DANDROID_STL=c++_static") } }
            buildConfigField("boolean", "HAS_LOCAL_AI", "true")
            resValue("string", "app_name", "Ultimate")
            buildConfigField("boolean", "HAS_SQUEEZE", "true")
            buildConfigField("boolean", "HAS_AUDIO", "true")
            buildConfigField("boolean", "HAS_PLUCK", "true")
            buildConfigField("boolean", "HAS_SOUND", "true")
            buildConfigField("boolean", "HAS_TRAFFIC", "false")
            buildConfigField("boolean", "HAS_STUDIO", "true")
            buildConfigField("boolean", "HAS_CHECKUP", "true")
            buildConfigField("boolean", "HAS_AI", "false")
            buildConfigField("boolean", "HAS_NETWORK", "false")
            buildConfigField("boolean", "HAS_SENSORS", "true")
            buildConfigField("boolean", "HAS_RECORDER", "true")
            buildConfigField("boolean", "HAS_PHOTOS", "true")
            buildConfigField("boolean", "HAS_PROMPTER", "true")
            buildConfigField("boolean", "HAS_SEND", "false")
            buildConfigField("boolean", "HAS_SCREENTIME", "true")
            buildConfigField("boolean", "HAS_FILES", "true")
            buildConfigField("boolean", "HAS_INBOX", "true")
            buildConfigField("boolean", "HAS_CLIPS", "true")
            buildConfigField("boolean", "HAS_TERMINAL", "true")
            buildConfigField("boolean", "HAS_ORB", "true")
            buildConfigField("boolean", "HAS_RULES", "true")
            buildConfigField("boolean", "HAS_FOOTPRINT", "true")
            buildConfigField("boolean", "HAS_FOCUS", "true")
            buildConfigField("boolean", "HAS_EDGE_GESTURES", "true")
        }
        // The full toolbox plus the traffic inspector. Needs the internet permission, so it is a separate app from the offline Ultimate.
        create("ultimateplus") {
            proguardFile("src/ultimateplus/java/app/ultimate/ssh/mina-rules.pro")
            dimension = "edition"
            externalNativeBuild { cmake { arguments += listOf("-DWITH_NEEDLE=ON", "-DANDROID_STL=c++_static") } }
            buildConfigField("boolean", "HAS_LOCAL_AI", "true")
            val orbitPreview = providers.gradleProperty("orbitPreview").orNull == "true"
            val companion = providers.gradleProperty("companionBuild").orNull == "true"
            applicationId = when { orbitPreview -> "app.ultimate.orbitpreview"; companion -> "app.ultimate.companion"; else -> "app.ultimate.plus" }
            resValue("string", "app_name", when { orbitPreview -> "Ultimate Orbit Preview"; companion -> "Ultimate Companion"; else -> "Ultimate+" })
            buildConfigField("boolean", "HAS_SQUEEZE", "true")
            buildConfigField("boolean", "HAS_AUDIO", "true")
            buildConfigField("boolean", "HAS_PLUCK", "true")
            buildConfigField("boolean", "HAS_SOUND", "true")
            buildConfigField("boolean", "HAS_TRAFFIC", "true")
            buildConfigField("boolean", "HAS_STUDIO", "true")
            buildConfigField("boolean", "HAS_CHECKUP", "true")
            buildConfigField("boolean", "HAS_AI", "true")
            buildConfigField("boolean", "HAS_NETWORK", "true")
            buildConfigField("boolean", "HAS_SENSORS", "true")
            buildConfigField("boolean", "HAS_RECORDER", "true")
            buildConfigField("boolean", "HAS_PHOTOS", "true")
            buildConfigField("boolean", "HAS_PROMPTER", "true")
            buildConfigField("boolean", "HAS_SEND", "true")
            buildConfigField("boolean", "HAS_SCREENTIME", "true")
            buildConfigField("boolean", "HAS_FILES", "true")
            buildConfigField("boolean", "HAS_INBOX", "true")
            buildConfigField("boolean", "HAS_CLIPS", "true")
            buildConfigField("boolean", "HAS_TERMINAL", "true")
            buildConfigField("boolean", "HAS_ORB", "true")
            buildConfigField("boolean", "HAS_RULES", "true")
            buildConfigField("boolean", "HAS_FOOTPRINT", "true")
            buildConfigField("boolean", "HAS_FOCUS", "true")
            buildConfigField("boolean", "HAS_EDGE_GESTURES", "true")
        }
        create("studio") {
            buildConfigField("boolean", "HAS_EDGE_GESTURES", "false")
            buildConfigField("boolean", "HAS_LOCAL_AI", "false")
            dimension = "edition"
            applicationId = "app.ultimate.studio"
            resValue("string", "app_name", "Studio")
            buildConfigField("boolean", "HAS_SQUEEZE", "false")
            buildConfigField("boolean", "HAS_AUDIO", "false")
            buildConfigField("boolean", "HAS_PLUCK", "false")
            buildConfigField("boolean", "HAS_SOUND", "false")
            buildConfigField("boolean", "HAS_TRAFFIC", "false")
            buildConfigField("boolean", "HAS_STUDIO", "true")
            buildConfigField("boolean", "HAS_CHECKUP", "false")
            buildConfigField("boolean", "HAS_AI", "false")
            buildConfigField("boolean", "HAS_NETWORK", "false")
            buildConfigField("boolean", "HAS_SENSORS", "false")
            buildConfigField("boolean", "HAS_RECORDER", "false")
            buildConfigField("boolean", "HAS_PHOTOS", "false")
            buildConfigField("boolean", "HAS_PROMPTER", "false")
            buildConfigField("boolean", "HAS_SEND", "false")
            buildConfigField("boolean", "HAS_SCREENTIME", "false")
            buildConfigField("boolean", "HAS_FILES", "false")
            buildConfigField("boolean", "HAS_INBOX", "false")
            buildConfigField("boolean", "HAS_CLIPS", "false")
            buildConfigField("boolean", "HAS_TERMINAL", "false")
            buildConfigField("boolean", "HAS_ORB", "false")
            buildConfigField("boolean", "HAS_RULES", "false")
            buildConfigField("boolean", "HAS_FOOTPRINT", "false")
            buildConfigField("boolean", "HAS_FOCUS", "false")
        }
        create("traffic") {
            buildConfigField("boolean", "HAS_EDGE_GESTURES", "false")
            buildConfigField("boolean", "HAS_LOCAL_AI", "false")
            dimension = "edition"
            applicationId = "app.ultimate.traffic"
            resValue("string", "app_name", "Traffic Inspector")
            buildConfigField("boolean", "HAS_SQUEEZE", "false")
            buildConfigField("boolean", "HAS_AUDIO", "false")
            buildConfigField("boolean", "HAS_PLUCK", "false")
            buildConfigField("boolean", "HAS_SOUND", "false")
            buildConfigField("boolean", "HAS_TRAFFIC", "true")
            buildConfigField("boolean", "HAS_STUDIO", "false")
            buildConfigField("boolean", "HAS_CHECKUP", "false")
            buildConfigField("boolean", "HAS_AI", "false")
            buildConfigField("boolean", "HAS_NETWORK", "false")
            buildConfigField("boolean", "HAS_SENSORS", "false")
            buildConfigField("boolean", "HAS_RECORDER", "false")
            buildConfigField("boolean", "HAS_PHOTOS", "false")
            buildConfigField("boolean", "HAS_PROMPTER", "false")
            buildConfigField("boolean", "HAS_SEND", "false")
            buildConfigField("boolean", "HAS_SCREENTIME", "false")
            buildConfigField("boolean", "HAS_FILES", "false")
            buildConfigField("boolean", "HAS_INBOX", "false")
            buildConfigField("boolean", "HAS_CLIPS", "false")
            buildConfigField("boolean", "HAS_TERMINAL", "false")
            buildConfigField("boolean", "HAS_ORB", "false")
            buildConfigField("boolean", "HAS_RULES", "false")
            buildConfigField("boolean", "HAS_FOOTPRINT", "false")
            buildConfigField("boolean", "HAS_FOCUS", "false")
        }
        create("squeeze") {
            buildConfigField("boolean", "HAS_EDGE_GESTURES", "false")
            buildConfigField("boolean", "HAS_LOCAL_AI", "false")
            dimension = "edition"
            applicationId = "app.squeeze"
            resValue("string", "app_name", "Squeeze")
            buildConfigField("boolean", "HAS_SQUEEZE", "true")
            buildConfigField("boolean", "HAS_AUDIO", "false")
            buildConfigField("boolean", "HAS_PLUCK", "false")
            buildConfigField("boolean", "HAS_SOUND", "false")
            buildConfigField("boolean", "HAS_TRAFFIC", "false")
            buildConfigField("boolean", "HAS_STUDIO", "false")
            buildConfigField("boolean", "HAS_CHECKUP", "false")
            buildConfigField("boolean", "HAS_AI", "false")
            buildConfigField("boolean", "HAS_NETWORK", "false")
            buildConfigField("boolean", "HAS_SENSORS", "false")
            buildConfigField("boolean", "HAS_RECORDER", "false")
            buildConfigField("boolean", "HAS_PHOTOS", "false")
            buildConfigField("boolean", "HAS_PROMPTER", "false")
            buildConfigField("boolean", "HAS_SEND", "false")
            buildConfigField("boolean", "HAS_SCREENTIME", "false")
            buildConfigField("boolean", "HAS_FILES", "false")
            buildConfigField("boolean", "HAS_INBOX", "false")
            buildConfigField("boolean", "HAS_CLIPS", "false")
            buildConfigField("boolean", "HAS_TERMINAL", "false")
            buildConfigField("boolean", "HAS_ORB", "false")
            buildConfigField("boolean", "HAS_RULES", "false")
            buildConfigField("boolean", "HAS_FOOTPRINT", "false")
            buildConfigField("boolean", "HAS_FOCUS", "false")
        }
        create("audio") {
            buildConfigField("boolean", "HAS_EDGE_GESTURES", "false")
            buildConfigField("boolean", "HAS_LOCAL_AI", "false")
            dimension = "edition"
            applicationId = "app.ultimate.audio"
            resValue("string", "app_name", "Video to Audio")
            buildConfigField("boolean", "HAS_SQUEEZE", "false")
            buildConfigField("boolean", "HAS_AUDIO", "true")
            buildConfigField("boolean", "HAS_PLUCK", "false")
            buildConfigField("boolean", "HAS_SOUND", "false")
            buildConfigField("boolean", "HAS_TRAFFIC", "false")
            buildConfigField("boolean", "HAS_STUDIO", "false")
            buildConfigField("boolean", "HAS_CHECKUP", "false")
            buildConfigField("boolean", "HAS_AI", "false")
            buildConfigField("boolean", "HAS_NETWORK", "false")
            buildConfigField("boolean", "HAS_SENSORS", "false")
            buildConfigField("boolean", "HAS_RECORDER", "false")
            buildConfigField("boolean", "HAS_PHOTOS", "false")
            buildConfigField("boolean", "HAS_PROMPTER", "false")
            buildConfigField("boolean", "HAS_SEND", "false")
            buildConfigField("boolean", "HAS_SCREENTIME", "false")
            buildConfigField("boolean", "HAS_FILES", "false")
            buildConfigField("boolean", "HAS_INBOX", "false")
            buildConfigField("boolean", "HAS_CLIPS", "false")
            buildConfigField("boolean", "HAS_TERMINAL", "false")
            buildConfigField("boolean", "HAS_ORB", "false")
            buildConfigField("boolean", "HAS_RULES", "false")
            buildConfigField("boolean", "HAS_FOOTPRINT", "false")
            buildConfigField("boolean", "HAS_FOCUS", "false")
        }
        create("pluck") {
            buildConfigField("boolean", "HAS_EDGE_GESTURES", "false")
            buildConfigField("boolean", "HAS_LOCAL_AI", "false")
            dimension = "edition"
            applicationId = "app.pluck"
            resValue("string", "app_name", "Pluck")
            buildConfigField("boolean", "HAS_SQUEEZE", "false")
            buildConfigField("boolean", "HAS_AUDIO", "false")
            buildConfigField("boolean", "HAS_PLUCK", "true")
            buildConfigField("boolean", "HAS_SOUND", "false")
            buildConfigField("boolean", "HAS_TRAFFIC", "false")
            buildConfigField("boolean", "HAS_STUDIO", "false")
            buildConfigField("boolean", "HAS_CHECKUP", "false")
            buildConfigField("boolean", "HAS_AI", "false")
            buildConfigField("boolean", "HAS_NETWORK", "false")
            buildConfigField("boolean", "HAS_SENSORS", "false")
            buildConfigField("boolean", "HAS_RECORDER", "false")
            buildConfigField("boolean", "HAS_PHOTOS", "false")
            buildConfigField("boolean", "HAS_PROMPTER", "false")
            buildConfigField("boolean", "HAS_SEND", "false")
            buildConfigField("boolean", "HAS_SCREENTIME", "false")
            buildConfigField("boolean", "HAS_FILES", "false")
            buildConfigField("boolean", "HAS_INBOX", "false")
            buildConfigField("boolean", "HAS_CLIPS", "false")
            buildConfigField("boolean", "HAS_TERMINAL", "false")
            buildConfigField("boolean", "HAS_ORB", "false")
            buildConfigField("boolean", "HAS_RULES", "false")
            buildConfigField("boolean", "HAS_FOOTPRINT", "false")
            buildConfigField("boolean", "HAS_FOCUS", "false")
        }
    }

    // Releases are signed with the project's permanent key when CI provides it (GitHub secrets), so every published
    // APK can update the last one. Local builds fall back to the debug key and cannot update a published install.
    signingConfigs {
        System.getenv("ULTIMATE_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }?.let { path ->
            create("release") {
                storeFile = file(path)
                storePassword = System.getenv("ULTIMATE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("ULTIMATE_KEY_ALIAS")
                keyPassword = System.getenv("ULTIMATE_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            // Shrinking stays on for every build: without it the APK carries every icon and library class (~53 MB instead of ~7).
            // Companion previews keep readable crash stacks by skipping only the renaming step.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (providers.gradleProperty("companionBuild").orNull == "true") proguardFiles("proguard-companion.pro")
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        // The library behind Alfie's brain carries notes for a newer Kotlin than ours. No Kotlin here uses it (only LmBridge.java does), so its notes needn't be readable.
        freeCompilerArgs += "-Xskip-metadata-version-check"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // MediaPipe maps its .task models straight out of the APK, which only works when they are stored uncompressed
    // (on a Fold, 1.61-1.62 compressed them and hand tracking failed to start).
    androidResources { noCompress += listOf("task", "tflite", "pack") }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // Tables for a signature nothing here uses.
        resources.excludes += "/org/bouncycastle/pqc/crypto/picnic/**"
        // Keep MINA's license notices and combine its filesystem-provider registrations.
        resources.merges += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE", "META-INF/NOTICE", "META-INF/services/**")
        // MediaPipe's x86 builds (about 40 MB) serve only emulators; on a phone that lacks them, camera calibration
        // simply reports that hand tracking isn't available.
        jniLibs.excludes += setOf("lib/x86/libmediapipe_tasks_vision_jni.so", "lib/x86_64/libmediapipe_tasks_vision_jni.so", "lib/x86/libjingle_peerconnection_so.so", "lib/x86_64/libjingle_peerconnection_so.so",
            // The voice engine, for the processors recent phones have.
            "lib/x86/libonnxruntime*.so", "lib/x86_64/libonnxruntime*.so", "lib/armeabi-v7a/libonnxruntime*.so")
    }
}

// Editions without the AI assistant get a stub, so the code that calls Anthropic exists only in Ultimate+.
android.sourceSets {
    // The galaxy, drawn the same on the phone and the watch.
    getByName("main").java.srcDir("../shared/java")
    // SSH tests live in the requested common test directory but compile only for Ultimate+.
    (getByName("test").java as org.gradle.api.tasks.util.PatternFilterable).exclude("app/ultimate/ssh/**")
    getByName("testUltimateplus").java.srcDir("src/test/java/app/ultimate/ssh")
    listOf("ultimate", "studio", "traffic", "squeeze", "audio", "pluck").forEach { getByName(it).java.srcDir("src/noai/java") }
    // The small model that takes wind and noise out of speech (GTCRN, MIT). It needs ONNX Runtime, so Ultimate+ only.
    getByName("ultimateplus").assets.srcDir("src/hush/assets")
    // Vision (camera hand tracking) in the two full editions only: it carries MediaPipe's native code and model. Alfie's icon too, as only they have him.
    listOf("ultimate", "ultimateplus").forEach { getByName(it).java.srcDir("src/vision/java"); getByName(it).assets.srcDir("src/vision/assets"); getByName(it).res.srcDir("src/vision/res"); getByName(it).assets.srcDir("src/keys/assets"); getByName(it).assets.srcDir("src/speech/assets") }
}

dependencies {
    // Hand tracking for camera-assisted Echo calibration (Apache-2.0). Model fetched by scripts/fetch-models.sh.
    // Alfie's brain: runs a language model on the phone (Apache-2.0). 0.19.1 is the newest our build tools can read. It is built with a newer Kotlin than ours, so only Java (LmBridge) speaks to it and its Kotlin parts stay out.
    listOf("ultimate", "ultimateplus").forEach { e -> "${e}Implementation"("com.google.ai.edge.litertlm:litertlm-android:0.19.1") { exclude(group = "org.jetbrains.kotlin"); exclude(group = "org.jetbrains.kotlinx") } }
    "ultimateImplementation"("com.google.mediapipe:tasks-vision:0.10.20")
    "ultimateplusImplementation"("com.google.mediapipe:tasks-vision:0.10.20")
    // Runs the helper's voice (Kokoro 82M) on the phone (MIT). The model is downloaded only when you ask for it.
    "ultimateplusImplementation"("com.microsoft.onnxruntime:onnxruntime-android:1.22.0")
    // ARCore (depth and motion tracking) for Room scan. Ultimate+ only: the offline edition stays free of Google Play Services.
    "ultimateplusImplementation"("com.google.ar:core:1.50.0")
    // Watch: Wear OS's own phone-watch link (Bluetooth, Wi-Fi or the internet), for Ultimate+ on a Galaxy Watch.
    "ultimateplusImplementation"("com.google.android.gms:play-services-wearable:18.2.0")
    // "Install on my watch": pairs with the watch over wireless debugging and installs the bundled watch app.
    "ultimateplusImplementation"("com.github.MuntashirAkon:libadb-android:3.1.1")
    // Its own Bouncy Castle (MIT), used directly to make the phone's pairing certificate.
    "ultimateplusImplementation"("org.bouncycastle:bcprov-jdk15to18:1.81")
    // Reads and writes PDFs on the phone (PDFBox for Android, Apache-2.0), with the same Bouncy Castle as above.
    listOf("ultimate", "ultimateplus").forEach { e -> "${e}Implementation"("com.tom-roush:pdfbox-android:2.0.27.0"); listOf("bcprov", "bcpkix", "bcutil").forEach { "${e}Implementation"("org.bouncycastle:$it-jdk15to18:1.81") } }
    // Conscrypt (Apache-2.0), bundled: pairing needs TLS keying-material export, which the phone's own copy may not
    // offer (Samsung's didn't: NoSuchMethodException exportKeyingMaterial). libadb uses this copy when it's present.
    "ultimateplusImplementation"("org.conscrypt:conscrypt-android:2.5.3")
    "ultimateplusImplementation"("org.apache.sshd:sshd-core:2.20.1")
    "ultimateplusImplementation"("org.apache.sshd:sshd-sftp:2.20.1")
    // Ed25519 support on Android releases without Java's native EdEC implementation.
    "ultimateplusImplementation"("net.i2p.crypto:eddsa:0.3.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    // Footprint: read steps, sleep and heart rate from Health Connect, on request.
    implementation("androidx.health.connect:connect-client:1.1.0-alpha11")
    // QR code for opening Send to computer on another phone or tablet.
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.github.termux.termux-app:terminal-view:v0.118.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    // FragmentActivity for MainActivity (required by BiometricPrompt for optional You app lock) and modern activity-result APIs across every edition.
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    // Optional biometric / device-credential app lock for You (uses USE_BIOMETRIC normal permission, fully offline).
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    // Air mode: the camera runs in a service while you use other apps.
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-guava:1.9.0")

    val media3 = "1.5.1"
    implementation("androidx.media3:media3-transformer:$media3")
    implementation("androidx.media3:media3-effect:$media3")
    implementation("androidx.media3:media3-common:$media3")
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-session:$media3")
    // Teleprompter: camera preview and recording.
    val camerax = "1.4.1"
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    // Live video and sound between the owner's devices (see docs/LIVE_VIDEO.md): Google's WebRTC, packaged for Android.
    implementation("io.getstream:stream-webrtc-android:1.3.10")
    implementation("androidx.camera:camera-video:$camerax")
    // Dash cam: time, speed and place drawn onto the recorded video.
    implementation("androidx.camera:camera-effects:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    // Pure-Java port of the LAME MP3 encoder (LGPL 2.1+). See app/src/main/java/javax/sound for the Android shim it needs.
    implementation("de.sciss:jump3r:1.0.5")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    // Robolectric runs Android framework code on the JVM, for tests that start real services and windows (the floating orb).
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
    testImplementation("androidx.work:work-testing:2.10.0")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    // Renders real screens to PNG in the simulator for the README (run with -Pscreenshots).
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.43.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.43.0")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation(platform("androidx.compose:compose-bom:2024.12.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Robolectric's Android framework jar comes through Gradle (and its proxy settings) instead of Robolectric's own downloader.
// Two versions of one artifact would collapse into the newer, so each framework jar gets its own configuration.
val robolectricAndroid14: Configuration by configurations.creating
val robolectricAndroid15: Configuration by configurations.creating
dependencies {
    robolectricAndroid14("org.robolectric:android-all-instrumented:14-robolectric-10818077-i7")
    robolectricAndroid15("org.robolectric:android-all-instrumented:15-robolectric-12650502-i7")
}
val robolectricJars = tasks.register<Copy>("robolectricJars") {
    from(robolectricAndroid14, robolectricAndroid15)
    into(layout.buildDirectory.dir("robolectric"))
}
tasks.withType<Test>().configureEach {
    dependsOn(robolectricJars)
    // Robolectric keeps a trace record for every frame drawn, and screens with looping animation draw many; the
    // default 512 MB heap runs out partway through the suite and the next test fails with a leftover OutOfMemoryError.
    maxHeapSize = "2g"
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric").get().asFile.path)
    // `-Pscreenshots` renders screenshots into docs/screenshots (or `-PscreenshotsDir=...` / `-Dscreenshots.dir=...`); otherwise those tests skip themselves.
    if (project.hasProperty("screenshots")) {
        val custom = providers.gradleProperty("screenshotsDir").orNull ?: System.getProperty("screenshots.dir")
        systemProperty("screenshots.dir", custom ?: rootProject.layout.projectDirectory.dir("docs/screenshots").asFile.path)
    }
}

// Ultimate+ carries the watch app, so "Install on my watch" needs nothing downloaded. Release builds only: debug builds and
// unit tests don't wait for the watch build, and the Watch tool says when this build doesn't include it.
abstract class BundleWatchApp : DefaultTask() {
    @get:InputFile abstract val apk: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty
    @TaskAction fun copy() {
        val d = outputDir.get().asFile.resolve("watch").apply { deleteRecursively(); mkdirs() }
        apk.get().asFile.copyTo(d.resolve("Ultimate-Plus-Watch.apk"), overwrite = true)
    }
}
val bundleWatchApp = tasks.register<BundleWatchApp>("bundleWatchApp") {
    dependsOn(":wear:assembleRelease")
    apk.set(rootProject.layout.projectDirectory.file("wear/build/outputs/apk/release/wear-release.apk"))
}
androidComponents {
    // No phone or watch has these processors; emulators do, and they run the debug build. This was 32 MB of every download.
    onVariants(selector().withBuildType("release")) { it.packaging.jniLibs.excludes.addAll("lib/x86/**", "lib/x86_64/**") }
    // Squeeze uses none of these (live video, the terminal, the AI on the phone); they were 18 MB of its download.
    onVariants(selector().withFlavor("edition" to "squeeze")) { it.packaging.jniLibs.excludes.addAll("lib/*/libjingle_peerconnection_so.so", "lib/*/libtermux.so", "lib/*/libultimate_needle.so") }
    onVariants(selector().withFlavor("edition" to "ultimateplus").withBuildType("release")) { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleWatchApp, BundleWatchApp::outputDir)
    }
}
