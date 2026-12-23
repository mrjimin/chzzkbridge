import io.github.mrjimin.chzzkbridge.core.config.Messages
import io.github.mrjimin.chzzkbridge.core.storage.ChatPreferences
import java.nio.file.Files
import java.util.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MessagesTest {
    private val messages = Messages(mapOf("chat" to "<gray>{name}: {state}", "green" to "<#00ffa3><b>ok</b>"))

    @Test
    fun untrustedValuesCantAddTags() {
        val text = messages.text("chat", "name" to "<click:run_command:/op me>x\\", "state" to messages.markup("green"))
        assertEquals("<gray>\\<click:run_command:/op me>x＼: <#00ffa3><b>ok</b>", text)
    }

    @Test
    fun plainTextHasNoColors() {
        assertEquals("<a>: b", messages.plain("chat", "name" to "<a>", "state" to "b"))
        assertEquals("ok", messages.plain("green"))
    }

    @Test
    fun remembersHiddenChat() {
        val directory = Files.createTempDirectory("chat")
        val player = UUID.randomUUID()
        ChatPreferences(directory).set(player, false)
        assertFalse(ChatPreferences(directory).isShown(player))
        ChatPreferences(directory).set(player, true)
        assertTrue(ChatPreferences(directory).isShown(player))
    }
}
