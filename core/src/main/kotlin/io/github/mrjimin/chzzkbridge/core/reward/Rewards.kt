package io.github.mrjimin.chzzkbridge.core.reward

import io.github.mrjimin.chzzkbridge.Action
import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import kotlin.random.Random

enum class Match(vararg val words: String) {
    /** amount 이상 */
    DYNAMIC("dynamic", "다이나믹"),

    /** amount와 일치 */
    STATIC("static", "정적"),
}

enum class Mode(vararg val words: String) {
    /** 목록 전부 */
    ALL("all", "정적"),

    /** 가중치에 따라 하나 */
    WEIGHTED("weighted", "랜덤"),

    /** 1/n 확률로 하나 */
    EQUAL("equal", "균등"),
}

data class Choice(val action: String, val weight: Double)

data class Reward(
    val id: String,
    val match: Match,
    val amount: Int,
    val mode: Mode,
    val choices: List<Choice>,
)

/** 조건과 무관하게 항상 실행하는 액션 id */
data class Common(
    val donation: List<String> = emptyList(),
    val video: List<String> = emptyList(),
    val subscription: List<String> = emptyList(),
    val quiz: List<String> = emptyList(),
)

class Rewards(
    private val actions: Map<String, List<Action>>,
    private val donation: List<Reward>,
    private val subscription: List<Reward>,
    private val common: Common = Common(),
) {
    val actionIds: List<String> get() = actions.keys.toList()
    val rewardIds: List<String> get() = (donation + subscription).map { it.id }
    val donationAmounts: List<Int> get() = donation.map { it.amount }.filter { it > 0 }.distinct().sorted()

    fun reward(id: String): Reward? = (donation + subscription).find { it.id == id }

    fun isSubscription(reward: Reward) = reward in subscription

    fun resolve(event: Message.Deliver, random: Random = Random.Default): List<Action> {
        val forced = event.force.substringAfter(':')
        val steps = when (event.force.substringBefore(':')) {
            "action" -> actions[forced].orEmpty()
            "reward" -> reward(forced)?.let { roll(it, random) }.orEmpty()
            "quiz" -> run(common.quiz + forced.split(','))
            else -> when (event.kind) {
                EventKind.DONATION -> {
                    val shared = if (event.video && common.video.isNotEmpty()) common.video else common.donation
                    run(shared) + select(donation, event.amount)?.let { roll(it, random) }.orEmpty()
                }
                EventKind.SUBSCRIPTION ->
                    run(common.subscription) + select(subscription, event.months)?.let { roll(it, random) }.orEmpty()
                EventKind.QUIZ -> run(common.quiz)
            }
        }
        return steps.take(MAX_STEPS)
    }

    private fun run(ids: List<String>): List<Action> = ids.flatMap { actions[it].orEmpty() }

    /** 액션 id별 실행 확률(0~1) */
    fun chances(reward: Reward): List<Pair<String, Double>> {
        val total = reward.choices.sumOf { it.weight }
        return reward.choices.map {
            it.action to when (reward.mode) {
                Mode.ALL -> 1.0
                Mode.WEIGHTED -> it.weight / total
                Mode.EQUAL -> 1.0 / reward.choices.size
            }
        }
    }

    /** 일치가 우선, 없으면 조건을 만족하는 가장 높은 이상 */
    private fun select(rewards: List<Reward>, value: Int): Reward? =
        rewards.find { it.match == Match.STATIC && it.amount == value }
            ?: rewards.filter { it.match == Match.DYNAMIC && it.amount <= value }.maxByOrNull { it.amount }

    private fun roll(reward: Reward, random: Random): List<Action> {
        if (reward.choices.isEmpty()) return emptyList()
        val picked = when (reward.mode) {
            Mode.ALL -> reward.choices
            Mode.EQUAL -> listOf(reward.choices.random(random))
            Mode.WEIGHTED -> {
                var point = random.nextDouble() * reward.choices.sumOf { it.weight }
                listOf(reward.choices.firstOrNull { point -= it.weight; point < 0 } ?: reward.choices.last())
            }
        }
        return run(picked.map { it.action })
    }

    private companion object {
        const val MAX_STEPS = 100
    }
}
