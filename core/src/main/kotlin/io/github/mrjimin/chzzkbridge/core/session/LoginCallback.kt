package io.github.mrjimin.chzzkbridge.core.session

import java.net.URLDecoder

data class LoginCallback(val code: String, val state: String) {
    companion object {
        /** 브라우저 주소창에서 복사한 콜백 주소를 읽음 */
        fun parse(address: String): LoginCallback? = runCatching {
            val values = address.trim().substringAfter('?', "").substringBefore('#').split('&')
                .associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }
            val code = values["code"].orEmpty()
            val state = values["state"].orEmpty()
            if (code.isBlank() || state.isBlank()) null else LoginCallback(code, state)
        }.getOrNull()
    }
}
