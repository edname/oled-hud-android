plugins { id("com.android.application") }

android {
    namespace = "io.github.edname.oledhud"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.edname.oledhud"
        minSdk = 26
        // Kept at 28 so that Android 8-10 phones let the app read the map files downloaded by OsmAnd.
        targetSdk = 28
        versionCode = 8
        versionName = "0.8"
    }

    buildTypes {
        release { vcsInfo.include = false }
    }

    lint {
        disable += "ExpiredTargetSdkVersion"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // Android has its own
}
