import io.github.mrjimin.chzzkbridge.core.reward.readRewardFolder
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class RewardFilesTest {
    private val folder = Files.createTempDirectory("rewards")

    private fun file(name: String) {
        val path = folder.resolve(name)
        Files.createDirectories(path.parent)
        Files.writeString(path, name)
    }

    private fun content(path: Path): Map<*, *> {
        val id = path.fileName.toString().substringBefore('.')
        check(id != "broken") { "bad yaml" }
        return mapOf("actions" to mapOf(id to mapOf("steps" to emptyList<Any>())))
    }

    @Test
    fun readsNestedFilesAndSkipsUnderscored() {
        listOf("a.yml", "sub/b.yaml", "_off.yml", "_old/c.yml", "memo.txt", "sub2/a.yml").forEach(::file)
        val warnings = mutableListOf<String>()
        val rewards = readRewardFolder(folder, ::content) { warnings.add(it) }
        assertEquals(listOf("a", "b"), rewards.actionIds)
        assertEquals(1, warnings.count { "duplicate id 'a'" in it })
    }

    @Test
    fun oneBrokenFileFailsTheWholeLoad() {
        file("a.yml")
        file("broken.yml")
        assertFailsWith<IllegalStateException> { readRewardFolder(folder, ::content) {} }
    }
}
