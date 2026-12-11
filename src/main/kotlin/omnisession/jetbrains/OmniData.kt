package omnisession.jetbrains

import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path

/** One session of an Worktree project (file `<project>.sessions/<id>.conf`). */
data class OmniSession(val id: String, val name: String, val mode: String, val lastUsed: String) {
    val neverUsed: Boolean get() = lastUsed.isBlank() || lastUsed.all { it == '0' }
}

/** One registered Worktree project (file `projects/<hash>.conf`). */
data class OmniProject(val path: String, val name: String, val lastUsed: String, val sessions: List<OmniSession>)

/**
 * Reads Worktree's own data folder. Read-only: every change goes through the Worktree command,
 * so the plugin never writes a file Worktree owns.
 *
 * Layout (same on macOS, Linux and Windows):
 *   <home>/daten/config/projects/<hash>.conf             path=, name=, status=open|archived, last_used=
 *   <home>/daten/config/projects/<hash>.sessions/<id>.conf  name=, mode=, last_used=
 * Older installations have <home>/config instead of <home>/daten/config.
 */
class OmniData(val home: Path, private val windows: Boolean) {

    val configDir: Path
        get() {
            val current = home.resolve("daten").resolve("config")
            val old = home.resolve("config")
            return if (!Files.isDirectory(current) && Files.isDirectory(old)) old else current
        }

    /** True when Worktree has been installed and run at least once with this data folder. */
    fun exists(): Boolean = Files.isDirectory(home) && Files.isDirectory(configDir)

    /** Open projects whose folder exists, most recently used first. */
    fun projects(): List<OmniProject> {
        val dir = configDir.resolve("projects")
        if (!Files.isDirectory(dir)) return emptyList()
        val confs = Files.newDirectoryStream(dir, "*.conf").use { it.toList() }
        return confs.mapNotNull { conf ->
            val c = readConf(conf)
            val path = c["path"].orEmpty()
            if (c["status"] != "open" || path.isBlank() || !folderUsable(path)) return@mapNotNull null
            val name = c["name"].orEmpty().ifBlank { path.trimEnd('/', '\\').substringAfterLast('/').substringAfterLast('\\') }
            val sessionDir = conf.resolveSibling(conf.fileName.toString().removeSuffix(".conf") + ".sessions")
            OmniProject(path, name, c["last_used"].orEmpty(), sessions(sessionDir))
        }.sortedByDescending { it.lastUsed }
    }

    private fun sessions(dir: Path): List<OmniSession> {
        if (!Files.isDirectory(dir)) return emptyList()
        val confs = Files.newDirectoryStream(dir, "*.conf").use { it.toList() }
        return confs.map { f ->
            val id = f.fileName.toString().removeSuffix(".conf")
            val c = readConf(f)
            OmniSession(id, c["name"].orEmpty().ifBlank { id }, c["mode"].orEmpty(), c["last_used"].orEmpty())
        }.sortedByDescending { it.lastUsed }
    }

    /**
     * Worktree itself hides projects whose folder is gone. A Linux path seen from Windows (data folder inside WSL)
     * cannot be checked from here, so it is kept.
     */
    private fun folderUsable(path: String): Boolean {
        if (windows && path.startsWith("/")) return true
        return try {
            Files.isDirectory(Path.of(path))
        } catch (_: InvalidPathException) {
            false
        }
    }

    companion object {
        /** `key=value` lines; like Worktree, the first line of a key wins. */
        fun readConf(file: Path): Map<String, String> {
            val lines = try {
                Files.readAllLines(file, StandardCharsets.UTF_8)
            } catch (_: Exception) {
                return emptyMap()
            }
            val out = LinkedHashMap<String, String>()
            for (raw in lines) {
                val line = raw.removePrefix("\uFEFF").trimEnd('\r')
                val eq = line.indexOf('=')
                if (eq <= 0) continue
                out.putIfAbsent(line.substring(0, eq), line.substring(eq + 1))
            }
            return out
        }

        /**
         * The data folder Worktree uses: the setting, else CLAUDE_SESSION_HOME, else the default
         * (%LOCALAPPDATA%\claude-session on Windows, ~/.config/claude-session elsewhere).
         */
        fun locateHome(setting: String?, env: Map<String, String>, windows: Boolean, userHome: String): Path {
            setting?.trim()?.takeIf { it.isNotEmpty() }?.let { return Path.of(expandTilde(it, userHome)) }
            env["CLAUDE_SESSION_HOME"]?.trim()?.takeIf { it.isNotEmpty() }?.let { return Path.of(expandTilde(it, userHome)) }
            if (windows) {
                val local = env["LOCALAPPDATA"]?.takeIf { it.isNotBlank() } ?: Path.of(userHome, "AppData", "Local").toString()
                return Path.of(local, "claude-session")
            }
            return Path.of(userHome, ".config", "claude-session")
        }

        private fun expandTilde(p: String, userHome: String): String =
            if (p == "~" || p.startsWith("~/") || p.startsWith("~\\")) userHome + p.substring(1) else p

        /**
         * Does the Worktree project folder [projectPath] belong to the IDE project folder [idePath]?
         * Handles backslashes, a trailing separator, case on Windows and WSL folders opened from Windows
         * (\\wsl.localhost\Ubuntu\home\me\app ↔ /home/me/app).
         */
        fun samePath(projectPath: String, idePath: String?, windows: Boolean): Boolean {
            if (idePath.isNullOrBlank()) return false
            val a = normalize(projectPath)
            val b = normalize(idePath)
            if (a.equals(b, ignoreCase = windows)) return true
            val stripped = wslPath(b) ?: return false
            return a == stripped
        }

        private val WSL_UNC = Regex("^//(wsl\\$|wsl\\.localhost)/[^/]+(/.*)?$", RegexOption.IGNORE_CASE)

        /** The Linux path of a WSL folder opened from Windows (\\wsl.localhost\Ubuntu\home\me → /home/me), else null. */
        fun wslPath(p: String): String? {
            val m = WSL_UNC.find(normalize(p)) ?: return null
            return m.groupValues[2].ifEmpty { "/" }
        }

        private fun normalize(p: String): String {
            val s = p.trim().replace('\\', '/')
            return if (s.length > 1) s.trimEnd('/') else s
        }
    }
}
