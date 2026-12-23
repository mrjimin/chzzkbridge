import io.github.mrjimin.chzzkbridge.core.config.BridgeConfig
import io.github.mrjimin.chzzkbridge.core.config.LoginSettings
import io.github.mrjimin.chzzkbridge.core.session.CallbackHttpServer
import io.github.mrjimin.chzzkbridge.core.session.CallbackPage
import io.github.mrjimin.chzzkbridge.core.session.LoginStates
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URI
import java.util.*
import kotlin.test.*

class LoginWebTest {
    private val accepted = ArrayList<String>()
    private val page = CallbackPage(
        playerName = { if (it == "good") "<Steve>" else null },
        accept = { code, _ -> accepted.add(code) },
        text = { key, player -> "$key $player" },
    )

    @Test
    fun linksOnlyAfterConfirmation() {
        val shown = page.handle("GET", "code=abc&state=good")
        assertEquals(200, shown.status)
        assertTrue("&lt;Steve&gt;" in shown.html)
        assertFalse("<Steve>" in shown.html)
        assertEquals(emptyList(), accepted)
        assertEquals(200, page.handle("POST", "code=abc&state=good").status)
        assertEquals(listOf("abc"), accepted)
        assertEquals(400, page.handle("POST", "code=abc&state=bad").status)
        assertEquals(400, page.handle("GET", "state=good").status)
    }

    @Test
    fun servesOnlyTheCallbackPath() {
        CallbackHttpServer("127.0.0.1", 0, "/cb", page).use { server ->
            fun call(path: String, body: String? = null): Int {
                val url = URI("http://127.0.0.1:${server.port}$path").toURL()
                val connection = url.openConnection(Proxy.NO_PROXY) as HttpURLConnection
                if (body != null) {
                    connection.requestMethod = "POST"
                    connection.doOutput = true
                    connection.outputStream.use { it.write(body.toByteArray()) }
                }
                return connection.responseCode
            }
            assertEquals(404, call("/other?code=a&state=good"))
            assertEquals(200, call("/cb?code=a&state=good"))
            assertEquals(200, call("/cb", "code=z&state=good"))
            assertEquals(listOf("z"), accepted)
        }
    }

    @Test
    fun readsTheRedirectAddress() {
        assertTrue(LoginSettings().isLocal)
        val remote = LoginSettings("https://mc.example.com/chzzk/callback")
        assertFalse(remote.isLocal)
        assertEquals("/chzzk/callback", remote.path)
        assertEquals(443, remote.localPort)
        assertTrue(runCatching { LoginSettings("mc.example.com") }.isFailure)
    }

    @Test
    fun findsAPlayerByState() {
        var now = 0L
        val states = LoginStates { now }
        val player = UUID.randomUUID()
        val state = states.start(player, "Steve")
        assertEquals(player to "Steve", states.find(state))
        now = 6 * 60 * 1000L
        assertNull(states.find(state))
    }

    @Test
    fun reportsUnknownKeys() {
        val values = mapOf("client-id" to "x", "type" to "plugin", "rewards" to mapOf("offline" to true, "intervl" to 1))
        assertEquals(listOf("client-id", "rewards.intervl"), BridgeConfig.unknownKeys(values))
    }
}
