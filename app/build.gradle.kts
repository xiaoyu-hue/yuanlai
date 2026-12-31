import java.io.FileInputStream
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// 正式签名配置读本地 keystore.properties（已列入 .gitignore，不入仓）。
// 文件格式：storeFile / storePassword / keyAlias / keyPassword。
// 无此文件时 release 构建明确报错，不静默使用 debug 签名冒充正式版。
val keystorePropertiesFile = rootProject.file("keystore.properties")
val keystoreProperties = Properties()
val hasReleaseSigning = keystorePropertiesFile.exists()
if (hasReleaseSigning) {
    keystoreProperties.load(FileInputStream(keystorePropertiesFile))
}

android {
    namespace = "yuanlai.app"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "yuanlai.app"
        minSdk = 28
        targetSdk = 36
        versionCode = 2
        versionName = "1.0.0"
    }
    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystoreProperties["storeFile"] as String)
                storePassword = keystoreProperties["storePassword"] as String
                keyAlias = keystoreProperties["keyAlias"] as String
                keyPassword = keystoreProperties["keyPassword"] as String
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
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
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":data:repository"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

// 无正式签名配置时，release 打包任务直接失败并说明原因，
// 避免产出未签名或 debug 签名冒充正式版的安装包。
gradle.taskGraph.whenReady {
    val releasePackaging =
        allTasks.any {
            it.name in setOf("assembleRelease", "bundleRelease", "packageRelease")
        }
    if (releasePackaging && !hasReleaseSigning) {
        throw GradleException(
            "缺少正式签名配置：请在仓库根目录放置 keystore.properties" +
                "（storeFile/storePassword/keyAlias/keyPassword，不入仓）后重试。" +
                "release 构建不会静默使用 debug 签名。",
        )
    }
}
