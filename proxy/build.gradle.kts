import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    application
}

// Java 11 bytecode so the Android app can consume this module.
java {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_11) } }

dependencies {
    implementation(project(":reinforce-api"))
    testImplementation(libs.junit)
}

application { mainClass.set("io.github.ramasanjaya22.axiomtruss.proxy.ProxyKt") }
