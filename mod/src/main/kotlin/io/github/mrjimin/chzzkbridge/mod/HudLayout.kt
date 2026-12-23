package io.github.mrjimin.chzzkbridge.mod

/** 한 줄 안의 조각. [emoji]가 있으면 글자 대신 이미지를 그림 */
data class Piece(val text: String, val color: Int, val emoji: String? = null)

/** 글자와 이모티콘이 섞인 문장을 너비에 맞춰 줄바꿈 */
object HudLayout {
    private val EMOJI = Regex("""\{:([^{}:]+):\}""")

    /** `{:id:}`를 이미지 조각으로 나눔. 주소를 모르는 것은 글자로 둠 */
    fun pieces(text: String, color: Int, emojis: Map<String, String>): List<Piece> {
        val result = ArrayList<Piece>()
        var from = 0
        for (match in EMOJI.findAll(text)) {
            val url = emojis[match.groupValues[1]] ?: continue
            if (match.range.first > from) result.add(Piece(text.substring(from, match.range.first), color))
            result.add(Piece(match.value, color, url))
            from = match.range.last + 1
        }
        if (from < text.length) result.add(Piece(text.substring(from), color))
        return result
    }

    fun wrap(pieces: List<Piece>, maxWidth: Int, emojiWidth: Int, measure: (String) -> Int): List<List<Piece>> {
        val lines = ArrayList<List<Piece>>()
        var line = ArrayList<Piece>()
        var width = 0
        fun flush() {
            lines.add(line)
            line = ArrayList()
            width = 0
        }
        for (piece in pieces) {
            if (piece.emoji != null) {
                if (width + emojiWidth > maxWidth && line.isNotEmpty()) flush()
                line.add(piece)
                width += emojiWidth
                continue
            }
            var rest = piece.text
            while (rest.isNotEmpty()) {
                // 들어가는 만큼 자름. 빈 줄에는 적어도 한 글자
                var end = 0
                while (end < rest.length) {
                    val next = end + Character.charCount(rest.codePointAt(end))
                    if (width + measure(rest.substring(0, next)) > maxWidth) break
                    end = next
                }
                if (end == 0) {
                    if (line.isNotEmpty()) {
                        flush()
                        continue
                    }
                    end = Character.charCount(rest.codePointAt(0))
                }
                val part = rest.substring(0, end)
                line.add(piece.copy(text = part))
                width += measure(part)
                rest = rest.substring(end)
                if (rest.isNotEmpty()) flush()
            }
        }
        if (line.isNotEmpty()) lines.add(line)
        return lines
    }
}
