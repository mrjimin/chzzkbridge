import io.github.mrjimin.chzzkbridge.core.command.AdminAction
import io.github.mrjimin.chzzkbridge.core.command.Commands
import io.github.mrjimin.chzzkbridge.core.command.SuggestContext
import io.github.mrjimin.chzzkbridge.core.command.UserAction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CommandsTest {
    @Test
    fun acceptsKoreanAndEnglish() {
        assertEquals(UserAction.LOGIN, Commands.user("로그인"))
        assertEquals(UserAction.LOGIN, Commands.user("LOGIN"))
        assertEquals(AdminAction.RELOAD, Commands.admin("리로드"))
        assertNull(Commands.user("test"))
        assertEquals(listOf("로그인", "로그아웃"), Commands.suggestUser(listOf("로")))
    }

    @Test
    fun suggestsEveryArgument() {
        val context = SuggestContext(
            players = listOf("steve"),
            channels = listOf("channel"),
            actionIds = listOf("bread"),
            rewardIds = listOf("roulette"),
            amounts = listOf(1000),
            quiz = true,
        )
        fun suggest(line: String) = Commands.suggestAdmin(line.split(' '), context)
        assertEquals(listOf("나", "steve", "channel"), suggest("테스트 "))
        assertEquals(listOf("후원", "영상", "구독", "채팅", "보상", "액션"), suggest("테스트 나 "))
        assertEquals(listOf("1000"), suggest("테스트 steve 후원 "))
        assertEquals(listOf("bread"), suggest("테스트 steve 액션 "))
        assertEquals(listOf("roulette"), suggest("테스트 steve 보상 "))
        assertEquals(listOf("steve", "channel"), suggest("퀴즈 시작 "))
        assertEquals(listOf("channel"), suggest("해제 ch"))
        assertEquals(listOf("roulette"), suggest("확률 "))
        assertEquals(listOf("켜기", "끄기"), Commands.suggestUser(listOf("채팅", "")))
        // 퀴즈가 없으면 명령어도 보이지 않음
        assertEquals(emptyList<String>(), Commands.suggestUser(listOf("퀴")))
        assertEquals(listOf("퀴즈"), Commands.suggestUser(listOf("퀴"), quiz = true))
        assertEquals(emptyList<String>(), Commands.suggestAdmin(listOf("퀴"), context.copy(quiz = false)))
        assertEquals(listOf("10", "20", "50"), Commands.suggestUser(listOf("기록", "")))
    }

    @Test
    fun findsTheClosestCommand() {
        val words = listOf("상태", "채팅", "로그인", "status")
        assertEquals("상태", Commands.closest("상테", words))
        assertEquals("로그인", Commands.closest("로그", words))
        assertEquals("status", Commands.closest("stauts", words))
        assertNull(Commands.closest("우주선", words))
    }
}
