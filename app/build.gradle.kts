plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.paparazzi)
}

val defaultServer = providers.gradleProperty("peerchat.defaultServer").getOrElse("")

android {
    namespace = "social.peerthings.chat"
    compileSdk = 37
    compileSdkMinor = 2

    defaultConfig {
        applicationId = "social.peerthings.chat"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("String", "DEFAULT_SERVER", "\"$defaultServer\"")
    }

    // Release signing comes from ~/.gradle/gradle.properties (never from this repo):
    //   peerchat.keystore=/path/to/peerchat.jks  peerchat.keystorePassword=…  peerchat.keyAlias=peerchat  peerchat.keyPassword=…
    val keystore = providers.gradleProperty("peerchat.keystore").orNull
    signingConfigs {
        if (keystore != null) create("release") {
            storeFile = file(keystore)
            storePassword = providers.gradleProperty("peerchat.keystorePassword").get()
            keyAlias = providers.gradleProperty("peerchat.keyAlias").getOrElse("peerchat")
            keyPassword = providers.gradleProperty("peerchat.keyPassword").get()
        }
    }

    buildTypes {
        release {
            if (keystore != null) signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    // One APK per phone type keeps the download small (the Matrix SDK library is ~50 MB per type).
    // Most phones need app-arm64-v8a-release.apk; armeabi-v7a is for old phones, x86_64 for emulators and Chromebooks.
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        // Compress the native libraries inside the APK: a much smaller download, unpacked once at install.
        jniLibs.useLegacyPackaging = true
    }
}

kotlin {
    jvmToolchain(21)
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.coroutines.android)
    implementation(libs.serialization.json)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.zxing.core)
    implementation(libs.matrix.sdk)
    // Calls: Element Call (AGPL-3.0) runs from inside the APK in a WebView, so no outside call website is used.
    implementation(libs.element.call.embedded)
    implementation(libs.webkit)
    implementation(variantOf(libs.jna) { artifactType("aar") })
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
}

// App pictures for the website: ./gradlew testDebugUnitTest --tests '*Snapshots*' -PsiteShots=/some/dir
tasks.withType<Test>().configureEach {
    systemProperty("peerchat.siteShots", providers.gradleProperty("siteShots").getOrElse(""))
}
