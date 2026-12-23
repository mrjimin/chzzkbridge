package io.github.mrjimin.chzzkbridge.core.config

import io.github.mrjimin.chzzkbridge.core.quiz.Quiz
import io.github.mrjimin.chzzkbridge.core.reward.RewardBook
import io.github.mrjimin.chzzkbridge.core.reward.readRewardBook
import io.github.mrjimin.chzzkbridge.core.reward.ymlFiles
import io.github.mrjimin.chzzkbridge.core.storage.writeAtomically
import org.yaml.snakeyaml.LoaderOptions
import org.yaml.snakeyaml.Yaml
import org.yaml.snakeyaml.constructor.SafeConstructor
import java.nio.file.Files
import java.nio.file.Path

private fun readYaml(path: Path): Map<*, *> = Files.newBufferedReader(path).use {
    val options = LoaderOptions().apply { isAllowDuplicateKeys = false }
    Yaml(SafeConstructor(options)).load<Map<*, *>?>(it)
}.orEmpty()

/** jar에 든 기본 파일을 한 번만 복사 */
fun saveDefault(directory: Path, name: String): Path {
    val path = directory.resolve(name)
    if (!Files.exists(path)) {
        val resource = checkNotNull(BridgeConfig::class.java.getResourceAsStream("/$name")) { "Missing $name" }
        writeAtomically(path, resource.use { it.readBytes() })
    }
    return path
}

fun loadConfig(directory: Path, warn: (String) -> Unit = {}): BridgeConfig {
    val values = readYaml(saveDefault(directory, "config.yml"))
    BridgeConfig.unknownKeys(values).forEach { warn("Unknown key in config.yml: $it") }
    return BridgeConfig.from(values)
}

/** rewards 폴더가 없을 때만 예시 파일을 만듦 */
fun loadRewards(directory: Path, warn: (String) -> Unit): RewardBook {
    val folder = directory.resolve("rewards")
    if (!Files.exists(folder)) {
        listOf("actions", "common", "donation", "subscription").forEach { saveDefault(directory, "rewards/$it.yml") }
    }
    if (Files.exists(directory.resolve("rewards.yml"))) warn("rewards.yml is no longer read. Use the rewards folder.")
    val streamers = directory.resolve("streamers")
    Files.createDirectories(streamers)
    return readRewardBook(folder, streamers, ::readYaml, warn)
}

fun loadQuizzes(directory: Path, knownActions: Collection<String>, warn: (String) -> Unit): Map<String, Quiz> {
    val folder = directory.resolve("quizzes")
    if (!Files.exists(folder)) saveDefault(directory, "quizzes/example.yml")
    val entries = LinkedHashMap<String, Any?>()
    ymlFiles(folder).forEach { (name, path) ->
        val root = runCatching { readYaml(path) }.getOrElse { throw IllegalStateException("$name: ${it.message}", it) }
        (root["quizzes"] as? Map<*, *>)?.forEach { (id, body) ->
            if (entries.putIfAbsent(id.toString(), body) != null) warn("$name: duplicate quiz id '$id'")
        }
    }
    return Quiz.parse(entries, knownActions, warn)
}

/** jar의 기본 문구 위에 사용자의 문구를 덮어씀 */
fun loadMessages(directory: Path): Messages {
    val defaults = checkNotNull(BridgeConfig::class.java.getResourceAsStream("/messages.yml")) { "Missing messages.yml" }
        .reader(Charsets.UTF_8).use { Yaml(SafeConstructor(LoaderOptions())).load<Map<*, *>>(it) }
    val custom = readYaml(saveDefault(directory, "messages.yml"))
    return Messages((defaults + custom).entries.associate { it.key.toString() to it.value?.toString().orEmpty() })
}
