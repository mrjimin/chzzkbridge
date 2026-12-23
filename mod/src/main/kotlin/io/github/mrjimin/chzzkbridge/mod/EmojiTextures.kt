package io.github.mrjimin.chzzkbridge.mod

import com.mojang.blaze3d.platform.NativeImage
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.texture.DynamicTexture
import net.minecraft.resources.Identifier
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import javax.imageio.ImageIO

class Emoji(val texture: Identifier, val width: Int, val height: Int)

/** 치지직 이모티콘을 받아 텍스처로 보관. 움직이는 이모티콘은 첫 장면만 */
object EmojiTextures {
    private const val MAX_BYTES = 1_000_000
    private const val MAX_SIZE = 512
    private const val MAX_CACHED = 300
    private val http by lazy { HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build() }

    // 그리는 스레드에서만 접근
    private val loaded = HashMap<String, Emoji>()
    private val requested = HashSet<String>()
    private var count = 0

    /** 아직 받는 중이거나 실패했으면 null */
    fun get(url: String): Emoji? {
        loaded[url]?.let { return it }
        if (requested.size < MAX_CACHED && requested.add(url)) load(url)
        return null
    }

    private fun load(url: String) {
        // 서버가 보낸 주소라도 네이버 이미지 서버만 허용
        val uri = runCatching { URI.create(url) }.getOrNull() ?: return
        if (uri.scheme != "https" || uri.host?.endsWith(".pstatic.net") != true) return
        val request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(10)).build()
        http.sendAsync(request, HttpResponse.BodyHandlers.ofInputStream()).thenAccept { response ->
            val bytes = response.body().use { it.readNBytes(MAX_BYTES + 1) }
            if (response.statusCode() != 200 || bytes.size > MAX_BYTES) return@thenAccept
            val png = toPng(bytes) ?: return@thenAccept
            val client = Minecraft.getInstance()
            client.execute {
                runCatching {
                    val image = NativeImage.read(ByteArrayInputStream(png))
                    val id = Identifier.fromNamespaceAndPath("chzzkbridge", "emoji/${count++}")
                    client.textureManager.register(id, DynamicTexture({ id.toString() }, image))
                    loaded[url] = Emoji(id, image.width, image.height)
                }.onFailure { ModLog.add("emoji", it) }
            }
        }.exceptionally {
            ModLog.add("emoji", it)
            null
        }
    }

    /** GIF, JPG도 PNG로 바꿈. 너무 큰 그림은 읽지 않음 */
    private fun toPng(bytes: ByteArray): ByteArray? = runCatching {
        ImageIO.createImageInputStream(ByteArrayInputStream(bytes)).use { input ->
            val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return null
            reader.input = input
            if (reader.getWidth(0) > MAX_SIZE || reader.getHeight(0) > MAX_SIZE) return null
            val output = ByteArrayOutputStream()
            ImageIO.write(reader.read(0), "png", output)
            reader.dispose()
            output.toByteArray()
        }
    }.getOrNull()
}
