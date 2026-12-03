plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.ktor)
    alias(libs.plugins.kotlinPluginSerialization)
    application
}

kotlin {
    jvmToolchain(24)
}

dependencies {
    implementation(libs.users.application)
    implementation(libs.users.infrastructure)
    implementation(libs.users.presentation)
    implementation(libs.wardrobe.application)
    implementation(libs.wardrobe.infrastructure)
    implementation(libs.wardrobe.presentation)

    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.contentNegotiation)
    implementation(libs.ktor.serialization.json)
    implementation(libs.ktor.server.auth)
    implementation(libs.ktor.server.authJwt)
    implementation(libs.ktor.server.statusPages)
    implementation(libs.ktor.server.callLogging)
    implementation(libs.ktor.server.callId)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.hikari)
    runtimeOnly(libs.postgresql)
    implementation(libs.liquibase.core)
    implementation(libs.logback.classic)
}

application {
    mainClass.set("app.MainKt")
}
