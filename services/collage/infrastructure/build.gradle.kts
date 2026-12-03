plugins {
    id("stylin.kotlin")
}

dependencies {
    api(project(":services:collage:domain"))
    api(project(":common"))
    implementation(libs.postgresql)
    implementation(libs.aws.s3)
    api(project(":proto"))
}
