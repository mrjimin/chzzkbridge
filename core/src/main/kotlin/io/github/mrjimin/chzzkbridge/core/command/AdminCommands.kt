package io.github.mrjimin.chzzkbridge.core.command

import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.ChatRelay
import io.github.mrjimin.chzzkbridge.core.ContentStore
import io.github.mrjimin.chzzkbridge.core.EventQueue
import io.github.mrjimin.chzzkbridge.core.PauseSwitch
import io.github.mrjimin.chzzkbridge.core.quiz.QuizRunner
import io.github.mrjimin.chzzkbridge.core.quiz.QuizService
import io.github.mrjimin.chzzkbridge.core.session.StreamerSessions
import java.util.*

/** `/chzzkadmin`, `/치지직관리`. 권한 확인은 호출하는 쪽에서 함 */
class AdminCommands(
    private val sessions: StreamerSessions,
    private val queue: EventQueue,
    private val pause: PauseSwitch,
    private val quiz: QuizService,
    private val history: HistoryView,
    private val content: ContentStore,
    private val chat: ChatRelay,
    private val chatEnabled: Boolean,
) {
    private class Invocation(
        val sender: UUID?,
        val args: List<String>,
        val findPlayer: (String) -> UUID?,
        val reply: Reply,
    )

    fun execute(sender: UUID?, args: List<String>, findPlayer: (String) -> UUID?, reply: Reply) {
        val call = Invocation(sender, args, findPlayer, reply)
        when (Commands.admin(args.firstOrNull())) {
            AdminAction.TEST -> test(call)
            AdminAction.REGIVE -> regive(call)
            AdminAction.CHANCE -> chances(call)
            // 리로드는 Bridge가 처리
            AdminAction.RELOAD -> Unit
            AdminAction.LIST -> list(reply)
            AdminAction.HISTORY ->
                history.show(call.require(1, "history-usage") ?: return, args.getOrNull(2), reply)
            AdminAction.UNLINK -> unlink(call)
            AdminAction.PAUSE -> setPaused(true, reply)
            AdminAction.RESUME -> setPaused(false, reply)
            AdminAction.QUIZ -> if (quiz.isAvailable) quiz(call) else unknown(args.first(), reply)
            null -> unknown(args.firstOrNull(), reply)
        }
    }

    private fun help(reply: Reply) = reply.block(
        listOfNotNull(
            "admin-title", "admin-test", "admin-chat", "admin-list", "admin-history", "admin-regive",
            "admin-chance", "admin-quiz".takeIf { quiz.isAvailable }, "admin-pause", "admin-reload", "admin-unlink",
        ).map { reply.text(it) },
    )

    private fun unknown(word: String?, reply: Reply) {
        if (word == null || word == "도움말" || word == "help") return help(reply)
        reply("unknown-command", "input" to word)
        val shown = AdminAction.entries.filter { quiz.isAvailable || it != AdminAction.QUIZ }
        val close = Commands.closest(word, shown.flatMap { it.words.toList() })
        if (close != null) reply("did-you-mean", "command" to "/치지직관리 $close")
        else reply("see-help", "command" to "/치지직관리 도움말")
    }

    /** [index]번째 인자의 플레이어. 빠졌으면 사용법, 못 찾으면 그 이름을 알려줌 */
    private fun Invocation.require(index: Int, usage: String): UUID? {
        val name = args.getOrNull(index)
        if (name == null) {
            reply(usage)
            return null
        }
        return resolve(name) ?: null.also { reply("unknown-player", "input" to name) }
    }

    fun suggest(args: List<String>, players: List<String>): List<String> {
        val current = content.current
        val books = current.rewards?.all.orEmpty()
        return Commands.suggestAdmin(
            args,
            SuggestContext(
                players = players,
                channels = sessions.linked().values.map(::commandName),
                actionIds = books.flatMap { it.actionIds },
                rewardIds = books.flatMap { it.rewardIds },
                amounts = books.flatMap { it.donationAmounts }.sorted(),
                quizIds = current.quizzes.keys.toList(),
                quiz = quiz.isAvailable,
            ),
        )
    }

    private fun test(call: Invocation) {
        val reply = call.reply
        val target = call.require(1, "test-usage") ?: return
        val typeWord = call.args.getOrNull(2) ?: return reply("test-type", "target" to call.args[1])
        val type = Commands.testType(typeWord) ?: return reply("test-type", "target" to call.args[1])
        val value = call.args.drop(3).joinToString(" ")
        if (value.isEmpty()) {
            return reply("test-value-${type.name.lowercase()}", "target" to call.args[1])
        }

        if (type == TestType.CHAT) {
            if (!chatEnabled && !value.startsWith(QuizRunner.PREFIX)) return reply("chat-disabled")
            chat.receive(target, "test", "테스트", value, own = false)
            return reply("test-added")
        }

        val rewards = content.current.rewards?.of(target) ?: return reply("rewards-broken")
        var kind = EventKind.DONATION
        var number = value.toIntOrNull()?.takeIf { it >= 0 }
        var force = ""
        when (type) {
            TestType.ACTION -> {
                if (value !in rewards.actionIds) {
                    return reply("unknown-action", "id" to value, "list" to rewards.actionIds.joinToString(", "))
                }
                force = "action:$value"
                number = 1000
            }
            TestType.REWARD -> {
                val found = rewards.reward(value)
                    ?: return reply("unknown-reward", "id" to value, "list" to rewards.rewardIds.joinToString(", "))
                force = "reward:$value"
                number = found.amount
                if (rewards.isSubscription(found)) kind = EventKind.SUBSCRIPTION
            }
            TestType.SUBSCRIPTION -> kind = EventKind.SUBSCRIPTION
            else -> Unit
        }
        if (number == null) return reply("test-number", "input" to value)

        val subscription = kind == EventKind.SUBSCRIPTION
        val minimum = queue.policy.minAmount
        if (!subscription && force.isEmpty() && number < minimum) return reply("test-too-small", "amount" to minimum)
        val accepted = queue.record(target) {
            Message.Deliver(
                id = it,
                kind = kind,
                donor = "테스트",
                amount = if (subscription) 0 else number,
                months = if (subscription) number else 0,
                tier = "테스트",
                text = "테스트 후원",
                force = force,
                video = type == TestType.VIDEO,
            )
        }
        reply(if (!accepted) "test-skipped" else if (pause.isPaused) "test-paused" else "test-added")
    }

    private fun regive(call: Invocation) {
        val reply = call.reply
        val player = call.require(1, "regive-usage") ?: return
        val number = call.args.getOrNull(2)?.toIntOrNull() ?: 1
        if (number !in 1..HistoryView.MAX) return reply("regive-usage")
        val event = history.find(player, number) ?: return reply("history-empty")
        val accepted = queue.record(player) {
            Message.Deliver(
                it, event.kind, event.donor, event.amount, event.months, "", event.text,
                force = "regive",
                donorId = event.donorId,
            )
        }
        val key = if (accepted) "regive-done" else "regive-skipped"
        reply(key, "donor" to history.donor(event), "value" to history.value(event))
    }

    private fun chances(call: Invocation) {
        val reply = call.reply
        val book = content.current.rewards ?: return reply("rewards-broken")
        val rewards = call.player(2)?.let(book::of) ?: book.base
        val id = call.args.getOrNull(1)
        val reward = id?.let(rewards::reward)
            ?: return reply("chance-usage", "list" to rewards.rewardIds.joinToString(", "))
        val header = reply.text(
            "chance-title", "id" to id, "match" to reward.match.words[0], "amount" to reward.amount,
            "mode" to reward.mode.words[0],
        )
        val lines = rewards.chances(reward).map { (action, chance) ->
            reply.text("chance-line", "action" to action, "percent" to "%.1f".format(chance * 100))
        }
        reply.block(listOf(header) + lines)
    }

    private fun list(reply: Reply) {
        val linked = sessions.linked()
        val header = reply.text(if (pause.isPaused) "list-paused" else "list-header", "count" to linked.size)
        val lines = linked.map { (player, channel) ->
            val state = content.messages.markup(if (sessions.isConnected(player)) "connected" else "disconnected")
            reply.text("list-line", "channel" to channel, "state" to state, "count" to queue.size(player), "uuid" to player)
        }
        reply.block(listOf(header) + lines)
    }

    private fun unlink(call: Invocation) {
        val player = call.require(1, "unlink-usage") ?: return
        if (player !in sessions.linked()) return call.reply("unlink-usage")
        quiz.stop(player)
        sessions.unlink(player)
        call.reply("unlinking")
    }

    private fun setPaused(paused: Boolean, reply: Reply) {
        pause.set(paused)
        reply(if (paused) "paused" else "resumed")
    }

    private fun quiz(call: Invocation) {
        val reply = call.reply
        val action = Commands.quiz(call.args.getOrNull(1))
        if (action == null) return reply("admin-quiz-usage")
        val player = call.require(2, "admin-quiz-usage") ?: return
        when (action) {
            QuizAction.START ->
                if (quiz.start(player, call.args.getOrNull(3), reply) && player != call.sender) reply("quiz-started")
            QuizAction.STOP -> reply(if (quiz.stop(player)) "quiz-stopped" else "quiz-none")
        }
    }

    private fun Invocation.player(index: Int): UUID? = args.getOrNull(index)?.let { resolve(it) }

    /** 접속 중인 닉네임, 연동 채널명, UUID 순으로 찾음 */
    private fun Invocation.resolve(name: String): UUID? =
        sender.takeIf { name == Commands.SELF }
            ?: findPlayer(name)
            ?: sessions.linked().entries.find { commandName(it.value).equals(commandName(name), true) }?.key
            ?: runCatching { UUID.fromString(name) }.getOrNull()

    /** 명령어 인자 하나로 쓸 수 있는 채널명 */
    private fun commandName(channel: String) = channel.replace(' ', '_')
}
