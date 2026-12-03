plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    api(libs.kotlinx.coroutines.core)
    api(libs.kotlinx.serialization.json)
    api(libs.kotlin.logging)
    api(libs.grpc.stub)
    api(libs.grpc.services)
    api(libs.kafka.clients)
    api(libs.hikari)
    api(libs.liquibase.core)
    api(libs.postgresql)
}
