import EasyLifeKit
import SwiftUI

/// One person's posts, full screen, one after another (6 seconds each, or a tap). Friends react
/// and reply; the author sees who viewed and can take a post down.
struct StatusViewer: View {
	let pages: StatusPages
	/// Something changed (seen, reacted, deleted): the feed reloads.
	let changed: () -> Void

	@Environment(\.dismiss) private var dismiss
	@State private var posts: [StatusPost]
	@State private var index: Int
	@State private var progress = 0.0
	@State private var reply = ""
	@FocusState private var replying: Bool
	@State private var showingActivity = false
	@State private var deleting = false
	@State private var openRecipe: String?
	@State private var notice: String?
	/// A finger held on the photo pauses it.
	@State private var holding = false

	private let seconds = 6.0

	init(pages: StatusPages, changed: @escaping () -> Void) {
		self.pages = pages
		self.changed = changed
		_posts = State(initialValue: pages.posts)
		_index = State(initialValue: pages.mine ? 0 : (pages.posts.firstIndex { !$0.seen } ?? 0))
	}

	private var post: StatusPost { posts[min(index, posts.count - 1)] }
	private var paused: Bool { holding || replying || showingActivity || deleting || openRecipe != nil }

	var body: some View {
		ZStack {
			Color.black.ignoresSafeArea()
			StatusPhoto(postID: post.id).ignoresSafeArea(edges: .horizontal)
			HStack(spacing: 0) {
				Color.clear.contentShape(Rectangle()).onTapGesture { previous() }
				Color.clear.contentShape(Rectangle()).onTapGesture { next() }.frame(maxWidth: .infinity)
			}
			.onLongPressGesture(minimumDuration: 0.25, perform: {}, onPressingChanged: { holding = $0 })
			VStack(spacing: 0) {
				top
				Spacer()
				bottom
			}
		}
		.preferredColorScheme(.dark)
		.task(id: index) { await play() }
		.sheet(isPresented: $showingActivity) { StatusActivityView(postID: post.id) }
		.sheet(item: Binding(get: { openRecipe.map(RecipeID.init) }, set: { openRecipe = $0?.id })) { r in
			NavigationStack {
				RecipeDetailView(recipeID: r.id, missing: nil, store: nil, isAdmin: false) {}
					.toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { openRecipe = nil } } }
			}
		}
		.confirmationDialog("Take this status down?", isPresented: $deleting, titleVisibility: .visible) {
			Button("Delete", role: .destructive) { remove() }
		}
	}

	private var top: some View {
		VStack(spacing: 10) {
			HStack(spacing: 4) {
				ForEach(posts.indices, id: \.self) { i in
					GeometryReader { g in
						Capsule().fill(.white.opacity(0.35))
							.overlay(alignment: .leading) {
								Capsule().fill(.white).frame(width: g.size.width * (i < index ? 1 : i == index ? progress : 0))
							}
					}
					.frame(height: 3)
				}
			}
			HStack(spacing: 10) {
				Avatar(name: pages.person.name, size: 36, url: pages.person.avatarURL)
				VStack(alignment: .leading, spacing: 1) {
					Text(pages.mine ? String(localized: "You") : pages.person.name).font(Type.text(15, .semibold)).foregroundColor(.white)
					Text(ago(post.createdAt)).font(Type.text(12)).foregroundColor(.white.opacity(0.75))
				}
				Spacer()
				if pages.mine {
					Button { deleting = true } label: { Image(systemName: "trash").frame(width: 44, height: 44) }
						.accessibilityLabel(Text("Delete"))
				}
				Button { dismiss() } label: { Image(systemName: "xmark").font(.system(size: 18, weight: .semibold)).frame(width: 44, height: 44) }
					.accessibilityLabel(Text("Close"))
			}
			.foregroundColor(.white)
		}
		.padding(.horizontal, 12)
		.padding(.top, 8)
	}

	private var bottom: some View {
		VStack(alignment: .leading, spacing: 12) {
			if !post.caption.isEmpty {
				Text(post.caption).font(Type.text(17, .medium)).foregroundColor(.white)
			}
			if let recipe = post.recipe {
				Button { openRecipe = recipe.id } label: {
					Label(recipe.title, systemImage: "fork.knife").font(Type.text(14, .semibold))
						.padding(.horizontal, 12).padding(.vertical, 8)
						.background(.white.opacity(0.18), in: Capsule())
				}
				.foregroundColor(.white)
			}
			if let notice {
				Text(notice).font(Type.text(13, .medium)).foregroundColor(.white.opacity(0.85))
			}
			if pages.mine {
				Button { showingActivity = true } label: {
					Label("Seen by \(post.viewCount ?? 0)", systemImage: "eye").font(Type.text(15, .semibold))
						.frame(maxWidth: .infinity, minHeight: 44)
				}
				.foregroundColor(.white)
			} else {
				HStack(spacing: 6) {
					ForEach(API.statusReactions, id: \.self) { e in
						Button { react(e) } label: {
							Text(e).font(.system(size: 26)).frame(width: 44, height: 44)
								.background(post.reaction == e ? .white.opacity(0.3) : .clear, in: Circle())
						}
						.accessibilityLabel(Text(e))
					}
				}
				.frame(maxWidth: .infinity)
				HStack(spacing: 8) {
					TextField("Reply…", text: $reply)
						.focused($replying)
						.submitLabel(.send)
						.onSubmit { send() }
						.padding(.horizontal, 14).frame(minHeight: 44)
						.background(.white.opacity(0.15), in: Capsule())
						.foregroundColor(.white)
					if !reply.trimmingCharacters(in: .whitespaces).isEmpty {
						Button { send() } label: { Image(systemName: "paperplane.fill").frame(width: 44, height: 44) }
							.foregroundColor(.white)
							.accessibilityLabel(Text("Send"))
					}
				}
			}
		}
		.padding(.horizontal, 16)
		.padding(.bottom, 12)
		.padding(.top, 40)
		.background(LinearGradient(colors: [.clear, .black.opacity(0.7)], startPoint: .top, endPoint: .bottom).ignoresSafeArea())
	}

	/// Shows the post for `seconds`, then moves on; marks a friend's post seen.
	private func play() async {
		progress = 0
		notice = nil
		if !pages.mine && !post.seen {
			let id = post.id
			if (try? await API.markStatusSeen(id)) != nil {
				if let i = posts.firstIndex(where: { $0.id == id }) { posts[i].seen = true }
				changed()
			}
		}
		let step = 0.05
		while progress < 1 {
			try? await Task.sleep(nanoseconds: UInt64(step * 1_000_000_000))
			if Task.isCancelled { return }
			if !paused { progress += step / seconds }
		}
		next()
	}

	private func next() {
		if index < posts.count - 1 { index += 1 } else { dismiss() }
	}

	private func previous() {
		if index > 0 { index -= 1 } else { progress = 0 }
	}

	private func react(_ emoji: String) {
		let id = post.id
		let new = post.reaction == emoji ? "" : emoji
		Task {
			do {
				try await API.reactToStatus(id, emoji: new)
				if let i = posts.firstIndex(where: { $0.id == id }) { posts[i].reaction = new }
				changed()
			} catch {
				if !HTTP.cancelled(error) { notice = error.localizedDescription }
			}
		}
	}

	private func send() {
		let text = reply.trimmingCharacters(in: .whitespacesAndNewlines)
		guard !text.isEmpty else { return }
		let id = post.id
		Task {
			do {
				try await API.replyToStatus(id, text: text)
				reply = ""
				replying = false
				notice = String(localized: "Reply sent")
			} catch {
				if !HTTP.cancelled(error) { notice = error.localizedDescription }
			}
		}
	}

	private func remove() {
		let id = post.id
		Task {
			do {
				try await API.deleteStatus(id)
				changed()
				posts.removeAll { $0.id == id }
				if posts.isEmpty { dismiss() } else { index = min(index, posts.count - 1) }
			} catch {
				if !HTTP.cancelled(error) { notice = error.localizedDescription }
			}
		}
	}

	private func ago(_ date: Date) -> String {
		let f = RelativeDateTimeFormatter()
		f.unitsStyle = .short
		return f.localizedString(for: date, relativeTo: Date())
	}
}

private struct RecipeID: Identifiable {
	let id: String
}

/// Who viewed the author's post, their reactions, and the replies.
struct StatusActivityView: View {
	let postID: String
	@Environment(\.dismiss) private var dismiss
	@State private var activity: StatusActivity?
	@State private var error: String?

	var body: some View {
		NavigationStack {
			List {
				if let activity {
					Section {
						if activity.views.isEmpty {
							Text("Nobody has seen it yet.").foregroundColor(Theme.muted)
						}
						ForEach(activity.views, id: \.person.id) { v in
							HStack(spacing: 12) {
								Avatar(name: v.person.name, size: 36, url: v.person.avatarURL)
								Text(v.person.name).font(Type.text(16))
								Spacer()
								if !v.reaction.isEmpty { Text(v.reaction).font(.system(size: 24)) }
							}
						}
					} header: {
						Text("Seen by \(activity.views.count)")
					}
					if !activity.replies.isEmpty {
						Section {
							ForEach(activity.replies) { r in
								VStack(alignment: .leading, spacing: 4) {
									Text(r.person.name).font(Type.text(14, .semibold))
									Text(r.text).font(Type.text(16))
								}
							}
						} header: {
							Text("Replies")
						}
					}
				} else if let error {
					Text(error).foregroundColor(Theme.warn)
				} else {
					ProgressView()
				}
			}
			.navigationTitle(Text("Activity"))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
			.task {
				do { activity = try await API.statusActivity(postID) } catch {
					if !HTTP.cancelled(error) { self.error = error.localizedDescription }
				}
			}
		}
		.presentationDetents([.medium, .large])
	}
}
