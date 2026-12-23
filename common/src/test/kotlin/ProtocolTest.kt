import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.FeedKind
import io.github.mrjimin.chzzkbridge.Message
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProtocolTest {
    @Test
    fun roundTrip() {
        val messages = listOf(
            Message.Hello(1),
            Message.OpenLogin("https://example.com", "s", 9000, "/cb"),
            Message.LoginCode("c", "s"),
            Message.Deliver("id", EventKind.DONATION, "후원자", 1000, 0, "", "안녕"),
            Message.Ack("id"),
            Message.Feed(FeedKind.CHAT, "닉", 0, "안녕"),
            Message.ClientPrefs(true, false),
            Message.ServerInfo(true),
            Message.Feed(FeedKind.CHAT, "닉", 0, "{:d_1:}", mapOf("d_1" to "https://a.pstatic.net/e.png")),
            Message.Goal("목표", 100, 1000),
            Message.ReportRequest,
            Message.Report("상태"),
            Message.OpenSettings,
        )
        messages.forEach { assertEquals(it, Message.decode(it.encode())) }
    }

    @Test
    fun rejectsBrokenData() {
        assertNull(Message.decode(byteArrayOf()))
        assertNull(Message.decode(byteArrayOf(99)))
        assertNull(Message.decode(Message.Ack("id").encode() + 0))
        assertNull(Message.decode(Message.Ack("id").encode().copyOf(2)))
    }
}
