package io.github.mrjimin.chzzkbridge.core.storage

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.SecureRandom
import java.util.*
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class StoredLink(
    val channelId: String,
    val channelName: String,
    val accessToken: String,
    val refreshToken: String,
) {
    override fun toString() = "StoredLink(channelId=$channelId)"
}

/** 플레이어별 토큰을 AES-GCM으로 암호화해 저장 */
class TokenVault(private val directory: Path) {
    private val random = SecureRandom()
    private val key = loadKey()

    @Synchronized
    fun save(player: UUID, link: StoredLink) {
        val plain = ByteArrayOutputStream()
        DataOutputStream(plain).use {
            it.writeUTF(link.channelId)
            it.writeUTF(link.channelName)
            it.writeUTF(link.accessToken)
            it.writeUTF(link.refreshToken)
        }
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        writeAtomically(file(player), iv + cipher(Cipher.ENCRYPT_MODE, iv, player).doFinal(plain.toByteArray()))
    }

    /** 파일이 없으면 null, 손상됐거나 키가 다르면 예외 */
    @Synchronized
    fun load(player: UUID): StoredLink? {
        val path = file(player)
        if (!Files.exists(path)) return null
        val data = Files.readAllBytes(path)
        val iv = data.copyOfRange(0, IV_BYTES)
        val plain = cipher(Cipher.DECRYPT_MODE, iv, player).doFinal(data, IV_BYTES, data.size - IV_BYTES)
        val input = DataInputStream(ByteArrayInputStream(plain))
        return StoredLink(input.readUTF(), input.readUTF(), input.readUTF(), input.readUTF())
    }

    @Synchronized
    fun delete(player: UUID) {
        Files.deleteIfExists(file(player))
    }

    fun players(): List<UUID> {
        val tokens = directory.resolve("tokens")
        if (!Files.isDirectory(tokens)) return emptyList()
        return Files.list(tokens).use { paths ->
            paths.map { it.fileName.toString() }
                .filter { it.endsWith(SUFFIX) }
                .map { runCatching { UUID.fromString(it.removeSuffix(SUFFIX)) }.getOrNull() }
                .toList()
                .filterNotNull()
        }
    }

    private fun file(player: UUID) = directory.resolve("tokens").resolve("$player$SUFFIX")

    private fun cipher(mode: Int, iv: ByteArray, player: UUID): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(TAG_BITS, iv))
            updateAAD(player.toString().toByteArray())
        }

    /** 편집기로 열 수 있게 16진수 글자로 저장 */
    private fun loadKey(): SecretKeySpec {
        val path = directory.resolve("secret.key")
        if (!Files.exists(path)) write(path, ByteArray(KEY_BYTES).also(random::nextBytes))
        val data = Files.readAllBytes(path)
        // 이전 버전의 바이너리 키는 같은 키를 글자로 바꿔 저장해 로그인을 유지
        if (data.size == KEY_BYTES) {
            write(path, data)
            return SecretKeySpec(data, "AES")
        }
        val bytes = runCatching { HexFormat.of().parseHex(String(data).trim()) }.getOrNull()
        check(bytes?.size == KEY_BYTES) { "Invalid secret.key" }
        return SecretKeySpec(bytes, "AES")
    }

    private fun write(path: Path, key: ByteArray) =
        writeAtomically(path, HexFormat.of().formatHex(key).toByteArray())

    private companion object {
        const val SUFFIX = ".bin"
        const val KEY_BYTES = 32
        const val IV_BYTES = 12
        const val TAG_BITS = 128
    }
}
