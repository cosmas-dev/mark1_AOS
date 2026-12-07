//plugins {
//    alias(libs.plugins.android.application)
//    alias(libs.plugins.kotlin.android)
//    alias(libs.plugins.kotlin.compose)
//}
//
//val openCvDir = project.findProperty("OpenCV_DIR")?.toString() ?: error("OpenCV_DIR is not set. Add it to local.properties")
//
//android {
//    namespace = "com.cosmasbio.mark1"
//    compileSdk {
//        version = release(36)
//    }
//
//    defaultConfig {
//        applicationId = "com.cosmasbio.mark1"
//        minSdk = 27
//        targetSdk = 36
//        versionCode = 1
//        versionName = "1.0"
//
//        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
//
//        ndk {
//            //noinspection ChromeOsAbiSupport
//            abiFilters += listOf("arm64-v8a")
//        }
//
//        externalNativeBuild {
//            cmake {
//                arguments += listOf("-DOpenCV_DIR=$openCvDir")
//            }
//        }
//    }
//
//    externalNativeBuild {
//        cmake {
//            path = file("src/main/cpp/CMakeLists.txt")
//        }
//
//    }
//
//    buildTypes {
//        release {
//            isMinifyEnabled = false
//            proguardFiles(
//                getDefaultProguardFile("proguard-android-optimize.txt"),
//                "proguard-rules.pro"
//            )
//        }
//    }
//    compileOptions {
//        sourceCompatibility = JavaVersion.VERSION_11
//        targetCompatibility = JavaVersion.VERSION_11
//    }
//    kotlinOptions {
//        jvmTarget = "11"
//    }
//    buildFeatures {
//        compose = true
//    }
//}
//
//dependencies {
//    implementation(libs.androidx.core.ktx)
//    implementation(libs.androidx.lifecycle.runtime.ktx)
//    implementation(libs.androidx.lifecycle.viewmodel.compose)
//    implementation(libs.androidx.navigation.compose)
//    implementation(libs.kotlinx.coroutines.android)
//    implementation(libs.androidx.activity.compose)
//    implementation(platform(libs.androidx.compose.bom))
//    implementation(libs.androidx.compose.ui)
//    implementation(libs.androidx.compose.ui.graphics)
//    implementation(libs.androidx.compose.ui.tooling.preview)
//    implementation(libs.androidx.compose.material3)
//    testImplementation(libs.junit)
//    androidTestImplementation(libs.androidx.junit)
//    androidTestImplementation(libs.androidx.espresso.core)
//    androidTestImplementation(platform(libs.androidx.compose.bom))
//    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
//    debugImplementation(libs.androidx.compose.ui.tooling)
//    debugImplementation(libs.androidx.compose.ui.test.manifest)
//}
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
}

val localProperties = Properties().apply {
    val localFile = rootProject.file("local.properties")
    if (localFile.exists()) {
        localFile.inputStream().use { load(it) }
    }
}

val openCvDir = localProperties.getProperty("OpenCV_DIR")
    ?: error("OpenCV_DIR is not set in local.properties")

// '의사 찾기' 화면에 내장 네이버 지도를 띄우기 위한 키들.
// - NCP_KEY_ID: NAVER Cloud Platform 콘솔 > Maps > Application 에서 발급 (지도 타일 인증).
//   (현재 위치 근처 지역명은 NCP Reverse Geocoding 대신 안드로이드 내장 Geocoder를 쓰므로
//   별도 Client Secret은 필요 없다)
// - NAVER_SEARCH_CLIENT_ID / _SECRET: NCP 콘솔 > Application Service > 'NAVER API HUB'에서
//   발급 (주변 병원 텍스트 검색용 — 위 NCP Maps Application과는 별개로 새로 등록해야 함)
val ncpKeyId = localProperties.getProperty("NCP_KEY_ID") ?: ""
val naverSearchClientId = localProperties.getProperty("NAVER_SEARCH_CLIENT_ID") ?: ""
val naverSearchClientSecret = localProperties.getProperty("NAVER_SEARCH_CLIENT_SECRET") ?: ""
// 검사 데이터를 올릴 서버(Worker) 주소. local.properties 의 SYNC_BASE_URL 로 지정한다(도메인까지만, 예: https://d-free.cosmasbio.co).
// 비어 있으면 앱의 기본값(옛 시연 서버)을 쓴다. 시험·운영 주소를 코드 수정 없이 바꿔 끼울 때 사용한다.
val syncBaseUrl = localProperties.getProperty("SYNC_BASE_URL")?.trim() ?: ""
// [개발 빌드 전용] 앱 로그인 계정을 서버가 모르는 경우 이 계정으로 대신 전송한다(검사 결과가 항상 대시보드에 올라오게 하는 시험용 장치).
// local.properties 의 ADMIN_ID / ADMIN_PW 를 debug 빌드의 BuildConfig 에만 넣는다. release 빌드에는 항상 빈 값이다.
// 주의: debug APK 를 풀면 이 값이 보이므로 APK 를 외부에 배포하지 않는다.
fun javaStringLiteral(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
val syncFallbackId = localProperties.getProperty("ADMIN_ID")?.trim() ?: ""
val syncFallbackPassword = localProperties.getProperty("ADMIN_PW") ?: ""
if (ncpKeyId.isBlank() || naverSearchClientId.isBlank() || naverSearchClientSecret.isBlank()) {
    logger.warn("NCP_KEY_ID / NAVER_SEARCH_CLIENT_ID / NAVER_SEARCH_CLIENT_SECRET is not fully set in local.properties — the embedded Naver Map screen will not work fully until all three are added.")
}

android {
    namespace = "com.cosmasbio.mark1"
    compileSdk = 36

    androidResources.noCompress += "tflite"

    sourceSets.getByName("androidTest").assets.srcDir("$projectDir/schemas")
    sourceSets.getByName("androidTest").assets.srcDir(rootProject.file("docs/fixtures/reading-v1"))

    // JVM 단위 테스트에서 android.util.Log 같은 안드로이드 API 호출이 예외 대신 기본값을 돌려주게 한다.
    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    defaultConfig {
        applicationId = "com.cosmasbio.mark1"
        minSdk = 27
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        manifestPlaceholders["NCP_KEY_ID"] = ncpKeyId
        manifestPlaceholders["appLabel"] = "@string/app_name"
        buildConfigField("String", "NAVER_SEARCH_CLIENT_ID", "\"$naverSearchClientId\"")
        buildConfigField("String", "SYNC_BASE_URL", "\"$syncBaseUrl\"")
        buildConfigField("boolean", "READER_TEST_MODE", "false")
        buildConfigField("boolean", "OFFLINE_DEMO", "false")
        buildConfigField("boolean", "SKIP_DEVICE_CONNECTION", "false")
        buildConfigField("boolean", "SKIP_LOGIN_AND_UPLOAD", "false")
        buildConfigField("String", "SYNC_FALLBACK_ID", "\"\"")
        buildConfigField("String", "SYNC_FALLBACK_PASSWORD", "\"\"")
        buildConfigField("String", "NAVER_SEARCH_CLIENT_SECRET", "\"$naverSearchClientSecret\"")

        ndk {
            abiFilters += listOf("arm64-v8a")
        }

        externalNativeBuild {
            cmake {
                arguments += listOf("-DOpenCV_DIR=$openCvDir")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
        }
    }

    buildTypes {
        debug {
            // Explicit opt-in for local reader tests; release always requires login.
            val demo = providers.gradleProperty("offlineDemo").orNull == "true"
            if (demo) {
                applicationIdSuffix = ".demo"
                manifestPlaceholders["appLabel"] = "D-FREE Demo"
            }
            val dotPreviewIsolated = providers.gradleProperty("dotPreviewIsolated").orNull == "true"
            if (dotPreviewIsolated) {
                applicationIdSuffix = ".dotpreview"
            }
            manifestPlaceholders["linearLfaEnabled"] = (!dotPreviewIsolated).toString()
            buildConfigField("boolean", "OFFLINE_DEMO", demo.toString())
            // 임시: 기기 연동 화면을 건너뛴다(연결 코드는 그대로). release 는 항상 false.
            buildConfigField("boolean", "SKIP_DEVICE_CONNECTION", (providers.gradleProperty("skipDeviceConnection").orNull == "true").toString())
            // 임시: 인트로 · 로그인 화면을 건너뛰고 홈으로 시작하며, 대시보드(서버) 전송을 끈다. release 는 항상 false.
            buildConfigField("boolean", "SKIP_LOGIN_AND_UPLOAD", (providers.gradleProperty("skipLoginAndUpload").orNull == "true").toString())
            buildConfigField("boolean", "READER_TEST_MODE", (demo || providers.gradleProperty("readerTestMode").orNull == "true").toString())
            // 개발 빌드에서만 대체 전송 계정을 넣는다(위 주석 참고).
            buildConfigField("String", "SYNC_FALLBACK_ID", javaStringLiteral(if (demo) "" else syncFallbackId))
            buildConfigField("String", "SYNC_FALLBACK_PASSWORD", javaStringLiteral(if (demo) "" else syncFallbackPassword))
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    // Install release transport and storage policies alongside the ordinary app for device tests.
    if (providers.gradleProperty("verifyReleaseProtection").orNull == "true") {
        val verification = buildTypes.create("releaseVerification") {
            initWith(buildTypes.getByName("release"))
            matchingFallbacks += "release"
            applicationIdSuffix = ".verification"
            signingConfig = signingConfigs.getByName("debug")
        }
        testBuildType = verification.name
        sourceSets.getByName(verification.name).java.srcDir("src/release/java")
        sourceSets.getByName("androidTest").java.setSrcDirs(
            listOf("src/androidTest/java/com/cosmasbio/mark1/data/reading")
        )
    }

    if (providers.gradleProperty("readingShadow").orNull == "true") {
        require(providers.gradleProperty("verifyReleaseProtection").orNull != "true")
        val shadow = buildTypes.create("shadow") {
            initWith(buildTypes.getByName("release"))
            matchingFallbacks += "release"
            applicationIdSuffix = ".shadow"
            providers.gradleProperty("gemmaShadowSource").orNull?.let { source ->
                externalNativeBuild.cmake.arguments += "-DMARK1_GEMMA_SOURCE=${rootProject.file(source).absolutePath}"
                externalNativeBuild.cmake.targets += listOf("ivd_analyzer", "reading_gemma")
            }
            signingConfig = signingConfigs.getByName("debug")
        }
        sourceSets.getByName(shadow.name).java.srcDir("src/release/java")
        testBuildType = shadow.name
        sourceSets.getByName("androidTest").apply {
            java.setSrcDirs(listOf("src/shadowTest/java", "src/androidTest/java/com/cosmasbio/mark1/data/reading"))
            assets.setSrcDirs(listOf("src/shadowTest/assets", rootProject.file("docs/fixtures/reading-v1"), rootProject.file("app/schemas"), "src/androidTest/assets"))
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    kotlinOptions {
        jvmTarget = "11"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.graphics.path)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)

    // Room 로컬 DB
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    // 서버 동기화
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.retrofit)
    implementation(libs.retrofit.kotlinx.serialization)
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.9.0")
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging)
    implementation(libs.kotlinx.serialization.json)

    // '의사 찾기' 화면의 내장 네이버 지도 + 주변 병원 위치
    implementation(libs.play.services.location)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.naver.map.sdk)
    implementation(libs.naver.map.compose)

    testImplementation(libs.junit)
    // 전송 로직을 실제 HTTP 로 검증하는 모의 서버(upload_id · 재시도 · 오류 코드별 처리 테스트)
    testImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    if (providers.gradleProperty("readingShadow").orNull == "true") {
        androidTestImplementation("com.google.ai.edge.litert:litert:2.3.2")
    }
    debugImplementation("com.google.ai.edge.litert:litert:2.3.2")
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Keep Room schemas for non-destructive migration verification.
ksp { arg("room.schemaLocation", "$projectDir/schemas") }

// LiteRT 2.3.2's Kotlin metadata is newer than the app's Kotlin compiler.
// The debug integration is verified against this pinned runtime.
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    if (name == "compileDebugKotlin" || name == "kspDebugKotlin" ||
        name == "compileDebugAndroidTestKotlin" || name == "kspDebugAndroidTestKotlin" ||
        name == "compileDebugUnitTestKotlin" || name == "kspDebugUnitTestKotlin" ||
        name == "compileShadowAndroidTestKotlin" || name == "kspShadowAndroidTestKotlin") {
        compilerOptions.freeCompilerArgs.add("-Xskip-metadata-version-check")
    }
}
