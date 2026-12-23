import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.EventQueue
import io.github.mrjimin.chzzkbridge.core.storage.History
import io.github.mrjimin.chzzkbridge.core.storage.Outbox
import java.nio.file.Files
import java.util.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class EventQueueTest {
    private val player = UUID.randomUUID()
    private var time = 0L

    private fun queue(offline: Boolean) =
        Files.createTempDirectory("queue").let {
            EventQueue(Outbox(it), History(it), offline, { time })
        }

    private fun EventQueue.donate() =
        record(player) { Message.Deliver(it, EventKind.DONATION, "a", 1, 0, "", "") }

    @Test
    fun offlinePolicy() {
        val keep = queue(true).apply { donate() }
        assertEquals(1, keep.size(player))
        val skip = queue(false).apply { donate() }
        assertEquals(0, skip.size(player))
        skip.join(player)
        skip.donate()
        assertEquals(1, skip.size(player))
    }

    @Test
    fun resendsOnlyAfterDelay() {
        val queue = queue(true).apply { donate() }
        val event = queue.poll(player)!!
        assertNull(queue.poll(player))
        time = 6_000
        assertEquals(event, queue.poll(player))
        queue.ack(player, event.id)
        assertEquals(0, queue.size(player))
    }
}
