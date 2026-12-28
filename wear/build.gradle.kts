plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.ultimate.wear"
    compileSdk = 35

    defaultConfig {
        // The same application ID and signing key as Ultimate+ on the phone: Wear OS only lets an app talk to its own
        // counterpart, and this is how the two recognise each other.
        applicationId = "app.ultimate.plus"
        minSdk = 30
        targetSdk = 35
        // The watch is its own install on its own device, so it keeps its own version.
        versionCode = 33
        versionName = "1.32.0"
    }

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
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
}

// The watch face is its own small app (a face can't hold code), so it rides along as a file and is installed from there.
val faceFile = tasks.register<Copy>("faceFile") {
    dependsOn(":face:assembleRelease")
    from(rootProject.file("face/build/outputs/apk/release")) { include("*.apk"); rename { "face.apk" } }
    into(layout.buildDirectory.dir("face"))
}
android.sourceSets["main"].java.srcDir("../shared/java")
android.sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("face"))
tasks.named("preBuild") { dependsOn(faceFile) }

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.wear.compose:compose-material:1.4.1")
    // 1.4.0 crashes on lists: it reads a motion setting that apps for Android 15 may not read.
    implementation("androidx.wear.compose:compose-foundation:1.4.1")
    implementation("com.google.android.gms:play-services-wearable:18.2.0")
    testImplementation("junit:junit:4.13.2")
    // Draws the watch's real pages in the simulator, so they can be looked at (run with -Pscreenshots).
    testImplementation("org.robolectric:robolectric:4.14.1")
}

// The Android framework for those tests comes through Gradle, as in the phone app.
val robolectricAndroid14: Configuration by configurations.creating
val robolectricAndroid15: Configuration by configurations.creating
dependencies { robolectricAndroid14("org.robolectric:android-all-instrumented:14-robolectric-10818077-i7"); robolectricAndroid15("org.robolectric:android-all-instrumented:15-robolectric-12650502-i7") }
val robolectricJars = tasks.register<Copy>("robolectricJars") { from(robolectricAndroid14, robolectricAndroid15); into(layout.buildDirectory.dir("robolectric")) }
tasks.withType<Test>().configureEach {
    dependsOn(robolectricJars); maxHeapSize = "2g"
    systemProperty("robolectric.offline", "true"); systemProperty("robolectric.dependency.dir", layout.buildDirectory.dir("robolectric").get().asFile.path)
    if (project.hasProperty("screenshots")) systemProperty("screenshots.dir", rootProject.layout.projectDirectory.dir("docs/screenshots").asFile.path)
}
