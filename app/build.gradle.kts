import java.security.KeyStore
import java.security.MessageDigest

plugins {
    id("com.android.application") version "8.13.2"
    id("org.jetbrains.kotlin.android") version "2.2.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21"
}

val distributionCertificate = "1d5572b8aecec1a39aaa252dbfe0829ecadc40975ca5c4c96234cd39859852a0"
val distributionKeystore = providers.gradleProperty("integappSigningKeystore").orNull?.let { path ->
    val keyFile = rootProject.file(path)
    check(keyFile.isFile) { "IntegApp signing keystore does not exist." }
    val keystore = KeyStore.getInstance(keyFile, "android".toCharArray())
    val certificate = checkNotNull(keystore.getCertificate("androiddebugkey")) {
        "IntegApp signing certificate is missing."
    }
    val fingerprint = MessageDigest.getInstance("SHA-256")
        .digest(certificate.encoded).joinToString("") { "%02x".format(it) }
    check(fingerprint == distributionCertificate && keystore.isKeyEntry("androiddebugkey")) {
        "IntegApp signing key does not match the APK distributed since 2.1.0."
    }
    keyFile
}

android {
    namespace = "io.integapp.android"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.integapp.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 16
        versionName = "3.2.1"
    }

    if (distributionKeystore != null) {
        signingConfigs.getByName("debug").apply {
            storeFile = distributionKeystore
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    bundle {
        language {
            enableSplit = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.material3:material3:1.5.0-alpha01")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation("io.github.iamr0s:Dhizuku-API:2.8.0")
}
