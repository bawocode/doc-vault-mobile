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
    val Alert = icon("Alert", filled = false) { circleWithMark(exclamation = true) }
    val Info = icon("Info", filled = false) { circleWithMark(exclamation = false) }
    val Back = icon("Back", filled = false) { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) }
    val Search = icon("Search", filled = false) {
        moveTo(11f, 4f); arcToRelative(7f, 7f, 0f, true, true, 0f, 14f); arcToRelative(7f, 7f, 0f, true, true, 0f, -14f); close()
        moveTo(16f, 16f); lineTo(20f, 20f)
    }
    val Summary = icon("Summary", filled = false) { moveTo(5f, 7f); lineTo(19f, 7f); moveTo(5f, 12f); lineTo(19f, 12f); moveTo(5f, 17f); lineTo(14f, 17f) }
    val Lock = icon("Lock", filled = false) {
        moveTo(6f, 11f); lineTo(18f, 11f); lineTo(18f, 20f); lineTo(6f, 20f); close()
        moveTo(8.5f, 11f); lineTo(8.5f, 8f); arcToRelative(3.5f, 3.5f, 0f, false, true, 7f, 0f); lineTo(15.5f, 11f)
    }
    val Document = icon("Document", filled = false) {
        moveTo(7f, 3f); lineTo(14f, 3f); lineTo(18f, 7f); lineTo(18f, 21f); lineTo(7f, 21f); close()
        moveTo(14f, 3f); lineTo(14f, 7f); lineTo(18f, 7f)
        moveTo(10f, 12f); lineTo(15f, 12f); moveTo(10f, 16f); lineTo(15f, 16f)
    }
    val Add = icon("Add", filled = false) { moveTo(12f, 5f); lineTo(12f, 19f); moveTo(5f, 12f); lineTo(19f, 12f) }
    val Close = icon("Close", filled = false) { moveTo(6f, 6f); lineTo(18f, 18f); moveTo(18f, 6f); lineTo(6f, 18f) }
    val Check = icon("Check", filled = false) { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f) }
    /** Send a question: an arrow pointing up. */
    val Send = icon("Send", filled = false) { moveTo(12f, 19f); lineTo(12f, 5f); moveTo(6f, 11f); lineTo(12f, 5f); lineTo(18f, 11f) }
    val ThumbUp = icon("ThumbUp", filled = false) {
        moveTo(7f, 11f); lineTo(7f, 20f); lineTo(4f, 20f); lineTo(4f, 11f); close()
        moveTo(7f, 11f); lineTo(11f, 4f); arcToRelative(2f, 2f, 0f, false, true, 3f, 2f); lineTo(13f, 10f)
        lineTo(18.5f, 10f); arcToRelative(1.5f, 1.5f, 0f, false, true, 1.5f, 1.8f); lineTo(18.5f, 18.5f)
        arcToRelative(2f, 2f, 0f, false, true, -2f, 1.5f); lineTo(7f, 20f)
    }
    val ThumbDown = icon("ThumbDown", filled = false) {
        moveTo(7f, 13f); lineTo(7f, 4f); lineTo(4f, 4f); lineTo(4f, 13f); close()
        moveTo(7f, 13f); lineTo(11f, 20f); arcToRelative(2f, 2f, 0f, false, false, 3f, -2f); lineTo(13f, 14f)
        lineTo(18.5f, 14f); arcToRelative(1.5f, 1.5f, 0f, false, false, 1.5f, -1.8f); lineTo(18.5f, 5.5f)
        arcToRelative(2f, 2f, 0f, false, false, -2f, -1.5f); lineTo(7f, 4f)
    }
    val Folder = icon("Folder", filled = false) {
        moveTo(3f, 6f); lineTo(9f, 6f); lineTo(11f, 8f); lineTo(21f, 8f); lineTo(21f, 19f); lineTo(3f, 19f); close()
    }
    val Trash = icon("Trash", filled = false) {
        moveTo(4f, 7f); lineTo(20f, 7f); moveTo(9f, 7f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f)
        moveTo(6f, 7f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 7f)
    }
    // Photo: a frame with a mountain and sun.
    val Photo = icon("Photo", filled = false) {
        moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
        moveTo(4f, 16f); lineTo(9f, 11f); lineTo(13f, 15f); lineTo(15.5f, 12.5f); lineTo(20f, 17f)
        moveTo(15f, 8.5f); lineTo(15.1f, 8.5f)
    }
    // Scan: four corner brackets around a line.
    val Scan = icon("Scan", filled = false) {
        moveTo(4f, 9f); lineTo(4f, 4f); lineTo(9f, 4f); moveTo(15f, 4f); lineTo(20f, 4f); lineTo(20f, 9f)
        moveTo(20f, 15f); lineTo(20f, 20f); lineTo(15f, 20f); moveTo(9f, 20f); lineTo(4f, 20f); lineTo(4f, 15f)
        moveTo(7f, 12f); lineTo(17f, 12f)
    }
    val Star = icon("Star", filled = false) { starShape() }
    val StarFilled = icon("StarFilled", filled = true) { starShape() }
    /** A marker pen over a line: highlights and notes. */
    val Highlights = icon("Highlights", filled = false) {
        moveTo(14.5f, 4.5f); lineTo(19.5f, 9.5f); lineTo(11f, 18f); lineTo(6f, 18f); lineTo(6f, 13f); close()
        moveTo(4f, 21f); lineTo(20f, 21f)
    }
    val Chevron = icon("Chevron", filled = false) { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) }
    // Share: a box with an arrow leaving it (the system "share" glyph, platform-neutral).
    val Share = icon("Share", filled = false) {
        moveTo(12f, 15f); lineTo(12f, 3f); moveTo(7.5f, 7.5f); lineTo(12f, 3f); lineTo(16.5f, 7.5f)
        moveTo(8f, 10f); lineTo(5f, 10f); lineTo(5f, 21f); lineTo(19f, 21f); lineTo(19f, 10f); lineTo(16f, 10f)
    }
}

// Circle with "!" (alert) or "i" (info).
private fun PathBuilder.circleWithMark(exclamation: Boolean) {
    moveTo(12f, 3f); arcToRelative(9f, 9f, 0f, true, true, 0f, 18f); arcToRelative(9f, 9f, 0f, true, true, 0f, -18f); close()
    if (exclamation) { moveTo(12f, 7.5f); lineTo(12f, 13f); moveTo(12f, 16.5f); lineTo(12f, 16.6f) }
    else { moveTo(12f, 11f); lineTo(12f, 16.5f); moveTo(12f, 7.5f); lineTo(12f, 7.6f) }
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

// Five-pointed star (favourites).
private fun PathBuilder.starShape() {
    moveTo(12.0f, 3.1f); lineTo(14.35f, 9.36f); lineTo(21.04f, 9.66f); lineTo(15.8f, 13.84f); lineTo(17.58f, 20.29f); lineTo(12.0f, 16.6f); lineTo(6.42f, 20.29f); lineTo(8.2f, 13.84f); lineTo(2.96f, 9.66f); lineTo(9.65f, 9.36f); close()
}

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
