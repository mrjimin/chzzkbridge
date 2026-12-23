plugins {
    `java-library`
}

dependencies {
    api(project(":common"))
    implementation("io.github.mrjimin:chzzk4k-session:0.1.0")
    compileOnly("org.slf4j:slf4j-api:2.0.17")
    compileOnly("org.yaml:snakeyaml:2.2")
}
