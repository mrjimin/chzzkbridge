package io.github.mrjimin.chzzkbridge.core.storage

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

fun writeAtomically(target: Path, data: ByteArray) {
    Files.createDirectories(target.parent)
    val temp = Files.createTempFile(target.parent, "tmp", ".part")
    Files.write(temp, data)
    Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
}
