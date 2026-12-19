# Changelog

## 0.1.2 – fix

- **New Session…** no longer fails with an error: the dialog's choice between Claude Code and another command opens correctly.

## 0.1.1 – works on its own

- The plugin no longer needs the Worktree program: no "Worktree was not found" and nothing else to download.
- It keeps its own sessions per project (saved in the project's workspace file) and starts them in the IDE terminal.
- Claude Code sessions keep their own conversation: the first start uses `claude --session-id <id>`, every later one `claude --resume <id>`.
- A session can also run another command line instead, e.g. `codex`, `gemini` or `aider`.
- New, rename and delete in the tool window; settings: the Claude Code command.
- New website link: worktree-app.pages.dev.

## 0.1.0 – first version

- Name: **Worktree AI Sessions** (Worktree was formerly omnisession). Default command `worktree`; the data folder `claude-session` and `CLAUDE_SESSION_HOME` stay.
- Tool window with Worktree projects and sessions; the open project comes first.
- Start a session in a new tab of the IDE terminal; double-click a project to open its most recent session; home screen from the toolbar.
- New session from the tool window (toolbar, context menu, or double-click a project without sessions): `projects add-session`, then `open`.
- The list updates by itself while the tool window is visible (changes made in the terminal appear); selection and expanded projects stay.
- Context menu on the list.
- Add the open folder to Worktree.
- Settings: command and data folder (WSL supported; folders opened as `\\wsl.localhost\…` are passed to Worktree as Linux paths).
- Shell-aware quoting for PowerShell, cmd and POSIX shells.
- Replaces the former `omnisession-<version>-dev.zip` package.
