import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

plugins {
    kotlin("jvm") version "2.5.0" apply false
    id("com.gradleup.shadow") version "9.6.1" apply false
    id("net.fabricmc.fabric-loom") version "1.20-SNAPSHOT" apply false
}

subprojects {
    apply(plugin = "org.jetbrains.kotlin.jvm")

    group = "io.github.mrjimin.chzzkbridge"
    version = "1.0.0"

    repositories {
        mavenCentral()
        maven("https://repo.papermc.io/repository/maven-public/")
    }

    dependencies {
        "testImplementation"(kotlin("test"))
        "testRuntimeOnly"("org.junit.platform:junit-platform-launcher")
    }

    extensions.configure<KotlinJvmProjectExtension> {
        jvmToolchain(25)
    }

    tasks.withType<Test>().configureEach {
        useJUnitPlatform()
    }
}
