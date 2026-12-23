package io.github.mrjimin.chzzkbridge.velocity

import com.google.inject.Inject
import com.velocitypowered.api.command.CommandSource
import com.velocitypowered.api.command.SimpleCommand
import com.velocitypowered.api.event.Subscribe
import com.velocitypowered.api.event.connection.DisconnectEvent
import com.velocitypowered.api.event.connection.PluginMessageEvent
import com.velocitypowered.api.event.player.ServerConnectedEvent
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent
import com.velocitypowered.api.plugin.annotation.DataDirectory
import com.velocitypowered.api.proxy.Player
import com.velocitypowered.api.proxy.ProxyServer
import com.velocitypowered.api.proxy.ServerConnection
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.Protocol
import io.github.mrjimin.chzzkbridge.Signer
import io.github.mrjimin.chzzkbridge.core.Bridge
import io.github.mrjimin.chzzkbridge.core.Platform
import io.github.mrjimin.chzzkbridge.core.command.Commands
import io.github.mrjimin.chzzkbridge.core.config.loadConfig
import io.github.mrjimin.chzzkbridge.core.storage.writeAtomically
import net.kyori.adventure.text.event.ClickEvent
import net.kyori.adventure.text.minimessage.MiniMessage
import org.slf4j.Logger
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import java.util.*
import java.util.concurrent.TimeUnit

class ChzzkBridgeVelocity @Inject constructor(
    private val server: ProxyServer,
    private val logger: Logger,
    @DataDirectory private val dataDirectory: Path,
) : Platform {
    private val clientChannel = MinecraftChannelIdentifier.create(Protocol.NAMESPACE, Protocol.CLIENT_PATH)
    private val serverChannel = MinecraftChannelIdentifier.create(Protocol.NAMESPACE, Protocol.SERVER_PATH)
    private var service: Bridge? = null
    private lateinit var signer: Signer

    @Subscribe
    fun onInitialize(event: ProxyInitializeEvent) {
        server.channelRegistrar.register(clientChannel, serverChannel)
        signer = Signer(loadKey())
        val config = loadConfig(dataDirectory) { logger.warn(it) }
        if (!config.settings.isReady) {
            logger.error("plugins/chzzkbridge/config.yml 의 chzzk.client-id, chzzk.client-secret 을 입력하고 Velocity를 다시 시작하세요.")
            return
        }
        if (!server.configuration.isOnlineMode) {
            logger.error("velocity.toml 의 online-mode 를 true 로 바꾸고 다시 시작하세요. (로그인 정보가 정품 UUID에 저장됩니다)")
            return
        }
        config.disabledServers.filter { server.getServer(it).isEmpty }
            .forEach { logger.warn("Unknown server in disabled-servers: {}", it) }
        service = Bridge(config, dataDirectory, logger, this).also { it.start() }

        register(Commands.USER, Commands.USER_ALIASES, UserCommand())
        register(Commands.ADMIN, Commands.ADMIN_ALIASES, AdminCommand())
        server.scheduler.buildTask(this, Runnable {
            service?.tick()
            server.allPlayers.forEach(::deliver)
        })
            .repeat(1, TimeUnit.SECONDS)
            .schedule()
    }

    @Subscribe
    fun onShutdown(event: ProxyShutdownEvent) {
        service?.shutdown()
    }

    @Subscribe
    fun onConnected(event: ServerConnectedEvent) {
        service?.join(event.player.uniqueId)
    }

    @Subscribe
    fun onDisconnect(event: DisconnectEvent) {
        service?.quit(event.player.uniqueId)
    }

    @Subscribe
    fun onPluginMessage(event: PluginMessageEvent) {
        if (event.identifier != clientChannel && event.identifier != serverChannel) return
        // 양방향 모두 프록시에서 끊어야 위조를 막을 수 있음
        event.result = PluginMessageEvent.ForwardResult.handled()

        val service = service ?: return
        val source = event.source
        val message = Message.decode(event.data) ?: return
        if (event.identifier == clientChannel && source is Player) {
            service.onClientMessage(source.uniqueId, message)
        } else if (event.identifier == serverChannel && source is ServerConnection && message is Message.Ack) {
            service.ack(source.player.uniqueId, message.id)
            // 다음 것을 바로 보냄
            deliver(source.player)
        }
    }

    override fun notify(player: UUID, text: String) {
        server.getPlayer(player).ifPresent { it.sendMessage(render(text)) }
    }

    override fun wake(player: UUID) {
        server.getPlayer(player).ifPresent(::deliver)
    }

    private fun render(text: String) = MiniMessage.miniMessage().deserialize(text)

    override fun playerName(player: UUID): String? = server.getPlayer(player).map { it.username }.orElse(null)

    override fun sendToClient(player: UUID, data: ByteArray) {
        server.getPlayer(player).ifPresent { it.sendPluginMessage(clientChannel, data) }
    }

    override fun openLink(player: UUID, text: String, url: String) {
        server.getPlayer(player).ifPresent {
            it.sendMessage(render(text).clickEvent(ClickEvent.openUrl(url)))
        }
    }

    private fun deliver(player: Player) {
        try {
            val connection = player.currentServer.orElse(null) ?: return
            val event = service?.next(player.uniqueId, connection.serverInfo.name) ?: return
            connection.sendPluginMessage(serverChannel, signer.sign(player.uniqueId, event.encode()))
        } catch (e: Exception) {
            logger.error("Failed to deliver to {}", player.username, e)
        }
    }

    /** Paper 서버에 복사할 서명 키 */
    private fun loadKey(): String {
        val path = dataDirectory.resolve("bridge.key")
        if (!Files.exists(path)) {
            val key = ByteArray(32).also(SecureRandom()::nextBytes).joinToString("") { "%02x".format(it) }
            writeAtomically(path, key.toByteArray())
        }
        return Files.readString(path)
    }

    private fun register(name: String, aliases: Array<String>, command: SimpleCommand) {
        val meta = server.commandManager.metaBuilder(name).aliases(*aliases).plugin(this).build()
        server.commandManager.register(meta, command)
    }

    private fun reply(source: CommandSource): (String) -> Unit =
        { source.sendMessage(render(it)) }

    private inner class UserCommand : SimpleCommand {
        override fun execute(invocation: SimpleCommand.Invocation) {
            val source = invocation.source()
            service?.command((source as? Player)?.uniqueId, invocation.arguments().toList(), reply(source))
        }

        override fun suggest(invocation: SimpleCommand.Invocation): List<String> =
            service?.suggestUser(invocation.arguments().toList()).orEmpty()
    }

    private inner class AdminCommand : SimpleCommand {
        override fun execute(invocation: SimpleCommand.Invocation) {
            val source = invocation.source()
            // 권한이 없어도 뒤의 서버로 넘기지 않고 방법을 알려줌
            if (!allowed(source)) {
                service?.denyAdmin((source as? Player)?.uniqueId, reply(source))
                return
            }
            service?.adminCommand(
                sender = (source as? Player)?.uniqueId,
                args = invocation.arguments().toList(),
                findPlayer = { server.getPlayer(it).map { player -> player.uniqueId }.orElse(null) },
                send = reply(source),
            )
        }

        private fun allowed(source: CommandSource) =
            source.hasPermission(ADMIN) || (source is Player && service?.isAdmin(source.uniqueId) == true)

        override fun suggest(invocation: SimpleCommand.Invocation): List<String> =
            if (!allowed(invocation.source())) emptyList()
            else service?.suggestAdmin(invocation.arguments().toList(), server.allPlayers.map { it.username }).orEmpty()
    }

    private companion object {
        const val ADMIN = "chzzkbridge.admin"
    }
}
