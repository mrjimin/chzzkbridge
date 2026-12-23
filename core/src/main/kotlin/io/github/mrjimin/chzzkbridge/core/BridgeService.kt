package io.github.mrjimin.chzzkbridge.core

import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.FeedKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.Protocol
import io.github.mrjimin.chzzkbridge.core.command.*
import io.github.mrjimin.chzzkbridge.core.config.BridgeConfig
import io.github.mrjimin.chzzkbridge.core.quiz.QuizService
import io.github.mrjimin.chzzkbridge.core.session.LoginService
import io.github.mrjimin.chzzkbridge.core.session.StreamerSessions
import io.github.mrjimin.chzzkbridge.core.storage.*
import org.slf4j.Logger
import java.nio.file.Path
import java.util.*
import java.util.concurrent.ConcurrentHashMap

/** Velocity와 Paper 단독 모드의 진입점. 각 기능을 조립하고 연결 */
class BridgeService(
    config: BridgeConfig,
    directory: Path,
    logger: Logger,
    private val platform: Platform,
    private val modPlayers: MutableSet<UUID> = ConcurrentHashMap.newKeySet(),
    private val hudPlayers: MutableSet<UUID> = ConcurrentHashMap.newKeySet(),
    private val quizHudPlayers: MutableSet<UUID> = ConcurrentHashMap.newKeySet(),
) {
    val settings = config.settings
    private val history = History(directory, settings.historyKeep)
    private val goals = Goals(directory)
    private val queue = EventQueue(Outbox(directory), history, settings.offlineRewards) { player, event ->
        if (player in modPlayers) {
            sendHistory(player, event.toHistory())
            sendFeed(player, event)
        }
        // 재지급과 보상 시험은 목표에 더하지 않음
        if (event.kind == EventKind.DONATION && event.force.isEmpty()) {
            goals.add(player, event.amount)?.let { showGoal(player, it) }
        }
        platform.wake(player)
    }
    private val content = ContentStore(directory, logger, config, queue)
    private val pause = PauseSwitch(directory)
    private val messenger = Messenger(platform) { content }
    private val preferences = ChatPreferences(directory)
    private val sessions: StreamerSessions = StreamerSessions(
        settings, TokenVault(directory), queue, logger, messenger,
    ) { streamer, it -> chat.receive(streamer, it.senderId, it.nickname, it.message, it.own, it.emojis) }
    private val quiz: QuizService = QuizService(
        settings.quizEnabled, settings.quizAnnounceChat, queue, platform, content, sessions::say,
    ) { it in quizHudPlayers }
    private val chat: ChatRelay =
        ChatRelay(
            settings.chatEnabled, preferences, queue, platform, content, quiz,
            { it in hudPlayers }, RateLimiter(settings.chatMaxPerSecond), ::isAllowed,
        )
    private val login =
        LoginService(settings.login, settings.allowedPlayers, sessions, platform, content, logger)
    private val historyView = HistoryView(history, content)
    private val statusView = StatusView(sessions, queue, pause, preferences, content, settings.chatEnabled)
    private val userCommands = UserCommands(
        login, sessions, statusView, quiz, historyView, preferences, settings.chatEnabled, settings.quizByStreamer,
        goals, ::showGoal,
    ) { platform.sendToClient(it, Message.OpenSettings.encode()) }
    private val adminCommands =
        AdminCommands(sessions, queue, pause, quiz, historyView, content, chat, settings.chatEnabled)

    /** 연결을 끊지 않고 문구, 보상, 퀴즈, 지급 규칙만 다시 읽음. 경고 목록 반환 */
    fun reloadContent() = content.reload().also { modPlayers.forEach(::sendInfo) }

    fun reply(send: (String) -> Unit) = Reply(content, send)

    /** 모드 확인을 기다리는 접속자와 접속 시각 */
    private val unconfirmed = ConcurrentHashMap<UUID, Long>()

    private fun isAllowed(player: UUID) = !settings.modRequired || player in modPlayers

    fun start() {
        sessions.startAll()
        login.open()
    }

    fun shutdown() {
        login.close()
        sessions.shutdown()
    }

    /** 1초마다 호출 */
    fun tick() {
        quiz.tick()
        // 연동한 스트리머가 모드 없이 들어오면 이유를 한 번 알림
        val now = System.currentTimeMillis()
        unconfirmed.forEach { (player, since) ->
            if (now - since >= MOD_WAIT_MS && unconfirmed.remove(player) != null &&
                !isAllowed(player) && sessions.channelName(player) != null
            ) {
                messenger.tell(player, "mod-required")
            }
        }
    }

    fun join(player: UUID) {
        queue.join(player)
        sessions.remind(player)
        if (!isAllowed(player)) unconfirmed[player] = System.currentTimeMillis()
    }

    fun quit(player: UUID) {
        modPlayers.remove(player)
        hudPlayers.remove(player)
        quizHudPlayers.remove(player)
        unconfirmed.remove(player)
        queue.quit(player)
    }

    /** 지금 지급할 이벤트. 서버 이름과 실행할 액션을 채워서 반환 */
    fun next(player: UUID, server: String, world: String = ""): Message.Deliver? {
        val current = content.current
        // 모드 확인 전에는 보관
        if (!isAllowed(player)) return null
        if (pause.isPaused || server in current.disabledServers || world in current.disabledWorlds) return null
        val rewards = current.rewards?.of(player) ?: return null
        val event = queue.poll(player) ?: return null
        return event.copy(server = server, actions = rewards.resolve(event))
    }

    /** 보상 실행을 확인받음 */
    fun ack(player: UUID, id: String) = queue.ack(player, id)

    fun onClientMessage(player: UUID, message: Message) {
        when (message) {
            is Message.Hello ->
                if (message.version != Protocol.VERSION) {
                    messenger.tell(player, "mod-version")
                } else {
                    // 서버를 옮길 때마다 다시 보냄
                    sendInfo(player)
                    goals.get(player)?.let {
                        platform.sendToClient(player, Message.Goal(it.title, it.current, it.target).encode())
                    }
                    if (modPlayers.add(player)) {
                        history.recent(player, SYNC_LIMIT).forEach { sendHistory(player, it.event) }
                    }
                    // 기다리던 보상을 바로 보냄
                    platform.wake(player)
                }
            is Message.LoginCode -> login.complete(player, message.code, message.state)
            // 버전이 맞는 모드만 적용
            is Message.ClientPrefs -> {
                val mod = player in modPlayers
                if (mod && message.chatInHud) hudPlayers.add(player) else hudPlayers.remove(player)
                if (mod && message.quizInHud) quizHudPlayers.add(player) else quizHudPlayers.remove(player)
            }
            Message.ReportRequest ->
                if (player in modPlayers) platform.sendToClient(player, Message.Report(report(player)).encode())
            else -> Unit
        }
    }

    fun command(sender: UUID?, args: List<String>, send: (String) -> Unit) {
        val reply = Reply(content, send)
        if (sender != null && !isAllowed(sender)) reply("mod-required")
        else userCommands.execute(sender, args, sender in modPlayers, reply)
    }

    fun adminCommand(sender: UUID?, args: List<String>, findPlayer: (String) -> UUID?, send: (String) -> Unit) =
        adminCommands.execute(sender, args, findPlayer, Reply(content, send))

    fun suggestUser(args: List<String>): List<String> = Commands.suggestUser(
        args,
        content.current.quizzes.keys.toList(),
        quiz = settings.quizByStreamer && quiz.isAvailable,
    )

    fun suggestAdmin(args: List<String>, players: List<String>) = adminCommands.suggest(args, players)

    /** 모드는 HUD에, 모드가 없으면 게임 채팅에 목표를 알림. 목표가 null이면 취소 */
    private fun showGoal(player: UUID, goal: Goal?) {
        if (player in modPlayers) {
            val message = Message.Goal(goal?.title.orEmpty(), goal?.current ?: 0, goal?.target ?: 0)
            platform.sendToClient(player, message.encode())
        }
        if (goal == null) return
        val key = if (goal.isDone) "goal-done" else "goal-progress"
        if (goal.isDone || player !in modPlayers) {
            messenger.tell(player, key, "title" to goal.title, "current" to goal.current, "target" to goal.target)
        }
    }

    /** 제보에 붙일 서버 상태. 토큰, 채널 ID, 채팅 내용은 넣지 않음 */
    private fun report(player: UUID) = listOf(
        "protocol=${Protocol.VERSION}",
        "linked=${sessions.channelName(player) != null}",
        "connected=${sessions.isConnected(player)}",
        "subscribed=${sessions.subscriptions(player).joinToString { it.name }}",
        "wanted=${sessions.wanted.joinToString { it.name }}",
        "lastReceived=${sessions.lastReceived(player)?.let { "${(System.currentTimeMillis() - it) / 1000}s ago" }}",
        "chatDelayMs=${sessions.chatDelay(player)}",
        "pending=${queue.size(player)}",
        "paused=${pause.isPaused}",
        "rewardsLoaded=${content.current.rewards != null}",
        "quiz=${quiz.isAvailable}",
        "chatInHud=${player in hudPlayers}",
    ).joinToString("\n")

    /** 모드가 퀴즈 설정을 보여줄지 */
    fun sendInfo(player: UUID) =
        platform.sendToClient(player, Message.ServerInfo(quiz.isAvailable).encode())

    fun isAdmin(player: UUID) = player in settings.admins

    private fun sendFeed(player: UUID, event: Message.Deliver) {
        val (kind, value) = when (event.kind) {
            EventKind.DONATION -> FeedKind.DONATION to event.amount
            EventKind.SUBSCRIPTION -> FeedKind.SUBSCRIPTION to event.months
            EventKind.QUIZ -> return
        }
        platform.sendToClient(player, Message.Feed(kind, event.donor, value, event.text).encode())
    }

    private fun sendHistory(player: UUID, event: Message.History) =
        platform.sendToClient(player, event.encode())

    private fun Message.Deliver.toHistory() = Message.History(id, kind, donor, amount, months, text, donorId)

    private companion object {
        const val SYNC_LIMIT = 200
        const val MOD_WAIT_MS = 10_000L
    }
}
