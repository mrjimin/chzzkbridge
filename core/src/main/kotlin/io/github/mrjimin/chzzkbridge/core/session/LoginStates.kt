package io.github.mrjimin.chzzkbridge.core.session

import java.security.SecureRandom
import java.util.*
import java.util.concurrent.ConcurrentHashMap

/** 플레이어에 묶인 일회용 OAuth state */
class LoginStates(private val now: () -> Long = System::currentTimeMillis) {
    private class Pending(val state: String, val name: String, val expiresAt: Long)

    private val random = SecureRandom()
    private val pending = ConcurrentHashMap<UUID, Pending>()

    fun start(player: UUID, name: String = ""): String {
        val state = ByteArray(16).also(random::nextBytes).joinToString("") { "%02x".format(it) }
        pending[player] = Pending(state, name, now() + TTL_MS)
        return state
    }

    fun consume(player: UUID, state: String): Boolean {
        val expected = pending[player] ?: return false
        if (expected.state != state || !pending.remove(player, expected)) return false
        return now() <= expected.expiresAt
    }

    /** state만으로 찾기. 소모하지 않음 */
    fun find(state: String): Pair<UUID, String>? = pending.entries
        .find { it.value.state == state && now() <= it.value.expiresAt }
        ?.let { it.key to it.value.name }

    private companion object {
        const val TTL_MS = 5 * 60 * 1000L
    }
}
