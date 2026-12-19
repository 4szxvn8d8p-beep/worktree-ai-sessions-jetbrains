package worktree.sessions

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.StoragePathMacros
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import java.util.UUID

/**
 * One AI session of the open project. Saved by the plugin itself in the project's workspace file
 * (.idea/workspace.xml, not shared through version control).
 */
class Session {
    /** Also the Claude Code session ID, so the session always continues the same conversation. */
    var id: String = ""
    var name: String = ""
    /** Empty: Claude Code. Otherwise a command line typed by the user (e.g. `codex`, `gemini`, `aider --model x`). */
    var command: String = ""
    var created: Long = 0
    var lastUsed: Long = 0
    /** Opened at least once. Only used when the Claude Code history cannot be checked (e.g. WSL terminal). */
    var started: Boolean = false

    val isClaude: Boolean get() = command.isBlank()
}

/** The sessions of one project. */
@Service(Service.Level.PROJECT)
@State(name = "WorktreeAiSessions", storages = [Storage(StoragePathMacros.WORKSPACE_FILE)])
class SessionStore : PersistentStateComponent<SessionStore.Data> {

    class Data {
        var sessions: MutableList<Session> = mutableListOf()
    }

    private var data = Data()
    private val listeners = mutableListOf<() -> Unit>()

    override fun getState(): Data = data
    override fun loadState(state: Data) {
        data = state
        changed()
    }

    /** Most recently used first; never used ones by creation time. */
    fun sessions(): List<Session> = data.sessions.sortedWith(compareByDescending<Session> { it.lastUsed }.thenByDescending { it.created })

    fun add(name: String, command: String): Session {
        val s = Session().apply {
            id = UUID.randomUUID().toString()
            this.name = name.trim()
            this.command = command.trim()
            created = System.currentTimeMillis()
        }
        data.sessions.add(s)
        changed()
        return s
    }

    fun rename(s: Session, name: String) {
        s.name = name.trim()
        changed()
    }

    fun remove(s: Session) {
        data.sessions.removeIf { it.id == s.id }
        changed()
    }

    fun markOpened(s: Session) {
        s.started = true
        s.lastUsed = System.currentTimeMillis()
        changed()
    }

    fun onChange(listener: () -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun changed() = listeners.toList().forEach { it() }

    companion object {
        fun get(project: Project): SessionStore = project.service()
    }
}
