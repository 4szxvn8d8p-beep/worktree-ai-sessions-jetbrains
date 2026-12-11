package omnisession.jetbrains

import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.SystemInfo
import org.jetbrains.plugins.terminal.TerminalProjectOptionsProvider
import org.jetbrains.plugins.terminal.TerminalToolWindowManager

/** Runs Worktree commands in a new tab of the IDE terminal (so they are interactive, like typing them). */
object TerminalLauncher {

    fun run(project: Project, tabName: String, args: List<String>) = runAll(project, tabName, listOf(args))

    /** Several Worktree commands one after the other in the same new tab. */
    fun runAll(project: Project, tabName: String, runs: List<List<String>>) {
        val shell = try {
            TerminalProjectOptionsProvider.getInstance(project).shellPath
        } catch (_: Exception) {
            null
        }
        val kind = ShellQuote.kindFor(shell, SystemInfo.isWindows)
        val settings = OmniSettings.get()
        val wsl = SystemInfo.isWindows && kind == ShellKind.POSIX &&
            (ShellQuote.isWslShell(shell) || OmniData.wslPath(settings.data().home.toString()) != null)
        // Worktree inside WSL knows /home/me/app, not \\wsl.localhost\Ubuntu\home\me\app.
        val converted = if (wsl) runs.map { r -> r.map { OmniData.wslPath(it) ?: it } } else runs
        val line = ShellQuote.commandLines(kind, settings.command, converted)
        if (line == null) {
            notify(project, "This command cannot be passed safely to the terminal shell ($shell). " +
                "Choose PowerShell or a POSIX shell under Settings → Tools → Terminal.", NotificationType.WARNING)
            return
        }
        val dir = project.basePath ?: System.getProperty("user.home")
        // Deprecated since the reworked terminal (2025.x), but the only call that exists in every supported IDE (2024.3+).
        // Replace with TerminalToolWindowTabsManager once the oldest supported IDE has it.
        @Suppress("DEPRECATION")
        val widget = TerminalToolWindowManager.getInstance(project).createShellWidget(dir, tabName, true, true)
        widget.sendCommandToExecute(line)
    }

    fun notify(project: Project?, text: String, type: NotificationType = NotificationType.INFORMATION) {
        NotificationGroupManager.getInstance().getNotificationGroup(PLUGIN_NAME).createNotification(text, type).notify(project)
    }
}
