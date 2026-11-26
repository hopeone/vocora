plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Google 계정 및 Drive 백업을 다시 제공할 때 true로 변경합니다.
val driveBackupEnabled = false

android {
    namespace = "com.hopeone.memora"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.hopeone.memora"
        minSdk = 26
        targetSdk = 37
        // ===== 버전 변경 이력 =====
// v1.3 (4) - 날짜
// - 구글 동기화 기능 디서블
// - 기기명 설정 기능 추가
//
// =========================

        versionCode = 4
        versionName = "1.3"
               buildConfigField("boolean", "DRIVE_BACKUP_ENABLED", driveBackupEnabled.toString())
        manifestPlaceholders["driveBackupEnabled"] = driveBackupEnabled.toString()
        resValue("string", "google_web_client_id", providers.gradleProperty("memoraGoogleWebClientId").orElse("").get())

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }
}

dependencies {
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.google.identity.googleid)
    implementation(libs.google.play.services.auth)
    implementation(libs.androidx.lifecycle.runtime.compose)
    ksp(libs.androidx.room.compiler)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}