package io.github.mrjimin.chzzkbridge.paper

import io.github.mrjimin.chzzkbridge.Action
import io.github.mrjimin.chzzkbridge.EventKind
import io.github.mrjimin.chzzkbridge.Message
import io.github.mrjimin.chzzkbridge.core.Placeholders
import net.kyori.adventure.text.Component
import net.kyori.adventure.text.minimessage.MiniMessage
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver
import net.kyori.adventure.title.Title
import org.bukkit.Material
import org.bukkit.NamespacedKey
import org.bukkit.Registry
import org.bukkit.entity.Player
import org.bukkit.inventory.ItemStack
import org.bukkit.plugin.java.JavaPlugin
import org.bukkit.potion.PotionEffect
import java.time.Duration

class ActionRunner(private val plugin: JavaPlugin) {
    fun run(player: Player, event: Message.Deliver) {
        event.actions.forEach { action ->
            runCatching { run(player, event, action) }
                .onFailure { plugin.logger.warning("Failed to run $action: ${it.message}") }
        }
    }

    private fun run(player: Player, event: Message.Deliver, action: Action) {
        when (action) {
            is Action.Command -> {
                val command = Placeholders.fill(
                    action.command,
                    mapOf(
                        "player" to player.name,
                        "donor" to Placeholders.sanitize(event.donor),
                        "amount" to event.amount.toString(),
                        "months" to event.months.toString(),
                        "tier" to Placeholders.sanitize(event.tier),
                        "donor_id" to event.donorId.filter { it.isLetterOrDigit() }.take(64).ifEmpty { "_" },
                        "server" to event.server,
                        "world" to player.world.name,
                    ),
                )
                check(plugin.server.dispatchCommand(plugin.server.consoleSender, command)) { "unknown command" }
            }
            is Action.Chat -> {
                val text = render(action.text, player, event)
                if (action.broadcast) plugin.server.onlinePlayers.forEach { it.sendMessage(text) }
                else player.sendMessage(text)
            }
            is Action.ActionBar -> player.sendActionBar(render(action.text, player, event))
            is Action.Title -> player.showTitle(
                Title.title(
                    render(action.title, player, event),
                    render(action.subtitle, player, event),
                    Title.Times.times(seconds(action.fadeIn), seconds(action.stay), seconds(action.fadeOut)),
                ),
            )
            is Action.Sound -> player.playSound(player.location, action.sound, action.volume, action.pitch)
            is Action.Effect -> {
                val key = requireNotNull(NamespacedKey.fromString(action.effect)) { "invalid effect" }
                val type = requireNotNull(Registry.MOB_EFFECT.get(key)) { "unknown effect" }
                player.addPotionEffect(PotionEffect(type, action.seconds * 20, action.amplifier))
            }
            is Action.Summon -> {
                val key = requireNotNull(NamespacedKey.fromString(action.entity)) { "invalid entity" }
                val type = requireNotNull(Registry.ENTITY_TYPE.get(key)) { "unknown entity" }
                require(type.isSpawnable) { "entity can't be spawned" }
                repeat(action.count) { player.world.spawnEntity(player.location, type) }
            }
            is Action.Give -> {
                val material = requireNotNull(Material.matchMaterial(action.item)) { "unknown item" }
                var remaining = action.amount
                while (remaining > 0) {
                    val size = minOf(remaining, material.maxStackSize)
                    player.inventory.addItem(ItemStack(material, size)).values.forEach {
                        player.world.dropItem(player.location, it)
                    }
                    remaining -= size
                }
            }
        }
    }

    /** 시청자가 입력한 값은 태그로 해석하지 않음 */
    private fun render(template: String, player: Player, event: Message.Deliver): Component {
        val values = mapOf(
            "player" to player.name,
            "donor" to event.donor.ifEmpty { "익명" },
            "donor_id" to event.donorId,
            "type" to when (event.kind) {
                EventKind.DONATION -> if (event.video) "영상 후원" else "후원"
                EventKind.SUBSCRIPTION -> "구독"
                EventKind.QUIZ -> "퀴즈 정답"
            },
            "amount" to event.amount.toString(),
            "months" to event.months.toString(),
            "tier" to event.tier,
            "message" to event.text,
        )
        var text = template
        values.keys.forEach { text = text.replace("{$it}", "<cz_$it>") }
        val resolvers = values.map { (name, value) -> Placeholder.unparsed("cz_$name", value) }
        return MiniMessage.miniMessage().deserialize(text, TagResolver.resolver(resolvers))
    }

    private fun seconds(value: Double) = Duration.ofMillis((value * 1000).toLong())
}
