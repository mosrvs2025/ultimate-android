plugins { id("com.android.application") }

// The Alfie watch face: Google's Watch Face Format, the only kind a Galaxy Watch Ultra takes. Resources only, no code.
// It travels inside the watch app, which hands it to Android's installer when you tap "Get the watch face".
android {
    namespace = "app.ultimate.face"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.ultimate.face"
        minSdk = 34
        targetSdk = 35
        versionCode = 3
        versionName = "1.2.0"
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
            // Nothing may be shrunk away: the watch reads the files by name.
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
        }
    }
}
