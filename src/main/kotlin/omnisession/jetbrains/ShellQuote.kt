package omnisession.jetbrains

/** The shell running in the IDE terminal decides how a command line has to be quoted. */
enum class ShellKind { POSIX, POWERSHELL, CMD }

object ShellQuote {

    /** Shell kind from the terminal's shell path (Settings → Tools → Terminal). */
    fun kindFor(shellPath: String?, windows: Boolean): ShellKind {
        val exe = shellPath.orEmpty().trim().trim('"').replace('\\', '/').substringAfterLast('/').lowercase()
        return when {
            exe.isEmpty() -> if (windows) ShellKind.POWERSHELL else ShellKind.POSIX
            exe.startsWith("pwsh") || exe.startsWith("powershell") -> ShellKind.POWERSHELL
            exe == "cmd" || exe.startsWith("cmd.exe") || exe.startsWith("cmd ") -> ShellKind.CMD
            else -> ShellKind.POSIX // zsh, bash, fish, wsl.exe, Git Bash
        }
    }

    /** True for the WSL launchers (wsl.exe, ubuntu.exe, …), where Worktree sees Linux paths. */
    fun isWslShell(shellPath: String?): Boolean {
        val exe = shellPath.orEmpty().trim().trim('"').replace('\\', '/').substringAfterLast('/').lowercase()
        return exe.startsWith("wsl") || exe.startsWith("ubuntu") || exe.startsWith("debian")
    }

    // Characters that need no quotes. Kept small on purpose: "=" starts an expansion in zsh,
    // "@" and "," mean splatting and arrays in PowerShell, a leading "-" is an operator there.
    private val SAFE_POSIX = Regex("^[A-Za-z0-9_./:+-]+$")
    private val SAFE_WINDOWS = Regex("^[A-Za-z0-9_./:\\\\][A-Za-z0-9_./:\\\\-]*$")

    /** One quoted argument, or null if it cannot be passed safely to this shell. */
    fun quote(arg: String, kind: ShellKind): String? {
        if (arg.isEmpty()) return if (kind == ShellKind.CMD) "\"\"" else "''"
        if (arg.any { it == '\n' || it == '\r' || it == '\u0000' }) return null
        val safe = if (kind == ShellKind.POSIX) SAFE_POSIX else SAFE_WINDOWS
        if (safe.matches(arg)) return arg
        return when (kind) {
            ShellKind.POSIX -> "'" + arg.replace("'", "'\\''") + "'"
            // PowerShell also treats the typographic single quotes as quotes; doubling escapes each one.
            ShellKind.POWERSHELL -> "'" + arg.replace(Regex("['‘’‚‛]")) { it.value + it.value } + "'"
            // cmd.exe expands %VAR% and ^ even inside quotes: refuse instead of guessing.
            ShellKind.CMD -> if (arg.any { it == '"' || it == '%' || it == '^' || it == '!' }) null else "\"$arg\""
        }
    }

    /** Full command line `command arg…`, or null if one part cannot be quoted for this shell. */
    fun commandLine(kind: ShellKind, command: String, args: List<String>): String? {
        val cmd = command.trim().ifEmpty { OmniSettings.DEFAULT_COMMAND }
        val quotedCmd = quote(cmd, kind) ?: return null
        val head = if (kind == ShellKind.POWERSHELL && quotedCmd != cmd) "& $quotedCmd" else quotedCmd
        val rest = args.map { quote(it, kind) ?: return null }
        return (listOf(head) + rest).joinToString(" ")
    }

    /**
     * Several runs of [command] in one line, each with its own arguments. POSIX and cmd run the next one only after
     * success (`&&`); Windows PowerShell 5.1 has no `&&`, so there the next one runs anyway (`;`).
     */
    fun commandLines(kind: ShellKind, command: String, runs: List<List<String>>): String? {
        val lines = runs.map { commandLine(kind, command, it) ?: return null }
        return lines.joinToString(if (kind == ShellKind.POWERSHELL) "; " else " && ")
    }
}
