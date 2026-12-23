package io.github.mrjimin.chzzkbridge.core.quiz

data class Quiz(
    val id: String,
    val question: String,
    val answers: List<String>,
    val seconds: Int,
    val actions: List<String>,
) {
    companion object {
        fun parse(entries: Map<String, Any?>, knownActions: Collection<String>, warn: (String) -> Unit): Map<String, Quiz> =
            entries.mapNotNull { [id, body] ->
                val map = body as? Map<*, *>
                fun list(key: String) = (map?.get(key) as? List<*>).orEmpty().map { it.toString() }
                val question = map?.get("question")?.toString().orEmpty()
                val answers = list("answers").filter { it.isNotBlank() }
                if (question.isBlank() || answers.isEmpty()) {
                    warn("quizzes.$id: 'question' and 'answers' are required")
                    return@mapNotNull null
                }
                val [known, unknown] = list("actions").partition { it in knownActions }
                unknown.forEach { warn("quizzes.$id: unknown action '$it'") }
                val seconds = (map?.get("time") as? Number)?.toInt()?.coerceIn(5, 3600) ?: 60
                id to Quiz(id, question, answers, seconds, known)
            }.toMap()
    }
}
