package io.github.mrjimin.chzzkbridge.core.command

import io.github.mrjimin.chzzkbridge.core.quiz.QuizService
import io.github.mrjimin.chzzkbridge.core.session.LoginService
import io.github.mrjimin.chzzkbridge.core.session.StreamerSessions
import io.github.mrjimin.chzzkbridge.core.storage.ChatPreferences
import io.github.mrjimin.chzzkbridge.core.storage.Goal
import io.github.mrjimin.chzzkbridge.core.storage.Goals
import java.util.*

/** `/chzzk`, `/치지직` */
class UserCommands(
    private val login: LoginService,
    private val sessions: StreamerSessions,
    private val status: StatusView,
    private val quiz: QuizService,
    private val history: HistoryView,
    private val preferences: ChatPreferences,
    private val chatEnabled: Boolean,
    private val quizByStreamer: Boolean,
    private val goals: Goals,
    private val showGoal: (UUID, Goal?) -> Unit,
    private val openSettings: (UUID) -> Unit,
) {
    fun execute(sender: UUID?, args: List<String>, hasMod: Boolean, reply: Reply) {
        val player = sender ?: return reply("in-game-only")
        when (Commands.user(args.firstOrNull())) {
            UserAction.LOGIN -> login.start(player, hasMod, reply)
            UserAction.CODE ->
                if (args.size < 2) reply("code-usage")
                else login.submitAddress(player, args.drop(1).joinToString(""), reply)
            UserAction.GOAL -> goal(player, args.drop(1), reply)
            UserAction.LOGOUT -> sessions.unlink(player)
            UserAction.STATUS -> status.show(player, reply)
            UserAction.CHAT -> chat(player, args.getOrNull(1), reply)
            UserAction.HISTORY -> {
                val count = args.getOrNull(1)
                if (count != null && count.toIntOrNull() == null) reply("history-count-usage", "input" to count)
                else history.show(player, count, reply)
            }
            UserAction.HUD ->
                if (hasMod) {
                    openSettings(player)
                    reply("hud-open")
                } else {
                    reply("hud-need-mod")
                }
            UserAction.QUIZ -> if (quizShown) quiz(player, args, reply) else unknown(args.first(), reply)
            UserAction.HELP -> help(reply)
            null -> unknown(args.firstOrNull(), reply)
        }
    }

    /** `미션 10000 제목`, `미션 취소`, 인자가 없으면 현재 상태 */
    private fun goal(player: UUID, args: List<String>, reply: Reply) {
        val first = args.firstOrNull()
        if (first == null) {
            val goal = goals.get(player) ?: return reply("goal-usage")
            return reply("goal-progress", "title" to goal.title, "current" to goal.current, "target" to goal.target)
        }
        if (first == "취소" || first == "cancel") {
            if (!goals.cancel(player)) return reply("goal-none")
            showGoal(player, null)
            return reply("goal-cancelled")
        }
        val target = first.toIntOrNull()?.takeIf { it > 0 } ?: return reply("goal-usage")
        val goal = goals.start(player, target, args.drop(1).joinToString(" ").ifEmpty { "후원 목표" })
        showGoal(player, goal)
        reply("goal-started", "title" to goal.title, "target" to goal.target)
    }

    private val quizShown get() = quizByStreamer && quiz.isAvailable

    private fun help(reply: Reply) = reply.block(
        listOfNotNull(
            "help-title", "help-login", "help-status", "help-chat", "help-hud", "help-history",
            "help-quiz".takeIf { quizShown }, "help-goal", "help-logout",
        ).map { reply.text(it) },
    )

    private fun unknown(word: String?, reply: Reply) {
        if (word == null) return help(reply)
        reply("unknown-command", "input" to word)
        val shown = UserAction.entries.filter { quizShown || it != UserAction.QUIZ }
        val close = Commands.closest(word, shown.flatMap { it.words.toList() })
        if (close != null) reply("did-you-mean", "command" to "/치지직 $close") else reply("see-help", "command" to "/치지직 도움말")
    }

    /** 인자가 없으면 전환 */
    private fun chat(player: UUID, value: String?, reply: Reply) {
        if (!chatEnabled) return reply("chat-disabled")
        val shown = when (value) {
            null -> !preferences.isShown(player)
            Commands.ON, "on" -> true
            Commands.OFF, "off" -> false
            else -> return reply("chat-usage", "input" to value)
        }
        preferences.set(player, shown)
        reply(if (shown) "chat-on" else "chat-off")
    }

    private fun quiz(player: UUID, args: List<String>, reply: Reply) {
        when (Commands.quiz(args.getOrNull(1))) {
            QuizAction.START -> quiz.start(player, args.getOrNull(2), reply)
            QuizAction.STOP -> reply(if (quiz.stop(player)) "quiz-stopped" else "quiz-none")
            null -> reply("quiz-usage")
        }
    }
}
