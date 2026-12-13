// 必须写在所有语句之前。用 import 引入 Properties 而不是写 `java.util.Properties()`：
// 在 Gradle Kotlin DSL 脚本里裸写 `java` 会优先解析成 JavaPluginExtension 访问器，
// 于是 `java.util` 变成「Unresolved reference: util」，整个脚本连配置阶段都过不去。
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// ---------------------------------------------------------------------------
// release 签名：README / docs/03 让人把签名材料写进根目录 keystore.properties，
// 但原脚本里完全没有读取逻辑，导致 assembleRelease 只能产出 unsigned 包。
// 这里按文档实现；文件不存在时保持"未签名"路径，保证没有签名材料的机器也能出 release 包。
// ---------------------------------------------------------------------------
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties().apply {
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { load(it) }
    }
}
val hasReleaseKeystore = keystorePropertiesFile.exists() &&
    keystoreProperties.getProperty("storeFile").orEmpty().isNotBlank()

// release 是否开启 R8。默认开启；若后续接入的库依赖反射且没有自带 consumer rules，
// 可以先 `-Pshengyue.minifyRelease=false` 出包定位，再补 proguard 规则。
val minifyRelease = providers.gradleProperty("shengyue.minifyRelease")
    .map { it.toBoolean() }
    .orElse(true)
    .get()

android {
    namespace = "com.shengyue.audiobook"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.shengyue.audiobook"
        minSdk = 26
        targetSdk = 36
        versionCode = 5
        versionName = "0.1.4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        vectorDrawables { useSupportLibrary = true }
    }

    signingConfigs {
        // 只有真的存在 keystore.properties 时才创建：空 signingConfig 会让 assembleRelease
        // 直接失败，而 docs/03 期望没有签名材料时仍能产出 app-release-unsigned.apk。
        if (hasReleaseKeystore) {
            create("release") {
                // 相对路径按仓库根目录解析，绝对路径原样使用。
                storeFile = rootProject.file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // 原配置 isMinifyEnabled=false 却仍声明 proguardFiles —— R8 根本不会执行，
            // 那两行是死配置（"配了混淆规则但没开混淆"）。Room 2.7 / Media3 1.7 /
            // Compose / Coil 3 的 AAR 都自带 consumer ProGuard 规则，风险可控，
            // 这里开启 R8 + 资源压缩；项目自身的入口与反射点规则见 app/proguard-rules.pro。
            isMinifyEnabled = minifyRelease
            isShrinkResources = minifyRelease
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseKeystore) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
        debug {
            // 组件名在 Manifest 里都是相对名（.playback.PlaybackService），系统按运行时
            // packageName 解析成 com.shengyue.audiobook.debug.playback.PlaybackService；
            // PlayerController 里的 ComponentName(appContext, PlaybackService::class.java)
            // 同样基于运行时包名构造，因此 .debug 后缀不会导致 SessionToken 绑定失败。
            // 保留该后缀是为了 debug/release 共存安装。
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // 纯 JVM 单测不启动 Android 运行时；一旦被测代码间接碰到 android.*（例如 Log、
            // TextUtils），默认会抛 "Method ... not mocked"。返回默认值让测试只关注纯逻辑。
            isReturnDefaultValues = true
        }
    }

    lint {
        // 并行开发期间 java/ 源码仍在变动，lint 作为报告而不阻塞打包。
        abortOnError = false
        warningsAsErrors = false
        // 规避 Windows 上 lintVitalAnalyzeRelease 文件占用导致 release 打包卡死（docs/03 §4）。
        // release 前的静态检查改由 CI 的 :app:lintDebug 单独执行。
        checkReleaseBuilds = false
        // 版本升级类检查依赖网络，内网/离线构建机上只会刷屏。
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
        // Media3 的 UnstableApi 是"标注为不稳定但仍在正常使用"的 API。本项目大量使用
        // MediaLibrarySession / MediaSession.Callback / setWakeMode 等，逐个方法加
        // @OptIn 会污染 20+ 处签名；按 Media3 官方建议在模块级一次性声明。
        // 这不是"关掉检查"——它只对 UnstableApi 这一条生效，其余 lint 规则不变。
        disable += "UnsafeOptInUsageError"
    }

    packaging {
        resources.excludes += setOf(
            // 各依赖重复携带的许可证/元数据，打进 APK 只会增大体积
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
            "/META-INF/LICENSE*",
            "/META-INF/NOTICE*",
            // Kotlin 编译期元数据；App 不使用 kotlin-reflect，运行时无需加载
            "/META-INF/*.kotlin_module",
            "/META-INF/*.version",
        )
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.06.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.9.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.1")
    implementation("androidx.navigation:navigation-compose:2.9.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.datastore:datastore-preferences:1.1.7")
    implementation("androidx.room:room-runtime:2.7.2")
    implementation("androidx.room:room-ktx:2.7.2")
    ksp("androidx.room:room-compiler:2.7.2")

    implementation("androidx.media3:media3-exoplayer:1.7.1")
    implementation("androidx.media3:media3-session:1.7.1")
    implementation("androidx.media3:media3-ui:1.7.1")

    implementation("io.coil-kt.coil3:coil-compose:3.2.0")
    implementation("io.coil-kt.coil3:coil-video:3.2.0")

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
