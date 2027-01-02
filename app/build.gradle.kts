import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Google Play 제출 빌드는 -PplayDistribution=true로 빌드해 Play 스토어 업데이트만 제공합니다.
val playDistribution = providers.gradleProperty("playDistribution").map(String::toBoolean).orElse(false)

// 릴리스 서명 정보는 Git에서 제외한 로컬 파일에서 읽습니다.
val releaseSigningProperties = providers.fileContents(
    rootProject.layout.projectDirectory.file("keystore.properties")
).asText.orNull?.let { contents ->
    Properties().apply { load(contents.reader()) }
}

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

        versionCode = 10
        versionName = "1.9"
        buildConfigField("boolean", "PLAY_DISTRIBUTION", playDistribution.get().toString())
        // 로그인에 사용하는 웹 OAuth 클라이언트 ID는 로컬 Gradle 속성으로 지정합니다.
        resValue("string", "google_web_client_id", providers.gradleProperty("memoraGoogleWebClientId").orElse("").get())

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    val localReleaseSigning = releaseSigningProperties?.let { properties ->
        fun requiredProperty(name: String): String =
            requireNotNull(properties.getProperty(name)?.takeIf { it.isNotBlank() }) {
                "keystore.properties에 ${name} 항목을 입력해 주세요."
            }

        signingConfigs.create("release") {
            storeFile = rootProject.file(requiredProperty("storeFile"))
            storePassword = requiredProperty("storePassword")
            keyAlias = requiredProperty("keyAlias")
            keyPassword = requiredProperty("keyPassword")
        }
    }

    buildTypes {
        debug {
            // 실사용 앱과 설치 공간 및 로컬 데이터를 분리한다. 표시 이름은 src/debug에서 지정한다.
            applicationIdSuffix = ".debug"
        }
        release {
            signingConfig = localReleaseSigning
            // 패키지 범위 R8 최적화로 인한 AndroidX 초기화 오류를 방지합니다.
            optimization {
                enable = false
            }
        }
    }
    if (!playDistribution.get()) {
        // APK 직접 설치 권한과 파일 공유는 GitHub 릴리스 빌드에만 포함합니다.
        sourceSets.getByName("release").manifest.srcFile("src/github/AndroidManifest.xml")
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

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val releaseApk = variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.APK)
        val exportReleaseApk = tasks.register<Sync>("exportReleaseApk") {
            from(releaseApk) {
                include("*.apk")
                rename { "vocora.apk" }
            }
            into(layout.buildDirectory.dir("outputs/distribution/release"))
        }
        tasks.matching { it.name == "assembleRelease" }.configureEach {
            finalizedBy(exportReleaseApk)
        }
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