import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.mod.HistoryFile
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HistoryFileTest {
    @Test
    fun savesEachEventOnce() {
        val path = Files.createTempDirectory("mod").resolve("history.tsv")
        val event = Message.History("1000-a", EventKind.DONATION, "=cmd", 1000, 0, "hi")
        HistoryFile(path).apply {
            add(event)
            add(event)
        }
        HistoryFile(path).add(event)
        val lines = Files.readAllLines(path)
        assertEquals(1, lines.size)
        assertTrue("'=cmd" in lines.single())
    }
}
