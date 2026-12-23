package io.github.mrjimin.chzzkbridge.core.command

enum class UserAction(vararg val words: String) {
    LOGIN("로그인", "login"),
    STATUS("상태", "status"),
    CHAT("채팅", "chat"),
    HISTORY("기록", "history"),
    QUIZ("퀴즈", "quiz"),
    GOAL("미션", "goal"),
    LOGOUT("로그아웃", "logout"),
    CODE("코드", "code"),
    HUD("화면", "hud"),
    HELP("도움말", "help"),
}

enum class AdminAction(vararg val words: String) {
    TEST("테스트", "test"),
    LIST("목록", "list"),
    HISTORY("기록", "history"),
    REGIVE("재지급", "regive"),
    CHANCE("확률", "chance"),
    QUIZ("퀴즈", "quiz"),
    PAUSE("일시정지", "pause"),
    RESUME("재개", "resume"),
    RELOAD("리로드", "reload"),
    UNLINK("해제", "unlink"),
}

enum class TestType(vararg val words: String) {
    DONATION("후원", "donation"),
    VIDEO("영상", "video"),
    SUBSCRIPTION("구독", "sub"),
    CHAT("채팅", "chat"),
    REWARD("보상", "reward"),
    ACTION("액션", "action"),
}

enum class QuizAction(vararg val words: String) {
    START("시작", "start"),
    STOP("중지", "stop"),
}

/** 자동완성에 쓰는 현재 값 */
data class SuggestContext(
    val players: List<String> = emptyList(),
    val channels: List<String> = emptyList(),
    val actionIds: List<String> = emptyList(),
    val rewardIds: List<String> = emptyList(),
    val amounts: List<Int> = emptyList(),
    val quizIds: List<String> = emptyList(),
    val quiz: Boolean = false,
)

object Commands {
    const val USER = "chzzk"
    val USER_ALIASES = arrayOf("치지직")
    const val ADMIN = "chzzkadmin"
    val ADMIN_ALIASES = arrayOf("chzzk관리", "치지직관리")

    fun user(word: String?) = UserAction.entries.find { action -> action.words.any { it.equals(word, true) } }

    fun admin(word: String?) = AdminAction.entries.find { action -> action.words.any { it.equals(word, true) } }

    fun quiz(word: String?) = QuizAction.entries.find { action -> action.words.any { it.equals(word, true) } }

    fun testType(word: String?) = TestType.entries.find { type -> type.words.any { it.equals(word, true) } }

    /** 도움말은 영어 별칭을 빼고 한글만 추천 */
    fun suggestUser(args: List<String>, quizIds: List<String> = emptyList(), quiz: Boolean = false): List<String> {
        val actions = UserAction.entries.filter { quiz || it != UserAction.QUIZ }
        val words = when {
            args.size <= 1 -> actions.map { it.words[0] }
            args.size == 2 && user(args[0]) == UserAction.HISTORY -> COUNTS
            args.size == 2 && user(args[0]) == UserAction.CHAT -> listOf(ON, OFF)
            args.size == 2 && user(args[0]) == UserAction.GOAL -> listOf("10000", "50000", "취소")
            !quiz || user(args[0]) != UserAction.QUIZ -> emptyList()
            args.size == 2 -> listOf("시작", "중지")
            args.size == 3 && quiz(args[1]) == QuizAction.START -> quizIds + RANDOM
            else -> emptyList()
        }
        return suggest(args, words)
    }

    fun suggestAdmin(args: List<String>, context: SuggestContext): List<String> {
        val actions = AdminAction.entries.filter { context.quiz || it != AdminAction.QUIZ }
        if (args.size <= 1) return suggest(args, actions.map { it.words[0] })
        val streamers = context.players + context.channels
        val words = when (admin(args[0]).takeIf { it in actions }) {
            AdminAction.TEST -> when (args.size) {
                2 -> listOf(SELF) + streamers
                3 -> TestType.entries.map { it.words[0] }
                4 -> when (testType(args[2])) {
                    TestType.DONATION, TestType.VIDEO -> (context.amounts + 1000).map { it.toString() }
                    TestType.SUBSCRIPTION -> MONTHS
                    TestType.CHAT -> listOf("안녕하세요")
                    TestType.REWARD -> context.rewardIds
                    TestType.ACTION -> context.actionIds
                    null -> emptyList()
                }
                else -> emptyList()
            }
            AdminAction.QUIZ -> when {
                args.size == 2 -> listOf("시작", "중지")
                args.size == 3 -> streamers
                args.size == 4 && quiz(args[1]) == QuizAction.START -> context.quizIds + RANDOM
                else -> emptyList()
            }
            AdminAction.HISTORY -> if (args.size == 2) streamers else if (args.size == 3) COUNTS else emptyList()
            AdminAction.REGIVE ->
                if (args.size == 2) streamers else if (args.size == 3) REGIVE_NUMBERS else emptyList()
            AdminAction.CHANCE ->
                if (args.size == 2) context.rewardIds else if (args.size == 3) streamers else emptyList()
            AdminAction.UNLINK -> if (args.size == 2) context.channels else emptyList()
            else -> emptyList()
        }
        return suggest(args, words)
    }

    /** 잘못 친 낱말과 가장 가까운 명령어. 비슷한 것이 없으면 null */
    fun closest(word: String, candidates: List<String>): String? {
        val typed = word.lowercase()
        if (typed.isEmpty()) return null
        candidates.firstOrNull { it.startsWith(typed) || typed.startsWith(it) }?.let { return it }
        val allowed = if (typed.length >= 5) 2 else 1
        return candidates.map { it to distance(typed, it) }.filter { it.second <= allowed }.minByOrNull { it.second }?.first
    }

    private fun distance(a: String, b: String): Int {
        var row = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val next = IntArray(b.length + 1).also { it[0] = i }
            for (j in 1..b.length) {
                val swap = row[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1
                next[j] = minOf(swap, row[j] + 1, next[j - 1] + 1)
            }
            row = next
        }
        return row[b.length]
    }

    private fun suggest(args: List<String>, words: List<String>): List<String> =
        words.distinct().filter { it.startsWith(args.lastOrNull().orEmpty(), true) }

    const val RANDOM = "랜덤"
    const val SELF = "나"
    const val ON = "켜기"
    const val OFF = "끄기"
    private val COUNTS = listOf("10", "20", "50")
    private val REGIVE_NUMBERS = listOf("1", "2", "3")
    private val MONTHS = listOf("1", "3", "6", "12")
}
