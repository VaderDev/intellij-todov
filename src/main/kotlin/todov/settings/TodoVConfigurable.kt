package todov.settings

import com.intellij.openapi.options.Configurable
import javax.swing.JComponent
import javax.swing.JLabel

/** Settings > Tools > TODO V. */
class TodoVConfigurable : Configurable {
    override fun getDisplayName(): String = "TODO V"

    override fun createComponent(): JComponent = JLabel("Not implemented")

    override fun isModified(): Boolean = false

    override fun apply() {}
}
