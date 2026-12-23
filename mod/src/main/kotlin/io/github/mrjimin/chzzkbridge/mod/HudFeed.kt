package io.github.mrjimin.chzzkbridge.mod

import io.github.mrjimin.chzzkbridge.FeedKind
import io.github.mrjimin.chzzkbridge.Message

/** 지금 그릴 항목과 투명도(0~1) */
data class Visible(val item: Message.Feed, val alpha: Float)

enum class AlertType { DONATION, SUBSCRIPTION, MISSION_NEW, MISSION_DONE }

/** 발전 과제 모양으로 잠깐 뜨는 알림 */
data class Alert(val type: AlertType, val name: String, val value: Int)

data class VisibleAlert(val alert: Alert, val alpha: Float)

/** HUD에 띄울 최근 줄과 알림 순서 */
class HudFeed {
    private class Entry(val item: Message.Feed, val time: Long)

    private val entries = ArrayDeque<Entry>()
    private val toasts = ArrayDeque<Alert>()
    private var toastSince = 0L

    /** 진행 중인 미션. 없으면 null */
    var goal: Message.Goal? = null
        private set

    fun add(item: Message.Feed, now: Long) {
        // 닉네임이나 채팅의 색 코드는 제거
        val clean = item.copy(name = item.name.replace("§", ""), text = item.text.replace("§", ""))
        entries.addLast(Entry(clean, now))
        if (entries.size > MAX) entries.removeFirst()
        when (clean.kind) {
            FeedKind.DONATION -> alert(Alert(AlertType.DONATION, clean.name, clean.value))
            FeedKind.SUBSCRIPTION -> alert(Alert(AlertType.SUBSCRIPTION, clean.name, clean.value))
            FeedKind.CHAT, FeedKind.QUIZ -> Unit
        }
    }

    /** 새 미션과 달성은 알림을 띄우고, 달성하거나 취소하면 진행 막대를 지움 */
    fun update(message: Message.Goal) {
        val title = message.title.replace("§", "")
        val done = message.target > 0 && message.current >= message.target
        // 다시 접속하며 받은 진행 중 미션은 current가 0보다 커서 새 알림을 띄우지 않음
        if (done) alert(Alert(AlertType.MISSION_DONE, title, message.target))
        else if (message.target > 0 && message.current == 0) alert(Alert(AlertType.MISSION_NEW, title, message.target))
        goal = message.copy(title = title).takeIf { it.target > 0 && !done }
    }

    private fun alert(alert: Alert) {
        if (toasts.size < MAX_TOASTS) toasts.addLast(alert)
    }

    /** 오래된 것부터 */
    fun visible(now: Long, settings: HudSettings): List<Visible> = entries.mapNotNull { entry ->
        val shown = when (entry.item.kind) {
            FeedKind.CHAT -> settings.chat
            FeedKind.QUIZ -> settings.quiz
            FeedKind.DONATION, FeedKind.SUBSCRIPTION -> settings.donations
        }
        val life = if (settings.seconds == 0) null else settings.seconds * 1000L + settings.fadeOut
        val alpha = alpha(now - entry.time, life, settings.fadeIn, settings.fadeOut)
        if (shown && alpha > 0f) Visible(entry.item, alpha) else null
    }

    /** 지금 띄울 알림. 하나씩 차례로 */
    fun toast(now: Long, settings: HudSettings): VisibleAlert? {
        val life = settings.toastSeconds * 1000L
        if (toastSince != 0L && now - toastSince >= life) {
            toasts.removeFirstOrNull()
            toastSince = 0L
        }
        val current = toasts.firstOrNull() ?: return null
        if (toastSince == 0L) toastSince = now
        return VisibleAlert(current, alpha(now - toastSince, life, settings.fadeIn, settings.fadeOut))
    }

    fun clear() {
        entries.clear()
        toasts.clear()
        toastSince = 0L
        goal = null
    }

    /** [life]가 null이면 사라지지 않음 */
    private fun alpha(age: Long, life: Long?, fadeIn: Int, fadeOut: Int): Float {
        if (life != null && age >= life) return 0f
        val appear = if (fadeIn == 0) 1f else (age.toFloat() / fadeIn).coerceIn(0f, 1f)
        val leave = if (life == null || fadeOut == 0) 1f else ((life - age).toFloat() / fadeOut).coerceIn(0f, 1f)
        return minOf(appear, leave)
    }

    private companion object {
        const val MAX = 100
        const val MAX_TOASTS = 20
    }
}
