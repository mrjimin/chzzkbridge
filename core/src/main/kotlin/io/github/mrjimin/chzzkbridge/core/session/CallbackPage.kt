package io.github.mrjimin.chzzkbridge.core.session

import java.net.URLDecoder

data class WebResponse(val status: Int, val html: String)

/**
 * 서버 콜백 화면. 열기만 해서는 연동하지 않고, 연동될 마인크래프트 닉네임을 보여준 뒤 확인을 받음
 * (다른 사람이 보낸 로그인 링크에 속지 않도록)
 */
class CallbackPage(
    /** 유효한 state면 로그인을 시작한 플레이어 닉네임 */
    private val playerName: (state: String) -> String?,
    private val accept: (code: String, state: String) -> Boolean,
    private val text: (key: String, player: String) -> String,
) {
    fun handle(method: String, encoded: String): WebResponse {
        val values = parse(encoded)
        val code = values["code"].orEmpty()
        val state = values["state"].orEmpty()
        val player = if (code.isEmpty()) null else playerName(state)
        return when {
            player == null -> page(400, "web-expired", "")
            method == "GET" -> page(200, "web-confirm", player, form(code, state, player))
            method == "POST" && accept(code, state) -> page(200, "web-done", player)
            method == "POST" -> page(400, "web-expired", "")
            else -> page(405, "web-expired", "")
        }
    }

    private fun parse(encoded: String): Map<String, String> = runCatching {
        encoded.split('&').associate {
            it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
        }
    }.getOrDefault(emptyMap())

    private fun form(code: String, state: String, player: String) =
        "<form method=\"post\">" +
            "<input type=\"hidden\" name=\"code\" value=\"${escape(code)}\">" +
            "<input type=\"hidden\" name=\"state\" value=\"${escape(state)}\">" +
            "<button>${escape(text("web-button", player))}</button></form>"

    private fun page(status: Int, key: String, player: String, extra: String = "") = WebResponse(
        status,
        "<!DOCTYPE html><html lang=\"ko\"><meta charset=\"utf-8\">" +
            "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
            "<title>ChzzkBridge</title>" +
            "<body style=\"font-family:sans-serif;max-width:28em;margin:3em auto;padding:0 1em\">" +
            "<p>${escape(text(key, player))}</p>$extra</body></html>",
    )

    private fun escape(value: String) = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
}
