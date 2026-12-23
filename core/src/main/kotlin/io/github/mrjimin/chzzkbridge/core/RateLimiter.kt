package io.github.mrjimin.chzzkbridge.core

import java.util.*

/** 게임 채팅창이 묻히지 않도록 1초에 [limit]줄까지만 통과. 0이면 제한 없음 */
class RateLimiter(private val limit: Int, private val now: () -> Long = System::currentTimeMillis) {
    private class Window(var second: Long, var count: Int)

    private val windows = HashMap<UUID, Window>()

    @Synchronized
    fun allow(player: UUID): Boolean {
        if (limit <= 0) return true
        val second = now() / 1000
        val window = windows.getOrPut(player) { Window(second, 0) }
        if (window.second != second) {
            window.second = second
            window.count = 0
        }
        return window.count++ < limit
    }
}
