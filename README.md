# Worktree AI Sessions – plugin for JetBrains IDEs

A plugin for PyCharm, IntelliJ IDEA, WebStorm, GoLand, CLion, PhpStorm, RubyMine, Rider and Android Studio (2024.3 and newer).
It shows your [Worktree](https://omnisession.pages.dev) projects and AI sessions in a tool window and starts them in the IDE terminal.

Worktree (formerly omnisession, before that claude-session) is a separate program (free, MIT). The plugin needs it on the same computer.
The plugin is called *Worktree AI Sessions* because "Worktree" alone is the IDE's Git worktree feature; the two are not related.

## What it does

- Tool window **Worktree AI Sessions** (right side): the open project first, then all other open Worktree projects with their sessions (name, mode, last use).
- Double-click or Enter on a session: `worktree open <project> <session>` in a new terminal tab.
- Double-click a project: its most recent session; a project without sessions asks for the name of its first session.
- **New Session…** (toolbar, context menu): asks for a name, then `worktree projects add-session <project> <name>` and `worktree open <project> <name>`. Mode and skills are changed in Worktree.
- **Add this folder to Worktree** when the open folder is not a project yet (`worktree projects new`).
- Toolbar and context menu: open, new session, home screen, refresh, settings, website.
- The list reads the data folder again every few seconds while the tool window is visible, so what you change in the terminal shows up by itself.

The plugin only **reads** Worktree's local data folder. All changes go through the `worktree` command. It makes no network connections.

## Settings

*Settings → Tools → Worktree AI Sessions*

| Setting | Default | Notes |
|---|---|---|
| Command | `worktree` | A full path also works. Older installations: `omnisession` or `claude-session`. |
| Data folder | empty = Worktree's default | `%LOCALAPPDATA%\claude-session` on Windows, `~/.config/claude-session` on macOS/Linux, or `CLAUDE_SESSION_HOME` if set (the old names stay after the rename). |

**Windows with WSL:** enter the data folder inside WSL (e.g. `\\wsl.localhost\Ubuntu\home\you\.config\claude-session`) and choose the WSL shell under *Settings → Tools → Terminal*.

Quoting follows the terminal's shell (PowerShell, cmd, zsh/bash/fish/WSL). Arguments that cmd.exe cannot pass safely (`%`, `^`, `!`, `"`) are refused with a message instead of being guessed.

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

## Open points

- Website: the link still points to omnisession.pages.dev; it changes once the new address of Worktree is fixed (`WEBSITE` in `OmniToolWindow.kt`, vendor and description in `plugin.xml`).
- The Kotlin package stays `omnisession.jetbrains` (internal only, not visible to users).

## Licence

MIT, see [LICENSE](LICENSE).
