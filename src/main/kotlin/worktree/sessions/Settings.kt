package worktree.sessions

import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel

/** Plugin settings (IDE-wide). */
@Service(Service.Level.APP)
@State(name = "WorktreeAiSessionsOptions", storages = [Storage("worktree-ai-sessions-options.xml")])
class Settings : SimplePersistentStateComponent<Settings.Options>(Options()) {

    class Options : BaseState() {
        var claudeCommand by string(DEFAULT_CLAUDE)
    }

    val claudeCommand: String get() = state.claudeCommand?.trim().orEmpty().ifEmpty { DEFAULT_CLAUDE }

    companion object {
        const val DEFAULT_CLAUDE = "claude"
        fun get(): Settings = service()
    }
}

/** Settings → Tools → Worktree AI Sessions */
class SettingsPage : BoundConfigurable(PLUGIN_NAME) {
    override fun createPanel() = panel {
        val s = Settings.get()
        row("Claude Code command:") {
            textField()
                .align(AlignX.FILL)
                .bindText({ s.state.claudeCommand.orEmpty() }, { s.state.claudeCommand = it.trim().ifEmpty { Settings.DEFAULT_CLAUDE } })
                .comment("How the IDE terminal starts Claude Code. Default: <code>claude</code>. A full path also works.")
        }
    }
}
