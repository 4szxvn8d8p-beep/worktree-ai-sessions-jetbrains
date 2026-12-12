package omnisession.jetbrains

import com.intellij.icons.AllIcons
import com.intellij.ide.BrowserUtil
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.InputValidator
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.SimpleToolWindowPanel
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ex.ToolWindowManagerListener
import com.intellij.ui.ColoredTreeCellRenderer
import com.intellij.ui.PopupHandler
import com.intellij.ui.ScrollPaneFactory
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.content.ContentFactory
import com.intellij.ui.treeStructure.Tree
import com.intellij.util.messages.Topic
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.nio.file.Path
import javax.swing.JTree
import javax.swing.Timer
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel
import javax.swing.tree.TreePath
import javax.swing.tree.TreeSelectionModel

/** Display name of the plugin, tool window and settings page ("Worktree" alone is the Git feature of the IDE). */
const val PLUGIN_NAME = "Worktree AI Sessions"

// Open point: the website may move with the rename to Worktree.
const val WEBSITE = "https://worktree-app.pages.dev"

/** Settings changed → every open Worktree window reloads. */
fun interface OmniListener {
    fun changed()
}

object OmniEvents {
    val TOPIC: Topic<OmniListener> = Topic.create("worktree ai sessions changed", OmniListener::class.java)
    fun changed() = ApplicationManager.getApplication().messageBus.syncPublisher(TOPIC).changed()
}

class OmniToolWindowFactory : ToolWindowFactory, DumbAware {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = OmniPanel(project, toolWindow.id)
        val content = ContentFactory.getInstance().createContent(panel, "", false)
        Disposer.register(content, panel)
        toolWindow.contentManager.addContent(content)
    }
}

/** What a tree row stands for. */
private sealed class Row {
    data class ProjectRow(val project: OmniProject, val current: Boolean) : Row()
    data class SessionRow(val project: OmniProject, val session: OmniSession) : Row()
    data class RegisterRow(val path: String, val name: String) : Row()
    data class InfoRow(val text: String) : Row()
}

/** The data read on a background thread for one refresh. */
private data class Snapshot(val home: Path, val found: Boolean, val projects: List<OmniProject>, val error: String?)

class OmniPanel(private val project: Project, private val toolWindowId: String) : SimpleToolWindowPanel(true, true), Disposable {

    private val root = DefaultMutableTreeNode()
    private val model = DefaultTreeModel(root)
    private val tree = Tree(model)
    @Volatile private var disposed = false
    /** Last snapshot shown: an unchanged one is not drawn again (keeps selection, expansion and scroll position). */
    private var shown: Snapshot? = null
    /** Reads the data folder again every few seconds while the window is visible, so changes made in the terminal appear. */
    private val poll = Timer(POLL_MS) { if (isShowing) refresh() }

    init {
        tree.isRootVisible = false
        tree.showsRootHandles = true
        tree.selectionModel.selectionMode = TreeSelectionModel.SINGLE_TREE_SELECTION
        tree.cellRenderer = Renderer()
        tree.addMouseListener(object : MouseAdapter() {
            // Right-click selects the row first, so the context menu acts on it.
            override fun mousePressed(e: MouseEvent) {
                if (e.isPopupTrigger || e.button == MouseEvent.BUTTON3) {
                    tree.getPathForLocation(e.x, e.y)?.let { tree.selectionPath = it }
                }
            }

            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount != 2 || e.button != MouseEvent.BUTTON1) return
                val path = tree.getPathForLocation(e.x, e.y) ?: return
                tree.selectionPath = path
                activate(rowOf(path))
                e.consume()
            }
        })
        tree.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                if (e.keyCode == KeyEvent.VK_ENTER) {
                    activate(selected())
                    e.consume()
                }
            }
        })

        val group = DefaultActionGroup().apply {
            add(action("Open Session", "Start the selected session in the IDE terminal", AllIcons.Actions.Execute,
                enabled = { selected() is Row.SessionRow || selected() is Row.ProjectRow }) { activate(selected()) })
            add(action("New Session…", "Create a session in the selected project (or this project) and start it", AllIcons.General.Add,
                enabled = { targetProject() != null }) { targetProject()?.let { newSession(it) } })
            add(action("Home Screen", "Start the Worktree home screen in the IDE terminal", AllIcons.Nodes.HomeFolder) {
                TerminalLauncher.run(project, "Worktree", emptyList())
            })
            add(action("Refresh", "Read projects and sessions again", AllIcons.Actions.Refresh) { refresh() })
            addSeparator()
            add(action("Settings", "Command and data folder", AllIcons.General.Settings) {
                ShowSettingsUtil.getInstance().showSettingsDialog(project, OmniConfigurable::class.java)
            })
            add(action("Website", "Worktree website: download and guide", AllIcons.General.Web) { BrowserUtil.browse(WEBSITE) })
        }
        val toolbar = ActionManager.getInstance().createActionToolbar("WorktreeAiSessionsToolbar", group, true)
        toolbar.targetComponent = this
        setToolbar(toolbar.component)
        PopupHandler.installPopupMenu(tree, group, "WorktreeAiSessionsPopup")
        setContent(ScrollPaneFactory.createScrollPane(tree, true))

        val bus = project.messageBus.connect(this)
        bus.subscribe(ToolWindowManagerListener.TOPIC, object : ToolWindowManagerListener {
            override fun toolWindowShown(toolWindow: ToolWindow) {
                if (toolWindow.id == toolWindowId) refresh()
            }
        })
        ApplicationManager.getApplication().messageBus.connect(this).subscribe(OmniEvents.TOPIC, OmniListener { refresh() })
        poll.start()
        refresh()
    }

    override fun dispose() {
        disposed = true
        poll.stop()
    }

    /** Reads the data folder off the UI thread, then rebuilds the tree. */
    fun refresh() {
        val settings = OmniSettings.get()
        ApplicationManager.getApplication().executeOnPooledThread {
            val data = settings.data()
            val snap = try {
                if (data.exists()) Snapshot(data.home, true, data.projects(), null) else Snapshot(data.home, false, emptyList(), null)
            } catch (e: Exception) {
                Snapshot(data.home, true, emptyList(), e.message ?: e.javaClass.simpleName)
            }
            ApplicationManager.getApplication().invokeLater({ if (!disposed && snap != shown) show(snap) }, ModalityState.any())
        }
    }

    private fun show(snap: Snapshot) {
        shown = snap
        val keep = (selected() as? Row.SessionRow)?.let { it.project.path to it.session.id }
        val expanded = (0 until root.childCount).mapNotNull { i ->
            val child = root.getChildAt(i) as DefaultMutableTreeNode
            (child.userObject as? Row.ProjectRow)?.project?.path?.takeIf { tree.isExpanded(TreePath(child.path)) }
        }.toSet()
        val first = root.childCount == 0
        root.removeAllChildren()
        val empty = tree.emptyText.clear()
        when {
            !snap.found -> {
                empty.appendLine("Worktree was not found")
                empty.appendLine("Looked in: ${snap.home}", SimpleTextAttributes.GRAYED_ATTRIBUTES, null)
                empty.appendLine("Download Worktree", SimpleTextAttributes.LINK_ATTRIBUTES) { BrowserUtil.browse(WEBSITE) }
                empty.appendLine("Set the data folder", SimpleTextAttributes.LINK_ATTRIBUTES) {
                    ShowSettingsUtil.getInstance().showSettingsDialog(project, OmniConfigurable::class.java)
                }
            }
            snap.error != null -> {
                empty.appendLine("Could not read Worktree's data")
                empty.appendLine(snap.error, SimpleTextAttributes.GRAYED_ATTRIBUTES, null)
            }
            else -> fill(snap.projects)
        }
        model.reload()
        expandAndSelect(keep, expanded, first)
    }

    private fun fill(projects: List<OmniProject>) {
        val base = project.basePath
        val current = projects.firstOrNull { OmniData.samePath(it.path, base, SystemInfo.isWindows) }
        if (current == null && base != null) {
            root.add(DefaultMutableTreeNode(Row.RegisterRow(base, project.name)))
        }
        val ordered = listOfNotNull(current) + projects.filter { it !== current }
        for (p in ordered) {
            val node = DefaultMutableTreeNode(Row.ProjectRow(p, p === current))
            if (p.sessions.isEmpty()) {
                node.add(DefaultMutableTreeNode(Row.InfoRow("No sessions yet – double-click the project to create one")))
            }
            p.sessions.forEach { node.add(DefaultMutableTreeNode(Row.SessionRow(p, it))) }
            root.add(node)
        }
        if (projects.isEmpty()) {
            tree.emptyText.appendLine("No Worktree projects yet")
        }
    }

    private fun expandAndSelect(keep: Pair<String, String>?, expanded: Set<String>, first: Boolean) {
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i) as DefaultMutableTreeNode
            val row = child.userObject
            if (row is Row.ProjectRow &&
                (row.project.path in expanded || (first && (row.current || root.childCount <= 2)))
            ) tree.expandPath(TreePath(child.path))
            if (keep != null) {
                for (j in 0 until child.childCount) {
                    val s = (child.getChildAt(j) as DefaultMutableTreeNode)
                    val r = s.userObject
                    if (r is Row.SessionRow && r.project.path == keep.first && r.session.id == keep.second) {
                        val tp = TreePath(s.path)
                        tree.expandPath(tp.parentPath)
                        tree.selectionPath = tp
                    }
                }
            }
        }
    }

    private fun activate(row: Row?) {
        when (row) {
            is Row.SessionRow -> TerminalLauncher.run(project, row.session.name, listOf("open", row.project.path, row.session.id))
            // Worktree has no project screen to start by command: open the most recent session, or create the first one.
            is Row.ProjectRow -> {
                val newest = row.project.sessions.firstOrNull()
                if (newest == null) newSession(row.project)
                else TerminalLauncher.run(project, newest.name, listOf("open", row.project.path, newest.id))
            }
            is Row.InfoRow -> targetProject()?.let { newSession(it) }
            is Row.RegisterRow -> {
                TerminalLauncher.run(project, "Worktree", listOf("projects", "new", row.name, row.path))
                TerminalLauncher.notify(project, "Registering \"${row.name}\" in the terminal. Press Refresh when it is done.")
            }
            else -> {}
        }
    }

    /** The project a new session goes into: the selected one, else the open project if it is registered. */
    private fun targetProject(): OmniProject? = when (val r = selected()) {
        is Row.ProjectRow -> r.project
        is Row.SessionRow -> r.project
        is Row.InfoRow -> (tree.selectionPath?.parentPath?.lastPathComponent as? DefaultMutableTreeNode)
            ?.let { (it.userObject as? Row.ProjectRow)?.project }
        else -> shown?.projects?.firstOrNull { OmniData.samePath(it.path, project.basePath, SystemInfo.isWindows) }
    }

    /** Asks for a name, then `worktree projects add-session <project> <name>` and `worktree open <project> <name>`. */
    private fun newSession(p: OmniProject) {
        val name = Messages.showInputDialog(
            project,
            "Name of the new session in \"${p.name}\" (e.g. Development, Bugfix login).\n" +
                "Mode and skills can be changed later in Worktree.",
            "New Worktree Session", null, "",
            object : InputValidator {
                override fun checkInput(inputString: String?) = !inputString.isNullOrBlank()
                override fun canClose(inputString: String?) = checkInput(inputString)
            },
        )?.trim() ?: return
        TerminalLauncher.runAll(project, name, listOf(
            listOf("projects", "add-session", p.path, name),
            listOf("open", p.path, name),
        ))
    }

    private fun rowOf(path: TreePath?): Row? = (path?.lastPathComponent as? DefaultMutableTreeNode)?.userObject as? Row
    private fun selected(): Row? = rowOf(tree.selectionPath)

    private fun action(
        text: String, description: String, icon: javax.swing.Icon,
        enabled: () -> Boolean = { true }, run: () -> Unit,
    ) = object : DumbAwareAction(text, description, icon) {
        override fun actionPerformed(e: AnActionEvent) = run()
        override fun update(e: AnActionEvent) {
            e.presentation.isEnabled = enabled()
        }
        override fun getActionUpdateThread() = ActionUpdateThread.EDT
    }

    private companion object {
        const val POLL_MS = 4000
    }

    private class Renderer : ColoredTreeCellRenderer() {
        override fun customizeCellRenderer(
            tree: JTree, value: Any?, selected: Boolean, expanded: Boolean, leaf: Boolean, row: Int, hasFocus: Boolean,
        ) {
            when (val r = (value as? DefaultMutableTreeNode)?.userObject as? Row) {
                is Row.ProjectRow -> {
                    icon = AllIcons.Nodes.Folder
                    append(r.project.name, if (r.current) SimpleTextAttributes.REGULAR_BOLD_ATTRIBUTES else SimpleTextAttributes.REGULAR_ATTRIBUTES)
                    if (r.current) append("  this project", SimpleTextAttributes.GRAYED_BOLD_ATTRIBUTES)
                    val n = r.project.sessions.size
                    append("  $n session${if (n == 1) "" else "s"}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
                    toolTipText = r.project.path + if (r.project.sessions.isEmpty()) " – double-click: create the first session"
                        else " – double-click: open the most recent session"
                }
                is Row.SessionRow -> {
                    icon = AllIcons.Nodes.Console
                    append(r.session.name)
                    if (r.session.mode.isNotBlank()) append("  ${r.session.mode}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
                    append("  " + if (r.session.neverUsed) "never used" else r.session.lastUsed, SimpleTextAttributes.GRAYED_SMALL_ATTRIBUTES)
                    toolTipText = "Double-click or Enter: open this session in the IDE terminal"
                }
                is Row.RegisterRow -> {
                    icon = AllIcons.General.Add
                    append("Add this folder to Worktree", SimpleTextAttributes.LINK_ATTRIBUTES)
                    append("  ${r.name}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
                    toolTipText = "Runs: worktree projects new \"${r.name}\" \"${r.path}\""
                }
                is Row.InfoRow -> append(r.text, SimpleTextAttributes.GRAYED_ITALIC_ATTRIBUTES)
                null -> {}
            }
        }
    }
}
