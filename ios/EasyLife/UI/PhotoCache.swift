import EasyLifeKit
import UIKit

/// Photos already loaded, in memory and on disk. A picture never changes (a new one gets a new
/// id), so a cached copy is good until it's trimmed: status photos after two days (they live
/// 24 hours), the rest after 60 days unused or when the folder passes 150 MB. Signing out
/// empties it.
@MainActor
final class PhotoCache {
	static let shared = PhotoCache()

	private let memory = NSCache<NSString, UIImage>()
	private var loading: [String: Task<UIImage?, Never>] = [:]
	nonisolated private static let folder: URL = {
		let caches = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0]
		let dir = caches.appending(path: "Photos", directoryHint: .isDirectory)
		try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
		return dir
	}()

	private init() {
		memory.countLimit = 200
		Task.detached(priority: .background) { PhotoCache.trim() }
	}

	/// An item's own photo (512 px).
	func image(_ id: String, in houseID: String) async -> UIImage? {
		await load("item-\(id)") { try await API.photo(id, in: houseID) }
	}

	/// A just-uploaded item photo, so it shows before the round trip.
	func put(_ image: UIImage, for id: String) { memory.setObject(image, forKey: "item-\(id)" as NSString) }

	func statusImage(_ id: String, thumb: Bool = false) async -> UIImage? {
		await load("status-\(id)\(thumb ? "-thumb" : "")") { try await API.statusPhoto(id, thumb: thumb) }
	}

	func recipeImage(_ id: String, of recipeID: String, thumb: Bool = false) async -> UIImage? {
		await load("recipe-\(id)\(thumb ? "-thumb" : "")") { try await API.recipePhoto(id, of: recipeID, thumb: thumb) }
	}

	/// On sign-out: the next person on this phone doesn't see these pictures.
	func clear() {
		memory.removeAllObjects()
		loading = [:]
		Task.detached(priority: .utility) {
			let files = (try? FileManager.default.contentsOfDirectory(at: PhotoCache.folder, includingPropertiesForKeys: nil)) ?? []
			for f in files { try? FileManager.default.removeItem(at: f) }
		}
	}

	/// Memory, then disk, then the network (one download per picture at a time).
	private func load(_ key: String, fetch: @escaping @Sendable () async throws -> Data) async -> UIImage? {
		if let hit = memory.object(forKey: key as NSString) { return hit }
		if let running = loading[key] { return await running.value }
		let task = Task<UIImage?, Never> {
			let file = PhotoCache.folder.appending(path: key)
			if let data = await PhotoCache.read(file), let image = UIImage(data: data) { return image }
			guard let data = try? await fetch(), let image = UIImage(data: data) else { return nil }
			Task.detached(priority: .utility) { try? data.write(to: file, options: .atomic) }
			return image
		}
		loading[key] = task
		let image = await task.value
		loading[key] = nil
		if let image { memory.setObject(image, forKey: key as NSString) }
		return image
	}

	/// Reads a cached file off the main thread, marking it used.
	nonisolated private static func read(_ file: URL) async -> Data? {
		await Task.detached(priority: .userInitiated) {
			guard let data = try? Data(contentsOf: file) else { return nil }
			try? FileManager.default.setAttributes([.modificationDate: Date()], ofItemAtPath: file.path)
			return data
		}.value
	}

	nonisolated private static func trim() {
		let fm = FileManager.default
		let keys: [URLResourceKey] = [.contentModificationDateKey, .fileSizeKey]
		guard let files = try? fm.contentsOfDirectory(at: folder, includingPropertiesForKeys: keys) else { return }
		let now = Date()
		var kept: [(URL, Date, Int)] = []
		for f in files {
			let v = try? f.resourceValues(forKeys: Set(keys))
			let used = v?.contentModificationDate ?? .distantPast
			let maxAge: TimeInterval = f.lastPathComponent.hasPrefix("status-") ? 2 * 86_400 : 60 * 86_400
			if now.timeIntervalSince(used) > maxAge {
				try? fm.removeItem(at: f)
			} else {
				kept.append((f, used, v?.fileSize ?? 0))
			}
		}
		var total = kept.reduce(0) { $0 + $1.2 }
		for (f, _, size) in kept.sorted(by: { $0.1 < $1.1 }) where total > 150 << 20 {
			try? fm.removeItem(at: f)
			total -= size
		}
	}
}
