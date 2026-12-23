import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.session.LoginStates
import io.github.mrjimin.chzzkbridge.core.storage.Outbox
import io.github.mrjimin.chzzkbridge.core.storage.StoredLink
import io.github.mrjimin.chzzkbridge.core.storage.TokenVault
import java.nio.file.Files
import java.util.*
import kotlin.test.*

class StorageTest {
    private val directory = Files.createTempDirectory("chzzkbridge")
    private val player = UUID.randomUUID()

    @Test
    fun convertsOldBinaryKeyToText() {
        val directory = java.nio.file.Files.createTempDirectory("key")
        val file = directory.resolve("secret.key")
        val old = ByteArray(32) { (it * 7).toByte() }
        java.nio.file.Files.write(file, old)
        TokenVault(directory)
        val text = java.nio.file.Files.readString(file)
        assertEquals(java.util.HexFormat.of().formatHex(old), text)
        TokenVault(directory)
        assertEquals(text, java.nio.file.Files.readString(file))
    }

    @Test
    fun vaultEncryptsAndSurvivesRestart() {
        val link = StoredLink("channel", "이름", "access-secret", "refresh-secret")
        TokenVault(directory).save(player, link)
        val file = directory.resolve("tokens/$player.bin")
        assertFalse(String(Files.readAllBytes(file), Charsets.ISO_8859_1).contains("refresh-secret"))
        assertEquals(link, TokenVault(directory).load(player))
        assertEquals(listOf(player), TokenVault(directory).players())
    }

    @Test
    fun vaultRejectsAFileMovedToAnotherPlayer() {
        val vault = TokenVault(directory)
        vault.save(player, StoredLink("c", "n", "a", "r"))
        val other = UUID.randomUUID()
        Files.copy(directory.resolve("tokens/$player.bin"), directory.resolve("tokens/$other.bin"))
        assertFailsWith<Exception> { vault.load(other) }
    }

    @Test
    fun outboxKeepsOrderUntilAck() {
        val outbox = Outbox(directory)
        val first = outbox.add(player) { Message.Deliver(it, EventKind.DONATION, "a", 1, 0, "", "") }
        val second = outbox.add(player) { Message.Deliver(it, EventKind.DONATION, "b", 2, 0, "", "") }
        assertEquals(first, Outbox(directory).next(player))
        assertFalse(outbox.ack(player, "../../secret.key"))
        assertFalse(outbox.ack(UUID.randomUUID(), first.id))
        assertTrue(outbox.ack(player, first.id))
        assertEquals(second, outbox.next(player))
        assertTrue(outbox.ack(player, second.id))
        assertNull(outbox.next(player))
    }

    @Test
    fun loginStateIsSingleUseAndExpires() {
        var now = 0L
        val states = LoginStates { now }
        val state = states.start(player)
        assertFalse(states.consume(UUID.randomUUID(), state))
        assertFalse(states.consume(player, "wrong"))
        assertTrue(states.consume(player, state))
        assertFalse(states.consume(player, state))
        val late = states.start(player)
        now = 10 * 60 * 1000L
        assertFalse(states.consume(player, late))
    }
}
