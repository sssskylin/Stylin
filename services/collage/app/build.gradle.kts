plugins {
    id("stylin.kotlin")
    application
}

dependencies {
    implementation(project(":services:collage:presentation"))
    implementation(project(":services:collage:infrastructure"))
    runtimeOnly(libs.grpc.netty.shaded)
    runtimeOnly(libs.logback.classic)
}

application {
    mainClass.set("collage.app.MainKt")
    applicationDefaultJvmArgs = listOf("-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-Djava.awt.headless=true")
}
