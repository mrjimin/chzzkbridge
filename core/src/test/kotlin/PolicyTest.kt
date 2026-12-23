import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.EventQueue
import io.github.mrjimin.chzzkbridge.core.config.Messages
import io.github.mrjimin.chzzkbridge.core.config.Policy
import io.github.mrjimin.chzzkbridge.core.session.LoginCallback
import io.github.mrjimin.chzzkbridge.core.storage.History
import io.github.mrjimin.chzzkbridge.core.storage.Outbox
import java.nio.file.Files
import java.util.*
import kotlin.test.*

class PolicyTest {
    private val player = UUID.randomUUID()

    private fun donation(amount: Int, text: String = "") =
        { id: String -> Message.Deliver(id, EventKind.DONATION, "a", amount, 0, "", text) }

    @Test
    fun spacesRewardsApart() {
        var time = 0L
        val directory = Files.createTempDirectory("policy")
        val queue = EventQueue(Outbox(directory), History(directory), true, { time })
        queue.policy = Policy(intervalSeconds = 3)
        queue.record(player, donation(1))
        queue.record(player, donation(2))
        queue.ack(player, queue.poll(player)!!.id)
        time = 2_000
        assertNull(queue.poll(player))
        time = 3_000
        assertEquals(2, queue.poll(player)!!.amount)
    }

    @Test
    fun skipsSmallDonations() {
        val directory = Files.createTempDirectory("policy")
        val queue = EventQueue(Outbox(directory), History(directory), true)
        queue.policy = Policy(minAmount = 1000)
        assertFalse(queue.record(player, donation(999)))
        assertTrue(queue.record(player, donation(1000)))
        assertEquals(1, queue.size(player))
    }

    @Test
    fun censorsWords() {
        val policy = Policy(filterWords = listOf("bad", "a+b"), replacement = "$")
        assertEquals("$ word $", policy.censor("BAD word a+b"))
        assertEquals("aab", policy.censor("aab"))
        assertEquals("bad", Policy().censor("bad"))
    }

    @Test
    fun readsThePastedCallback() {
        val parsed = LoginCallback.parse(" http://localhost:8080/oauth_callback?code=abc%3D&state=xyz ")
        assertEquals(LoginCallback("abc=", "xyz"), parsed)
        assertNull(LoginCallback.parse("abc"))
        assertNull(LoginCallback.parse("http://localhost:8080/oauth_callback?code=abc"))
    }

    @Test
    fun messagesDoNotExpandValues() {
        val messages = Messages(mapOf("prefix" to "> ", "hi" to "{name} {other}"))
        assertEquals("> {other} x", messages.line("hi", "name" to "{other}", "other" to "x"))
    }
}
