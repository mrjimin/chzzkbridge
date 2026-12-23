package io.github.mrjimin.chzzkbridge.mod

import io.github.mrjimin.chzzkbridge.FeedKind
import io.github.mrjimin.chzzkbridge.Message
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.components.Button
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen
import net.minecraft.network.chat.Component

/** HUD 설정 화면. 누를 때마다 다음 값으로 바뀌고 미리보기에 바로 반영 */
class HudScreen(
    private val parent: Screen?,
    initial: HudSettings,
    private val showQuiz: Boolean,
    private val onDone: (HudSettings) -> Unit,
) : Screen(Component.translatable("chzzkbridge.screen.title")) {
    private var settings = initial

    private class Option(val label: (HudSettings) -> Component, val change: (HudSettings) -> HudSettings)

    private val options = listOfNotNull(
        Option({ option("hud", onOff(it.enabled)) }) { it.copy(enabled = !it.enabled) },
        Option({ option("chat", place(it.chat)) }) { it.copy(chat = !it.chat) },
        Option({ option("donations", onOff(it.donations)) }) { it.copy(donations = !it.donations) },
        Option({ option("toast", onOff(it.toast)) }) { it.copy(toast = !it.toast) },
        Option({ option("quiz", place(it.quiz)) }) { it.copy(quiz = !it.quiz) }.takeIf { showQuiz },
        Option({ option("corner", text("corner.${it.corner.name.lowercase()}")) }) {
            it.copy(corner = HudSettings.next(Corner.entries, it.corner))
        },
        Option({ option("scale", "${it.scale}%") }) {
            it.copy(scale = HudSettings.next(HudSettings.SCALES, it.scale))
        },
        Option({ option("width", it.width) }) { it.copy(width = HudSettings.next(HudSettings.WIDTHS, it.width)) },
        Option({ option("lines", it.lines) }) { it.copy(lines = HudSettings.next(HudSettings.LINES, it.lines)) },
        Option({ option("seconds", if (it.seconds == 0) text("forever") else seconds(it.seconds * 1000)) }) {
            it.copy(seconds = HudSettings.next(HudSettings.SECONDS, it.seconds))
        },
        Option({ option("fade_in", seconds(it.fadeIn)) }) {
            it.copy(fadeIn = HudSettings.next(HudSettings.FADE_INS, it.fadeIn))
        },
        Option({ option("fade_out", seconds(it.fadeOut)) }) {
            it.copy(fadeOut = HudSettings.next(HudSettings.FADE_OUTS, it.fadeOut))
        },
        Option({ option("toast_seconds", seconds(it.toastSeconds * 1000)) }) {
            it.copy(toastSeconds = HudSettings.next(HudSettings.TOAST_SECONDS, it.toastSeconds))
        },
        Option({ option("background", "${it.background}%") }) {
            it.copy(background = HudSettings.next(HudSettings.BACKGROUNDS, it.background))
        },
    )

    override fun init() {
        val top = height / 2 - 88
        options.forEachIndexed { index, option ->
            addRenderableWidget(
                Button.builder(option.label(settings)) { button ->
                    settings = option.change(settings)
                    button.message = option.label(settings)
                }.pos(width / 2 - 155 + index % 2 * 160, top + index / 2 * 22).size(150, 20).build(),
            )
        }
        addRenderableWidget(
            Button.builder(text("done")) { onClose() }
                .pos(width / 2 + 5, top + (options.size + 1) / 2 * 22 + 6).size(150, 20).build(),
        )
        // 설정 화면과 HUD 켜기/끄기 키는 마인크래프트 조작 화면에서 바꿈
        addRenderableWidget(
            Button.builder(text("keys")) {
                val client = Minecraft.getInstance()
                client.gui.setScreen(KeyBindsScreen(this, client.options))
            }.pos(width / 2 - 155, top + (options.size + 1) / 2 * 22 + 6).size(150, 20).build(),
        )
    }

    override fun extractRenderState(graphics: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, delta: Float) {
        super.extractRenderState(graphics, mouseX, mouseY, delta)
        if (!settings.enabled) return
        val sample = sample().filter {
            when (it.item.kind) {
                FeedKind.CHAT -> settings.chat
                FeedKind.QUIZ -> false
                else -> settings.donations
            }
        }
        HudRenderer.draw(graphics, sample, null, settings)
    }

    override fun onClose() {
        onDone(settings)
        Minecraft.getInstance().gui.setScreen(parent)
    }

    override fun isPauseScreen() = false

    private fun sample() = listOf(
        Message.Feed(FeedKind.CHAT, "viewer", 0, text("sample.chat").string),
        Message.Feed(FeedKind.DONATION, "donor", 1000, text("sample.donation").string),
        Message.Feed(FeedKind.SUBSCRIPTION, "subscriber", 3, ""),
    ).map { Visible(it, 1f) }

    private companion object {
        fun text(key: String, vararg args: Any): Component = Component.translatable("chzzkbridge.$key", *args)

        fun option(key: String, value: Any) = text("option.$key", value)

        fun onOff(value: Boolean) = text(if (value) "on" else "off")

        fun place(inHud: Boolean) = text(if (inHud) "place.hud" else "place.chat")

        fun seconds(millis: Int) = text("seconds", if (millis % 1000 == 0) millis / 1000 else millis / 1000.0)
    }
}
