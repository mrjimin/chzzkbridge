package io.github.mrjimin.chzzkbridge.core.config

/** 리로드할 수 있는 지급 규칙 */
data class Policy(
    /** 한 스트리머에게 연달아 지급할 때의 최소 간격 */
    val intervalSeconds: Int = 0,
    /** 이보다 적은 후원은 기록만 남김 */
    val minAmount: Int = 0,
    val filterWords: List<String> = emptyList(),
    val replacement: String = "***",
) {
    private val filter = filterWords.filter { it.isNotBlank() }
        .sortedByDescending { it.length }
        .takeIf { it.isNotEmpty() }
        ?.let { words -> Regex(words.joinToString("|", transform = Regex::escape), RegexOption.IGNORE_CASE) }

    fun censor(text: String): String = filter?.replace(text, Regex.escapeReplacement(replacement)) ?: text
}
