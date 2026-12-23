package io.github.mrjimin.chzzkbridge.core

import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.command.AdminAction
import io.github.mrjimin.chzzkbridge.core.command.Commands
import io.github.mrjimin.chzzkbridge.core.config.BridgeConfig
import io.github.mrjimin.chzzkbridge.core.config.loadConfig
import io.github.mrjimin.chzzkbridge.core.config.loadMessages
import org.slf4j.Logger
import java.nio.file.Path
import java.util.*
import java.util.concurrent.ConcurrentHashMap

/** 플러그인이 쓰는 진입점. 리로드 때 [BridgeService]를 새로 만들어 모든 설정을 적용 */
class Bridge(
    config: BridgeConfig,
    private val directory: Path,
    private val logger: Logger,
    private val platform: Platform,
    /** 플랫폼에서 쓰지 않는 설정을 비움 */
    private val adjust: (BridgeConfig) -> BridgeConfig = { it },
) {
    private val online = ConcurrentHashMap.newKeySet<UUID>()
    private val modPlayers = ConcurrentHashMap.newKeySet<UUID>()
    private val hudPlayers = ConcurrentHashMap.newKeySet<UUID>()
    private val quizHudPlayers = ConcurrentHashMap.newKeySet<UUID>()

    @Volatile
    private var service = create(adjust(config))

    fun start() = service.start()

    fun shutdown() = service.shutdown()

    fun tick() = service.tick()

    fun join(player: UUID) {
        online.add(player)
        service.join(player)
    }

    fun quit(player: UUID) {
        online.remove(player)
        service.quit(player)
    }

    fun next(player: UUID, server: String, world: String = "") = service.next(player, server, world)

    fun ack(player: UUID, id: String) = service.ack(player, id)

    fun onClientMessage(player: UUID, message: Message) = service.onClientMessage(player, message)

    fun command(sender: UUID?, args: List<String>, send: (String) -> Unit) = service.command(sender, args, send)

    fun adminCommand(sender: UUID?, args: List<String>, findPlayer: (String) -> UUID?, send: (String) -> Unit) {
        if (Commands.admin(args.firstOrNull()) == AdminAction.RELOAD) reload(send)
        else service.adminCommand(sender, args, findPlayer, send)
    }

    /** config.yml의 admins에 적은 플레이어 */
    fun isAdmin(player: UUID) = service.isAdmin(player)

    fun denyAdmin(player: UUID?, send: (String) -> Unit) = service.reply(send)("no-admin", "uuid" to player)

    fun suggestUser(args: List<String>) = service.suggestUser(args)

    fun suggestAdmin(args: List<String>, players: List<String>) = service.suggestAdmin(args, players)

    private fun create(config: BridgeConfig) = BridgeService(config, directory, logger, platform, modPlayers, hudPlayers, quizHudPlayers)

    @Synchronized
    private fun reload(send: (String) -> Unit) {
        try {
            // 잘못된 파일이면 여기서 끝나고 지금 연결은 그대로 유지
            val config = adjust(loadConfig(directory, logger::warn))
            require(config.settings.isReady) { "chzzk.client-id / client-secret is empty" }
            loadMessages(directory)

            if (config.settings == service.settings) {
                val warnings = service.reloadContent()
                val reply = service.reply(send)
                if (warnings.isEmpty()) reply("reloaded")
                else reply("reload-warnings", "count" to warnings.size, "first" to warnings.first())
            } else {
                service.shutdown()
                service = create(config)
                online.forEach(service::join)
                service.start()
                modPlayers.forEach(service::sendInfo)
                service.reply(send)("reloaded-restart")
            }
        } catch (e: Exception) {
            logger.error("Failed to reload", e)
            service.reply(send)("reload-failed", "error" to e.message?.lineSequence()?.first().orEmpty())
        }
    }
}
