package io.github.mrjimin.chzzkbridge.paper

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/** 처리한 이벤트 ID. 재시작 후에도 중복 지급 방지 */
class SeenEvents(private val file: Path, private val limit: Int = 5_000) {
    private val ids = LinkedHashSet<String>()

    init {
        if (Files.exists(file)) {
            ids.addAll(Files.readAllLines(file).takeLast(limit))
            Files.write(file, ids)
        }
    }

    /** 처음 보는 ID면 기록하고 true */
    fun add(id: String): Boolean {
        if (id in ids) return false
        Files.createDirectories(file.parent)
        Files.writeString(file, "$id\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND)
        ids.add(id)
        if (ids.size > limit) ids.remove(ids.first())
        return true
    }
}
