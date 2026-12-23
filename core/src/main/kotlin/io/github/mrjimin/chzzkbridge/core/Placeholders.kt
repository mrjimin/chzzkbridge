package io.github.mrjimin.chzzkbridge.core

object Placeholders {
    private val PATTERN = Regex("""\{[a-z_]+}""")

    /** 한 번만 치환. 값에 든 {…}는 그대로 둠 */
    fun fill(template: String, values: Map<String, String>): String =
        PATTERN.replace(template) { values[it.value.drop(1).dropLast(1)] ?: it.value }

    /** 콘솔 명령어에 넣어도 되는 글자만 남김. 선택자, 따옴표, 공백 제거 */
    fun sanitize(name: String): String =
        name.map { if (it.isLetterOrDigit() || it == '_') it else '_' }
            .joinToString("")
            .take(30)
            .ifEmpty { "_" }
}
