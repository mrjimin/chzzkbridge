package io.github.mrjimin.chzzkbridge.core.command

import io.github.mrjimin.chzzkbridge.core.ContentStore

/** 명령어를 친 사람에게 messages.yml 문구로 답함 */
class Reply(private val content: ContentStore, private val send: (String) -> Unit) {
    operator fun invoke(key: String, vararg args: Pair<String, Any?>) = send(content.messages.line(key, *args))

    /** 접두사 없이 여러 줄을 한 번에 */
    fun block(lines: List<String>) = send(lines.joinToString("\n"))

    fun text(key: String, vararg args: Pair<String, Any?>) = content.messages.text(key, *args)

    /** 문구 파일에 없는 값 그대로 */
    fun raw(text: String) = send(content.messages.text("prefix") + text)
}
