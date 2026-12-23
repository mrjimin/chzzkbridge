plugins {
    id("net.fabricmc.fabric-loom")
}

repositories {
    maven("https://maven.fabricmc.net/")
    maven("https://maven.terraformersmc.com/releases/")
}

dependencies {
    // Mod Menu는 있으면 연동. 실행에 필수는 아님
    compileOnly("com.terraformersmc:modmenu:21.0.3")
    minecraft("com.mojang:minecraft:26.3")
    implementation("net.fabricmc:fabric-loader:0.20.1")
    implementation("net.fabricmc.fabric-api:fabric-api:0.170.0+26.3")
    implementation("net.fabricmc:fabric-language-kotlin:1.14.4+kotlin.2.5.0")
    implementation(project(":common"))
    include(project(":common"))
}

base {
    archivesName.set("ChzzkBridge-Fabric")
}
