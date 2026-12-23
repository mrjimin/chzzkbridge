package io.github.mrjimin.chzzkbridge.mod

import io.github.mrjimin.chzzkbridge.FeedKind
import io.github.mrjimin.chzzkbridge.Message
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.network.chat.Component

/** 채팅, 후원 목록과 발전 과제 모양 알림을 그림 */
object HudRenderer {
    private const val MARGIN = 4
    private const val PADDING = 3
    private const val WHITE = -1

    /** 이보다 옅은 글자는 그리지 않음 */
    private const val MIN_ALPHA = 8

    private const val GOLD = 0xFFFFAA00.toInt()
    private const val GREEN = 0xFF55FF55.toInt()
    private const val YELLOW = 0xFFFFFF55.toInt()
    private const val ACCENT = 0xFF00FFA3.toInt()
    private const val GOAL_HEIGHT = 14

    fun draw(graphics: GuiGraphicsExtractor, items: List<Visible>, goal: Message.Goal?, settings: HudSettings) {
        val font = Minecraft.getInstance().font
        val lineHeight = font.lineHeight + 1
        val wrapped: List<Pair<List<Piece>, Float>> = items.takeLast(settings.lines)
            .flatMap { visible ->
                HudLayout.wrap(pieces(visible.item), settings.width, lineHeight, font::width)
                    .map { it to visible.alpha }
            }
            .takeLast(settings.lines)
        if (wrapped.isEmpty() && goal == null) return
        val width = settings.width + PADDING * 2
        val goalHeight = if (goal == null) 0 else GOAL_HEIGHT + PADDING
        val height = goalHeight + wrapped.size * lineHeight + PADDING * 2
        val scale = settings.scale / 100f

        val right = settings.corner == Corner.TOP_RIGHT || settings.corner == Corner.BOTTOM_RIGHT
        val bottom = settings.corner == Corner.BOTTOM_LEFT || settings.corner == Corner.BOTTOM_RIGHT
        val x = if (right) graphics.guiWidth() - width * scale - MARGIN else MARGIN.toFloat()
        // 아래쪽은 핫바와 채팅 입력줄을 피함
        val y = if (bottom) graphics.guiHeight() - height * scale - 48 else MARGIN.toFloat()

        graphics.pose().pushMatrix()
        graphics.pose().translate(x, y)
        graphics.pose().scale(scale)
        if (goal != null) drawGoal(graphics, goal, settings, width)
        wrapped.forEachIndexed { index, [line, alpha] ->
            val top = goalHeight + PADDING + index * lineHeight
            val background = (settings.background * 255 / 100 * alpha).toInt()
            if (background > 0) graphics.fill(0, top - 1, width, top + lineHeight - 1, background shl 24)
            drawLine(graphics, line, top, alpha, lineHeight)
        }
        graphics.pose().popMatrix()
    }

    private fun drawGoal(graphics: GuiGraphicsExtractor, goal: Message.Goal, settings: HudSettings, width: Int) {
        val font = Minecraft.getInstance().font
        val filled = (goal.current.toLong() * (width - PADDING * 2) / goal.target).toInt()
        val percent = goal.current.toLong() * 100 / goal.target
        val label = "${goal.title}  ${goal.current}/${goal.target} ($percent%)"
        graphics.fill(0, 0, width, GOAL_HEIGHT + PADDING, (settings.background * 255 / 100) shl 24)
        graphics.text(font, font.plainSubstrByWidth(label, width - PADDING * 2), PADDING, PADDING, WHITE)
        graphics.fill(PADDING, GOAL_HEIGHT, width - PADDING, GOAL_HEIGHT + 2, 0x80FFFFFF.toInt())
        graphics.fill(PADDING, GOAL_HEIGHT, PADDING + filled, GOAL_HEIGHT + 2, ACCENT)
    }

    private fun drawLine(graphics: GuiGraphicsExtractor, line: List<Piece>, top: Int, alpha: Float, size: Int) {
        if ((alpha * 255).toInt() < MIN_ALPHA) return
        val font = Minecraft.getInstance().font
        var x = PADDING
        for (piece in line) {
            if (piece.emoji == null) {
                graphics.text(font, piece.text, x, top, color(piece.color, alpha))
                x += font.width(piece.text)
            } else {
                // 이미지는 투명도를 바꾸지 않고, 거의 사라지면 그리지 않음
                val emoji = EmojiTextures.get(piece.emoji)
                if (emoji != null && alpha >= 0.5f) drawEmoji(graphics, emoji, x, top - 1, size)
                x += size
            }
        }
    }

    private fun drawEmoji(graphics: GuiGraphicsExtractor, emoji: Emoji, x: Int, y: Int, size: Int) {
        val scale = size.toFloat() / maxOf(emoji.width, emoji.height)
        graphics.pose().pushMatrix()
        graphics.pose().translate(x.toFloat(), y.toFloat())
        graphics.pose().scale(scale)
        graphics.blit(
            RenderPipelines.GUI_TEXTURED, emoji.texture, 0, 0, 0f, 0f,
            emoji.width, emoji.height, emoji.width, emoji.height,
        )
        graphics.pose().popMatrix()
    }

    fun drawToast(graphics: GuiGraphicsExtractor, toast: VisibleAlert) {
        if ((toast.alpha * 255).toInt() < MIN_ALPHA) return
        val font = Minecraft.getInstance().font
        val alert = toast.alert
        val width = 180
        val x = (graphics.guiWidth() - width) / 2
        val y = MARGIN
        val title = Component.translatable("chzzkbridge.toast.${alert.type.name.lowercase()}")
        val detail = when (alert.type) {
            AlertType.DONATION -> "${name(alert.name)} ${value(FeedKind.DONATION, alert.value)}"
            AlertType.SUBSCRIPTION -> "${name(alert.name)} ${value(FeedKind.SUBSCRIPTION, alert.value)}"
            AlertType.MISSION_NEW, AlertType.MISSION_DONE ->
                "${alert.name} (${value(FeedKind.DONATION, alert.value)})"
        }
        graphics.fill(x, y, x + width, y + 30, color(0xFF101010.toInt(), toast.alpha))
        graphics.fill(x, y, x + 3, y + 30, color(ACCENT, toast.alpha))
        graphics.text(font, title, x + 10, y + 5, color(YELLOW, toast.alpha))
        graphics.text(font, font.plainSubstrByWidth(detail, width - 16), x + 10, y + 17, color(WHITE, toast.alpha))
    }

    private fun color(argb: Int, alpha: Float) =
        (argb and 0xFFFFFF) or (((argb ushr 24) * alpha).toInt() shl 24)

    private fun name(name: String) = name.ifEmpty { Component.translatable("chzzkbridge.anonymous").string }

    private fun value(kind: FeedKind, value: Int) = Component.translatable(
        if (kind == FeedKind.SUBSCRIPTION) "chzzkbridge.value.subscription" else "chzzkbridge.value.donation",
        value,
    ).string

    private fun pieces(item: Message.Feed): List<Piece> = when (item.kind) {
        FeedKind.CHAT -> listOf(Piece("${name(item.name)}: ", GREEN)) + HudLayout.pieces(item.text, WHITE, item.emojis)
        FeedKind.QUIZ -> listOf(Piece(item.text, YELLOW))
        FeedKind.DONATION, FeedKind.SUBSCRIPTION -> listOf(
            Piece("★ ${name(item.name)} ${value(item.kind, item.value)} ", GOLD),
            Piece(item.text, WHITE),
        )
    }
}
