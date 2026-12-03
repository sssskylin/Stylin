plugins {
    id("stylin.kotlin")
    application
}

dependencies {
    implementation(project(":proto"))
    implementation(project(":common"))
    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.auth)
    implementation(libs.ktor.server.authJwt)
    implementation(libs.ktor.server.statusPages)
    implementation(libs.ktor.server.callLogging)
    implementation(libs.ktor.server.callId)
    implementation(libs.java.jwt)
    implementation(libs.protobuf.java.util)
    runtimeOnly(libs.grpc.netty.shaded)
    runtimeOnly(libs.logback.classic)
}

application {
    mainClass.set("gateway.MainKt")
    applicationDefaultJvmArgs = listOf("-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError")
}
