package io.github.mrjimin.chzzkbridge.core.session

import io.github.mrjimin.chzzk4k.Chzzk
import io.github.mrjimin.chzzk4k.ChzzkException
import io.github.mrjimin.chzzk4k.auth.TokenType
import io.github.mrjimin.chzzk4k.session.SessionEventType
import io.github.mrjimin.chzzk4k.session.socket.SessionEvent
import io.github.mrjimin.chzzk4k.session.socket.sessionSocket
import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.EventQueue
import io.github.mrjimin.chzzkbridge.core.Messenger
import io.github.mrjimin.chzzkbridge.core.config.Settings
import io.github.mrjimin.chzzkbridge.core.quiz.QuizRunner
import io.github.mrjimin.chzzkbridge.core.storage.StoredLink
import io.github.mrjimin.chzzkbridge.core.storage.TokenVault
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.Logger
import java.util.*
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

data class ReceivedChat(
    val senderId: String,
    val nickname: String,
    val message: String,
    /** 스트리머 본인의 채팅 */
    val own: Boolean,
    val emojis: Map<String, String>,
)

/** 연동된 스트리머마다 치지직 세션 하나를 유지 */
class StreamerSessions(
    private val settings: Settings,
    private val vault: TokenVault,
    private val queue: EventQueue,
    private val logger: Logger,
    private val messenger: Messenger,
    private val onChat: (streamer: UUID, chat: ReceivedChat) -> Unit,
) {
    private data class Channels(val id: String, val name: String)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val jobs = ConcurrentHashMap<UUID, Job>()
    private val clients = ConcurrentHashMap<UUID, Chzzk>()
    private val connected = ConcurrentHashMap.newKeySet<UUID>()
    private val expired = ConcurrentHashMap.newKeySet<UUID>()
    private val subscribed = ConcurrentHashMap<UUID, Set<SessionEventType>>()
    private val received = ConcurrentHashMap<UUID, Long>()
    private val announced = ConcurrentHashMap.newKeySet<UUID>()
    private val chatDelay = ConcurrentHashMap<UUID, Long>()

    /** 설정에 따라 받아야 하는 이벤트 */
    val wanted = listOfNotNull(
        SessionEventType.DONATION,
        SessionEventType.SUBSCRIPTION,
        SessionEventType.CHAT.takeIf { settings.chatEnabled || settings.quizEnabled },
    )

    /** 명령어와 자동완성이 토큰 파일을 매번 풀지 않도록 채널 정보만 보관 */
    private val channels = ConcurrentHashMap<UUID, Channels>()

    fun startAll() {
        for (player in vault.players()) {
            val link = load(player) ?: continue
            channels[player] = Channels(link.channelId, link.channelName)
            scope.launch { lock.withLock { start(player, link) } }
        }
    }

    fun authorizeUrl(state: String): String =
        newClient(null).use { it.oauth.authorizeUrl(settings.login.redirectUrl, state) }

    fun link(player: UUID, code: String, state: String) {
        scope.launch {
            try {
                val link = newClient(null).use { chzzk ->
                    val tokens = chzzk.oauth.exchangeCode(code, state)
                    val user = chzzk.users.me()
                    StoredLink(
                        channelId = checkNotNull(user.userId) { "No channel id" },
                        channelName = user.nickname.orEmpty(),
                        accessToken = tokens.accessToken,
                        refreshToken = checkNotNull(tokens.refreshToken) { "No refresh token" },
                    )
                }
                lock.withLock {
                    stop(player)
                    // 한 채널은 한 플레이어에게만 연결
                    channels.filter { (other, channel) -> other != player && channel.id == link.channelId }
                        .keys.forEach { remove(it) }
                    vault.save(player, link)
                    channels[player] = Channels(link.channelId, link.channelName)
                    start(player, link)
                }
                messenger.tell(player, "login-done", "channel" to link.channelName)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("Failed to link {}: {}", player, e.javaClass.simpleName)
                messenger.tell(player, "login-failed")
            }
        }
    }

    fun unlink(player: UUID) {
        scope.launch {
            lock.withLock {
                stop(player)
                load(player)?.let { revoke(player, it) }
                remove(player)
            }
            messenger.tell(player, "unlinked")
        }
    }

    fun channelName(player: UUID): String? = channels[player]?.name

    fun linked(): Map<UUID, String> = channels.mapValues { it.value.name }

    fun isConnected(player: UUID) = player in connected

    /** 치지직이 구독을 확인해 준 이벤트 */
    fun subscriptions(player: UUID) = subscribed[player].orEmpty()

    /** 마지막으로 후원, 구독, 채팅을 받은 시각 */
    fun lastReceived(player: UUID) = received[player]

    /** 마지막 채팅이 치지직에서 서버까지 오는 데 걸린 시간(ms) */
    fun chatDelay(player: UUID) = chatDelay[player]

    /** 접속하지 않은 동안 만료된 로그인을 접속할 때 알림 */
    fun remind(player: UUID) {
        if (player in expired) messenger.tell(player, "login-lost")
    }

    /** 스트리머의 치지직 채팅에 전송 */
    fun say(player: UUID, text: String) {
        val chzzk = clients[player] ?: return
        scope.launch {
            try {
                chzzk.chats.send(text.take(100))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn("Failed to send a chat of {}: {}", player, e.javaClass.simpleName)
            }
        }
    }

    fun shutdown() {
        runBlocking { withTimeoutOrNull(5.seconds) { jobs.values.toList().forEach { it.cancelAndJoin() } } }
        scope.cancel()
    }

    private fun load(player: UUID): StoredLink? = runCatching { vault.load(player) }
        .onFailure { logger.error("Can't read the token file of {}", player) }
        .getOrNull()

    private suspend fun stop(player: UUID) {
        jobs.remove(player)?.cancelAndJoin()
        connected.remove(player)
        expired.remove(player)
        announced.remove(player)
    }

    private suspend fun remove(player: UUID) {
        stop(player)
        vault.delete(player)
        channels.remove(player)
    }

    /** 리프레시 토큰까지 폐기해야 다시 발급받을 수 없음 */
    private suspend fun revoke(player: UUID, link: StoredLink) {
        try {
            newClient(link).use {
                it.oauth.revoke(link.refreshToken, TokenType.REFRESH_TOKEN)
                it.oauth.logout()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            logger.warn("Failed to revoke the token of {}", player)
        }
    }

    private fun start(player: UUID, link: StoredLink) {
        if (jobs[player]?.isActive == true) return
        jobs[player] = scope.launch { maintain(player, link) }
    }

    private suspend fun maintain(player: UUID, initial: StoredLink) = coroutineScope {
        val chzzk = newClient(initial)
        val session = chzzk.sessionSocket()
        clients[player] = chzzk
        var saved = initial

        fun persist() {
            val tokens = chzzk.oauthTokens ?: return
            val updated = saved.copy(
                accessToken = tokens.accessToken,
                refreshToken = tokens.refreshToken ?: saved.refreshToken,
            )
            if (updated == saved) return
            runCatching { vault.save(player, updated) }
                .onSuccess { saved = updated }
                .onFailure { logger.error("Failed to save the token of {}", player, it) }
        }

        // 라이브러리 버퍼는 넘치면 버리므로, 받는 즉시 제한 없는 대기열로 옮김
        val inbox = Channel<SessionEvent>(Channel.UNLIMITED)
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            session.events.collect { if (isRelevant(it)) inbox.trySend(it) }
        }
        val worker = launch {
            for (event in inbox) handle(player, event)
        }
        try {
            wanted.forEach { session.subscribe(it) }

            var backoff = 5.seconds
            while (true) {
                try {
                    session.connect()
                    break
                } catch (e: CancellationException) {
                    throw e
                } catch (_: ChzzkException.Unauthorized) {
                    expire(player)
                    return@coroutineScope
                } catch (e: Exception) {
                    logger.warn("Failed to connect {}: {}", player, e.javaClass.simpleName)
                    persist()
                    delay(backoff)
                    backoff = (backoff * 2).coerceAtMost(5.minutes)
                }
            }

            var refreshedAt = TimeSource.Monotonic.markNow()
            var healthyAt = TimeSource.Monotonic.markNow()
            while (true) {
                persist()
                delay(10.seconds)
                if (refreshedAt.elapsedNow() >= 12.hours) {
                    runCatching { chzzk.oauth.refresh() }
                        .onSuccess { refreshedAt = TimeSource.Monotonic.markNow() }
                        .onFailure { logger.warn("Failed to refresh the token of {}", player) }
                }
                // 오래 끊겨 있으면 로그인이 아직 유효한지 확인. 아니면 재연결을 끝냄
                if (player in connected) {
                    healthyAt = TimeSource.Monotonic.markNow()
                } else if (healthyAt.elapsedNow() >= 1.minutes) {
                    healthyAt = TimeSource.Monotonic.markNow()
                    if (runCatching { chzzk.users.me() }.exceptionOrNull() is ChzzkException.Unauthorized) {
                        expire(player)
                        return@coroutineScope
                    }
                }
            }
        } finally {
            persist()
            collector.cancel()
            worker.cancel()
            // 종료 직전에 받은 이벤트도 기록
            while (true) handle(player, inbox.tryReceive().getOrNull() ?: break)
            session.close()
            clients.remove(player, chzzk)
            chzzk.close()
            disconnected(player)
        }
    }

    private fun disconnected(player: UUID) {
        connected.remove(player)
        subscribed.remove(player)
    }

    private fun expire(player: UUID) {
        expired.add(player)
        messenger.tell(player, "login-lost")
    }

    private fun isRelevant(event: SessionEvent) = when (event) {
        is SessionEvent.Chat -> settings.chatEnabled ||
            (settings.quizEnabled && event.chat.content.trimStart().startsWith(QuizRunner.PREFIX))
        else -> true
    }

    private fun handle(player: UUID, event: SessionEvent) {
        try {
            when (event) {
                is SessionEvent.Connected -> connected.add(player)
                is SessionEvent.Closed -> disconnected(player)
                is SessionEvent.Subscribed -> event.eventType?.let { type ->
                    subscribed.merge(player, setOf(type)) { old, new -> old + new }
                    // 재연결할 때마다 알리지 않음
                    if (type == SessionEventType.DONATION && announced.add(player)) messenger.tell(player, "ready")
                }
                is SessionEvent.Donation -> with(event.donation) {
                    received[player] = System.currentTimeMillis()
                    queue.record(player) {
                        Message.Deliver(
                            it, EventKind.DONATION, donatorNickname, payAmount, 0, "", donationText,
                            donorId = donatorChannelId,
                            video = donationType.equals("VIDEO", ignoreCase = true),
                        )
                    }
                }
                is SessionEvent.Subscription -> with(event.subscription) {
                    received[player] = System.currentTimeMillis()
                    queue.record(player) {
                        Message.Deliver(
                            it, EventKind.SUBSCRIPTION, subscriberNickname, 0, month, tierName, "",
                            donorId = subscriberChannelId,
                        )
                    }
                }
                is SessionEvent.Chat -> with(event.chat) {
                    received[player] = System.currentTimeMillis()
                    if (messageTime > 0) chatDelay[player] = (System.currentTimeMillis() - messageTime).coerceAtLeast(0)
                    val own = senderChannelId == channelId
                    onChat(player, ReceivedChat(senderChannelId, profile?.nickname.orEmpty(), content, own, emojis))
                }
                is SessionEvent.Revoked -> messenger.tell(player, "revoked")
                is SessionEvent.Failure -> logger.warn("Session error of {}: {}", player, event.cause.message?.take(200))
                else -> Unit
            }
        } catch (e: Exception) {
            logger.error("Failed to store an event of {}", player, e)
        }
    }

    private fun newClient(link: StoredLink?): Chzzk = Chzzk {
        apiKey(settings.clientId, settings.clientSecret)
        if (link != null) oauth(link.accessToken, link.refreshToken)
    }
}
