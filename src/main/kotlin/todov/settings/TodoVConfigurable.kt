package todov.settings

import com.intellij.icons.AllIcons
import com.intellij.ide.todo.TodoConfiguration
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.options.Configurable
import com.intellij.openapi.options.ConfigurationException
import com.intellij.openapi.project.DumbAwareAction
import com.intellij.openapi.ui.ComboBox
import com.intellij.psi.search.TodoPattern
import com.intellij.ui.ColorChooserService
import com.intellij.ui.ColoredTableCellRenderer
import com.intellij.ui.JBIntSpinner
import com.intellij.ui.SimpleListCellRenderer
import com.intellij.ui.SimpleTextAttributes
import com.intellij.ui.TableUtil
import com.intellij.ui.ToolbarDecorator
import com.intellij.ui.components.JBLabel
import com.intellij.ui.dsl.builder.Align
import com.intellij.ui.dsl.builder.RightGap
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.layout.selectedValueIs
import com.intellij.ui.table.TableView
import com.intellij.util.ui.AbstractTableCellEditor
import com.intellij.util.ui.ColorIcon
import com.intellij.util.ui.ColumnInfo
import com.intellij.util.ui.ElementProducer
import com.intellij.util.ui.ListTableModel
import todov.core.MarkerPatterns
import todov.model.MarkerKind
import todov.model.MarkerSpec
import todov.model.PrioStyle
import java.awt.Color
import java.awt.Component
import java.awt.event.MouseEvent
import java.util.EventObject
import javax.swing.DefaultCellEditor
import javax.swing.JComponent
import javax.swing.JList
import javax.swing.JTable
import javax.swing.table.TableCellEditor
import javax.swing.table.TableCellRenderer
import kotlin.reflect.KMutableProperty1

/** Settings > Tools > TODO V: the marker order. */
class TodoVConfigurable : Configurable {
    private val model = ListTableModel<MarkerSpec>(
        MarkerColumn(),
        LabelColumn(),
        ColorColumn("Light theme", MarkerSpec::lightColor),
        ColorColumn("Dark theme", MarkerSpec::darkColor),
    )
    private var table: TableView<MarkerSpec>? = null
    private val gradientOpacitySpinner = JBIntSpinner(TodoVSettings.DEFAULT_GRADIENT_OPACITY, 0, TodoVSettings.MAX_PERCENT)
    private val gradientSizeSpinner = JBIntSpinner(TodoVSettings.DEFAULT_GRADIENT_SIZE, 0, TodoVSettings.MAX_PERCENT).apply {
        toolTipText = "Length of the gradient in percent of the Prio column width"
    }
    private val prioStyleCombo = ComboBox(PrioStyle.entries.toTypedArray()).apply {
        renderer = object : SimpleListCellRenderer<PrioStyle>() {
            override fun customize(list: JList<out PrioStyle>, value: PrioStyle?, index: Int, selected: Boolean, hasFocus: Boolean) {
                text = value?.displayName.orEmpty()
            }
        }
    }

    /** The TODO patterns of Settings > Editor > TODO, read when the page opens or resets. */
    private var registeredPatterns: Array<TodoPattern> = emptyArray()

    override fun getDisplayName(): String = "TODO V"

    override fun createComponent(): JComponent {
        val table = TableView(model).apply {
            putClientProperty("terminateEditOnFocusLost", true)
            setShowGrid(false)
        }
        this.table = table
        val decorator = ToolbarDecorator.createDecorator(table, object : ElementProducer<MarkerSpec> {
            override fun createElement() = MarkerSpec(MarkerKind.TODO_PATTERN, "", "", NEW_MARKER_COLOR, NEW_MARKER_COLOR)
            override fun canCreateElement() = true
        })
            .setRemoveActionUpdater { table.selectedObjects.none { it.kind == MarkerKind.CONFLICT } }
            .addExtraAction(object : DumbAwareAction("Reset to Defaults", "Restore the default markers and Prio colors", AllIcons.General.Reset) {
                override fun actionPerformed(e: AnActionEvent) {
                    TableUtil.stopEditing(table)
                    setValues(TodoVSettings.State())
                }
            })
        return panel {
            row {
                cell(decorator.createPanel()).align(Align.FILL)
            }.resizableRow()
            row("Prio colors:") {
                cell(prioStyleCombo)
                // Hidden, the spinners keep their values, and apply() stores them with every style.
                val gradient = prioStyleCombo.selectedValueIs(PrioStyle.GRADIENT)
                cell(gradientOpacitySpinner).label("Opacity:").gap(RightGap.SMALL).visibleIf(gradient)
                label("%").visibleIf(gradient)
                cell(gradientSizeSpinner).label("Size:").gap(RightGap.SMALL).visibleIf(gradient)
                label("%").visibleIf(gradient)
            }
            row {
                comment(
                    "TODO V sorts TODO items in this order. A warning icon marks a marker " +
                        "that matches no pattern in Settings | Editor | TODO.",
                )
            }
        }
    }

    override fun isModified(): Boolean {
        val settings = TodoVSettings.getInstance()
        return model.items != settings.markers ||
            selectedPrioStyle() != settings.prioStyle ||
            gradientOpacitySpinner.number != settings.gradientOpacity ||
            gradientSizeSpinner.number != settings.gradientSize
    }

    private fun selectedPrioStyle(): PrioStyle = prioStyleCombo.selectedItem as PrioStyle

    override fun apply() {
        table?.let { TableUtil.stopEditing(it) }
        val items = model.items
        if (items.any { it.kind == MarkerKind.TODO_PATTERN && it.pattern.isBlank() }) {
            throw ConfigurationException("Every row except Git conflict needs a marker.")
        }
        if (items.any { it.label.isBlank() }) {
            throw ConfigurationException("Every row needs a label for the Prio column.")
        }
        TodoVSettings.getInstance().markers = items
        TodoVSettings.getInstance().prioStyle = selectedPrioStyle()
        TodoVSettings.getInstance().gradientOpacity = gradientOpacitySpinner.number
        TodoVSettings.getInstance().gradientSize = gradientSizeSpinner.number
    }

    override fun reset() {
        registeredPatterns = TodoConfiguration.getInstance().todoPatterns
        setValues(TodoVSettings.getInstance().state)
    }

    /** Shows [state] in the page. The marker rows are copies, so editing them leaves [state] unchanged. */
    private fun setValues(state: TodoVSettings.State) {
        model.items = TodoVSettings.normalize(state.markers).toMutableList()
        prioStyleCombo.selectedItem = state.prioStyle
        gradientOpacitySpinner.number = state.gradientOpacity
        gradientSizeSpinner.number = state.gradientSize
    }

    override fun disposeUIResources() {
        table = null
    }

    private fun rowItem(table: JTable, row: Int): MarkerSpec = model.getItem(table.convertRowIndexToModel(row))

    private inner class MarkerColumn : ColumnInfo<MarkerSpec, String>("Marker") {
        private val renderer = object : ColoredTableCellRenderer() {
            override fun customizeCellRenderer(table: JTable, value: Any?, selected: Boolean, hasFocus: Boolean, row: Int, column: Int) {
                val marker = rowItem(table, row)
                if (marker.kind == MarkerKind.CONFLICT) {
                    append(CONFLICT_TEXT, SimpleTextAttributes.GRAYED_ATTRIBUTES)
                    return
                }
                append(marker.pattern)
                if (!MarkerPatterns.isRegistered(marker, registeredPatterns)) {
                    icon = AllIcons.General.Warning
                    toolTipText = "No pattern in Settings | Editor | TODO matches this marker, so it finds no TODO items."
                }
            }
        }

        override fun valueOf(item: MarkerSpec): String = if (item.kind == MarkerKind.CONFLICT) CONFLICT_TEXT else item.pattern

        override fun isCellEditable(item: MarkerSpec): Boolean = item.kind != MarkerKind.CONFLICT

        override fun setValue(item: MarkerSpec, value: String?) {
            item.pattern = value.orEmpty().trim()
        }

        override fun getRenderer(item: MarkerSpec): TableCellRenderer = renderer

        override fun getEditor(item: MarkerSpec): TableCellEditor {
            val literals = registeredPatterns.map { MarkerPatterns.literalOf(it.patternString) }.distinct()
            return DefaultCellEditor(ComboBox(literals.toTypedArray()).apply { isEditable = true })
        }
    }

    private class LabelColumn : ColumnInfo<MarkerSpec, String>("Label") {
        override fun valueOf(item: MarkerSpec): String = item.label

        override fun isCellEditable(item: MarkerSpec): Boolean = true

        override fun setValue(item: MarkerSpec, value: String?) {
            item.label = value.orEmpty().trim()
        }

        override fun getPreferredStringValue(): String = "Label__"
    }

    /** Edits the label color that [color] selects. */
    private class ColorColumn(name: String, private val color: KMutableProperty1<MarkerSpec, Int>) : ColumnInfo<MarkerSpec, Int>(name) {
        private val renderer = object : ColoredTableCellRenderer() {
            override fun customizeCellRenderer(table: JTable, value: Any?, selected: Boolean, hasFocus: Boolean, row: Int, column: Int) {
                val rgb = value as? Int ?: return
                icon = colorIcon(rgb)
                append(hex(rgb))
            }
        }

        override fun valueOf(item: MarkerSpec): Int = color.get(item)

        override fun isCellEditable(item: MarkerSpec): Boolean = true

        override fun setValue(item: MarkerSpec, value: Int?) {
            if (value != null) color.set(item, value)
        }

        override fun getRenderer(item: MarkerSpec): TableCellRenderer = renderer

        override fun getEditor(item: MarkerSpec): TableCellEditor = ColorCellEditor()

        override fun getPreferredStringValue(): String = "#RRGGBB____"
    }

    /** Opens the color chooser on a double click. The cell keeps showing the old color until the chooser closes. */
    private class ColorCellEditor : AbstractTableCellEditor() {
        private var rgb = 0

        override fun getCellEditorValue(): Any = rgb

        override fun isCellEditable(e: EventObject?): Boolean = e !is MouseEvent || e.clickCount >= 2

        override fun getTableCellEditorComponent(table: JTable, value: Any?, isSelected: Boolean, row: Int, column: Int): Component {
            rgb = value as? Int ?: 0
            // The chooser is modal. It opens after the table has installed this editor, so stopCellEditing can remove it.
            ApplicationManager.getApplication().invokeLater({
                val chosen = ColorChooserService.instance.showDialog(table, "Label Color", Color(rgb))
                if (chosen != null) {
                    rgb = chosen.rgb and RGB_MASK
                    stopCellEditing()
                } else {
                    cancelCellEditing()
                }
            }, ModalityState.stateForComponent(table))
            return JBLabel(hex(rgb), colorIcon(rgb), JBLabel.LEFT)
        }
    }

    private companion object {
        const val CONFLICT_TEXT = "Git conflict"
        const val NEW_MARKER_COLOR = 0x808080
        const val RGB_MASK = 0xFFFFFF
        const val COLOR_ICON_SIZE = 12

        fun hex(rgb: Int): String = "#%06X".format(rgb and RGB_MASK)

        fun colorIcon(rgb: Int) = ColorIcon(COLOR_ICON_SIZE, Color(rgb and RGB_MASK))
    }
}
