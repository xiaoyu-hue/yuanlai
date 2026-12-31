plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.ktlint) apply false
}

// 格式门禁：全部子项目统一 ktlint，CI 执行 ktlintCheck。
subprojects {
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
}
