import SwiftUI

/// The app icon, as the logo inside the app.
struct LogoMark: View {
	var size: CGFloat = 30

	var body: some View {
		Image("Logo")
			.resizable()
			.frame(width: size, height: size)
			.clipShape(RoundedRectangle(cornerRadius: size * 0.225, style: .continuous))
			.accessibilityHidden(true)
	}
}

/// "EasyLife", with "Life" in the accent colour.
struct Wordmark: View {
	var size: CGFloat = 21

	var body: some View {
		(Text(verbatim: "Easy").foregroundColor(Theme.text) + Text(verbatim: "Life").foregroundColor(Theme.accent))
			.font(Type.display(size))
			.accessibilityLabel(Text(verbatim: "EasyLife"))
	}
}

/// A white (dark: deep green) rounded card.
struct Card<Content: View>: View {
	@ViewBuilder var content: Content

	var body: some View {
		VStack(alignment: .leading, spacing: 0) { content }
			.padding(16)
			.frame(maxWidth: .infinity, alignment: .leading)
			.background(Theme.card, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
	}
}

/// The main button: a full-width pill in the accent colour.
struct PrimaryButtonStyle: ButtonStyle {
	@Environment(\.isEnabled) private var enabled

	func makeBody(configuration: Configuration) -> some View {
		configuration.label
			.font(Type.text(16, .semibold))
			.foregroundColor(Theme.onAccent)
			.frame(maxWidth: .infinity, minHeight: 50)
			.background(Theme.accent.opacity(enabled ? 1 : 0.45), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
			.opacity(configuration.isPressed ? 0.85 : 1)
	}
}

/// A soft button on the mint tint.
struct SoftButtonStyle: ButtonStyle {
	func makeBody(configuration: Configuration) -> some View {
		configuration.label
			.font(Type.text(15, .semibold))
			.foregroundColor(Theme.mintInk)
			.frame(maxWidth: .infinity, minHeight: 46)
			.background(Theme.mint, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
			.opacity(configuration.isPressed ? 0.8 : 1)
	}
}

/// A person's profile photo in a circle, or their initial while there's none (or it loads).
struct Avatar: View {
	let name: String
	var size: CGFloat = 44
	/// The account service's photo link, empty when the person has none.
	var url: String = ""

	var body: some View {
		ZStack {
			Text(String(name.prefix(1)).uppercased())
				.font(Type.display(size * 0.4))
				.foregroundColor(Theme.skyInk)
				.frame(width: size, height: size)
				.background(Theme.sky, in: Circle())
			if let link = URL(string: url), !url.isEmpty {
				AsyncImage(url: link) { phase in
					if let image = phase.image { image.resizable().scaledToFill() } else { Color.clear }
				}
				.frame(width: size, height: size)
				.clipShape(Circle())
			}
		}
		.accessibilityHidden(true)
	}
}

/// A text field on the soft grey fill.
struct FieldStyle: ViewModifier {
	func body(content: Content) -> some View {
		content
			.font(Type.text(17))
			.foregroundColor(Theme.text)
			.padding(.horizontal, 14)
			.frame(minHeight: 50)
			.background(Theme.field, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
	}
}

extension View {
	func fieldStyle() -> some View { modifier(FieldStyle()) }
}
