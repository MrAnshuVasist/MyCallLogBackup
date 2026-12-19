import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Optional build-time sender credentials so a non-technical user types nothing.
// Create a file named "secrets.properties" at the project root (it is git-ignored) with:
//   SENDER_EMAIL=you@gmail.com
//   SENDER_APP_PASSWORD=abcd efgh ijkl mnop
//   DEFAULT_DESTINATION=backup-inbox@gmail.com
// If absent, the app lets the user enter these in-app instead.
val secrets = Properties().apply {
    val f = rootProject.file("secrets.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(key: String): String = (secrets.getProperty(key) ?: "").replace("\"", "\\\"")

android {
    namespace = "com.example.calllogbackup"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.calllogbackup"
        minSdk = 26
        targetSdk = 35
        versionCode = 2
        versionName = "2.0"

        buildConfigField("String", "SENDER_EMAIL", "\"${secret("SENDER_EMAIL")}\"")
        buildConfigField("String", "SENDER_APP_PASSWORD", "\"${secret("SENDER_APP_PASSWORD")}\"")
        buildConfigField("String", "DEFAULT_DESTINATION", "\"${secret("DEFAULT_DESTINATION")}\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/NOTICE.md",
                "META-INF/LICENSE.md",
                "META-INF/NOTICE",
                "META-INF/LICENSE",
                "META-INF/DEPENDENCIES"
            )
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")

    // SMTP e-mail (Jakarta/JavaMail, Android build). No Google Cloud setup needed.
    implementation("com.sun.mail:android-mail:1.6.7")
    implementation("com.sun.mail:android-activation:1.6.7")
}
