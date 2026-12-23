import io.github.mrjimin.chzzkbridge.core.RateLimiter
import io.github.mrjimin.chzzkbridge.core.storage.Goal
import io.github.mrjimin.chzzkbridge.core.storage.Goals
import java.nio.file.Files
import java.util.*
import kotlin.test.*

class GoalsTest {
    @Test
    fun savesProgressAndRemovesWhenDone() {
        val directory = Files.createTempDirectory("goals")
        val player = UUID.randomUUID()
        Goals(directory).start(player, 1000, "치킨")
        assertEquals(Goal("치킨", 400, 1000), Goals(directory).add(player, 400))
        assertTrue(Goals(directory).add(player, 600)!!.isDone)
        assertNull(Goals(directory).get(player))
    }

    @Test
    fun limitsLinesPerSecond() {
        var time = 0L
        val limiter = RateLimiter(2) { time }
        val player = UUID.randomUUID()
        assertTrue(limiter.allow(player))
        assertTrue(limiter.allow(player))
        assertFalse(limiter.allow(player))
        time = 1_000
        assertTrue(limiter.allow(player))
    }
}
