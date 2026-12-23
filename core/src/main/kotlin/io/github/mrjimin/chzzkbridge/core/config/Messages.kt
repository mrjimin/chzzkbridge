package io.github.mrjimin.chzzkbridge.core.config

import io.github.mrjimin.chzzkbridge.core.Placeholders

/** 색 태그가 든 채로 다른 문구에 넣어도 되는 값 */
class Markup(val value: String)

/** messages.yml의 문구. MiniMessage 형식 */
class Messages(private val values: Map<String, String>) {
    /** 접두사 없는 문구. 닉네임, 채팅 같은 값은 태그로 해석되지 않게 바꿈 */
    fun text(key: String, vararg args: Pair<String, Any?>): String = fill(template(key), args, ::escape)

    fun markup(key: String, vararg args: Pair<String, Any?>) = Markup(text(key, *args))

    /** 접두사를 붙인 문구 */
    fun line(key: String, vararg args: Pair<String, Any?>): String = values["prefix"].orEmpty() + text(key, *args)

    /** 치지직 채팅처럼 색을 쓸 수 없는 곳 */
    fun plain(key: String, vararg args: Pair<String, Any?>): String =
        fill(TAG.replace(template(key), ""), args) { it }

    private fun template(key: String) = values[key] ?: key

    private fun fill(template: String, args: Array<out Pair<String, Any?>>, clean: (String) -> String) =
        Placeholders.fill(
            template,
            args.associate { [name, value] -> name to if (value is Markup) value.value else clean(value.toString()) },
        )

    private fun escape(value: String) = value.replace("\\", "＼").replace("<", "\\<")

    private companion object {
        val TAG = Regex("""</?(#[0-9a-fA-F]{6}|[a-z_]+)(:[^<>]*)?>""")
    }
}
