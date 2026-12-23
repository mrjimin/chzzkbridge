package io.github.mrjimin.chzzkbridge.paper

import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.plugin.java.JavaPlugin

/** config.yml의 type에 따른 동작 */
interface PaperMode {
    /** 켤 수 없으면 이유를 반환 */
    fun enable(): String?

    fun disable() {}

    fun command(sender: CommandSender, command: Command, args: List<String>)

    fun complete(command: Command, args: List<String>): List<String> = emptyList()
}

class ChzzkBridgePaper : JavaPlugin() {
    private var mode: PaperMode? = null

    override fun onEnable() {
        saveDefaultConfig()
        // type은 명시적으로만 결정. 자동 판별은 메시지 위조에 약함
        val selected = when (config.getString("type")?.lowercase()) {
            "proxy" -> ProxyMode(this)
            "plugin" -> StandaloneMode(this)
            else -> null
        }
        val problem = if (selected == null) "Unknown type in config.yml. Use plugin or proxy." else selected.enable()
        if (problem != null) {
            logger.severe(problem)
            server.pluginManager.disablePlugin(this)
            return
        }
        mode = selected
    }

    override fun onDisable() {
        mode?.disable()
        mode = null
    }

    override fun onCommand(sender: CommandSender, command: Command, label: String, args: Array<out String>): Boolean {
        mode?.command(sender, command, args.toList())
        return true
    }

    override fun onTabComplete(
        sender: CommandSender,
        command: Command,
        alias: String,
        args: Array<out String>,
    ): List<String> = mode?.complete(command, args.toList()).orEmpty()
}
