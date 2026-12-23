package io.github.mrjimin.chzzkbridge.paper

import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.Protocol
import io.github.mrjimin.chzzkbridge.Signer
import org.bukkit.command.Command
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.plugin.messaging.PluginMessageListener

/** Velocity가 정한 보상을 실행하고 확인을 돌려보냄 */
class ProxyMode(private val plugin: ChzzkBridgePaper) : PaperMode, PluginMessageListener {
    private val runner = ActionRunner(plugin)
    private val seen by lazy { SeenEvents(plugin.dataFolder.toPath().resolve("seen.txt")) }
    private lateinit var signer: Signer
    private var serverName = ""
    private var nameMismatchWarned = false

    override fun enable(): String? {
        val server = plugin.server
        if (!server.serverConfig.isProxyEnabled) {
            return "config.yml 이 type: proxy 인데 프록시 설정이 꺼져 있습니다. " +
                "Velocity를 쓰면 config/paper-global.yml 의 proxies.velocity 를 켜고, 안 쓰면 type: plugin 으로 바꾸세요."
        }
        serverName = loadServerName(plugin.dataFolder)
        val key = plugin.dataFolder.resolve("bridge.key")
        if (!key.isFile) {
            return "bridge.key 가 없습니다. Velocity의 plugins/chzzkbridge/bridge.key 를 " +
                "이 서버의 ${plugin.dataFolder.path}/ 에 복사하고 서버를 다시 시작하세요."
        }
        signer = Signer(key.readText())
        server.messenger.registerIncomingPluginChannel(plugin, Protocol.SERVER_CHANNEL, this)
        server.messenger.registerOutgoingPluginChannel(plugin, Protocol.SERVER_CHANNEL)
        return null
    }

    override fun command(sender: CommandSender, command: Command, args: List<String>) {
        sender.sendMessage("치지직 » 프록시가 명령어를 받지 못했어요. 관리자는 Velocity 콘솔의 ChzzkBridge 오류를 확인해주세요.")
    }

    override fun onPluginMessageReceived(channel: String, player: Player, message: ByteArray) {
        if (channel != Protocol.SERVER_CHANNEL) return
        val data = signer.verify(player.uniqueId, message)
        if (data == null) {
            plugin.logger.warning("Rejected an unsigned message. Check bridge.key.")
            return
        }
        val event = Message.decode(data) as? Message.Deliver ?: return
        // 확인을 보내지 않으면 프록시가 다시 보냄
        if (player.isDead) return
        warnOnNameMismatch(event.server)
        // 지급 전에 기록: 중간에 꺼지면 중복 지급 대신 누락
        if (seen.add(event.id)) runner.run(player, event)
        player.sendPluginMessage(plugin, Protocol.SERVER_CHANNEL, Message.Ack(event.id).encode())
    }

    private fun warnOnNameMismatch(proxyName: String) {
        if (nameMismatchWarned || proxyName == serverName) return
        nameMismatchWarned = true
        plugin.logger.warning("server.yml name '$serverName' differs from the proxy server name '$proxyName'.")
    }
}
