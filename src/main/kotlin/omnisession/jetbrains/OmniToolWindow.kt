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
import com.intellij.openapi.ui.SimpleToolWindowPanel
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.util.SystemInfo
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.openapi.wm.ex.ToolWindowManagerListener
import com.intellij.ui.ColoredTreeCellRenderer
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
import javax.swing.tree.DefaultMutableTreeNode
import javax.swing.tree.DefaultTreeModel
import javax.swing.tree.TreePath
import javax.swing.tree.TreeSelectionModel

const val WEBSITE = "https://omnisession.pages.dev"

/** Settings changed → every open omnisession window reloads. */
fun interface OmniListener {
    fun changed()
}

object OmniEvents {
    val TOPIC: Topic<OmniListener> = Topic.create("omnisession changed", OmniListener::class.java)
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

    init {
        tree.isRootVisible = false
        tree.showsRootHandles = true
        tree.selectionModel.selectionMode = TreeSelectionModel.SINGLE_TREE_SELECTION
        tree.cellRenderer = Renderer()
        tree.addMouseListener(object : MouseAdapter() {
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
            add(action("Home Screen", "Start the omnisession home screen in the IDE terminal", AllIcons.Nodes.HomeFolder) {
                TerminalLauncher.run(project, "omnisession", emptyList())
            })
            add(action("Refresh", "Read projects and sessions again", AllIcons.Actions.Refresh) { refresh() })
            addSeparator()
            add(action("Settings", "Command and data folder", AllIcons.General.Settings) {
                ShowSettingsUtil.getInstance().showSettingsDialog(project, OmniConfigurable::class.java)
            })
            add(action("Website", "omnisession website: download and guide", AllIcons.General.Web) { BrowserUtil.browse(WEBSITE) })
        }
        val toolbar = ActionManager.getInstance().createActionToolbar("OmnisessionToolbar", group, true)
        toolbar.targetComponent = this
        setToolbar(toolbar.component)
        setContent(ScrollPaneFactory.createScrollPane(tree, true))

        val bus = project.messageBus.connect(this)
        bus.subscribe(ToolWindowManagerListener.TOPIC, object : ToolWindowManagerListener {
            override fun toolWindowShown(toolWindow: ToolWindow) {
                if (toolWindow.id == toolWindowId) refresh()
            }
        })
        ApplicationManager.getApplication().messageBus.connect(this).subscribe(OmniEvents.TOPIC, OmniListener { refresh() })
        refresh()
    }

    override fun dispose() {
        disposed = true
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
            ApplicationManager.getApplication().invokeLater({ if (!disposed) show(snap) }, ModalityState.any())
        }
    }

    private fun show(snap: Snapshot) {
        val keep = (selected() as? Row.SessionRow)?.let { it.project.path to it.session.id }
        root.removeAllChildren()
        val empty = tree.emptyText.clear()
        when {
            !snap.found -> {
                empty.appendLine("omnisession was not found")
                empty.appendLine("Looked in: ${snap.home}", SimpleTextAttributes.GRAYED_ATTRIBUTES, null)
                empty.appendLine("Download omnisession", SimpleTextAttributes.LINK_ATTRIBUTES) { BrowserUtil.browse(WEBSITE) }
                empty.appendLine("Set the data folder", SimpleTextAttributes.LINK_ATTRIBUTES) {
                    ShowSettingsUtil.getInstance().showSettingsDialog(project, OmniConfigurable::class.java)
                }
            }
            snap.error != null -> {
                empty.appendLine("Could not read omnisession's data")
                empty.appendLine(snap.error, SimpleTextAttributes.GRAYED_ATTRIBUTES, null)
            }
            else -> fill(snap.projects)
        }
        model.reload()
        expandAndSelect(keep)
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
            tree.emptyText.appendLine("No omnisession projects yet")
        }
    }

    private fun expandAndSelect(keep: Pair<String, String>?) {
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i) as DefaultMutableTreeNode
            val row = child.userObject
            if (row is Row.ProjectRow && (row.current || root.childCount <= 2)) tree.expandPath(TreePath(child.path))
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
            is Row.ProjectRow -> TerminalLauncher.run(project, row.project.name, listOf("open", row.project.path))
            is Row.RegisterRow -> {
                TerminalLauncher.run(project, "omnisession", listOf("projects", "new", row.name, row.path))
                TerminalLauncher.notify(project, "Registering \"${row.name}\" in the terminal. Press Refresh when it is done.")
            }
            else -> {}
        }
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
                    toolTipText = r.project.path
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
                    append("Add this folder to omnisession", SimpleTextAttributes.LINK_ATTRIBUTES)
                    append("  ${r.name}", SimpleTextAttributes.GRAYED_ATTRIBUTES)
                    toolTipText = "Runs: omnisession projects new \"${r.name}\" \"${r.path}\""
                }
                is Row.InfoRow -> append(r.text, SimpleTextAttributes.GRAYED_ITALIC_ATTRIBUTES)
                null -> {}
            }
        }
    }
}
