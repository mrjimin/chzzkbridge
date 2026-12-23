package io.github.mrjimin.chzzkbridge.mod

import java.nio.file.Files
import java.nio.file.Path
import java.util.*

enum class Corner { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

/** 플레이어가 고르는 화면 설정. config/chzzkbridge/hud.properties */
data class HudSettings(
    val enabled: Boolean = true,
    val chat: Boolean = true,
    val donations: Boolean = true,
    val toast: Boolean = true,
    val quiz: Boolean = true,
    /** 밀리초 */
    val fadeIn: Int = 200,
    val fadeOut: Int = 1000,
    val toastSeconds: Int = 5,
    val corner: Corner = Corner.TOP_LEFT,
    val scale: Int = 100,
    val width: Int = 200,
    val lines: Int = 8,
    /** 0이면 사라지지 않음 */
    val seconds: Int = 30,
    val background: Int = 50,
) {
    /** false면 서버가 채팅을 게임 채팅창에 보냄 */
    val chatInHud get() = enabled && chat
    val quizInHud get() = enabled && quiz

    fun save(path: Path) {
        val values = Properties()
        values["enabled"] = enabled.toString()
        values["chat"] = chat.toString()
        values["donations"] = donations.toString()
        values["toast"] = toast.toString()
        values["quiz"] = quiz.toString()
        values["fadeIn"] = fadeIn.toString()
        values["fadeOut"] = fadeOut.toString()
        values["toastSeconds"] = toastSeconds.toString()
        values["corner"] = corner.name
        values["scale"] = scale.toString()
        values["width"] = width.toString()
        values["lines"] = lines.toString()
        values["seconds"] = seconds.toString()
        values["background"] = background.toString()
        Files.createDirectories(path.parent)
        Files.newBufferedWriter(path).use { values.store(it, "ChzzkBridge HUD") }
    }

    companion object {
        val SCALES = listOf(75, 100, 125, 150)
        val WIDTHS = listOf(150, 200, 260, 320)
        val LINES = listOf(4, 8, 12, 16)
        val SECONDS = listOf(10, 30, 60, 0)
        val BACKGROUNDS = listOf(0, 25, 50, 75)
        val FADE_INS = listOf(0, 200, 500, 1000)
        val FADE_OUTS = listOf(0, 500, 1000, 2000)
        val TOAST_SECONDS = listOf(3, 5, 8)

        /** 없거나 잘못된 값은 기본값 */
        fun load(path: Path): HudSettings {
            val values = Properties()
            val _ = runCatching { Files.newBufferedReader(path).use(values::load) }
            val base = HudSettings()
            fun flag(key: String, fallback: Boolean) =
                values.getProperty(key)?.toBooleanStrictOrNull() ?: fallback
            fun number(key: String, allowed: List<Int>, fallback: Int) =
                values.getProperty(key)?.toIntOrNull()?.takeIf { it in allowed } ?: fallback
            return HudSettings(
                enabled = flag("enabled", base.enabled),
                chat = flag("chat", base.chat),
                donations = flag("donations", base.donations),
                toast = flag("toast", base.toast),
                quiz = flag("quiz", base.quiz),
                fadeIn = number("fadeIn", FADE_INS, base.fadeIn),
                fadeOut = number("fadeOut", FADE_OUTS, base.fadeOut),
                toastSeconds = number("toastSeconds", TOAST_SECONDS, base.toastSeconds),
                corner = Corner.entries.find { it.name == values.getProperty("corner") } ?: base.corner,
                scale = number("scale", SCALES, base.scale),
                width = number("width", WIDTHS, base.width),
                lines = number("lines", LINES, base.lines),
                seconds = number("seconds", SECONDS, base.seconds),
                background = number("background", BACKGROUNDS, base.background),
            )
        }

        fun <T> next(values: List<T>, current: T): T = values[(values.indexOf(current) + 1) % values.size]
    }
}
