package io.github.mrjimin.chzzkbridge.paper

import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.Protocol
import io.github.mrjimin.chzzkbridge.core.Bridge
import io.github.mrjimin.chzzkbridge.core.Platform
import io.github.mrjimin.chzzkbridge.core.command.Commands
import io.github.mrjimin.chzzkbridge.core.config.loadConfig
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.minimessage.MiniMessage
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.event.EventHandler
import org.bukkit.event.Listener
import org.bukkit.event.player.PlayerJoinEvent
import org.bukkit.event.player.PlayerQuitEvent
import org.bukkit.plugin.messaging.PluginMessageListener
import java.util.*

/** 프록시 없이 Paper 하나가 연동과 지급을 모두 담당 */
class StandaloneMode(private val plugin: ChzzkBridgePaper) : PaperMode, Platform, Listener, PluginMessageListener {
    private val runner = ActionRunner(plugin)
    private lateinit var service: Bridge

    override fun enable(): String? {
        val server = plugin.server
        val proxy = server.serverConfig
        if (!server.onlineMode && !(proxy.isProxyEnabled && proxy.isProxyOnlineMode)) {
            return "ChzzkBridge requires online-mode, because tokens are bound to player UUIDs."
        }
        val directory = plugin.dataFolder.toPath()
        val config = loadConfig(directory, plugin.logger::warning)
        if (!config.settings.isReady) return "Set chzzk.client-id and chzzk.client-secret in config.yml."

        // 비활성 서버는 프록시 전용 설정
        service = Bridge(config, directory, plugin.slF4JLogger, this) { it.copy(disabledServers = emptySet()) }
        server.onlinePlayers.forEach { service.join(it.uniqueId) }
        service.start()

        server.messenger.registerIncomingPluginChannel(plugin, Protocol.CLIENT_CHANNEL, this)
        server.messenger.registerOutgoingPluginChannel(plugin, Protocol.CLIENT_CHANNEL)
        server.pluginManager.registerEvents(this, plugin)
        server.scheduler.runTaskTimer(plugin, Runnable { deliver() }, 5L, 5L)
        return null
    }

    override fun disable() = service.shutdown()

    private fun deliver() {
        service.tick()
        plugin.server.onlinePlayers.forEach(::deliverTo)
    }

    private fun deliverTo(player: Player) {
        // 사망 중에 지급하면 아이템이 사라질 수 있음
        if (player.isDead) return
        val event = service.next(player.uniqueId, "", player.world.name) ?: return
        // 지급 전에 완료 처리: 중간에 꺼지면 중복 지급 대신 누락
        service.ack(player.uniqueId, event.id)
        runner.run(player, event)
    }

    override fun wake(player: UUID) = onMain(player, ::deliverTo)

    override fun command(sender: CommandSender, command: Command, args: List<String>) {
        val player = (sender as? Player)?.uniqueId
        val send: (String) -> Unit = { sender.sendMessage(render(it)) }
        // 관리 명령어 권한은 plugin.yml이 확인
        if (command.name == Commands.ADMIN) {
            service.adminCommand(player, args, { plugin.server.getPlayerExact(it)?.uniqueId }, send)
        } else {
            service.command(player, args, send)
        }
    }

    override fun complete(command: Command, args: List<String>): List<String> =
        if (command.name == Commands.ADMIN) service.suggestAdmin(args, plugin.server.onlinePlayers.map { it.name })
        else service.suggestUser(args)

    override fun onPluginMessageReceived(channel: String, player: Player, message: ByteArray) {
        if (channel != Protocol.CLIENT_CHANNEL) return
        Message.decode(message)?.let { service.onClientMessage(player.uniqueId, it) }
    }

    @EventHandler
    fun onJoin(event: PlayerJoinEvent) = service.join(event.player.uniqueId)

    @EventHandler
    fun onQuit(event: PlayerQuitEvent) = service.quit(event.player.uniqueId)

    override fun notify(player: UUID, text: String) = onMain(player) { it.sendMessage(render(text)) }

    override fun sendToClient(player: UUID, data: ByteArray) =
        onMain(player) { it.sendPluginMessage(plugin, Protocol.CLIENT_CHANNEL, data) }

    override fun playerName(player: UUID): String? = plugin.server.getPlayer(player)?.name

    override fun openLink(player: UUID, text: String, url: String) =
        onMain(player) { it.sendMessage(render(text).clickEvent(ClickEvent.openUrl(url))) }

    private fun render(text: String) = MiniMessage.miniMessage().deserialize(text)

    /** 메인 스레드가 아니면 넘겨서 실행. 순서가 바뀌지 않도록 메인 스레드에서는 바로 실행 */
    private fun onMain(player: UUID, action: (Player) -> Unit) {
        if (!plugin.isEnabled) return
        val task = Runnable { plugin.server.getPlayer(player)?.let(action) }
        if (plugin.server.isPrimaryThread) task.run() else plugin.server.scheduler.runTask(plugin, task)
    }
}
