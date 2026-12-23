package io.github.mrjimin.chzzkbridge.core.session

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.Executors

/** [path]로 온 요청만 [page]에 넘김. 느린 연결이 다른 요청을 막지 않도록 가상 스레드 사용 */
class CallbackHttpServer(bind: String, port: Int, private val path: String, private val page: CallbackPage) : AutoCloseable {
    private val executor = Executors.newVirtualThreadPerTaskExecutor()
    private val server = HttpServer.create(InetSocketAddress(bind, port), 0)

    val port: Int get() = server.address.port

    init {
        server.executor = executor
        server.createContext("/") { it.use(::handle) }
        server.start()
    }

    private fun handle(exchange: HttpExchange) {
        if (exchange.requestURI.path != path) {
            exchange.sendResponseHeaders(404, -1)
            return
        }
        val encoded = if (exchange.requestMethod == "POST") {
            String(exchange.requestBody.readNBytes(MAX_BODY), Charsets.UTF_8)
        } else {
            exchange.requestURI.rawQuery.orEmpty()
        }
        val response = page.handle(exchange.requestMethod, encoded)
        val body = response.html.toByteArray(Charsets.UTF_8)
        exchange.responseHeaders.apply {
            add("Content-Type", "text/html; charset=utf-8")
            add("Cache-Control", "no-store")
            add("Referrer-Policy", "no-referrer")
            add("X-Frame-Options", "DENY")
        }
        exchange.sendResponseHeaders(response.status, body.size.toLong())
        exchange.responseBody.write(body)
    }

    private fun HttpExchange.use(block: (HttpExchange) -> Unit) {
        try {
            block(this)
        } finally {
            close()
        }
    }

    override fun close() {
        server.stop(0)
        executor.shutdownNow()
    }

    private companion object {
        const val MAX_BODY = 4096
    }
}
