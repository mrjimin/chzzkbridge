package io.github.mrjimin.chzzkbridge.core.storage

import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.*

enum class HistoryState { PENDING, DONE, SKIPPED }

data class HistoryEntry(val event: Message.History, val state: HistoryState)

/** 스트리머별 추가 전용 기록. E는 이벤트, S는 상태 변경 */
class History(private val directory: Path, private val keep: Int = 500) {
    @Synchronized
    fun add(player: UUID, event: Message.Deliver) = append(
        player,
        listOf("E", event.id, event.kind.name, event.amount, event.months, clean(event.donor), clean(event.text), clean(event.donorId)),
    )

    @Synchronized
    fun mark(player: UUID, id: String, state: HistoryState) = append(player, listOf("S", id, state.name))

    /** 오래된 것부터 최대 [limit]개 */
    @Synchronized
    fun recent(player: UUID, limit: Int): List<HistoryEntry> {
        val file = file(player)
        if (!Files.exists(file)) return emptyList()
        val events = LinkedHashMap<String, HistoryEntry>()
        Files.readAllLines(file).forEach { line ->
            val fields = line.split('\t')
            val _ = runCatching {
                if (fields[0] == "E") {
                    val event = Message.History(
                        fields[1],
                        EventKind.valueOf(fields[2]),
                        fields[5],
                        fields[3].toInt(),
                        fields[4].toInt(),
                        fields[6],
                        fields.getOrElse(7) { "" },
                    )
                    events[event.id] = HistoryEntry(event, HistoryState.PENDING)
                } else {
                    val entry = events.getValue(fields[1])
                    events[fields[1]] = entry.copy(state = HistoryState.valueOf(fields[2]))
                }
            }
        }
        // 상한의 두 배를 넘으면 최근 것만 남기고 다시 씀
        if (events.size > keep * 2) compact(file, events.values.toList().takeLast(keep))
        return events.values.toList().takeLast(limit)
    }

    private fun compact(file: Path, entries: List<HistoryEntry>) {
        val text = entries.joinToString("") { (event, state) ->
            val added = row(
                listOf(
                    "E", event.id, event.kind.name, event.amount, event.months,
                    clean(event.donor), clean(event.text), clean(event.donorId),
                ),
            )
            if (state == HistoryState.PENDING) added else added + row(listOf("S", event.id, state.name))
        }
        writeAtomically(file, text.toByteArray())
    }

    private fun row(fields: List<Any>) = fields.joinToString("\t") + "\n"

    private fun append(player: UUID, fields: List<Any>) {
        val file = file(player)
        Files.createDirectories(file.parent)
        Files.writeString(file, row(fields), StandardOpenOption.CREATE, StandardOpenOption.APPEND)
    }

    private fun file(player: UUID) = directory.resolve("history").resolve("$player.tsv")

    private fun clean(text: String) = text.replace(Regex("[\\t\\r\\n\\u0085\\u2028\\u2029]"), " ")
}
