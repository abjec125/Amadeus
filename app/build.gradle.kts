plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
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
        versionName = "1.2fix"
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
            proguardFile("proguard-window.pro")
            resValue("string", "app_name", "Amadeus")
            resValue("string", "description", "澎湃小窗 · 长按识屏")
        }
        // iDroid 触感/音质移植的独立验证模块：不混入 Amadeus，验证OK后再集成。
        create("haptic") {
            dimension = "product"
            applicationId = "com.amadeus.haptic"
            proguardFile("proguard-window.pro")
            resValue("string", "app_name", "iDroid Haptics Lab")
            resValue("string", "description", "iDroid 触感与音质移植验证")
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
    // 独立验证模块：复用 window flavor 的导航 UI 源码，仅为通过 MainActivity 的编译引用；
    // 真正加载的入口由 haptic 自己的 java_init.list 决定。
    sourceSets {
        getByName("haptic") {
            java.srcDirs("src/window/java")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging.resources {
        excludes.removeAll(setOf("META-INF/LICENSE", "META-INF/NOTICE", "/META-INF/LICENSE", "/META-INF/NOTICE"))
        merges += setOf("META-INF/LICENSE", "META-INF/NOTICE")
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
}
