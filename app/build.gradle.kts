import java.security.KeyStore
import java.security.MessageDigest

plugins {
    id("com.android.application") version "8.13.2"
    id("org.jetbrains.kotlin.android") version "2.2.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.21"
}

// 0.x is a prerelease version line, independent of the Android build type.
val releaseVersion = "0.4.2"
val distributionCertificate = "5f63f3d2a5903f6ff10133b62fd06a764d584208459b2fc4453b88c4433bb670"
val distributionKeyAlias = "integapp-release"
val distributionPassword = providers.environmentVariable("INTEGAPP_SIGNING_PASSWORD")
val distributionKeystore = providers.gradleProperty("integappSigningKeystore").orNull?.let { path ->
    val keyFile = rootProject.file(path)
    check(keyFile.isFile) { "IntegApp signing keystore does not exist." }
    val password = checkNotNull(distributionPassword.orNull) {
        "Set INTEGAPP_SIGNING_PASSWORD to unlock the IntegApp signing keystore."
    }
    val keystore = KeyStore.getInstance(keyFile, password.toCharArray())
    val certificate = checkNotNull(keystore.getCertificate(distributionKeyAlias)) {
        "IntegApp signing certificate is missing."
    }
    val fingerprint = MessageDigest.getInstance("SHA-256")
        .digest(certificate.encoded).joinToString("") { "%02x".format(it) }
    check(fingerprint == distributionCertificate && keystore.isKeyEntry(distributionKeyAlias)) {
        "IntegApp signing key does not match the official certificate used starting with 0.3.3."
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
        versionCode = 26
        versionName = releaseVersion
    }

    // CI and contributors can run all release checks without a distribution key.
    val officialSigning = distributionKeystore?.let { keyFile ->
        signingConfigs.create("distribution") {
            storeFile = keyFile
            storeType = "PKCS12"
            storePassword = distributionPassword.get()
            keyAlias = distributionKeyAlias
            keyPassword = distributionPassword.get()
        }
    }

    buildTypes {
        // Install alongside the signed app without touching its data or grants.
        getByName("debug") {
            applicationIdSuffix = ".qa"
        }
        getByName("release") {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = officialSigning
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

tasks.withType<Test>().configureEach {
    maxParallelForks = 1
    maxHeapSize = "224m"
    jvmArgs("-XX:ActiveProcessorCount=1", "-XX:+UseSerialGC")
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20250517")
    testImplementation("org.mockito:mockito-core:5.17.0")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.material3:material3:1.5.0-alpha01")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.9.4")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
    implementation("io.github.iamr0s:Dhizuku-API:2.8.0")
}
