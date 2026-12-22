plugins { id("com.android.application") }

android {
    namespace = "io.github.edname.oledhud.link"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.edname.oledhud.link"
        minSdk = 29
        targetSdk = 36
        // Released together with OLED HUD, always with the same version.
        versionCode = 7
        versionName = "0.7"
    }

    buildTypes {
        release { vcsInfo.include = false }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
