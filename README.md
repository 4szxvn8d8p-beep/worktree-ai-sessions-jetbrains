# Worktree AI Sessions – plugin for JetBrains IDEs

A plugin for PyCharm, IntelliJ IDEA, WebStorm, GoLand, CLion, PhpStorm, RubyMine, Rider and Android Studio (2024.3 and newer).
It keeps named AI coding sessions for each project and starts them in the IDE terminal.

The plugin works on its own: it does not need the Worktree program (website: https://worktree-app.pages.dev) and shares no code or data with it.
It is called *Worktree AI Sessions* because "Worktree" alone is the IDE's Git worktree feature; the two are not related.

## What it does

- Tool window **Worktree AI Sessions** (right side): the sessions of the open project, most recently used first.
- **New Session…**: a name, and either Claude Code or another command line (`codex`, `gemini`, `aider`, …). The session starts right away.
- Double-click or Enter: open the session in a new terminal tab, in the project folder.
- Claude Code sessions each have their own conversation. The session's ID is the Claude Code session ID:
  the first start runs `claude --session-id <id>`, later ones `claude --resume <id>`
  (decided by whether `~/.claude/projects/*/<id>.jsonl` exists; `CLAUDE_CONFIG_DIR` is respected).
  In a WSL terminal that folder is not visible from Windows, so there the plugin resumes once the session has been opened before.
- Rename and delete (Delete removes only the list entry; Claude Code keeps the conversation).

Sessions are saved in the project's `.idea/workspace.xml` (not shared through version control). The plugin makes no network connections.

## Settings

*Settings → Tools → Worktree AI Sessions*: the command that starts Claude Code (default `claude`; a full path also works).

Quoting follows the terminal's shell (PowerShell, cmd, zsh/bash/fish/WSL). Arguments that cmd.exe cannot pass safely are refused with a message instead of being guessed.
The command line of an "other command" session is sent exactly as typed.

## Build

Needs JDK 21 or newer (the IDE platform 2026.3 used for building needs JDK 25).

```
./gradlew test buildPlugin
```

The plugin ZIP (`worktree-ai-sessions-<version>.zip`) is in `build/distributions/`. Install it with *Settings → Plugins → ⚙ → Install Plugin from Disk…*.

To build against an installed IDE instead of downloading one, set `platformLocalPath` (e.g. in `~/.gradle/gradle.properties` or with `-PplatformLocalPath=…`).

Try it in a sandbox IDE: `./gradlew runIde`.

Check compatibility with the oldest (2024.3) and the recommended IDEs: `./gradlew verifyPlugin` (downloads 8 IDEs, about 15 GB, the first time). Last run: compatible with all of them (2024.3 to 2026.3); the only note is the deprecated `createShellWidget` in 2026.1 and newer (see `TerminalLauncher.kt`).

## Publish on the JetBrains Marketplace

The change notes come from the version's section in `CHANGELOG.md`. Signing and upload read secrets only from environment variables:

| Variable | For |
|---|---|
| `CERTIFICATE_CHAIN`, `PRIVATE_KEY`, `PRIVATE_KEY_PASSWORD` | `./gradlew signPlugin` |
| `PUBLISH_TOKEN` | `./gradlew publishPlugin` (Marketplace token) |

The very first upload of a new plugin is done by hand on plugins.jetbrains.com; `publishPlugin` works for later versions.

## Licence

MIT, see [LICENSE](LICENSE).
