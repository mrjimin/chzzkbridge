package io.github.mrjimin.chzzkbridge

object Protocol {
    const val VERSION = 8
    const val NAMESPACE = "chzzkbridge"
    const val CLIENT_PATH = "client"
    const val SERVER_PATH = "server"
    const val CLIENT_CHANNEL = "$NAMESPACE:$CLIENT_PATH"
    const val SERVER_CHANNEL = "$NAMESPACE:$SERVER_PATH"
    const val CALLBACK_PORT = 8080
    const val CALLBACK_PATH = "/oauth_callback"
    const val REDIRECT_URI = "http://localhost:$CALLBACK_PORT$CALLBACK_PATH"
    const val MAX_TEXT = 500
    const val MAX_EMOJIS = 20
    const val MAX_REPORT = 4000
}

enum class EventKind { DONATION, SUBSCRIPTION, QUIZ }

enum class FeedKind { CHAT, DONATION, SUBSCRIPTION, QUIZ }
