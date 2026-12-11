# omnisession for JetBrains IDEs

A plugin for PyCharm, IntelliJ IDEA, WebStorm, GoLand, CLion, PhpStorm, RubyMine, Rider and Android Studio (2024.3 and newer).
It shows your [omnisession](https://omnisession.pages.dev) projects and sessions in a tool window and starts them in the IDE terminal.

omnisession itself is a separate program (free, MIT). The plugin needs it on the same computer.

## What it does

- Tool window **omnisession** (right side): the open project first, then all other open omnisession projects with their sessions (name, mode, last use).
- Double-click or Enter on a session: `omnisession open <project> <session>` in a new terminal tab.
- Double-click a project: its project screen (create sessions, choose modes and skill packs there).
- **Add this folder to omnisession** when the open folder is not a project yet (`omnisession projects new`).
- Toolbar: open, home screen, refresh, settings, website.

The plugin only **reads** omnisession's local data folder. All changes go through the `omnisession` command. It makes no network connections.

## Settings

*Settings → Tools → omnisession*

| Setting | Default | Notes |
|---|---|---|
| Command | `omnisession` | A full path also works. |
| Data folder | empty = omnisession's default | `%LOCALAPPDATA%\claude-session` on Windows, `~/.config/claude-session` on macOS/Linux, or `CLAUDE_SESSION_HOME` if set. |

**Windows with WSL:** enter the data folder inside WSL (e.g. `\\wsl.localhost\Ubuntu\home\you\.config\claude-session`) and choose the WSL shell under *Settings → Tools → Terminal*.

Quoting follows the terminal's shell (PowerShell, cmd, zsh/bash/fish/WSL). Arguments that cmd.exe cannot pass safely (`%`, `^`, `!`, `"`) are refused with a message instead of being guessed.

## Build

Needs JDK 21 or newer (the IDE platform 2026.3 used for building needs JDK 25).

```
./gradlew test buildPlugin
```

The plugin ZIP is in `build/distributions/`. Install it with *Settings → Plugins → ⚙ → Install Plugin from Disk…*.

To build against an installed IDE instead of downloading one, set `platformLocalPath` (e.g. in `~/.gradle/gradle.properties` or with `-PplatformLocalPath=…`).

Try it in a sandbox IDE: `./gradlew runIde`.

## Licence

MIT, see [LICENSE](LICENSE).
