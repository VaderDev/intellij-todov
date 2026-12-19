package todov.ui

import com.intellij.ui.JBColor
import com.intellij.util.ui.JBUI
import java.awt.Color
import java.awt.Component
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.RenderingHints
import java.awt.geom.RoundRectangle2D
import javax.swing.Icon

/** A rounded square filled with [color]. Follows the IDE zoom. */
class MarkerBadgeIcon(private val color: Color) : Icon {
    override fun getIconWidth(): Int = JBUI.scale(SIZE)

    override fun getIconHeight(): Int = JBUI.scale(SIZE)

    override fun paintIcon(c: Component?, g: Graphics, x: Int, y: Int) {
        val g2 = g.create() as Graphics2D
        try {
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            g2.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE)
            val size = iconWidth.toFloat()
            val arc = JBUI.scale(ARC).toFloat()
            // Inset by half a pixel so that the outline stroke stays inside the icon bounds.
            val shape = RoundRectangle2D.Float(x + 0.5f, y + 0.5f, size - 1f, size - 1f, arc, arc)
            g2.color = color
            g2.fill(shape)
            g2.color = OUTLINE
            g2.draw(shape)
        } finally {
            g2.dispose()
        }
    }

    companion object {
        private const val SIZE = 10
        private const val ARC = 4

        /** Keeps light badges visible on light themes and dark badges on dark themes. */
        private val OUTLINE = JBColor(Color(0, 0, 0, 0x50), Color(255, 255, 255, 0x50))

        /** [rgb] is 0xRRGGBB. */
        fun of(rgb: Int): MarkerBadgeIcon = MarkerBadgeIcon(Color(rgb and 0xFFFFFF))
    }
}
