package io.github.mrjimin.chzzkbridge.core

import io.github.mrjimin.chzzkbridge.FeedKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.quiz.QuizService
import io.github.mrjimin.chzzkbridge.core.storage.ChatPreferences
import java.util.*

/** 치지직 채팅을 게임에 보여주고 퀴즈에 넘김 */
class ChatRelay(
    private val enabled: Boolean,
    private val preferences: ChatPreferences,
    private val queue: EventQueue,
    private val platform: Platform,
    private val content: ContentStore,
    private val quiz: QuizService,
    private val inHud: (UUID) -> Boolean,
    private val gameChat: RateLimiter,
    private val isAllowed: (UUID) -> Boolean,
) {
    /** [own]은 스트리머 본인의 채팅. 보여주기만 하고 퀴즈 답으로는 세지 않음 */
    fun receive(
        streamer: UUID,
        senderId: String,
        nickname: String,
        message: String,
        own: Boolean,
        emojis: Map<String, String> = emptyMap(),
    ) {
        if (enabled && isAllowed(streamer) && preferences.isShown(streamer)) {
            val rules = queue.policy
            val name = rules.censor(nickname)
            val text = rules.censor(message)
            if (inHud(streamer)) {
                platform.sendToClient(streamer, Message.Feed(FeedKind.CHAT, name, 0, text, emojis).encode())
            } else if (gameChat.allow(streamer)) {
                platform.notify(streamer, content.messages.text("chat-line", "nickname" to name, "message" to text))
            }
        }
        if (!own) quiz.onChat(streamer, senderId, nickname, message)
    }
}
