plugins {
    id("com.android.application")
}

val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "fr.pazkoo.courses"
    compileSdk = 35

    defaultConfig {
        applicationId = "fr.pazkoo.courses"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    // Clé de signature fixe fournie par le secret GitHub KEYSTORE_B64 (décodé dans app/release.jks
    // par le workflow). Si le secret est absent, le workflow en génère une : l'APK s'installe,
    // mais une mise à jour ultérieure demandera de désinstaller l'ancienne version.
    val storePass = System.getenv("SIGNING_PASSWORD")?.takeIf { it.isNotBlank() } ?: "courses"
    signingConfigs {
        create("perso") {
            storeFile = file("release.jks")
            storePassword = storePass
            keyAlias = "courses"
            keyPassword = storePass
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("perso")
        }
        debug {
            signingConfig = signingConfigs.getByName("perso")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    packaging {
        resources {
            excludes += setOf("META-INF/versions/**", "META-INF/DEPENDENCIES", "META-INF/*.kotlin_module")
        }
    }
}

dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
