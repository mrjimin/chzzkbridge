package io.github.mrjimin.chzzkbridge.core.reward

import io.github.mrjimin.chzzkbridge.Action

/** yml에서 읽은 값을 [Rewards]로 변환 */
object RewardParser {
    /** 잘못된 항목은 [warn]으로 알리고 건너뜀 */
    fun parse(root: Map<*, *>, warn: (String) -> Unit): Rewards {
        val actions = section(root["actions"], "actions", warn).mapValues { (id, body) ->
            val steps = body["steps"] as? List<*>
            if (steps == null) warn("actions.$id: 'steps' list is missing")
            steps.orEmpty().mapIndexedNotNull { index, raw ->
                runCatching { step(raw as Map<*, *>) }
                    .onFailure { warn("actions.$id.steps[$index]: ${it.message}") }
                    .getOrNull()
            }
        }

        val rewards = root["rewards"] as? Map<*, *>
        if (rewards == null) warn("'rewards' section is missing")
        val used = HashSet<String>()

        fun group(name: String): List<Reward> {
            val conditions = HashSet<Pair<Match, Int>>()
            return section(rewards?.get(name), "rewards.$name", warn).mapNotNull { (id, body) ->
                if (body["enabled"] == false) return@mapNotNull null
                val reward = runCatching { reward(id, body, actions.keys, warn) }
                    .onFailure { warn("rewards.$name.$id: ${it.message}") }
                    .getOrNull() ?: return@mapNotNull null
                when {
                    !used.add(id) -> warn("rewards.$name.$id: duplicate id").let { null }
                    !conditions.add(reward.match to reward.amount) ->
                        warn("rewards.$name.$id: same condition as another reward").let { null }
                    else -> reward
                }
            }
        }

        val shared = root["common"] as? Map<*, *>
        fun ids(name: String): List<String> {
            val (known, unknown) = (shared?.get(name) as? List<*>).orEmpty().map { it.toString() }
                .partition { it in actions }
            unknown.forEach { warn("common.$name: unknown action '$it'") }
            return known
        }
        val common = Common(ids("donation"), ids("video"), ids("subscription"), ids("quiz"))

        return Rewards(actions, group("donation"), group("subscription"), common)
    }

    private fun section(value: Any?, name: String, warn: (String) -> Unit): Map<String, Map<*, *>> {
        if (value == null) return emptyMap()
        if (value !is Map<*, *>) {
            warn("'$name' must be a map of id to settings")
            return emptyMap()
        }
        val result = LinkedHashMap<String, Map<*, *>>()
        value.forEach { (id, body) ->
            if (body is Map<*, *>) result[id.toString()] = body else warn("$name.$id must be a map")
        }
        return result
    }

    private fun reward(id: String, body: Map<*, *>, known: Set<String>, warn: (String) -> Unit): Reward {
        val match = requireNotNull(Match.entries.find { body["match"]?.toString()?.lowercase() in it.words }) {
            "'match' must be dynamic or static"
        }
        val mode = requireNotNull(Mode.entries.find { (body["mode"] ?: "all").toString().lowercase() in it.words }) {
            "'mode' must be all, weighted or equal"
        }
        val amount = requireNotNull((body["amount"] as? Number)?.toInt()) { "'amount' is missing" }
        val choices = (body["actions"] as? List<*>).orEmpty().mapNotNull { raw ->
            val map = raw as? Map<*, *>
            val action = (map?.get("id") ?: raw).toString()
            val weight = (map?.get("weight") as? Number)?.toDouble() ?: 1.0
            when {
                action !in known -> warn("rewards '$id': unknown action '$action'").let { null }
                !(weight > 0 && weight.isFinite()) -> warn("rewards '$id': weight must be positive").let { null }
                else -> Choice(action, weight)
            }
        }
        require(choices.isNotEmpty()) { "'actions' is empty" }
        return Reward(id, match, amount, mode, choices)
    }

    private fun step(map: Map<*, *>): Action {
        fun text(key: String) = requireNotNull(map[key]) { "missing '$key'" }.toString()
        fun number(key: String, default: Number) = map[key] as? Number ?: default
        return when (val type = text("type")) {
            "command" -> Action.Command(text("command").removePrefix("/")).also {
                require("{message}" !in it.command) { "{message} is not allowed in commands" }
            }
            "message" -> Action.Chat(text("text"), map["broadcast"] == true)
            "actionbar" -> Action.ActionBar(text("text"))
            "title" -> Action.Title(
                map["title"]?.toString().orEmpty(),
                map["subtitle"]?.toString().orEmpty(),
                number("fade-in", 0.5).toDouble(),
                number("stay", 3).toDouble(),
                number("fade-out", 0.5).toDouble(),
            )
            "sound" -> Action.Sound(text("sound"), number("volume", 1).toFloat(), number("pitch", 1).toFloat())
            "effect" -> Action.Effect(text("effect"), number("seconds", 10).toInt(), number("amplifier", 0).toInt())
            "give" -> Action.Give(text("item"), number("amount", 1).toInt().also { require(it in 1..6400) })
            "summon" -> Action.Summon(text("entity"), number("count", 1).toInt().also { require(it in 1..20) })
            else -> error("unknown type '$type'")
        }
    }
}
