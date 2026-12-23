package io.github.mrjimin.chzzkbridge.core

import io.github.mrjimin.chzzkbridge.core.config.*
import io.github.mrjimin.chzzkbridge.core.quiz.Quiz
import io.github.mrjimin.chzzkbridge.core.reward.RewardBook
import org.slf4j.Logger
import java.nio.file.Path

/** 리로드로 바뀌는 값 전체. 한 번에 교체해 섞이지 않게 함 */
data class Content(
    /** null이면 읽기 실패. 고칠 때까지 지급하지 않고 보관 */
    val rewards: RewardBook?,
    val quizzes: Map<String, Quiz>,
    val messages: Messages,
    val disabledServers: Set<String>,
    val disabledWorlds: Set<String>,
)

class ContentStore(
    private val directory: Path,
    private val logger: Logger,
    config: BridgeConfig,
    private val queue: EventQueue,
) {
    @Volatile
    var current: Content = initial(config)
        private set

    val messages get() = current.messages

    /** 경고 목록을 반환. 읽지 못하면 예외를 던지고 이전 값을 유지 */
    fun reload(): List<String> {
        val config = loadConfig(directory)
        val messages = loadMessages(directory)
        val warnings = LinkedHashSet<String>()
        val rewards = loadRewards(directory) { warnings.add(it) }
        val quizzes = if (!config.settings.quizEnabled) emptyMap()
        else loadQuizzes(directory, rewards.base.actionIds) { warnings.add(it) }
        warnings.forEach(logger::warn)
        queue.policy = config.policy
        current = Content(rewards, quizzes, messages, config.disabledServers, config.disabledWorlds)
        return warnings.toList()
    }

    private fun initial(config: BridgeConfig): Content {
        queue.policy = config.policy
        val rewards = runCatching { loadRewards(directory, logger::warn) }
            .onFailure { logger.error("Failed to load rewards. Fix the file and reload.", it) }
            .getOrNull()
        val quizzes = runCatching {
            if (!config.settings.quizEnabled) emptyMap()
            else loadQuizzes(directory, rewards?.base?.actionIds.orEmpty(), logger::warn)
        }
            .onFailure { logger.error("Failed to load quizzes", it) }
            .getOrDefault(emptyMap())
        return Content(rewards, quizzes, loadMessages(directory), config.disabledServers, config.disabledWorlds)
    }
}
