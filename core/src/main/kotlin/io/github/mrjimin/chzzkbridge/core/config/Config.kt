package io.github.mrjimin.chzzkbridge.core.config

import io.github.mrjimin.chzzkbridge.Protocol
import java.util.*

data class Settings(
    val clientId: String,
    val clientSecret: String,
    val offlineRewards: Boolean,
    val allowedPlayers: Set<UUID>,
    val quizEnabled: Boolean = false,
    val quizByStreamer: Boolean = false,
    val quizAnnounceChat: Boolean = false,
    val historyKeep: Int = 500,
    val login: LoginSettings = LoginSettings(),
    /** true면 ChzzkBridge 모드가 있는 플레이어만 연동하고 받음 */
    val modRequired: Boolean = true,
    val chatEnabled: Boolean = true,
    /** 게임 채팅창에 띄우는 1초당 최대 줄 수 */
    val chatMaxPerSecond: Int = 5,
    val admins: Set<UUID> = emptySet(),
) {
    val isReady get() = clientId.isNotBlank() && clientSecret.isNotBlank()

    override fun toString() = "Settings(***)"
}

/** Velocity와 Paper(plugin 타입)의 config.yml이 같은 구조를 씀 */
data class BridgeConfig(
    val settings: Settings,
    /** 프록시에서 사용 */
    val disabledServers: Set<String>,
    /** plugin 타입에서 사용 */
    val disabledWorlds: Set<String> = emptySet(),
    val policy: Policy = Policy(),
) {
    companion object {
        /** 섹션과 그 안의 키. 오타나 예전 구조를 알려주기 위한 목록 */
        private val KEYS = mapOf(
            "admins" to emptySet(),
            "chzzk" to setOf("client-id", "client-secret"),
            "login" to setOf("redirect-url", "bind", "port"),
            "streamers" to setOf("allowed"),
            "rewards" to setOf("offline", "interval", "min-amount", "disabled-servers", "disabled-worlds"),
            "mod" to setOf("required"),
            "chat" to setOf("enabled", "max-per-second"),
            "quiz" to setOf("enabled", "by-streamer", "announce-chat"),
            "filter" to setOf("words", "replacement"),
            "history" to setOf("keep"),
        )

        fun unknownKeys(values: Map<*, *>): List<String> = values.entries.flatMap { (key, value) ->
            val known = KEYS[key.toString()]
            when {
                // type은 Paper가 읽는 키
                key == "type" -> emptyList()
                known == null -> listOf(key.toString())
                else -> (value as? Map<*, *>)?.keys.orEmpty().map { it.toString() }
                    .filter { it !in known }.map { "$key.$it" }
            }
        }

        fun from(values: Map<*, *>): BridgeConfig {
            fun section(key: String) = values[key] as? Map<*, *> ?: emptyMap<Any, Any>()
            fun Map<*, *>.text(key: String) = this[key]?.toString().orEmpty().trim()
            fun Map<*, *>.list(key: String) = (this[key] as? List<*>).orEmpty().map { it.toString() }
            fun uuids(values: List<String>, name: String) = values.map {
                requireNotNull(runCatching { UUID.fromString(it) }.getOrNull()) { "$name must be player UUIDs: $it" }
            }.toSet()
            val chzzk = section("chzzk")
            val rewards = section("rewards")
            val quiz = section("quiz")
            val login = section("login")
            return BridgeConfig(
                Settings(
                    clientId = chzzk.text("client-id"),
                    clientSecret = chzzk.text("client-secret"),
                    offlineRewards = rewards["offline"] as? Boolean ?: true,
                    allowedPlayers = uuids(section("streamers").list("allowed"), "streamers.allowed"),
                    admins = uuids(values.list("admins"), "admins"),
                    quizEnabled = quiz["enabled"] == true,
                    quizByStreamer = quiz["by-streamer"] == true,
                    quizAnnounceChat = quiz["announce-chat"] == true,
                    modRequired = section("mod")["required"] as? Boolean ?: true,
                    chatEnabled = section("chat")["enabled"] as? Boolean ?: true,
                    chatMaxPerSecond = (section("chat")["max-per-second"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 5,
                    historyKeep = (section("history")["keep"] as? Number)?.toInt()?.coerceIn(50, 10_000) ?: 500,
                    login = LoginSettings(
                        redirectUrl = login.text("redirect-url").ifEmpty { Protocol.REDIRECT_URI },
                        bind = login.text("bind").ifEmpty { "0.0.0.0" },
                        port = (login["port"] as? Number)?.toInt() ?: Protocol.CALLBACK_PORT,
                    ),
                ),
                disabledServers = rewards.list("disabled-servers").toSet(),
                disabledWorlds = rewards.list("disabled-worlds").toSet(),
                policy = Policy(
                    intervalSeconds = (rewards["interval"] as? Number)?.toInt()?.coerceIn(0, 3600) ?: 0,
                    minAmount = (rewards["min-amount"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0,
                    filterWords = section("filter").list("words"),
                    replacement = section("filter")["replacement"]?.toString() ?: "***",
                ),
            )
        }
    }
}
