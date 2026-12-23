import io.github.mrjimin.chzzkbridge.core.config.BridgeConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ConfigTest {
    @Test
    fun readsKeysAndDefaults() {
        val empty = BridgeConfig.from(emptyMap<String, Any>())
        assertFalse(empty.settings.isReady)
        assertEquals(true, empty.settings.offlineRewards)
        val config = BridgeConfig.from(mapOf("rewards" to mapOf("offline" to false, "disabled-servers" to listOf("lobby"))))
        assertFalse(config.settings.offlineRewards)
        assertEquals(setOf("lobby"), config.disabledServers)
    }
}
