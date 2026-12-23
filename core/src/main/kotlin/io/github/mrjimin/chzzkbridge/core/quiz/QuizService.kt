package io.github.mrjimin.chzzkbridge.core.quiz

import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.FeedKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.ContentStore
import io.github.mrjimin.chzzkbridge.core.EventQueue
import io.github.mrjimin.chzzkbridge.core.Platform
import io.github.mrjimin.chzzkbridge.core.command.Commands
import io.github.mrjimin.chzzkbridge.core.command.Reply
import java.util.*

/** 퀴즈 진행과 알림 */
class QuizService(
    private val enabled: Boolean,
    private val announceInChzzk: Boolean,
    private val queue: EventQueue,
    private val platform: Platform,
    private val content: ContentStore,
    private val say: (UUID, String) -> Unit,
    private val inHud: (UUID) -> Boolean,
) {
    private val runner = QuizRunner()

    /** 켜져 있고 문제가 하나라도 있을 때만 명령어와 화면에 나타남 */
    val isAvailable get() = enabled && content.current.quizzes.isNotEmpty()

    fun start(player: UUID, id: String?, reply: Reply): Boolean {
        val quizzes = content.current.quizzes
        val quiz = if (id == null || id == Commands.RANDOM) quizzes.values.randomOrNull() else quizzes[id]
        val problem = when {
            !enabled -> "quiz-disabled"
            quiz == null -> "quiz-missing"
            !runner.start(player, quiz) -> "quiz-running"
            else -> null
        }
        if (problem != null) {
            reply(problem)
            return false
        }
        announce(player, "quiz-question", "question" to quiz!!.question, "seconds" to quiz.seconds)
        return true
    }

    fun stop(player: UUID): Boolean = runner.stop(player) != null

    /** 1초마다 호출 */
    fun tick() {
        runner.expired().forEach { (player, quiz) -> announce(player, "quiz-timeout", "answer" to quiz.answers.first()) }
    }

    fun onChat(streamer: UUID, senderId: String, nickname: String, chat: String) {
        val (quiz, answer) = runner.answer(streamer, chat) ?: return
        announce(streamer, "quiz-winner", "donor" to queue.policy.censor(nickname))
        queue.record(streamer) {
            Message.Deliver(
                id = it,
                kind = EventKind.QUIZ,
                donor = nickname,
                amount = 0,
                months = 0,
                tier = "",
                text = answer,
                force = "quiz:" + quiz.actions.joinToString(","),
                donorId = senderId,
            )
        }
    }

    private fun announce(player: UUID, key: String, vararg args: Pair<String, Any?>) {
        val messages = content.messages
        if (inHud(player)) {
            val text = messages.plain(key, *args)
            platform.sendToClient(player, Message.Feed(FeedKind.QUIZ, "", 0, text).encode())
        } else {
            platform.notify(player, messages.line(key, *args))
        }
        if (announceInChzzk) say(player, messages.plain(key, *args))
    }
}
