plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(24)
}

dependencies {
    implementation(project(":domain"))

    implementation(libs.ktor.server.auth)
    implementation(libs.ktor.server.authJwt)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.aws.s3)
    implementation(libs.postgresql)
}
