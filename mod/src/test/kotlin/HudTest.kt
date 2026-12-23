import io.github.mrjimin.chzzkbridge.FeedKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.mod.*
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HudTest {
    @Test
    fun savesAndRepairsSettings() {
        val file = Files.createTempDirectory("hud").resolve("hud.properties")
        val settings = HudSettings(chat = false, corner = Corner.BOTTOM_RIGHT, seconds = 0)
        settings.save(file)
        assertEquals(settings, HudSettings.load(file))
        Files.writeString(file, "scale=9999\ncorner=middle\n")
        assertEquals(HudSettings(), HudSettings.load(file))
    }

    @Test
    fun fadesAndExpiresLines() {
        val settings = HudSettings(seconds = 10, fadeIn = 200, fadeOut = 1000)
        val feed = HudFeed()
        val chat = Message.Feed(FeedKind.CHAT, "a", 0, "hi")
        feed.add(chat, 1_000)
        assertEquals(listOf(Visible(chat, 0.5f)), feed.visible(1_100, settings))
        assertEquals(listOf(Visible(chat, 1f)), feed.visible(5_000, settings))
        assertEquals(listOf(Visible(chat, 0.5f)), feed.visible(11_500, settings))
        assertEquals(emptyList<Visible>(), feed.visible(12_000, settings))
        assertEquals(emptyList<Visible>(), feed.visible(5_000, settings.copy(chat = false)))
    }

    @Test
    fun showsOneToastAtATime() {
        val settings = HudSettings(fadeIn = 0, fadeOut = 0, toastSeconds = 3)
        val feed = HudFeed()
        val donation = Message.Feed(FeedKind.DONATION, "b", 1000, "")
        feed.add(donation, 1_000)
        assertEquals(VisibleAlert(Alert(AlertType.DONATION, "b", 1000), 1f), feed.toast(2_000, settings))
        assertNull(feed.toast(5_000, settings))
    }

    @Test
    fun tracksMissionUntilDone() {
        val feed = HudFeed()
        feed.update(Message.Goal("m", 0, 100))
        assertEquals(Message.Goal("m", 0, 100), feed.goal)
        feed.update(Message.Goal("m", 100, 100))
        assertNull(feed.goal)
    }

    @Test
    fun splitsEmojisAndWraps() {
        val pieces = HudLayout.pieces("ab{:x:}cd{:y:}", 1, mapOf("x" to "url"))
        assertEquals(listOf(Piece("ab", 1), Piece("{:x:}", 1, "url"), Piece("cd{:y:}", 1)), pieces)
        val lines = HudLayout.wrap(listOf(Piece("abcd", 1), Piece("e", 1, "url")), 3, 2) { it.length }
        assertEquals(listOf(listOf(Piece("abc", 1)), listOf(Piece("d", 1), Piece("e", 1, "url"))), lines)
    }
}
