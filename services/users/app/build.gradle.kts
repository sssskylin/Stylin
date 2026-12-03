plugins {
    id("stylin.kotlin")
    application
}

dependencies {
    implementation(project(":services:users:presentation"))
    implementation(project(":services:users:infrastructure"))
    runtimeOnly(libs.grpc.netty.shaded)
    runtimeOnly(libs.logback.classic)
}

application {
    mainClass.set("users.app.MainKt")
    applicationDefaultJvmArgs = listOf("-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError")
}
