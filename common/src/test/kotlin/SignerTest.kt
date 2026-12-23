import io.github.mrjimin.chzzkbridge.Action
import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.Signer
import java.util.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SignerTest {
    private val player = UUID.randomUUID()
    private val signer = Signer("a".repeat(64))

    @Test
    fun rejectsForgedMessages() {
        val data = byteArrayOf(1, 2, 3)
        val signed = signer.sign(player, data)
        assertEquals(data.toList(), signer.verify(player, signed)?.toList())
        assertNull(signer.verify(UUID.randomUUID(), signed))
        assertNull(Signer("b".repeat(64)).verify(player, signed))
        assertNull(signer.verify(player, data))
    }

    @Test
    fun actionsRoundTrip() {
        val actions = listOf(
            Action.Command("c"),
            Action.Chat("t", true),
            Action.ActionBar("t"),
            Action.Title("a", "b", 0.5, 3.0, 0.5),
            Action.Sound("s", 1f, 2f),
            Action.Effect("e", 10, 1),
            Action.Give("i", 3),
        )
        val message = Message.Deliver("id", EventKind.DONATION, "d", 1, 0, "", "", "lobby", actions)
        assertEquals(message, Message.decode(message.encode()))
    }
}
