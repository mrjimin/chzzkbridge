import io.github.mrjimin.chzzkbridge.Action
import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.reward.readRewardBook
import java.nio.file.Files
import java.nio.file.Path
import java.util.*
import kotlin.test.Test
import kotlin.test.assertEquals

class RewardBookTest {
    @Test
    fun streamerFolderOverridesTheDefault() {
        val root = Files.createTempDirectory("book")
        val player = UUID.randomUUID()
        fun file(path: String) = root.resolve(path).also {
            Files.createDirectories(it.parent)
            Files.writeString(it, path)
        }
        file("rewards/base.yml")
        file("streamers/$player/own.yml")
        fun step(command: String) = mapOf("steps" to listOf(mapOf("type" to "command", "command" to command)))
        fun reward(action: String) =
            mapOf("match" to "dynamic", "amount" to 1, "actions" to listOf(action))
        val read = { path: Path ->
            if (path.fileName.toString() == "base.yml") {
                mapOf(
                    "actions" to mapOf("a" to step("base"), "b" to step("b")),
                    "rewards" to mapOf("donation" to mapOf("r" to reward("a"))),
                )
            } else {
                mapOf("rewards" to mapOf("donation" to mapOf("mine" to reward("b"))))
            }
        }
        val book = readRewardBook(root.resolve("rewards"), root.resolve("streamers"), read) {}
        val event = Message.Deliver("id", EventKind.DONATION, "d", 5, 0, "", "")
        assertEquals(listOf<Action>(Action.Command("base")), book.base.resolve(event))
        assertEquals(listOf<Action>(Action.Command("b")), book.of(player).resolve(event))
        assertEquals(book.base, book.of(UUID.randomUUID()))
    }
}
