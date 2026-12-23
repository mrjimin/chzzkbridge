package io.github.mrjimin.chzzkbridge.mod

import io.github.mrjimin.chzzkbridge.Protocol
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import kotlin.concurrent.thread

/** 로그인 콜백을 한 번만 받는 루프백 서버 */
class CallbackServer(
    private val state: String,
    port: Int = Protocol.CALLBACK_PORT,
    private val timeoutMillis: Long = 5 * 60 * 1000L,
    private val path: String = Protocol.CALLBACK_PATH,
    private val onCode: (String) -> Unit,
) : AutoCloseable {
    private val socket = ServerSocket(port, 10, InetAddress.getLoopbackAddress())
    val port: Int get() = socket.localPort

    fun start() {
        thread(isDaemon = true, name = "chzzkbridge-login") {
            val deadline = System.currentTimeMillis() + timeoutMillis
            socket.use {
                val _ = runCatching {
                    while (true) {
                        val remaining = deadline - System.currentTimeMillis()
                        if (remaining <= 0) break
                        socket.soTimeout = remaining.toInt()
                        val done = runCatching { socket.accept().use(::handle) }
                        if (done.getOrNull() == true) break
                        if (socket.isClosed) break
                    }
                }
            }
        }
    }

    private fun handle(client: Socket): Boolean {
        client.soTimeout = 5_000
        val line = StringBuilder()
        val input = client.getInputStream()
        while (line.length < MAX_LINE) {
            val next = input.read()
            if (next == -1 || next == '\n'.code) break
            line.append(next.toChar())
        }
        val target = line.split(' ').getOrNull(1).orEmpty()
        val query = target.substringAfter('?', "").split('&').associate {
            it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), Charsets.UTF_8)
        }
        val code = query["code"]
        val accepted = target.substringBefore('?') == path &&
            query["state"] == state && !code.isNullOrEmpty()

        val body = (if (accepted) "게임으로 돌아가 결과를 확인해주세요." else "잘못된 요청이에요.").toByteArray()
        val status = if (accepted) "200 OK" else "400 Bad Request"
        client.getOutputStream().apply {
            write(
                ("HTTP/1.1 $status\r\nContent-Type: text/plain; charset=utf-8\r\n" +
                    "Content-Length: ${body.size}\r\nConnection: close\r\n\r\n").toByteArray()
            )
            write(body)
            flush()
        }
        if (accepted) onCode(code)
        return accepted
    }

    override fun close() = socket.close()

    private companion object {
        const val MAX_LINE = 4096
    }
}
