package io.github.mrjimin.chzzkbridge.core.command

import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.ContentStore
import io.github.mrjimin.chzzkbridge.core.storage.History
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.*

/** 기록을 채팅으로 보여줌. 번호는 1이 최신 */
class HistoryView(private val history: History, private val content: ContentStore) {
    fun show(player: UUID, count: String?, reply: Reply) {
        val entries = history.recent(player, count?.toIntOrNull()?.coerceIn(1, MAX) ?: DEFAULT)
        if (entries.isEmpty()) return reply("history-empty")
        val lines = entries.mapIndexed { index, (event, state) ->
            reply.text(
                "history-line",
                "number" to entries.size - index,
                "time" to TIME.format(Instant.ofEpochMilli(event.id.substringBefore('-').toLong())),
                "donor" to donor(event),
                "donor_id" to event.donorId,
                "value" to value(event),
                "state" to content.messages.markup("state-${state.name.lowercase()}"),
                "message" to event.text,
            )
        }
        reply.block(listOf(reply.text("history-title")) + lines)
    }

    /** [number]번째(1이 최신) 기록. 없으면 null */
    fun find(player: UUID, number: Int): Message.History? =
        history.recent(player, number).takeIf { it.size == number }?.first()?.event

    fun donor(event: Message.History) = event.donor.ifEmpty { content.messages.text("anonymous") }

    fun value(event: Message.History) = when (event.kind) {
        EventKind.DONATION -> content.messages.markup("value-donation", "amount" to event.amount)
        EventKind.SUBSCRIPTION -> content.messages.markup("value-subscription", "months" to event.months)
        EventKind.QUIZ -> content.messages.markup("value-quiz")
    }

    companion object {
        const val MAX = 50
        private const val DEFAULT = 10
        private val TIME = DateTimeFormatter.ofPattern("MM-dd HH:mm").withZone(ZoneId.systemDefault())
    }
}
