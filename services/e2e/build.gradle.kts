plugins {
    id("stylin.kotlin")
}

// Test-only module: runs real service code from several services against each other over in-process gRPC.
dependencies {
    testImplementation(project(":services:wardrobe:presentation"))
    testImplementation(project(":services:subscription:presentation"))
    testImplementation(project(":services:collage:presentation"))
    testImplementation(libs.grpc.inprocess)
}
