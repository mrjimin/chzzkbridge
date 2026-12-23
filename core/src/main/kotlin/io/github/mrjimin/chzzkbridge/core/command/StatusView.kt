package io.github.mrjimin.chzzkbridge.core.command

import io.github.mrjimin.chzzkbridge.core.ContentStore
import io.github.mrjimin.chzzkbridge.core.EventQueue
import io.github.mrjimin.chzzkbridge.core.PauseSwitch
import io.github.mrjimin.chzzkbridge.core.config.Markup
import io.github.mrjimin.chzzkbridge.core.session.StreamerSessions
import io.github.mrjimin.chzzkbridge.core.storage.ChatPreferences
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.*

/** 연결, 수신 항목, 마지막 수신 시각을 보여줌 */
class StatusView(
    private val sessions: StreamerSessions,
    private val queue: EventQueue,
    private val pause: PauseSwitch,
    private val preferences: ChatPreferences,
    private val content: ContentStore,
    private val chatEnabled: Boolean,
) {
    fun show(player: UUID, reply: Reply) {
        val channel = sessions.channelName(player) ?: return reply("not-linked")
        val messages = content.messages
        val connected = sessions.isConnected(player)
        val lines = mutableListOf<String>()
        fun add(key: String, vararg args: Pair<String, Any?>) = lines.add(reply.text(key, *args))
        add("status-title", "channel" to channel, "state" to messages.markup(if (connected) "connected" else "disconnected"))

        val active = sessions.subscriptions(player)
        val items = sessions.wanted.joinToString("  ") {
            val name = messages.markup("item-${it.name.lowercase()}")
            messages.text(if (it in active) "item-on" else "item-off", "name" to name)
        }
        add("status-items", "items" to Markup(items))
        val last = sessions.lastReceived(player)?.let { TIME.format(Instant.ofEpochMilli(it)) }
        add("status-last", "time" to (last ?: messages.markup("status-never")))
        sessions.chatDelay(player)?.let { add("status-delay", "seconds" to "%.1f".format(it / 1000.0)) }
        if (chatEnabled) add("status-chat", "state" to messages.markup(if (preferences.isShown(player)) "on" else "off"))
        add("status-pending", "count" to queue.size(player))
        if (connected && !active.containsAll(sessions.wanted)) add("status-missing")
        if (pause.isPaused) add("paused-notice")
        reply.block(lines)
    }

    private companion object {
        val TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())
    }
}
