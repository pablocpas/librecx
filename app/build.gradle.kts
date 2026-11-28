import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing from environment variables or local keystore.properties (outside Git).
// Never silently falls back to the debug signing key.
val keystoreProperties = rootProject.file("keystore.properties")
    .takeIf { it.isFile }
    ?.let { file -> Properties().apply { file.inputStream().use(::load) } }

android {
    namespace = "org.librecx.explorer"
    compileSdk = 37

    defaultConfig {
        applicationId = "org.librecx.explorer"
        minSdk = 26
        targetSdk = 37
        versionCode = 3
        versionName = "0.2.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        val envStoreFile = System.getenv("LIBRECX_KEYSTORE_FILE")?.takeIf { it.isNotBlank() }
        val envStorePass = System.getenv("LIBRECX_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
        val envKeyAlias = System.getenv("LIBRECX_KEY_ALIAS")?.takeIf { it.isNotBlank() }
        val envKeyPass = System.getenv("LIBRECX_KEY_PASSWORD")?.takeIf { it.isNotBlank() } ?: envStorePass

        if (envStoreFile != null && envStorePass != null && envKeyAlias != null && envKeyPass != null) {
            create("release") {
                storeFile = file(envStoreFile)
                storePassword = envStorePass
                keyAlias = envKeyAlias
                keyPassword = envKeyPass
            }
        } else if (keystoreProperties != null) {
            val propStoreFile = keystoreProperties.getProperty("storeFile")?.takeIf { it.isNotBlank() }
            val propStorePass = keystoreProperties.getProperty("storePassword")?.takeIf { it.isNotBlank() }
            val propKeyAlias = keystoreProperties.getProperty("keyAlias")?.takeIf { it.isNotBlank() }
            val propKeyPass = keystoreProperties.getProperty("keyPassword")?.takeIf { it.isNotBlank() }
            if (propStoreFile != null && propStorePass != null && propKeyAlias != null && propKeyPass != null) {
                create("release") {
                    storeFile = rootProject.file(propStoreFile)
                    storePassword = propStorePass
                    keyAlias = propKeyAlias
                    keyPassword = propKeyPass
                }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfigs.findByName("release")?.let { signingConfig = it }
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

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                val robolectricDir = providers.gradleProperty("robolectric.dependency.dir").orNull
                    ?: "${System.getProperty("user.home")}/.m2/repository/org/robolectric/android-all-instrumented/17-robolectric-16653203-i7"
                if (file(robolectricDir).exists()) {
                    it.systemProperty("robolectric.offline", "true")
                    it.systemProperty("robolectric.dependency.dir", robolectricDir)
                }
            }
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "/META-INF/LICENSE*"
            excludes += "/META-INF/NOTICE*"
            excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
        }
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.material.icons.extended)

    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.session)
    implementation(libs.coil.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
    implementation(libs.commons.compress)
    implementation(libs.smbj)
    implementation(libs.jsch)
    implementation(libs.zip4j)
    implementation(libs.xz)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("androidx.test:runner:1.7.0")
    testImplementation("androidx.test:monitor:1.8.0")
    testImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation("androidx.test.espresso:espresso-core:3.7.0")
}
