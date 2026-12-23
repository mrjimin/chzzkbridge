package io.github.mrjimin.chzzkbridge.paper

import org.bukkit.configuration.file.YamlConfiguration
import java.io.File

/** server.yml이 없으면 서버 폴더 이름으로 만듦 */
internal fun loadServerName(dataFolder: File): String {
    val file = dataFolder.resolve("server.yml")
    val yaml = YamlConfiguration.loadConfiguration(file)
    yaml.getString("name")?.takeIf { it.isNotBlank() }?.let { return it }
    val name = File("").absoluteFile.name
    yaml.set("name", name)
    yaml.save(file)
    return name
}
