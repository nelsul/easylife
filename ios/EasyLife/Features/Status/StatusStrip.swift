import EasyLifeKit
import SwiftUI

/// The food status feed: the person's own posts and their friends'.
final class StatusModel: ObservableObject {
	@Published private(set) var mine: [StatusPost] = []
	@Published private(set) var friends: [FriendStatus] = []
	@Published var error: String?

	func load() async {
		do {
			let feed = try await API.statusFeed()
			(mine, friends) = (feed.mine, feed.friends)
		} catch {
			if !HTTP.cancelled(error) { self.error = error.localizedDescription }
		}
	}
}

/// What the viewer shows: one person's posts.
struct StatusPages: Identifiable {
	let id = UUID()
	let person: Person
	let posts: [StatusPost]
	let mine: Bool
}

/// A row of circles on the home screen: "my status" first, then friends (new posts ringed in
/// green).
struct StatusStrip: View {
	@ObservedObject var status: StatusModel
	let me: Person?
	@State private var composing = false
	@State private var viewing: StatusPages?

	var body: some View {
		VStack(alignment: .leading, spacing: 10) {
			Text("Food status").font(Type.display(18)).foregroundColor(Theme.text)
			ScrollView(.horizontal, showsIndicators: false) {
				HStack(alignment: .top, spacing: 14) {
					mine
					ForEach(status.friends) { f in
						Button {
							viewing = StatusPages(person: f.person, posts: f.posts, mine: false)
						} label: {
							StatusCircle(postID: f.posts.last?.id, name: f.person.name, ring: f.unseen > 0 ? Theme.accent : Theme.divider)
						}
						.buttonStyle(.plain)
					}
				}
				.padding(.vertical, 2)
			}
			if status.friends.isEmpty && status.mine.isEmpty {
				Text("Share what you cooked or ate today. Your friends see it for 24 hours.")
					.font(Type.text(13)).foregroundColor(Theme.muted)
			}
		}
		.sheet(isPresented: $composing) {
			StatusComposer { Task { await status.load() } }
		}
		.fullScreenCover(item: $viewing) { pages in
			StatusViewer(pages: pages) { Task { await status.load() } }
		}
	}

	private var mine: some View {
		Button {
			if status.mine.isEmpty { composing = true } else if let me { viewing = StatusPages(person: me, posts: status.mine, mine: true) }
		} label: {
			StatusCircle(postID: status.mine.last?.id, name: String(localized: "You"), ring: status.mine.isEmpty ? .clear : Theme.divider,
				placeholder: me?.name ?? "?", avatarURL: me?.avatarURL ?? "")
				.overlay(alignment: .topTrailing) {
					Button { composing = true } label: {
						Image(systemName: "plus").font(.system(size: 12, weight: .bold)).foregroundColor(Theme.onAccent)
							.frame(width: 24, height: 24).background(Theme.accent, in: Circle())
							.overlay(Circle().stroke(Theme.bg, lineWidth: 2))
					}
					.buttonStyle(.plain)
					.offset(x: -4, y: 44)
					.accessibilityLabel(Text("New status"))
				}
		}
		.buttonStyle(.plain)
	}
}

/// A person's latest post in a ring, with their name under it.
struct StatusCircle: View {
	let postID: String?
	let name: String
	let ring: Color
	var placeholder: String?
	var avatarURL = ""

	var body: some View {
		VStack(spacing: 6) {
			Group {
				if let postID {
					StatusPhoto(postID: postID, fill: true, thumb: true)
				} else {
					Avatar(name: placeholder ?? name, size: 64, url: avatarURL)
				}
			}
			.frame(width: 64, height: 64)
			.clipShape(Circle())
			.padding(3)
			.overlay(Circle().stroke(ring, lineWidth: 3))
			Text(name.split(separator: " ").first.map(String.init) ?? name)
				.font(Type.text(12, .medium)).foregroundColor(Theme.text).lineLimit(1)
				.frame(maxWidth: 76)
		}
		.frame(minWidth: 76)
		.contentShape(Rectangle())
	}
}

/// A status photo.
struct StatusPhoto: View {
	let postID: String
	var fill = false
	/// The 400 px thumbnail, for circles.
	var thumb = false
	@State private var image: UIImage?
	@State private var failed = false

	var body: some View {
		ZStack {
			if let image {
				if fill { Image(uiImage: image).resizable().scaledToFill() } else { Image(uiImage: image).resizable().scaledToFit() }
			} else {
				Theme.field
				if failed {
					Image(systemName: "photo").foregroundColor(Theme.muted)
				} else {
					ProgressView()
				}
			}
		}
		.clipped()
		.task(id: postID) {
			image = await PhotoCache.shared.statusImage(postID, thumb: thumb)
			failed = image == nil
		}
	}
}
