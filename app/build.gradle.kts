import java.io.File
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val keystoreProps = Properties()
val keystorePropsFile = rootProject.file("keystore.properties")
if (keystorePropsFile.exists()) {
    keystorePropsFile.inputStream().use { keystoreProps.load(it) }
}

fun resolveSetting(propKey: String, envKey: String, defaultValue: String = ""): String {
    val fromGradle = (project.findProperty(propKey) as? String)?.trim()
    if (!fromGradle.isNullOrEmpty()) return fromGradle
    val fromEnv = System.getenv(envKey)?.trim()
    if (!fromEnv.isNullOrEmpty()) return fromEnv
    val fromKeystore = keystoreProps.getProperty(propKey)?.trim()
    if (!fromKeystore.isNullOrEmpty()) return fromKeystore
    return defaultValue
}

fun asBuildConfigString(value: String): String {
    val escaped = value.replace("\\", "\\\\").replace("\"", "\\\"")
    return "\"$escaped\""
}

val releaseStoreFilePath = resolveSetting("storeFile", "RELEASE_STORE_FILE")
val releaseStorePassword = resolveSetting("storePassword", "RELEASE_STORE_PASSWORD")
val releaseKeyAlias = resolveSetting("keyAlias", "RELEASE_KEY_ALIAS")
val releaseKeyPassword = resolveSetting("keyPassword", "RELEASE_KEY_PASSWORD")
val hasReleaseSigning = releaseStoreFilePath.isNotEmpty() &&
    releaseStorePassword.isNotEmpty() &&
    releaseKeyAlias.isNotEmpty() &&
    releaseKeyPassword.isNotEmpty() &&
    rootProject.file(releaseStoreFilePath).let { it.exists() || File(releaseStoreFilePath).exists() }

val posthogApiKey = resolveSetting(
    "POSTHOG_API_KEY",
    "POSTHOG_API_KEY",
    "phc_CffXJY5Ygv2qejKoLAPjYXZRtS8PRvPkp98Kh9txhGvw"
)
val posthogHost = resolveSetting(
    "POSTHOG_HOST",
    "POSTHOG_HOST",
    "https://us.i.posthog.com"
)
val updateManifestUrl = resolveSetting(
    "UPDATE_MANIFEST_URL",
    "UPDATE_MANIFEST_URL",
    "https://fast-cash-dy6.pages.dev/update.json"
)

android {
    namespace = "com.cashquick.ussd"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.cashquick.ussd"
        minSdk = 23
        targetSdk = 35
        versionCode = 6
        versionName = "1.2.1"

        buildConfigField("String", "POSTHOG_API_KEY", asBuildConfigString(posthogApiKey))
        buildConfigField("String", "POSTHOG_HOST", asBuildConfigString(posthogHost))
        buildConfigField("String", "UPDATE_MANIFEST_URL", asBuildConfigString(updateManifestUrl))
    }

    buildFeatures {
        buildConfig = true
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                val absoluteCandidate = File(releaseStoreFilePath)
                storeFile = if (absoluteCandidate.isAbsolute) absoluteCandidate else rootProject.file(releaseStoreFilePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (hasReleaseSigning) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
