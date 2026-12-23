package io.github.mrjimin.chzzkbridge.mod

import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** 제보에 붙일 최근 모드 오류. 주소나 코드가 섞이지 않게 오류 종류만 남김 */
object ModLog {
    private const val MAX = 10
    private val entries = ArrayDeque<String>()

    @Synchronized
    fun add(where: String, error: Throwable) {
        val cause = error.cause ?: error
        entries.addLast("${LocalTime.now().truncatedTo(ChronoUnit.SECONDS)} $where ${cause.javaClass.simpleName}")
        if (entries.size > MAX) entries.removeFirst()
    }

    @Synchronized
    fun recent(): List<String> = entries.toList()
}
