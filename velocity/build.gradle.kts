plugins {
    id("com.gradleup.shadow")
}

dependencies {
    implementation(project(":core"))
    compileOnly("com.velocitypowered:velocity-api:4.4.2-SNAPSHOT")
}

tasks.shadowJar {
    archiveBaseName.set("ChzzkBridge-Velocity")
    archiveClassifier.set("")
    dependencies {
        exclude(dependency("org.slf4j:.*"))
    }
    filesMatching("META-INF/services/**") {
        duplicatesStrategy = DuplicatesStrategy.INCLUDE
    }
    mergeServiceFiles()
}

tasks.build {
    dependsOn(tasks.shadowJar)
}
