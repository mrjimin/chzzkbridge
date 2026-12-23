import io.github.mrjimin.chzzkbridge.Action
import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.Placeholders
import io.github.mrjimin.chzzkbridge.core.reward.RewardParser
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RewardsTest {
    private fun step(command: String) = mapOf("steps" to listOf(mapOf("type" to "command", "command" to command)))

    private fun reward(match: String, amount: Int, mode: String, vararg actions: Any) =
        mapOf("match" to match, "amount" to amount, "mode" to mode, "actions" to actions.toList())

    private fun donation(amount: Int, force: String = "") =
        Message.Deliver("id", EventKind.DONATION, "d", amount, 0, "", "", force = force)

    private val warnings = mutableListOf<String>()

    private fun parse(donation: Map<String, Any>) = RewardParser.parse(
        mapOf(
            "actions" to mapOf("a" to step("a"), "b" to step("/b")),
            "rewards" to mapOf("donation" to donation),
        ),
        warnings::add,
    )

    private fun commands(vararg names: String): List<Action> = names.map { Action.Command(it) }

    @Test
    fun staticWinsOverTheHighestDynamic() {
        val rewards = parse(
            mapOf(
                "low" to reward("dynamic", 1000, "all", "a"),
                "high" to reward("dynamic", 5000, "all", "a", "b"),
                "exact" to reward("static", 7000, "all", "b"),
            ),
        )
        assertEquals(emptyList(), rewards.resolve(donation(999)))
        assertEquals(commands("a"), rewards.resolve(donation(4999)))
        assertEquals(commands("a", "b"), rewards.resolve(donation(6000)))
        assertEquals(commands("b"), rewards.resolve(donation(7000)))
        assertEquals(commands("a", "b"), rewards.resolve(donation(7001)))
    }

    @Test
    fun weightedAndEqualPickOne() {
        val rewards = parse(
            mapOf(
                "w" to reward("static", 1, "weighted", mapOf("id" to "a", "weight" to 9), mapOf("id" to "b", "weight" to 1)),
                "e" to reward("static", 2, "equal", "a", "b"),
            ),
        )
        val random = Random(1)
        fun share(amount: Int) = (1..10_000).count { rewards.resolve(donation(amount), random) == commands("a") } / 10_000.0
        assertTrue(share(1) in 0.87..0.93)
        assertTrue(share(2) in 0.47..0.53)
        assertEquals(listOf("a" to 0.9, "b" to 0.1), rewards.chances(rewards.reward("w")!!))
    }

    @Test
    fun testsCanForceAnActionOrReward() {
        val rewards = parse(mapOf("x" to reward("static", 1, "all", "b")))
        assertEquals(commands("a"), rewards.resolve(donation(0, "action:a")))
        assertEquals(commands("b"), rewards.resolve(donation(0, "reward:x")))
    }

    @Test
    fun reportsInvalidEntries() {
        val rewards = parse(
            mapOf(
                "unknown" to reward("static", 1, "all", "zzz"),
                "weight" to reward("static", 2, "weighted", mapOf("id" to "a", "weight" to 0)),
                "mode" to reward("static", 3, "nope", "a"),
                "first" to reward("static", 4, "all", "a"),
                "same" to reward("static", 4, "all", "b"),
            ),
        )
        assertEquals(listOf("first"), rewards.rewardIds)
        assertEquals(6, warnings.size)
    }

    @Test
    fun donorNameCannotInjectArguments() {
        assertEquals("_a__player_", Placeholders.sanitize("@a {player}"))
        assertEquals("say {player} p", Placeholders.fill("say {donor} {player}", mapOf("donor" to "{player}", "player" to "p")))
    }
}
