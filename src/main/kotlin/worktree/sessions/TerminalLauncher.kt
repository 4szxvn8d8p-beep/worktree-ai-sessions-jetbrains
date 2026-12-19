package worktree.sessions

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.SystemInfo
import org.jetbrains.plugins.terminal.TerminalProjectOptionsProvider
import org.jetbrains.plugins.terminal.TerminalToolWindowManager

/** Starts sessions in a new tab of the IDE terminal, in the project folder (interactive, like typing the command). */
object TerminalLauncher {

    fun shellPath(project: Project): String? = try {
        TerminalProjectOptionsProvider.getInstance(project).shellPath
    } catch (_: Exception) {
        null
    }

    /** Opens [session]: Claude Code with the session's own conversation, or the session's own command. */
    fun open(project: Project, session: Session) {
        val shell = shellPath(project)
        val line = if (session.isClaude) {
            val found = if (SystemInfo.isWindows && ShellQuote.isWslShell(shell)) null
                else ClaudeCode.hasConversation(session.id, System.getenv(), System.getProperty("user.home"))
            val args = ClaudeCode.args(session.id, ClaudeCode.shouldResume(found, session.started))
            ShellQuote.commandLine(ShellQuote.kindFor(shell, SystemInfo.isWindows), Settings.get().claudeCommand, args)
        } else {
            // The user's own command line, sent as typed. One line only.
            session.command.trim().takeIf { c -> c.none { it == '\n' || it == '\r' } }
        }
        if (line == null) {
            notify(project, "This session cannot be started safely in the terminal shell (${shell ?: "default"}). " +
                "Choose PowerShell or a POSIX shell under Settings → Tools → Terminal.", NotificationType.WARNING)
            return
        }
        val dir = project.basePath ?: System.getProperty("user.home")
        // Deprecated since the reworked terminal (2025.x), but the only call that exists in every supported IDE (2024.3+).
        // Replace with TerminalToolWindowTabsManager once the oldest supported IDE has it.
        @Suppress("DEPRECATION")
        val widget = TerminalToolWindowManager.getInstance(project).createShellWidget(dir, session.name, true, true)
        widget.sendCommandToExecute(line)
        SessionStore.get(project).markOpened(session)
    }

    fun notify(project: Project?, text: String, type: NotificationType = NotificationType.INFORMATION) {
        NotificationGroupManager.getInstance().getNotificationGroup(PLUGIN_NAME).createNotification(text, type).notify(project)
    }
}
