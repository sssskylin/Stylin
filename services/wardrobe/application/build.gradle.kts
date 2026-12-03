plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(24)
}

dependencies {
    api(project(":domain"))
    api(project(":infrastructure"))

    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.statusPages)
    implementation(libs.kotlinLogging)
    implementation(libs.logback.classic)

    testImplementation(libs.kotlin.testJunit5)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.mockk)
    testImplementation(libs.assertj)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}
