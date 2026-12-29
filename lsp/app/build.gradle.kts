plugins {
    id("com.android.application")
}

android {
    namespace = "me.yun.usagipass"
    compileSdk = 37
    buildToolsVersion = "37.0.0"

    defaultConfig {
        applicationId = "me.yun.usagipass"
        minSdk = 26
        targetSdk = 36
        versionCode = 18
        versionName = "0.9.0"
        manifestPlaceholders["appLabel"] = "UsagiPass (LSP)"
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            manifestPlaceholders["appLabel"] = "UsagiPass (Debug)"
        }
        getByName("release") {
            // 只交付未签名 Release。维护者在构建环境之外用项目专用密钥签名。
            isDebuggable = false
            signingConfig = null
            isMinifyEnabled = false
            isShrinkResources = false
        }
    }

    lint {
        checkReleaseBuilds = true
        abortOnError = true
    }

    packaging {
        // libxposed 的模块元信息在 resources/META-INF/xposed/ 下，必须放行
        resources { merges += "META-INF/xposed/*" }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// libxposed api 的 Gradle 元数据会把 kotlin-stdlib 带进来（2.4 MB / 1084 类），本模块纯 Java 用不到。
// 只从**应用自身的** runtime/compile classpath 里排除；不能用全局 exclude，
// 那会把 AGP 自己的 lint worker 依赖一起排掉（release 会挂在 kotlin/enums/EnumEntriesKt）。
configurations.configureEach {
    val n = name
    if (n.endsWith("RuntimeClasspath") || n.endsWith("CompileClasspath")) {
        exclude(group = "org.jetbrains.kotlin")
    }
}
dependencies {
    implementation("io.github.libxposed:service:102.0.0")
    testImplementation("junit:junit:4.13.2")
    compileOnly("io.github.libxposed:api:102.0.0") { isTransitive = false }
}
