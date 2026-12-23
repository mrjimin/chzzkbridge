package io.github.mrjimin.chzzkbridge.core.storage

import java.nio.file.Files
import java.nio.file.Path
import java.util.*
import java.util.concurrent.ConcurrentHashMap

/** 채팅 표시를 끈 플레이어 목록 */
class ChatPreferences(directory: Path) {
    private val file = directory.resolve("chat-off")
    private val hidden = ConcurrentHashMap.newKeySet<UUID>().apply {
        if (Files.exists(file)) {
            Files.readAllLines(file).forEach { line -> val _ = runCatching { add(UUID.fromString(line)) } }
        }
    }

    fun isShown(player: UUID) = player !in hidden

    @Synchronized
    fun set(player: UUID, shown: Boolean) {
        if (shown) hidden.remove(player) else hidden.add(player)
        writeAtomically(file, hidden.joinToString("\n").toByteArray())
    }
}
