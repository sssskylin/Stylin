plugins {
    alias(libs.plugins.ktlintGradle) apply false
}

allprojects {
    group = "com.closet"
    version = "1.0.0"
}

subprojects {
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
}


