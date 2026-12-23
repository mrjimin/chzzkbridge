package io.github.mrjimin.chzzkbridge.core

import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.config.Policy
import io.github.mrjimin.chzzkbridge.core.storage.History
import io.github.mrjimin.chzzkbridge.core.storage.HistoryState
import io.github.mrjimin.chzzkbridge.core.storage.Outbox
import java.util.*
import java.util.concurrent.ConcurrentHashMap

/** 접속 상태에 따른 보관 여부와 재전송 간격 관리 */
class EventQueue(
    private val outbox: Outbox,
    private val history: History,
    private val offlineRewards: Boolean,
    private val now: () -> Long = System::currentTimeMillis,
    private val onRecorded: (UUID, Message.Deliver) -> Unit = { _, _ -> },
) {
    private val online = ConcurrentHashMap.newKeySet<UUID>()
    private val inFlight = ConcurrentHashMap<UUID, Pair<String, Long>>()
    private val lastSent = ConcurrentHashMap<UUID, Long>()

    @Volatile
    var policy = Policy()

    fun join(player: UUID) {
        online.add(player)
    }

    fun quit(player: UUID) {
        online.remove(player)
        inFlight.remove(player)
    }

    /** 걸러낸 이벤트를 기록하고, 지급 대상이면 true */
    fun record(player: UUID, create: (id: String) -> Message.Deliver): Boolean {
        val rules = policy
        val raw = create(outbox.newId())
        val event = raw.copy(donor = rules.censor(raw.donor), text = rules.censor(raw.text))
        history.add(player, event)
        // 테스트와 재지급(force)은 최소 금액을 적용하지 않음
        val tooSmall = event.kind == EventKind.DONATION && event.force.isEmpty() && event.amount < rules.minAmount
        val accepted = !tooSmall && (offlineRewards || player in online)
        if (accepted) outbox.put(player, event)
        else history.mark(player, event.id, HistoryState.SKIPPED)
        onRecorded(player, event)
        return accepted
    }

    /** 지금 보낼 이벤트. 같은 것은 잠시 뒤에 다시, 다음 것은 지급 간격 뒤에 */
    @Synchronized
    fun poll(player: UUID): Message.Deliver? {
        val id = outbox.firstId(player) ?: return null
        val sent = inFlight[player]
        if (sent?.first == id) {
            if (now() - sent.second < RESEND_MS) return null
        } else {
            val last = lastSent[player]
            if (last != null && now() - last < policy.intervalSeconds * 1000L) return null
        }
        val event = outbox.next(player) ?: return null
        inFlight[player] = event.id to now()
        lastSent[player] = now()
        return event
    }

    fun ack(player: UUID, id: String) {
        if (!outbox.ack(player, id)) return
        inFlight.remove(player)
        history.mark(player, id, HistoryState.DONE)
    }

    fun size(player: UUID) = outbox.size(player)

    private companion object {
        const val RESEND_MS = 2_000L
    }
}
