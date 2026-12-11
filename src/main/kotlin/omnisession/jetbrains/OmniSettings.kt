package omnisession.jetbrains

import com.intellij.openapi.components.BaseState
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.SimplePersistentStateComponent
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.util.SystemInfo
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel

/** Plugin settings (IDE-wide): the command to run and an optional data folder. */
@Service(Service.Level.APP)
@State(name = "WorktreeAiSessionsSettings", storages = [Storage("worktree-ai-sessions.xml")])
class OmniSettings : SimplePersistentStateComponent<OmniSettings.Options>(Options()) {

    class Options : BaseState() {
        var command by string(DEFAULT_COMMAND)
        var dataFolder by string("")
    }

    val command: String get() = state.command?.trim().orEmpty().ifEmpty { DEFAULT_COMMAND }
    val dataFolder: String get() = state.dataFolder?.trim().orEmpty()

    fun data(): OmniData = OmniData(
        OmniData.locateHome(dataFolder, System.getenv(), SystemInfo.isWindows, System.getProperty("user.home")),
        SystemInfo.isWindows,
    )

    companion object {
        const val DEFAULT_COMMAND = "worktree"
        fun get(): OmniSettings = service()
    }
}

/** Settings → Tools → Worktree AI Sessions */
class OmniConfigurable : BoundConfigurable(PLUGIN_NAME) {
    override fun createPanel() = panel {
        val s = OmniSettings.get()
        row("Command:") {
            textField()
                .align(AlignX.FILL)
                .bindText({ s.state.command.orEmpty() }, { s.state.command = it.trim().ifEmpty { OmniSettings.DEFAULT_COMMAND } })
                .comment("How the IDE terminal starts Worktree. Default: <code>worktree</code>. " +
                    "A full path also works, e.g. <code>~/.local/bin/worktree</code>. " +
                    "Older installations: <code>Worktree</code> or <code>claude-session</code>.")
        }
        row("Data folder:") {
            textField()
                .align(AlignX.FILL)
                .bindText({ s.state.dataFolder.orEmpty() }, { s.state.dataFolder = it.trim() })
                .comment("Leave empty to use Worktree's default (" +
                    (if (SystemInfo.isWindows) "<code>%LOCALAPPDATA%\\claude-session</code>" else "<code>~/.config/claude-session</code>") +
                    "). With WSL, enter the folder inside WSL, e.g. <code>\\\\wsl.localhost\\Ubuntu\\home\\you\\.config\\claude-session</code>, " +
                    "and choose the WSL shell under Tools → Terminal.")
        }
    }

    override fun apply() {
        super.apply()
        OmniEvents.changed()
    }
}
