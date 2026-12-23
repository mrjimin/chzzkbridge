package io.github.mrjimin.chzzkbridge.core

import io.github.mrjimin.chzzkbridge.core.storage.writeAtomically
import java.nio.file.Files
import java.nio.file.Path

/** 재시작해도 유지되는 전체 보상 일시정지 */
class PauseSwitch(directory: Path) {
    private val file = directory.resolve("paused")

    @Volatile
    var isPaused = Files.exists(file)
        private set

    @Synchronized
    fun set(paused: Boolean) {
        if (paused) writeAtomically(file, ByteArray(0)) else Files.deleteIfExists(file)
        isPaused = paused
    }
}
