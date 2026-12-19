package worktree.sessions

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files

class ClaudeCodeTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val id = "0b7d3c1e-5f0a-4c55-9a51-3c2f8f3e9e10"

    @Test
    fun firstStartCreatesLaterOnesResume() {
        assertEquals(listOf("--session-id", id), ClaudeCode.args(id, resume = false))
        assertEquals(listOf("--resume", id), ClaudeCode.args(id, resume = true))
    }

    @Test
    fun findsTheConversationInAnyProjectFolder() {
        val home = tmp.newFolder("home").toPath()
        val projects = Files.createDirectories(home.resolve(".claude/projects/X--code-app"))
        assertEquals(false, ClaudeCode.hasConversation(id, emptyMap(), home.toString()))
        Files.writeString(projects.resolve("$id.jsonl"), "{}")
        assertEquals(true, ClaudeCode.hasConversation(id, emptyMap(), home.toString()))
    }

    @Test
    fun usesClaudeConfigDir() {
        val config = tmp.newFolder("cfg").toPath()
        Files.createDirectories(config.resolve("projects/p"))
        Files.writeString(config.resolve("projects/p/$id.jsonl"), "{}")
        assertEquals(true, ClaudeCode.hasConversation(id, mapOf("CLAUDE_CONFIG_DIR" to config.toString()), "/nowhere"))
    }

    @Test
    fun unknownWithoutClaudeFolder() {
        assertNull(ClaudeCode.hasConversation(id, emptyMap(), tmp.newFolder("empty").toString()))
    }

    @Test
    fun resumeDecision() {
        assertEquals(true, ClaudeCode.shouldResume(true, startedBefore = false))
        // Started but closed before the first message: Claude Code saved nothing, so start it anew.
        assertEquals(false, ClaudeCode.shouldResume(false, startedBefore = true))
        assertEquals(true, ClaudeCode.shouldResume(null, startedBefore = true))
        assertEquals(false, ClaudeCode.shouldResume(null, startedBefore = false))
    }
}
