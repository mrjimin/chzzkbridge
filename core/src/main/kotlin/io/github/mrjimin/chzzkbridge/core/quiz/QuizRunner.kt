package io.github.mrjimin.chzzkbridge.core.quiz

import java.util.*

/** 스트리머마다 한 번에 하나의 퀴즈 */
class QuizRunner(private val now: () -> Long = System::currentTimeMillis) {
    private class Active(val quiz: Quiz, val endsAt: Long)

    private val active = HashMap<UUID, Active>()

    @Synchronized
    fun start(player: UUID, quiz: Quiz): Boolean {
        if (player in active) return false
        active[player] = Active(quiz, now() + quiz.seconds * 1000L)
        return true
    }

    @Synchronized
    fun stop(player: UUID): Quiz? = active.remove(player)?.quiz

    /** 처음 맞힌 채팅이면 퀴즈를 끝내고 (퀴즈, 입력한 답) 반환 */
    @Synchronized
    fun answer(player: UUID, chat: String): Pair<Quiz, String>? {
        val current = active[player] ?: return null
        if (now() > current.endsAt) return null
        val words = chat.trim()
        if (!words.startsWith("$PREFIX ")) return null
        val given = words.removePrefix(PREFIX).trim()
        if (current.quiz.answers.none { normalize(it) == normalize(given) }) return null
        active.remove(player)
        return current.quiz to given
    }

    @Synchronized
    fun expired(): List<Pair<UUID, Quiz>> {
        val time = now()
        val done = active.filterValues { time > it.endsAt }.map { it.key to it.value.quiz }
        done.forEach { active.remove(it.first) }
        return done
    }

    private fun normalize(text: String) = text.filterNot { it.isWhitespace() }.lowercase()

    companion object {
        const val PREFIX = "!정답"
    }
}
