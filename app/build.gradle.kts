plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.kotlin.plugin.parcelize")
}
android {
    namespace = "dev.local.sunwindowdemo"
    compileSdkVersion("android-37.0")
    defaultConfig {
        // Preserve Demo8.2 data, permissions, LSPosed scope and runtime identity.
        applicationId = "dev.nativecomplements.module"
        minSdk = 34
        targetSdk = 37
        versionCode = 397
        versionName = "1.3"
    }
    flavorDimensions += "product"
    productFlavors {
        create("full") {
            dimension = "product"
            proguardFile("proguard-rules.pro")
        }
        // 恢复官方独立小窗产品（历史上存在，后因产品整合移除）。
        // 用于 Amadeus 小窗方案验证：纯小窗、无识屏/游戏/通知拦截。
        create("window") {
            dimension = "product"
            // Amadeus 集成版：全新包名，小窗用补全计划原装逻辑 + 长按识屏
            applicationId = "io.github.abjec125.amadeus"
            // 互传联盟协议要求 targetSdk 36：targetSdk 37 的 WiFi Direct / 附近设备权限
            // 行为变更会导致 P2P 建组后对端 WS 连不上（收发全废）。full flavor 保持 37。
            targetSdk = 36
            proguardFile("proguard-window.pro")
            resValue("string", "app_name", "Amadeus")
            resValue("string", "description", "澎湃小窗 · 长按识屏")
        }
    }
    signingConfigs {
        create("demoUpdate") {
            storeFile = rootProject.file(".local/demo.keystore")
            storePassword = "android"
            keyAlias = "demo"
            keyPassword = "android"
        }
    }
    buildTypes {
        getByName("release") {
            // Experimental R8 build: preserve module semantics, optimize dependencies only.
            isMinifyEnabled = true
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("demoUpdate")
        }
        getByName("debug") { signingConfig = signingConfigs.getByName("demoUpdate") }
    }
    buildFeatures { compose = true; buildConfig = true }
    // Amadeus 互传：只保留 arm64-v8a，去掉 x86/x86_64/armeabi 冗余 ABI 精简体积
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a")
            isUniversalApk = false
        }
    }
    packaging.resources {
        excludes.removeAll(setOf("META-INF/LICENSE", "META-INF/NOTICE", "/META-INF/LICENSE", "/META-INF/NOTICE"))
        merges += setOf("META-INF/LICENSE", "META-INF/NOTICE")
        // Amadeus 互传：Netty 多个 jar 都带 META-INF/INDEX.LIST，需排除避免合并冲突
        excludes += setOf("META-INF/INDEX.LIST", "META-INF/*.properties", "META-INF/versions/9/module-info.class")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "2g"
            it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2")
            it.systemProperty("nativecomplements.screenshots", rootProject.file("verification/screenshots").absolutePath)
        }
    }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
    compileOnly(files("libs/libxposed-api-101.0.1.jar"))
    // Hidden framework classes used only in system_server (source: libs/hidden-stubs-src).
    compileOnly(files("libs/hidden-stubs.jar"))
    testImplementation(files("libs/libxposed-api-101.0.1.jar"))
    implementation(platform("androidx.compose:compose-bom:2025.10.01"))
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    // Pin the first release with Expressive menus; keep the existing Compose BOM.
    implementation("androidx.compose.material3:material3:1.5.0-alpha09")
    implementation("androidx.compose.material:material-icons-core:1.7.8")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.16.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // ===== Amadeus 互传依赖（从 AmadeusShare 合并，版本取本地缓存已有的）=====
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("no.nordicsemi.android.kotlin.ble:client:1.3.1")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("io.ktor:ktor-client-core:3.0.3")
    implementation("io.ktor:ktor-client-okhttp:3.0.3")
    implementation("io.ktor:ktor-client-websockets:3.0.3")
    implementation("io.ktor:ktor-server-core:3.0.3")
    implementation("io.ktor:ktor-server-netty:3.0.3")
    implementation("io.ktor:ktor-server-websockets:3.0.3")
    implementation("io.ktor:ktor-network-tls-certificates:3.0.3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.10.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.13.0")
    // kotlin-reflect 由 ktor-server-core 带入但互传用编译期序列化，runtime 排除以精简体积
    configurations.matching { it.name.endsWith("RuntimeClasspath") }.configureEach {
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-reflect")
    }
}
