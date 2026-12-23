package io.github.mrjimin.chzzkbridge.core.storage

import io.github.mrjimin.chzzkbridge.Message
import java.nio.file.Files
import java.nio.file.Path
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentSkipListSet
import java.util.concurrent.atomic.AtomicLong

/** Paper가 확인할 때까지 파일로 보관. 목록은 메모리에 두어 평소에는 디스크를 읽지 않음 */
class Outbox(private val directory: Path) {
    private val sequence = AtomicLong()
    private val pending = ConcurrentHashMap<UUID, ConcurrentSkipListSet<String>>()

    /** 시간순으로 정렬되는 이벤트 ID */
    fun newId(): String = "%013d-%06d-%s".format(
        System.currentTimeMillis(),
        sequence.getAndIncrement() % 1_000_000,
        UUID.randomUUID(),
    )

    fun put(player: UUID, event: Message.Deliver) {
        val ids = ids(player)
        writeAtomically(folder(player).resolve(event.id), event.encode())
        ids.add(event.id)
    }

    fun add(player: UUID, create: (id: String) -> Message.Deliver): Message.Deliver =
        create(newId()).also { put(player, it) }

    fun firstId(player: UUID): String? = ids(player).firstOrNull()

    fun next(player: UUID): Message.Deliver? {
        val ids = ids(player)
        while (true) {
            val id = ids.firstOrNull() ?: return null
            val path = folder(player).resolve(id)
            if (Files.exists(path)) {
                val event = Message.decode(Files.readAllBytes(path)) as? Message.Deliver
                if (event != null) return event
                Files.move(path, path.resolveSibling("$id.broken"))
            }
            ids.remove(id)
        }
    }

    fun ack(player: UUID, id: String): Boolean {
        if (!ids(player).remove(id)) return false
        return Files.deleteIfExists(folder(player).resolve(id))
    }

    fun size(player: UUID): Int = ids(player).size

    private fun ids(player: UUID) = pending.computeIfAbsent(player) {
        val set = ConcurrentSkipListSet<String>()
        val folder = folder(it)
        if (Files.isDirectory(folder)) {
            Files.list(folder).use { paths ->
                paths.map { path -> path.fileName.toString() }.filter(ID::matches).forEach(set::add)
            }
        }
        set
    }

    private fun folder(player: UUID) = directory.resolve("outbox").resolve(player.toString())

    private companion object {
        val ID = Regex("""\d{13}-\d{6}-[0-9a-f-]{36}""")
    }
}
