package com.nelsul.easylife.shared

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/**
 * A line icon in the app's style (24×24, round strokes), standing in for an SF Symbol: one or more
 * SVG path strings. Tint it with `Icon(icon, null, tint = Theme.muted)`. A feature that needs more
 * icons makes them with this in its own module (keep [AppIcons] for the ones several features share).
 */
fun lineIcon(name: String, vararg paths: String, filled: Boolean = false, stroke: Float = 2f): ImageVector =
	ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
		paths.forEach { d ->
			addPath(
				pathData = PathParser().parsePathString(d).toNodes(),
				fill = if (filled) SolidColor(Color.Black) else null,
				stroke = if (filled) null else SolidColor(Color.Black),
				strokeLineWidth = stroke,
				strokeLineCap = StrokeCap.Round,
				strokeLineJoin = StrokeJoin.Round,
			)
		}
	}.build()

/** The shared icons, named after the SF Symbols the iOS app uses. */
object AppIcons {
	/** house */
	val house = lineIcon("house", "M4 10.5L12 4l8 6.5V20h-5v-6H9v6H4z")
	/** checklist */
	val checklist = lineIcon("checklist", "M4 6.5l1.5 1.5L8 5.5M4 12.5l1.5 1.5L8 11.5M4 18.5l1.5 1.5L8 17.5", "M11 7h9M11 13h9M11 19h9")
	/** doc.text.viewfinder: the receipt reader */
	val receiptReader = lineIcon("receiptReader", "M4 8V5a1 1 0 0 1 1-1h3M16 4h3a1 1 0 0 1 1 1v3M20 16v3a1 1 0 0 1-1 1h-3M8 20H5a1 1 0 0 1-1-1v-3", "M9 9h6M9 12h6M9 15h4")
	/** shippingbox: the stock */
	val box = lineIcon("box", "M3.5 7.5L12 3l8.5 4.5v9L12 21l-8.5-4.5z", "M3.5 7.5L12 12l8.5-4.5M12 12v9")
	/** fork.knife: recipes */
	val forkKnife = lineIcon("forkKnife", "M6 3v6a2.5 2.5 0 0 0 5 0V3M8.5 3v18", "M17.5 21V3c-2 1.2-3.5 3.8-3.5 7.5V14h3.5")
	val plus = lineIcon("plus", "M12 5v14M5 12h14")
	val close = lineIcon("close", "M6 6l12 12M18 6L6 18")
	val back = lineIcon("back", "M15 5l-7 7 7 7")
	/** chevron.right */
	val chevron = lineIcon("chevron", "M9 5l7 7-7 7")
	/** chevron.down */
	val chevronDown = lineIcon("chevronDown", "M6 9l6 6 6-6")
	val check = lineIcon("check", "M5 12.5l4.5 4.5L19 7.5")
	/** camera */
	val camera = lineIcon("camera", "M4 8h3l2-3h6l2 3h3v11H4z", "M15.5 13a3.5 3.5 0 1 1-7 0a3.5 3.5 0 1 1 7 0")
	/** photo */
	val photo = lineIcon("photo", "M3 5h18v14H3z", "M10.8 10a1.8 1.8 0 1 1-3.6 0a1.8 1.8 0 1 1 3.6 0", "M21 16l-5-5-9 8")
	/** qrcode */
	val qr = lineIcon("qr", "M3 3h7v7H3z", "M14 3h7v7h-7z", "M3 14h7v7H3z", "M14 14h3v3h-3zM18 18h3v3h-3z")
	val trash = lineIcon("trash", "M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13")
	/** pencil */
	val edit = lineIcon("edit", "M4 20h4L19 9l-4-4L4 16z", "M13.5 6.5l4 4")
	/** magnifyingglass */
	val search = lineIcon("search", "M17 10.5a6.5 6.5 0 1 1-13 0a6.5 6.5 0 1 1 13 0", "M15.2 15.2L20 20")
	/** person.badge.plus */
	val invite = lineIcon("invite", "M12.5 8a3.5 3.5 0 1 1-7 0a3.5 3.5 0 1 1 7 0", "M3 20c0-3.3 2.7-6 6-6s6 2.7 6 6M19 8v6M16 11h6")
	/** person.2 */
	val people = lineIcon("people", "M12 8a3.5 3.5 0 1 1-7 0a3.5 3.5 0 1 1 7 0", "M2.5 20c0-3.3 2.7-6 6-6s6 2.7 6 6", "M15.5 4.6a3.5 3.5 0 0 1 0 6.8M17.5 14.3c2.3.8 4 3 4 5.7")
	/** cart */
	val cart = lineIcon("cart", "M3 4h2.5l2.2 11h10.6L20.5 7H7", "M10 19.5a1 1 0 1 1-2 0a1 1 0 1 1 2 0M18 19.5a1 1 0 1 1-2 0a1 1 0 1 1 2 0")
	/** sparkles: AI */
	val sparkles = lineIcon("sparkles", "M10 4l1.6 4.4L16 10l-4.4 1.6L10 16l-1.6-4.4L4 10l4.4-1.6z", "M18 3v4M16 5h4M18 15v4M16 17h4")
	/** gearshape */
	val settings = lineIcon("settings", "M15 12a3 3 0 1 1-6 0a3 3 0 1 1 6 0", "M12 3v2.5M12 18.5V21M3 12h2.5M18.5 12H21M5.6 5.6l1.8 1.8M16.6 16.6l1.8 1.8M5.6 18.4l1.8-1.8M16.6 7.4l1.8-1.8")
	/** doc.text.magnifyingglass: a receipt waiting for review */
	val receipt = lineIcon("receipt", "M6 3h9l4 4v14H6z", "M9 9h6M9 13h6M9 17h3")
	/** link */
	val link = lineIcon("link", "M10 14a4 4 0 0 0 5.7 0l3-3a4 4 0 0 0-5.7-5.7l-1 1", "M14 10a4 4 0 0 0-5.7 0l-3 3a4 4 0 0 0 5.7 5.7l1-1")
	/** square.and.arrow.up */
	val share = lineIcon("share", "M12 3v12M7 8l5-5 5 5", "M5 13v6a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-6")
	/** exclamationmark.triangle */
	val warning = lineIcon("warning", "M12 4L2.5 20h19z", "M12 10v4.5M12 17.5v.01")
}
