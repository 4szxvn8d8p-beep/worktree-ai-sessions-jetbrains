package worktree.sessions

import java.nio.file.Files
import java.nio.file.Path

/**
 * How a session is started with Claude Code: every session has its own conversation, identified by the session's ID.
 * The first start creates it (`--session-id <id>`), every later one continues it (`--resume <id>`).
 */
object ClaudeCode {

    fun args(sessionId: String, resume: Boolean): List<String> =
        if (resume) listOf("--resume", sessionId) else listOf("--session-id", sessionId)

    /**
     * Does Claude Code have a saved conversation with this ID? Claude Code keeps them as
     * `<config>/projects/<folder>/<id>.jsonl` (config: CLAUDE_CONFIG_DIR, else ~/.claude).
     * Null when that folder is not on this computer (e.g. Claude Code runs inside WSL): then the caller decides.
     */
    fun hasConversation(sessionId: String, env: Map<String, String>, userHome: String): Boolean? {
        val config = env["CLAUDE_CONFIG_DIR"]?.trim()?.takeIf { it.isNotEmpty() }?.let { Path.of(it) }
            ?: Path.of(userHome, ".claude")
        val projects = config.resolve("projects")
        if (!Files.isDirectory(projects)) return null
        return try {
            Files.newDirectoryStream(projects).use { dirs ->
                dirs.any { Files.isRegularFile(it.resolve("$sessionId.jsonl")) }
            }
        } catch (_: Exception) {
            null
        }
    }

    /** `--resume` only when there is something to continue; a session closed before the first message starts anew. */
    fun shouldResume(found: Boolean?, startedBefore: Boolean): Boolean = found ?: startedBefore
}
