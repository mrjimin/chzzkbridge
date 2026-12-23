package io.github.mrjimin.chzzkbridge.mod

import io.github.mrjimin.chzzkbridge.Message
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.time.Instant

/** 받은 기록을 ID 중복 없이 TSV로 저장 */
class HistoryFile(private val path: Path) {
    private val ids: MutableSet<String> =
        if (Files.exists(path)) Files.readAllLines(path).mapTo(HashSet()) { it.substringBefore('\t') }
        else HashSet()

    fun add(event: Message.History) {
        if (event.id in ids) return
        val time = event.id.substringBefore('-').toLongOrNull() ?: return
        val line = listOf(
            event.id,
            Instant.ofEpochMilli(time),
            event.kind,
            cell(event.donor),
            event.amount,
            event.months,
            cell(event.text),
            cell(event.donorId),
        ).joinToString("\t")
        Files.createDirectories(path.parent)
        Files.writeString(path, "$line\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND)
        ids.add(event.id)
    }

    /** 표 프로그램에서 수식으로 실행되지 않게 함 */
    private fun cell(text: String): String {
        val flat = text.map { if (it.isISOControl()) ' ' else it }.joinToString("")
        return if (flat.firstOrNull() in setOf('=', '+', '-', '@')) "'$flat" else flat
    }
}
