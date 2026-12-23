package io.github.mrjimin.chzzkbridge.core.config

import io.github.mrjimin.chzzkbridge.Protocol
import java.net.URI

/**
 * 로그인 결과를 받는 방법. Redirect URL이 localhost면 스트리머 PC(모드 또는 주소 붙여넣기),
 * 아니면 서버가 [bind]:[port]에서 직접 받음
 */
data class LoginSettings(
    val redirectUrl: String = Protocol.REDIRECT_URI,
    val bind: String = "0.0.0.0",
    val port: Int = Protocol.CALLBACK_PORT,
) {
    private val uri = URI(redirectUrl)

    init {
        require(uri.scheme in setOf("http", "https") && uri.host != null) {
            "login.redirect-url must be a full http(s) address: $redirectUrl"
        }
        require(port in 1..65535) { "login.port must be 1-65535" }
    }

    val path: String get() = uri.path.ifEmpty { "/" }

    val isLocal get() = uri.host.lowercase() in setOf("localhost", "127.0.0.1", "[::1]")

    /** 스트리머 PC의 모드가 열어야 하는 포트 */
    val localPort get() = if (uri.port != -1) uri.port else if (uri.scheme == "https") 443 else 80
}
