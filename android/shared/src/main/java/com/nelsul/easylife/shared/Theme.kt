package com.nelsul.easylife.shared

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.nelsul.easylife.core.AppLanguage

/** A colour that follows light and dark mode (iOS `Color(light:dark:)`). */
@Immutable
data class Dyn(val light: Color, val dark: Color) {
	/** From 0xRRGGBB values, like iOS's `Color(light: 0xF4F7F5, dark: 0x0F1513)`. */
	constructor(light: Int, dark: Int) : this(Color(light or OPAQUE), Color(dark or OPAQUE))

	@Composable
	@ReadOnlyComposable
	fun current(): Color = if (LocalDark.current) dark else light
}

private const val OPAQUE = 0xFF shl 24

/** Whether the app is showing its dark theme (follows the phone, like iOS). */
val LocalDark = staticCompositionLocalOf { false }

/**
 * The approved look: light green and light blue, light and dark (AGENTS.md, "Design"), 1:1 with
 * `ios/EasyLife/UI/Theme.swift`. Read in composables: `Theme.bg`, `Theme.accent`.
 */
object Theme {
	val Bg = Dyn(0xF4F7F5, 0x0F1513)
	val Card = Dyn(0xFFFFFF, 0x18211D)
	val Text = Dyn(0x17211C, 0xE8F0EC)
	val Muted = Dyn(0x5B6B63, 0x9AAEA4)
	val Divider = Dyn(0xEDF1EF, 0x24302B)
	val Field = Dyn(0xE6ECE9, 0x222D28)
	val Accent = Dyn(0x2F7A57, 0x8FD4B2)
	val OnAccent = Dyn(0xFFFFFF, 0x0F1513)
	val Mint = Dyn(0xCFEBDD, 0x1E3A2D)
	val MintInk = Dyn(0x1F5A3F, 0xA9E2C6)
	val Sky = Dyn(0xD6E8F7, 0x1C2D3C)
	val SkyInk = Dyn(0x2B5F8C, 0xA9CDEE)
	val Warn = Dyn(0xA34A14, 0xF0B080)
	/** The soft orange behind "Expired" and "Expiring" (StockRow's badge). */
	val WarnTint = Dyn(0xFBE7D6, 0x3B2A1C)
	/** iOS's system red: destructive buttons (`role: .destructive`). */
	val Destructive = Dyn(0xFF3B30, 0xFF453A)

	val bg: Color @Composable @ReadOnlyComposable get() = Bg.current()
	val card: Color @Composable @ReadOnlyComposable get() = Card.current()
	val text: Color @Composable @ReadOnlyComposable get() = Text.current()
	val muted: Color @Composable @ReadOnlyComposable get() = Muted.current()
	val divider: Color @Composable @ReadOnlyComposable get() = Divider.current()
	val field: Color @Composable @ReadOnlyComposable get() = Field.current()
	/** The accent: buttons and the selected tab. */
	val accent: Color @Composable @ReadOnlyComposable get() = Accent.current()
	val onAccent: Color @Composable @ReadOnlyComposable get() = OnAccent.current()
	val mint: Color @Composable @ReadOnlyComposable get() = Mint.current()
	val mintInk: Color @Composable @ReadOnlyComposable get() = MintInk.current()
	val sky: Color @Composable @ReadOnlyComposable get() = Sky.current()
	val skyInk: Color @Composable @ReadOnlyComposable get() = SkyInk.current()
	val warn: Color @Composable @ReadOnlyComposable get() = Warn.current()
	val warnTint: Color @Composable @ReadOnlyComposable get() = WarnTint.current()
	val destructive: Color @Composable @ReadOnlyComposable get() = Destructive.current()
}

/**
 * The app's type: Nunito for titles and numbers, Inter for text (both SIL OFL, variable fonts in
 * res/font). Sizes are in sp, so they follow the person's font size (iOS Dynamic Type).
 * `Text("Hi", style = Type.display(32), color = Theme.text)`.
 */
object Type {
	private val weights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold, FontWeight.ExtraBold, FontWeight.Black)

	private fun family(res: Int) = FontFamily(
		weights.map { w -> Font(res, weight = w, variationSettings = FontVariation.Settings(FontVariation.weight(w.weight))) },
	)

	val nunito: FontFamily = family(R.font.nunito)
	val inter: FontFamily = family(R.font.inter)

	/** Headings and numbers: Nunito, extra bold (iOS `.heavy`) unless said. */
	fun display(size: TextUnit, weight: FontWeight = FontWeight.ExtraBold): TextStyle = TextStyle(fontFamily = nunito, fontWeight = weight, fontSize = size)

	fun display(size: Int, weight: FontWeight = FontWeight.ExtraBold): TextStyle = display(size.sp, weight)

	/** Text: Inter, regular unless said. */
	fun text(size: TextUnit, weight: FontWeight = FontWeight.Normal): TextStyle = TextStyle(fontFamily = inter, fontWeight = weight, fontSize = size)

	fun text(size: Int, weight: FontWeight = FontWeight.Normal): TextStyle = text(size.sp, weight)
}

/**
 * The app's theme around every screen: light or dark with the phone, Material's colours mapped to the
 * app's for the system pieces (dialogs, pickers, text selection), and the language. When the person
 * picks another language in Settings, everything under this recomposes from scratch with it.
 */
@Composable
fun EasyLifeTheme(content: @Composable () -> Unit) {
	val dark = isSystemInDarkTheme()
	val language by AppLanguage.chosen.collectAsState()
	val scheme = if (dark) {
		darkColorScheme(
			primary = Theme.Accent.dark, onPrimary = Theme.OnAccent.dark, background = Theme.Bg.dark, onBackground = Theme.Text.dark,
			surface = Theme.Card.dark, onSurface = Theme.Text.dark, surfaceContainerHigh = Theme.Card.dark, onSurfaceVariant = Theme.Muted.dark,
			secondaryContainer = Theme.Mint.dark, onSecondaryContainer = Theme.MintInk.dark, error = Theme.Warn.dark, outline = Theme.Muted.dark,
		)
	} else {
		lightColorScheme(
			primary = Theme.Accent.light, onPrimary = Theme.OnAccent.light, background = Theme.Bg.light, onBackground = Theme.Text.light,
			surface = Theme.Card.light, onSurface = Theme.Text.light, surfaceContainerHigh = Theme.Card.light, onSurfaceVariant = Theme.Muted.light,
			secondaryContainer = Theme.Mint.light, onSecondaryContainer = Theme.MintInk.light, error = Theme.Warn.light, outline = Theme.Muted.light,
		)
	}
	CompositionLocalProvider(LocalDark provides dark) {
		MaterialTheme(colorScheme = scheme, typography = MaterialTheme.typography.let { t ->
			t.copy(
				bodyLarge = t.bodyLarge.copy(fontFamily = Type.inter), bodyMedium = t.bodyMedium.copy(fontFamily = Type.inter),
				labelLarge = t.labelLarge.copy(fontFamily = Type.inter), titleLarge = t.titleLarge.copy(fontFamily = Type.nunito, fontWeight = FontWeight.ExtraBold),
				headlineSmall = t.headlineSmall.copy(fontFamily = Type.nunito, fontWeight = FontWeight.ExtraBold),
			)
		}) {
			key(language) { content() }
		}
	}
}
