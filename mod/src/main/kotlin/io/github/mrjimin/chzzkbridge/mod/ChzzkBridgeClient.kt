package io.github.mrjimin.chzzkbridge.mod

import com.mojang.blaze3d.platform.InputConstants
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.Protocol
import net.fabricmc.api.ClientModInitializer
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback
import net.fabricmc.fabric.api.client.command.v2.ClientCommands
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.client.KeyMapping
import net.minecraft.client.Minecraft
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.resources.Identifier
import org.lwjgl.sdl.SDLScancode
import java.net.URI
import java.nio.file.Files

object ChzzkBridgeClient : ClientModInitializer {
    private const val AUTHORIZE_PREFIX = "https://chzzk.naver.com/account-interlock?"
    private const val MAX_HELLO = 10
    private var callback: CallbackServer? = null
    private val history by lazy {
        HistoryFile(FabricLoader.getInstance().configDir.resolve("chzzkbridge").resolve("history.tsv"))
    }

    private val hudFile by lazy {
        FabricLoader.getInstance().configDir.resolve("chzzkbridge").resolve("hud.properties")
    }
    private val hud get() = loaded ?: HudSettings.load(hudFile).also { loaded = it }
    private var loaded: HudSettings? = null
    private var serverHasQuiz = false
    /** 제보를 위해 서버 답을 기다리기 시작한 시각 */
    private var reportSince = 0L
    private var serverSeen = false
    private var helloCount = 0
    private var helloAt = 0L
    private val feed = HudFeed()

    override fun onInitializeClient() {
        registerHud()
        registerReport()

        PayloadTypeRegistry.clientboundPlay().register(BridgePayload.TYPE, BridgePayload.CODEC)
        PayloadTypeRegistry.serverboundPlay().register(BridgePayload.TYPE, BridgePayload.CODEC)

        ClientPlayConnectionEvents.JOIN.register { _, _, _ ->
            serverSeen = false
            helloCount = 0
            hello()
        }
        // 접속 직후 보낸 것이 유실될 수 있어 서버가 답할 때까지 다시 보냄
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            val waiting = !serverSeen && helloCount in 1 until MAX_HELLO
            if (client.player != null && waiting && System.currentTimeMillis() - helloAt >= 2_000) hello()
        }
        ClientPlayConnectionEvents.DISCONNECT.register { _, _ ->
            closeCallback()
            feed.clear()
            serverHasQuiz = false
            serverSeen = false
            helloCount = 0
            reportSince = 0L
        }
        ClientPlayNetworking.registerGlobalReceiver(BridgePayload.TYPE) { payload, context ->
            when (val message = Message.decode(payload.data)) {
                is Message.OpenLogin -> openLogin(message, context.player())
                is Message.History -> runCatching { history.add(message) }.onFailure { ModLog.add("history", it) }
                is Message.Feed -> feed.add(message, System.currentTimeMillis())
                Message.OpenSettings -> openSettings()
                is Message.ServerInfo -> {
                    serverHasQuiz = message.quiz
                    serverSeen = true
                }
                is Message.Goal -> feed.update(message)
                is Message.Report -> if (reportSince != 0L) finishReport(message.text)
                else -> Unit
            }
        }
    }

    private fun registerHud() {
        val category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(Protocol.NAMESPACE, "main"))
        val settingsKey = key("settings", SDLScancode.SDL_SCANCODE_H, category)
        val toggleKey = key("toggle", SDLScancode.SDL_SCANCODE_J, category)
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            val player = client.player ?: return@register
            if (settingsKey.consumeClick()) openSettings()
            if (toggleKey.consumeClick()) {
                apply(hud.copy(enabled = !hud.enabled))
                val state = if (hud.enabled) "chzzkbridge.hud.on" else "chzzkbridge.hud.off"
                player.sendSystemMessage(prefixed(Component.translatable(state)))
            }
        }
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(Protocol.NAMESPACE, "feed")) { graphics, _ ->
            // 설정 화면은 자체 미리보기를 그림
            if (!hud.enabled || Minecraft.getInstance().gui.screen() is HudScreen) return@addLast
            val now = System.currentTimeMillis()
            HudRenderer.draw(graphics, feed.visible(now, hud), feed.goal, hud)
            val toast = feed.toast(now, hud)
            if (toast != null && hud.toast) HudRenderer.drawToast(graphics, toast)
        }
    }

    /** `/치지직제보`: 서버와 모드 상태를 모아 관리자에게 보낼 글을 만듦 */
    private fun registerReport() {
        ClientCommandRegistrationCallback.EVENT.register { dispatcher, _ ->
            for (name in listOf("치지직제보", "chzzkreport")) {
                dispatcher.register(
                    ClientCommands.literal(name).executes {
                        if (serverSeen) {
                            reportSince = System.currentTimeMillis()
                            send(Message.ReportRequest)
                        } else {
                            finishReport(null)
                        }
                        1
                    },
                )
            }
        }
        ClientTickEvents.END_CLIENT_TICK.register { _ ->
            if (reportSince != 0L && System.currentTimeMillis() - reportSince > 3_000) finishReport(null)
        }
    }

    private fun finishReport(server: String?) {
        reportSince = 0L
        val player = Minecraft.getInstance().player ?: return
        fun version(id: String) =
            FabricLoader.getInstance().getModContainer(id).map { it.metadata.version.friendlyString }.orElse("-")
        val report = buildString {
            appendLine("[ChzzkBridge report] ${java.time.LocalDateTime.now().withNano(0)}")
            appendLine("player=${player.name.string}")
            appendLine("mod=${version("chzzkbridge")} minecraft=${version("minecraft")} fabric=${version("fabric-api")}")
            appendLine("java=${System.getProperty("java.version")} os=${System.getProperty("os.name")}")
            appendLine("hud=$hud")
            appendLine("--- server")
            appendLine(server ?: "no answer")
            appendLine("--- mod errors")
            ModLog.recent().ifEmpty { listOf("none") }.forEach(::appendLine)
        }
        val file = FabricLoader.getInstance().configDir.resolve("chzzkbridge").resolve("report.txt")
        runCatching {
            Files.createDirectories(file.parent)
            Files.writeString(file, report)
        }.onFailure { ModLog.add("report", it) }
        val copy = Component.translatable("chzzkbridge.report.copy").withStyle {
            it.withClickEvent(ClickEvent.CopyToClipboard(report))
        }
        player.sendSystemMessage(prefixed(copy))
        player.sendSystemMessage(prefixed(Component.translatable("chzzkbridge.report.file")))
    }

    private fun key(name: String, code: Int, category: KeyMapping.Category) = KeyMappingHelper.registerKeyMapping(
        KeyMapping("key.chzzkbridge.$name", InputConstants.Type.KEYBOARD, code, category),
    )

    fun settingsScreen(parent: Screen?): Screen = HudScreen(parent, hud, serverHasQuiz, ::apply)

    private fun openSettings() = Minecraft.getInstance().gui.setScreen(settingsScreen(null))

    private fun apply(changed: HudSettings) {
        loaded = changed
        val _ = runCatching { changed.save(hudFile) }
        // 타이틀 화면에서 바꾼 값은 접속할 때 보냄
        if (Minecraft.getInstance().player != null) sendPrefs()
    }

    private fun sendPrefs() = send(Message.ClientPrefs(hud.chatInHud, hud.quizInHud))

    private fun prefixed(text: Component) = Component.translatable("chzzkbridge.prefix").append(text)

    private fun hello() {
        helloCount++
        helloAt = System.currentTimeMillis()
        send(Message.Hello(Protocol.VERSION))
        sendPrefs()
    }

    private fun openLogin(message: Message.OpenLogin, player: LocalPlayer) {
        // 서버가 보낸 주소라도 치지직 로그인 페이지만 허용
        if (!message.url.startsWith(AUTHORIZE_PREFIX)) return
        val client = Minecraft.getInstance()
        closeCallback()
        callback = runCatching {
            require(message.port in 1024..65535)
            CallbackServer(message.state, message.port, path = message.path) { code ->
                client.execute { send(Message.LoginCode(code, message.state)) }
            }.also { it.start() }
        }.onFailure { ModLog.add("callback", it) }.getOrNull()
        val link = Component.translatable("chzzkbridge.login.link").withStyle {
            it.withClickEvent(ClickEvent.OpenUrl(URI.create(message.url)))
        }
        player.sendSystemMessage(prefixed(link))
        // 포트를 못 열면 주소 붙여넣기로 로그인
        if (callback == null) {
            player.sendSystemMessage(prefixed(Component.translatable("chzzkbridge.login.port", message.port)))
        }
    }

    private fun send(message: Message) {
        ClientPlayNetworking.send(BridgePayload(message.encode()))
    }

    private fun closeCallback() {
        callback?.close()
        callback = null
    }
}
