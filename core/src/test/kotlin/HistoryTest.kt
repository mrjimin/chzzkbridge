import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.storage.History
import io.github.mrjimin.chzzkbridge.core.storage.HistoryState
import java.nio.file.Files
import java.util.*
import kotlin.test.Test
import kotlin.test.assertEquals

class HistoryTest {
    @Test
    fun keepsStateAcrossRestart() {
        val directory = Files.createTempDirectory("history")
        val player = UUID.randomUUID()
        val history = History(directory)
        history.add(player, Message.Deliver("1-a", EventKind.DONATION, "a\tb", 1000, 0, "", "x\ny"))
        history.add(player, Message.Deliver("2-b", EventKind.DONATION, "c", 1, 0, "", ""))
        history.mark(player, "1-a", HistoryState.DONE)
        val entries = History(directory).recent(player, 10)
        assertEquals(listOf(HistoryState.DONE, HistoryState.PENDING), entries.map { it.state })
        assertEquals("a b", entries.first().event.donor)
        assertEquals("x y", entries.first().event.text)
        assertEquals("2-b", history.recent(player, 1).single().event.id)
    }
}
