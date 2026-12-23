package io.github.mrjimin.chzzkbridge.core.storage

import java.nio.file.Files
import java.nio.file.Path
import java.util.*

data class Goal(val title: String, val current: Int, val target: Int) {
    val isDone get() = current >= target
}

/** 스트리머마다 하나의 후원 목표. 달성하면 지움 */
class Goals(directory: Path) {
    private val file = directory.resolve("goals.tsv")
    private val goals = HashMap<UUID, Goal>()

    init {
        if (Files.exists(file)) {
            Files.readAllLines(file).forEach { line ->
                val _ = runCatching {
                    val [player, current, target, title] = line.split('\t', limit = 4)
                    goals[UUID.fromString(player)] = Goal(title, current.toInt(), target.toInt())
                }
            }
        }
    }

    @Synchronized
    fun get(player: UUID) = goals[player]

    @Synchronized
    fun start(player: UUID, target: Int, title: String): Goal {
        val goal = Goal(title.filterNot { it.isISOControl() }.take(MAX_TITLE), 0, target)
        goals[player] = goal
        save()
        return goal
    }

    @Synchronized
    fun cancel(player: UUID): Boolean = (goals.remove(player) != null).also { if (it) save() }

    /** 후원을 더한 목표. 목표가 없으면 null */
    @Synchronized
    fun add(player: UUID, amount: Int): Goal? {
        val goal = goals[player] ?: return null
        val updated = goal.copy(current = (goal.current.toLong() + amount).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        if (updated.isDone) goals.remove(player) else goals[player] = updated
        save()
        return updated
    }

    private fun save() {
        val lines = goals.entries.joinToString("") { (player, goal) ->
            "$player\t${goal.current}\t${goal.target}\t${goal.title}\n"
        }
        writeAtomically(file, lines.toByteArray())
    }

    private companion object {
        const val MAX_TITLE = 30
    }
}
