package io.github.mrjimin.chzzkbridge.core.session

import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.ContentStore
import io.github.mrjimin.chzzkbridge.core.Platform
import io.github.mrjimin.chzzkbridge.core.command.Reply
import io.github.mrjimin.chzzkbridge.core.config.LoginSettings
import org.slf4j.Logger
import java.util.*

/** Redirect URL에 따라 서버, 모드, 주소 붙여넣기 중 하나로 로그인 */
class LoginService(
    private val settings: LoginSettings,
    private val allowedPlayers: Set<UUID>,
    private val sessions: StreamerSessions,
    private val platform: Platform,
    private val content: ContentStore,
    private val logger: Logger,
) {
    private val states = LoginStates()
    private var server: CallbackHttpServer? = null

    /** 서버가 직접 받는 설정이면 포트를 염 */
    fun open() {
        if (settings.isLocal) return
        val page = CallbackPage(
            playerName = { states.find(it)?.second },
            accept = { code, state -> states.find(state)?.let { complete(it.first, code, state) } ?: false },
            text = { key, player -> content.messages.plain(key, "player" to player) },
        )
        server = runCatching { CallbackHttpServer(settings.bind, settings.port, settings.path, page) }
            .onSuccess { logger.info("Login callback is listening on {}:{}", settings.bind, settings.port) }
            .onFailure { logger.error("Can't listen on {}:{} for logins", settings.bind, settings.port, it) }
            .getOrNull()
    }

    fun close() {
        server?.close()
        server = null
    }

    /** [useMod]가 false면 모드가 있어도 주소 붙여넣기 방식 */
    fun start(player: UUID, useMod: Boolean, reply: Reply) {
        if (!allowed(player)) return reply("no-permission")
        if (!settings.isLocal && server == null) return reply("login-unavailable")
        val state = states.start(player, platform.playerName(player).orEmpty())
        val url = sessions.authorizeUrl(state)
        if (settings.isLocal && useMod) {
            val message = Message.OpenLogin(url, state, settings.localPort, settings.path)
            platform.sendToClient(player, message.encode())
        } else {
            platform.openLink(player, content.messages.line("login-open"), url)
            reply(if (settings.isLocal) "login-paste" else "login-web")
        }
    }

    fun submitAddress(player: UUID, address: String, reply: Reply) {
        if (!allowed(player)) return reply("no-permission")
        // 서버가 직접 받는 설정에서 붙여넣기를 받으면 확인 화면을 건너뛰게 됨
        if (!settings.isLocal) return reply("login-web")
        val callback = LoginCallback.parse(address) ?: return reply("login-bad-address")
        if (!complete(player, callback.code, callback.state)) return reply("login-expired")
        reply("login-checking")
    }

    /** state가 이 플레이어에게 발급한 것일 때만 연동 */
    fun complete(player: UUID, code: String, state: String): Boolean {
        if (!allowed(player) || !states.consume(player, state)) return false
        sessions.link(player, code, state)
        return true
    }

    private fun allowed(player: UUID) = allowedPlayers.isEmpty() || player in allowedPlayers
}
