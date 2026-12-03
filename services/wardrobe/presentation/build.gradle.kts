plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(24)
}

dependencies {
//    api(project(":proto"))
    implementation(project(":application"))

    implementation(libs.ktor.server.core)
    implementation(libs.ktor.server.netty)
    implementation(libs.ktor.server.contentNegotiation)
    implementation(libs.ktor.serialization.json)
    implementation(libs.ktor.server.statusPages)
    implementation(libs.ktor.server.authJwt)
    implementation(libs.ktor.server.auth)

}
