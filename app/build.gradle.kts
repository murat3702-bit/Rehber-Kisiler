import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Yerel derlemeler için local.properties dosyasını oku (varsa)
val localProperties = Properties().apply {
    val localPropertiesFile = rootProject.file("local.properties")
    if (localPropertiesFile.exists()) {
        load(localPropertiesFile.inputStream())
    }
}

android {
    namespace = "com.mb.contact.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.mb.contact.app"
        minSdk = 33
        targetSdk = 34
        versionCode = 151
        versionName = "2.51"
    }

    // Sadece Türkçe (tr) kaynaklarını APK içine dahil et, diğer dilleri çıkar
    androidResources {
        localeFilters += listOf("tr")
    }

    // Çıktı APK dosyasını sürüm numarasına göre isimlendir (rehber-v2.49-release.apk)
    applicationVariants.all {
        outputs.all {
            (this as com.android.build.gradle.internal.api.BaseVariantOutputImpl).outputFileName =
                "rehber-v${defaultConfig.versionName}-${buildType.name}.apk"
        }
    }

    signingConfigs {
        create("release") {
            val keystorePath = System.getenv("KEYSTORE_PATH")
                ?: localProperties.getProperty("KEYSTORE_PATH")
            if (!keystorePath.isNullOrEmpty() && file(keystorePath).exists()) {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEY_STORE_PASSWORD")
                    ?: localProperties.getProperty("KEY_STORE_PASSWORD")
                keyAlias = System.getenv("ALIAS")
                    ?: localProperties.getProperty("ALIAS")
                keyPassword = System.getenv("KEY_PASSWORD")
                    ?: localProperties.getProperty("KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Sadece GitHub Actions veya keystore tanımlıysa imzala
            val releaseSigning = signingConfigs.getByName("release")
            if (releaseSigning.storeFile?.exists() == true) {
                signingConfig = releaseSigning
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        // Compose "strong skipping": lambdalar otomatik hatırlanır, değişmeyen satırlar
        // kaydırma ve yazma sırasında yeniden çizilmez.
        freeCompilerArgs += listOf(
            "-P",
            "plugin:androidx.compose.compiler.plugins.kotlin:experimentalStrongSkipping=true"
        )
    }
    buildFeatures {
        compose = true
        // Hakkında penceresi BuildConfig.VERSION_NAME üzerinden sürümü okur
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// Eski derleme çıktılarını ve APK önbelleğini temizleyen görev
tasks.register<Delete>("cleanApkCache") {
    delete(layout.buildDirectory.dir("outputs/apk"))
    delete(layout.buildDirectory.dir("intermediates"))
}

// Her release derlemesinden önce eski APK önbelleğini temizle
tasks.matching { it.name == "assembleRelease" }.configureEach {
    dependsOn("cleanApkCache")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.6")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.6")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    implementation("androidx.datastore:datastore-preferences:1.1.1")
}
