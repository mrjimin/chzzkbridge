// 라이브러리는 plugin.yml의 libraries가 제공하고, jar에는 이 프로젝트의 코드만 담음
val bundled = listOf(":common", ":core")
bundled.forEach { evaluationDependsOn(it) }

dependencies {
    compileOnly(project(":common"))
    compileOnly(project(":core"))
    compileOnly("io.papermc.paper:paper-api:26.3.build.+")
}

tasks.jar {
    archiveBaseName.set("ChzzkBridge-Paper")
    bundled.forEach { from(project(it).the<SourceSetContainer>()["main"].output) }
}
