import io.github.mrjimin.chzzkbridge.mod.CallbackServer
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Proxy
import java.net.URI
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals

class CallbackServerTest {
    @Test
    fun acceptsOnlyTheMatchingState() {
        val received = CompletableFuture<String>()
        val server = CallbackServer("s1", port = 0) { received.complete(it) }
        server.start()
        val host = InetAddress.getLoopbackAddress().hostAddress
        fun status(query: String): Int {
            val url = URI("http", null, host, server.port, "/oauth_callback", query, null).toURL()
            return (url.openConnection(Proxy.NO_PROXY) as HttpURLConnection).responseCode
        }
        assertEquals(400, status("code=abc&state=wrong"))
        assertEquals(200, status("code=abc&state=s1"))
        assertEquals("abc", received.get(2, TimeUnit.SECONDS))
    }
}
