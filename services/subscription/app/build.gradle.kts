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
    implementation(libs.subscription.application)
    implementation(libs.subscription.infrastructure)
    implementation(libs.subscription.presentation)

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
    runtimeOnly(libs.grpc.netty.shaded)
    runtimeOnly(libs.logback.classic)
    implementation(libs.liquibase.core)
    implementation(libs.logback.classic)
}

application {
    mainClass.set("subscription.app.MainKt")
}
