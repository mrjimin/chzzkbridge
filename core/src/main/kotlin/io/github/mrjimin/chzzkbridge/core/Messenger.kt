package io.github.mrjimin.chzzkbridge.core

import java.util.*

/** messages.yml 문구로 플레이어에게 알림 */
class Messenger(private val platform: Platform, private val content: () -> ContentStore) {
    fun tell(player: UUID, key: String, vararg args: Pair<String, Any?>) =
        platform.notify(player, content().messages.line(key, *args))
}
