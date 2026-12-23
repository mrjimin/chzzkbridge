import io.github.mrjimin.chzzkbridge.Action
import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.quiz.Quiz
import io.github.mrjimin.chzzkbridge.core.quiz.QuizRunner
import io.github.mrjimin.chzzkbridge.core.reward.RewardParser
import java.util.*
import kotlin.test.*

class QuizTest {
    private val streamer = UUID.randomUUID()
    private val quiz = Quiz("q", "?", listOf("New York"), 10, emptyList())

    @Test
    fun firstCorrectAnswerWins() {
        val runner = QuizRunner { 0L }
        assertTrue(runner.start(streamer, quiz))
        assertFalse(runner.start(streamer, quiz))
        assertNull(runner.answer(streamer, "newyork"))
        assertNull(runner.answer(streamer, "!정답 boston"))
        assertEquals("newyork", runner.answer(streamer, " !정답 newyork ")?.second)
        assertNull(runner.answer(streamer, "!정답 newyork"))
    }

    @Test
    fun expires() {
        var time = 0L
        val runner = QuizRunner { time }
        runner.start(streamer, quiz)
        time = 11_000
        assertNull(runner.answer(streamer, "!정답 newyork"))
        assertEquals(listOf(streamer to quiz), runner.expired())
        assertEquals(emptyList(), runner.expired())
    }

    @Test
    fun commonActionsRunBeforeTheReward() {
        fun step(command: String) = mapOf("steps" to listOf(mapOf("type" to "command", "command" to command)))
        val rewards = RewardParser.parse(
            mapOf(
                "actions" to mapOf("c" to step("c"), "v" to step("v"), "r" to step("r")),
                "common" to mapOf("donation" to listOf("c"), "video" to listOf("v"), "quiz" to listOf("c")),
                "rewards" to mapOf(
                    "donation" to mapOf("x" to mapOf("match" to "dynamic", "amount" to 1, "actions" to listOf("r"))),
                ),
            ),
        ) {}
        val donation = Message.Deliver("id", EventKind.DONATION, "d", 5, 0, "", "")
        assertEquals(listOf<Action>(Action.Command("c"), Action.Command("r")), rewards.resolve(donation))
        assertEquals(listOf<Action>(Action.Command("v"), Action.Command("r")), rewards.resolve(donation.copy(video = true)))
        val won = donation.copy(kind = EventKind.QUIZ, force = "quiz:r")
        assertEquals(listOf<Action>(Action.Command("c"), Action.Command("r")), rewards.resolve(won))
    }
}
