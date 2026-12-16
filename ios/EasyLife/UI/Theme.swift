import SwiftUI
import UIKit

/// The approved look: light green and light blue, light and dark (see AGENTS.md, "Design").
enum Theme {
	static let bg = Color(light: 0xF4F7F5, dark: 0x0F1513)
	static let card = Color(light: 0xFFFFFF, dark: 0x18211D)
	static let text = Color(light: 0x17211C, dark: 0xE8F0EC)
	static let muted = Color(light: 0x5B6B63, dark: 0x9AAEA4)
	static let divider = Color(light: 0xEDF1EF, dark: 0x24302B)
	static let field = Color(light: 0xE6ECE9, dark: 0x222D28)
	/// The accent: buttons and the selected tab.
	static let accent = Color(light: 0x2F7A57, dark: 0x8FD4B2)
	static let onAccent = Color(light: 0xFFFFFF, dark: 0x0F1513)
	static let mint = Color(light: 0xCFEBDD, dark: 0x1E3A2D)
	static let mintInk = Color(light: 0x1F5A3F, dark: 0xA9E2C6)
	static let sky = Color(light: 0xD6E8F7, dark: 0x1C2D3C)
	static let skyInk = Color(light: 0x2B5F8C, dark: 0xA9CDEE)
	static let warn = Color(light: 0xA34A14, dark: 0xF0B080)
}

/// The app's type: Nunito for titles and numbers, Inter for text (both SIL OFL, in Resources/Fonts).
/// Sizes follow the person's text size (Dynamic Type).
enum Type {
	static func display(_ size: CGFloat, _ weight: Font.Weight = .heavy) -> Font { make("Nunito", size, weight) }
	static func text(_ size: CGFloat, _ weight: Font.Weight = .regular) -> Font { make("Inter", size, weight) }

	private struct Key: Hashable {
		let family: String, size: CGFloat, weight: CGFloat
		let category: UIContentSizeCategory
	}
	private static var made: [Key: Font] = [:]

	private static func make(_ family: String, _ size: CGFloat, _ weight: Font.Weight) -> Font {
		let w = uiWeight(weight)
		let key = Key(family: family, size: size, weight: w.rawValue, category: UITraitCollection.current.preferredContentSizeCategory)
		if let hit = made[key] { return hit }
		let descriptor = UIFontDescriptor(fontAttributes: [.family: family, .traits: [UIFontDescriptor.TraitKey.weight: w]])
		let font = Font(UIFontMetrics.default.scaledFont(for: UIFont(descriptor: descriptor, size: size), maximumPointSize: size * 1.6))
		made[key] = font
		return font
	}

	private static func uiWeight(_ w: Font.Weight) -> UIFont.Weight {
		switch w {
		case .medium: .medium
		case .semibold: .semibold
		case .bold: .bold
		case .heavy: .heavy
		case .black: .black
		default: .regular
		}
	}
}

// nonisolated: SwiftUI resolves dynamic colours off the main thread, so the provider below must not
// inherit the target's default main-actor isolation (it crashed the app when it did).
nonisolated extension Color {
	init(hex: UInt32) {
		self.init(.sRGB, red: Double((hex >> 16) & 0xFF) / 255, green: Double((hex >> 8) & 0xFF) / 255, blue: Double(hex & 0xFF) / 255)
	}

	/// A colour that follows light and dark mode.
	init(light: UInt32, dark: UInt32) {
		self.init(uiColor: UIColor { traits in
			let hex = traits.userInterfaceStyle == .dark ? dark : light
			return UIColor(red: CGFloat((hex >> 16) & 0xFF) / 255, green: CGFloat((hex >> 8) & 0xFF) / 255, blue: CGFloat(hex & 0xFF) / 255, alpha: 1)
		})
	}
}
