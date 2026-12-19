package worktree.sessions

import com.intellij.icons.AllIcons
import com.intellij.openapi.Disposable
import com.intellij.openapi.actionSystem.ActionManager
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.options.ShowSettingsUtil
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.InputValidator
import com.intellij.openapi.ui.Messages
import com.intellij.openapi.ui.SimpleToolWindowPanel
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.openapi.util.Disposer
import com.intellij.openapi.wm.ToolWindow
import com.intellij.openapi.wm.ToolWindowFactory
import com.intellij.ui.CollectionListModel
import com.intellij.ui.ColoredListCellRenderer
import com.intellij.ui.PopupHandler
import com.intellij.ui.ScrollPaneFactory
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.components.JBList
import com.intellij.ui.components.JBRadioButton
import com.intellij.ui.components.JBTextField
import com.intellij.ui.content.ContentFactory
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import java.awt.event.KeyAdapter
import java.awt.event.KeyEvent
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.text.DateFormat
import java.util.Date
import javax.swing.JComponent
import javax.swing.JList
import javax.swing.ListSelectionModel

/** Display name of the plugin, tool window and settings page ("Worktree" alone is the Git feature of the IDE). */
const val PLUGIN_NAME = "Worktree AI Sessions"

class SessionsToolWindowFactory : ToolWindowFactory, DumbAware {
    override fun createToolWindowContent(project: Project, toolWindow: ToolWindow) {
        val panel = SessionsPanel(project)
        val content = ContentFactory.getInstance().createContent(panel, "", false)
        Disposer.register(content, panel)
        toolWindow.contentManager.addContent(content)
    }
}

/** The sessions of the open project: start, create, rename, delete. */
class SessionsPanel(private val project: Project) : SimpleToolWindowPanel(true, true), Disposable {

    private val store = SessionStore.get(project)
    private val model = CollectionListModel<Session>()
    private val list = JBList(model)
    private val reload: () -> Unit = {
        ApplicationManager.getApplication().invokeLater({ redraw() }, project.disposed)
    }

    init {
        list.selectionMode = ListSelectionModel.SINGLE_SELECTION
        list.cellRenderer = Renderer()
        list.emptyText.clear()
            .appendLine("No sessions in this project yet")
            .appendLine("New session…", SimpleTextAttributes.LINK_ATTRIBUTES) { newSession() }
        list.addMouseListener(object : MouseAdapter() {
            // Right-click selects the row first, so the context menu acts on it.
            override fun mousePressed(e: MouseEvent) {
                if (e.isPopupTrigger || e.button == MouseEvent.BUTTON3) {
                    val i = list.locationToIndex(e.point)
                    if (i >= 0 && list.getCellBounds(i, i)?.contains(e.point) == true) list.selectedIndex = i
                }
            }

            override fun mouseClicked(e: MouseEvent) {
                if (e.clickCount != 2 || e.button != MouseEvent.BUTTON1) return
                val i = list.locationToIndex(e.point)
                if (i < 0 || list.getCellBounds(i, i)?.contains(e.point) != true) return
                open(model.getElementAt(i))
                e.consume()
            }
        })
        list.addKeyListener(object : KeyAdapter() {
            override fun keyPressed(e: KeyEvent) {
                when (e.keyCode) {
                    KeyEvent.VK_ENTER -> list.selectedValue?.let { open(it) }
                    KeyEvent.VK_DELETE -> list.selectedValue?.let { delete(it) }
                    else -> return
                }
                e.consume()
            }
        })

        val group = DefaultActionGroup().apply {
            add(action("Open Session", "Start the selected session in the IDE terminal", AllIcons.Actions.Execute,
                enabled = { list.selectedValue != null }) { list.selectedValue?.let { open(it) } })
            add(action("New Session…", "Create a session in this project and start it", AllIcons.General.Add) { newSession() })
            add(action("Rename…", "Rename the selected session", AllIcons.Actions.Edit,
                enabled = { list.selectedValue != null }) { list.selectedValue?.let { rename(it) } })
            add(action("Delete", "Remove the selected session from this list", AllIcons.General.Remove,
                enabled = { list.selectedValue != null }) { list.selectedValue?.let { delete(it) } })
            addSeparator()
            add(action("Settings", "Claude Code command", AllIcons.General.Settings) {
                ShowSettingsUtil.getInstance().showSettingsDialog(project, SettingsPage::class.java)
            })
        }
        val toolbar = ActionManager.getInstance().createActionToolbar("WorktreeAiSessionsToolbar", group, true)
        toolbar.targetComponent = this
        setToolbar(toolbar.component)
        PopupHandler.installPopupMenu(list, group, "WorktreeAiSessionsPopup")
        setContent(ScrollPaneFactory.createScrollPane(list, true))

        store.onChange(reload)
        redraw()
    }

    override fun dispose() {
        store.removeListener(reload)
    }

    /** Redraws the list; the selected session stays selected. */
    private fun redraw() {
        val keep = list.selectedValue?.id
        model.replaceAll(store.sessions())
        val i = model.items.indexOfFirst { it.id == keep }
        if (i >= 0) list.selectedIndex = i
    }

    private fun open(s: Session) = TerminalLauncher.open(project, s)

    private fun newSession() {
        val dialog = NewSessionDialog(project)
        if (!dialog.showAndGet()) return
        val s = store.add(dialog.sessionName, dialog.command)
        list.setSelectedValue(s, true)
        open(s)
    }

    private fun rename(s: Session) {
        val name = Messages.showInputDialog(project, "New name of the session:", "Rename Session", null, s.name, NotBlank)
            ?.trim() ?: return
        store.rename(s, name)
    }

    private fun delete(s: Session) {
        val note = if (s.isClaude) "\n\nClaude Code keeps its conversation; only the entry in this list is removed." else ""
        val ok = Messages.showYesNoDialog(project, "Remove the session \"${s.name}\"?$note", "Delete Session", Messages.getQuestionIcon())
        if (ok == Messages.YES) store.remove(s)
    }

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

    private object NotBlank : InputValidator {
        override fun checkInput(inputString: String?) = !inputString.isNullOrBlank()
        override fun canClose(inputString: String?) = checkInput(inputString)
    }

    private class Renderer : ColoredListCellRenderer<Session>() {
        override fun customizeCellRenderer(list: JList<out Session>, value: Session?, index: Int, selected: Boolean, hasFocus: Boolean) {
            val s = value ?: return
            icon = AllIcons.Nodes.Console
            append(s.name)
            append("  " + if (s.isClaude) "Claude Code" else s.command, SimpleTextAttributes.GRAYED_ATTRIBUTES)
            val used = if (s.lastUsed > 0) DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(s.lastUsed))
                else "never used"
            append("  $used", SimpleTextAttributes.GRAYED_SMALL_ATTRIBUTES)
            toolTipText = "Double-click or Enter: open in the IDE terminal" +
                if (s.isClaude) " (continues this session's own Claude Code conversation)" else ""
        }
    }
}

/** Name of the new session and what it runs: Claude Code, or another command line (Codex, Gemini CLI, Aider, …). */
private class NewSessionDialog(project: Project) : DialogWrapper(project) {
    private val name = JBTextField()
    private val claude = JBRadioButton("Claude Code (own conversation per session)", true)
    private val other = JBRadioButton("Other command:")
    private val commandField = JBTextField().apply {
        emptyText.text = "e.g. codex, gemini, aider"
        isEnabled = false
    }

    val sessionName: String get() = name.text.trim()
    val command: String get() = if (other.isSelected) commandField.text.trim() else ""

    init {
        title = "New Session"
        other.addChangeListener { commandField.isEnabled = other.isSelected }
        init()
    }

    override fun createCenterPanel(): JComponent = panel {
        row("Name:") { cell(name).align(AlignX.FILL).focused().comment("e.g. Development, Bugfix login") }
        // The UI DSL puts radio buttons into its own button group; they must be added inside buttonsGroup.
        buttonsGroup {
            row { cell(claude) }
            row { cell(other); cell(commandField).align(AlignX.FILL) }
        }
    }

    override fun getPreferredFocusedComponent(): JComponent = name

    override fun doValidate(): ValidationInfo? = when {
        name.text.isBlank() -> ValidationInfo("Enter a name", name)
        other.isSelected && commandField.text.isBlank() -> ValidationInfo("Enter the command to run", commandField)
        other.isSelected && commandField.text.any { it == '\n' || it == '\r' } -> ValidationInfo("One line only", commandField)
        else -> null
    }
}
