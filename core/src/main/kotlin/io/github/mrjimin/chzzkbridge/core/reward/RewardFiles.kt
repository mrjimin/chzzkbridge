package io.github.mrjimin.chzzkbridge.core.reward

import java.nio.file.Files
import java.nio.file.Path
import java.util.*
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.relativeTo

/** 한 폴더에서 읽은 아직 해석하지 않은 내용 */
private class Parts {
    val actions = LinkedHashMap<String, Any?>()
    val donation = LinkedHashMap<String, Any?>()
    val subscription = LinkedHashMap<String, Any?>()
    val common = LinkedHashMap<String, MutableList<Any?>>()

    /** 같은 id와 공통 액션 종류는 이 쪽이 우선. 보상은 앞에 있어야 조건이 겹칠 때 이김 */
    fun over(base: Parts) = Parts().also { merged ->
        merged.actions.putAll(base.actions)
        merged.actions.putAll(actions)
        merged.donation.putAll(donation)
        base.donation.forEach { [id, body] -> merged.donation.putIfAbsent(id, body) }
        merged.subscription.putAll(subscription)
        base.subscription.forEach { [id, body] -> merged.subscription.putIfAbsent(id, body) }
        merged.common.putAll(base.common)
        merged.common.putAll(common)
    }

    fun parse(warn: (String) -> Unit) = RewardParser.parse(
        mapOf(
            "actions" to actions,
            "rewards" to mapOf("donation" to donation, "subscription" to subscription),
            "common" to common,
        ),
        warn,
    )
}

/** 폴더의 모든 .yml을 하나로 합침. 한 파일이라도 읽지 못하면 예외 */
private fun readParts(folder: Path, read: (Path) -> Map<*, *>, warn: (String) -> Unit): Parts {
    val parts = Parts()
    ymlFiles(folder).forEach { [name, path] ->
        val root = runCatching { read(path) }.getOrElse { throw IllegalStateException("$name: ${it.message}", it) }

        fun merge(target: MutableMap<String, Any?>, section: Any?, label: String) {
            if (section == null) return
            if (section !is Map<*, *>) return warn("$name: '$label' must be a map")
            section.forEach { [id, body] ->
                if (target.containsKey(id.toString())) warn("$name: duplicate id '$id' in $label")
                else target[id.toString()] = body
            }
        }

        merge(parts.actions, root["actions"], "actions")
        val rewards = root["rewards"] as? Map<*, *>
        merge(parts.donation, rewards?.get("donation"), "rewards.donation")
        merge(parts.subscription, rewards?.get("subscription"), "rewards.subscription")
        (root["common"] as? Map<*, *>)?.forEach { [kind, ids] ->
            parts.common.getOrPut(kind.toString()) { mutableListOf() }.addAll((ids as? List<*>).orEmpty())
        }
    }
    return parts
}

fun readRewardFolder(folder: Path, read: (Path) -> Map<*, *>, warn: (String) -> Unit): Rewards =
    readParts(folder, read, warn).parse(warn)

/** 기본 보상과, streamers/<uuid>/ 폴더가 있는 스트리머의 보상 */
class RewardBook(val base: Rewards, private val streamers: Map<UUID, Rewards> = emptyMap()) {
    fun of(player: UUID) = streamers[player] ?: base

    val all get() = streamers.values + base
}

fun readRewardBook(folder: Path, streamers: Path, read: (Path) -> Map<*, *>, warn: (String) -> Unit): RewardBook {
    val base = readParts(folder, read, warn)
    val own = if (!Files.isDirectory(streamers)) emptyList()
    else Files.list(streamers).use { paths -> paths.filter { Files.isDirectory(it) }.toList() }
    val parsed = own.mapNotNull { path ->
        val name = path.fileName.toString()
        val player = runCatching { UUID.fromString(name) }.getOrNull()
        if (player == null) {
            warn("streamers/$name: folder name must be a player UUID")
            return@mapNotNull null
        }
        player to readParts(path, read, warn).over(base).parse { warn("streamers/$name: $it") }
    }
    return RewardBook(base.parse(warn), parsed.toMap())
}

/** 하위 폴더를 포함한 .yml 파일. 이름순, _ 와 . 으로 시작하면 제외 */
fun ymlFiles(folder: Path): List<Pair<String, Path>> {
    if (!Files.isDirectory(folder)) return emptyList()
    return Files.walk(folder).use { paths -> paths.filter { Files.isRegularFile(it) }.toList() }
        .map { it.relativeTo(folder).invariantSeparatorsPathString to it }
        .filter { [name, _] -> name.endsWith(".yml") || name.endsWith(".yaml") }
        .filter { [name, _] -> name.split('/').none { it.startsWith("_") || it.startsWith(".") } }
        .sortedBy { it.first }
}
