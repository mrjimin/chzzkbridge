import io.github.mrjimin.chzzkbridge.paper.SeenEvents
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class SeenEventsTest {
    @Test
    fun survivesRestart() {
        val file = Files.createTempDirectory("seen").resolve("seen.txt")
        assertTrue(SeenEvents(file).add("one"))
        assertFalse(SeenEvents(file).add("one"))
    }
}
