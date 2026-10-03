package app.docvault.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Navigation icons: one outline family, 2 px stroke, rounded caps (DS-2). Filled variants are used
 * for the selected tab on iOS (HO-2). Ask is a plain speech bubble, not a spark (no "AI theming").
 */
object DvIcons {
    val Library = icon("Library", filled = false) { libraryShape() }
    val LibraryFilled = icon("LibraryFilled", filled = true) { libraryShape() }
    val Categories = icon("Categories", filled = false) { categoriesShape() }
    val CategoriesFilled = icon("CategoriesFilled", filled = true) { categoriesShape() }
    val Ask = icon("Ask", filled = false) { askShape() }
    val AskFilled = icon("AskFilled", filled = true) { askShape() }
    val Profile = icon("Profile", filled = false) { profileShape() }
    val ProfileFilled = icon("ProfileFilled", filled = true) { profileShape() }
}

private fun icon(name: String, filled: Boolean, shape: PathBuilder.() -> Unit): ImageVector =
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).path(
        fill = if (filled) SolidColor(Color.Black) else null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = 2f,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
        pathBuilder = shape,
    ).build()

// Three stacked documents.
private fun PathBuilder.libraryShape() {
    moveTo(5f, 4f); lineTo(9f, 4f); lineTo(9f, 20f); lineTo(5f, 20f); close()
    moveTo(11f, 4f); lineTo(15f, 4f); lineTo(15f, 20f); lineTo(11f, 20f); close()
    moveTo(17.2f, 4.6f); lineTo(20.6f, 5.6f); lineTo(17.8f, 19.8f); lineTo(14.6f, 19.0f); close()
}

// 2x2 grid of rounded tiles.
private fun PathBuilder.categoriesShape() {
    for ((x, y) in listOf(4f to 4f, 13f to 4f, 4f to 13f, 13f to 13f)) {
        moveTo(x + 1.5f, y); lineTo(x + 5.5f, y)
        arcToRelative(1.5f, 1.5f, 0f, false, true, 1.5f, 1.5f); lineTo(x + 7f, y + 5.5f)
        arcToRelative(1.5f, 1.5f, 0f, false, true, -1.5f, 1.5f); lineTo(x + 1.5f, y + 7f)
        arcToRelative(1.5f, 1.5f, 0f, false, true, -1.5f, -1.5f); lineTo(x, y + 1.5f)
        arcToRelative(1.5f, 1.5f, 0f, false, true, 1.5f, -1.5f); close()
    }
}

// Speech bubble with a tail.
private fun PathBuilder.askShape() {
    moveTo(6f, 4f); lineTo(18f, 4f)
    arcToRelative(3f, 3f, 0f, false, true, 3f, 3f); lineTo(21f, 14f)
    arcToRelative(3f, 3f, 0f, false, true, -3f, 3f); lineTo(11f, 17f)
    lineTo(6f, 21f); lineTo(6f, 17f)
    arcToRelative(3f, 3f, 0f, false, true, -3f, -3f); lineTo(3f, 7f)
    arcToRelative(3f, 3f, 0f, false, true, 3f, -3f); close()
}

// Head and shoulders.
private fun PathBuilder.profileShape() {
    moveTo(12f, 4f)
    arcToRelative(4f, 4f, 0f, true, true, 0f, 8f)
    arcToRelative(4f, 4f, 0f, true, true, 0f, -8f); close()
    moveTo(4f, 21f)
    curveTo(4f, 17.5f, 7.6f, 15f, 12f, 15f)
    curveTo(16.4f, 15f, 20f, 17.5f, 20f, 21f); close()
}
