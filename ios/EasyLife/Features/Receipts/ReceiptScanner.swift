import EasyLifeKit
import PhotosUI
import SwiftUI
import UIKit
import VisionKit

/// Bringing a receipt in: a photo of it (camera or library), or its NFC-e QR code (scanned, or
/// its link pasted). Reading takes a few seconds; then the person reviews it.
struct ReceiptScanner: View {
	@ObservedObject var store: HouseStore
	@Environment(\.dismiss) private var dismiss
	@State private var takingPhoto = false
	@State private var pickingPhoto = false
	@State private var photoItem: PhotosPickerItem?
	@State private var scanningQR = false
	@State private var link = ""
	@State private var reading = false
	@State private var draft: ReceiptDraft?
	@State private var error: String?

	private var canScanQR: Bool { DataScannerViewController.isSupported && DataScannerViewController.isAvailable }
	private var hasCamera: Bool { UIImagePickerController.isSourceTypeAvailable(.camera) }

	var body: some View {
		NavigationStack {
			ScrollView {
				VStack(alignment: .leading, spacing: 14) {
					if reading {
						VStack(spacing: 14) {
							ProgressView().controlSize(.large)
							Text("Reading the receipt…").font(Type.display(20)).foregroundColor(Theme.text)
							Text("This takes a few seconds.").font(Type.text(15)).foregroundColor(Theme.muted)
						}
						.frame(maxWidth: .infinity, minHeight: 280)
					} else {
						choice("Receipt photo", "The whole receipt, flat and in focus.", "camera", Theme.mint, Theme.mintInk) {
							if hasCamera { takingPhoto = true } else { pickingPhoto = true }
						}
						if hasCamera {
							Button("Choose from the library") { pickingPhoto = true }
								.font(Type.text(15, .semibold))
								.foregroundColor(Theme.accent)
								.frame(maxWidth: .infinity, minHeight: 44)
						}
						choice("NFC-e QR code", "Exact data from SEFAZ: Amazonas, São Paulo and Paraná.", "qrcode", Theme.sky, Theme.skyInk) {
							if canScanQR { scanningQR = true }
						}
						.disabled(!canScanQR)
						.opacity(canScanQR ? 1 : 0.5)
						Card {
							Text("Or paste the QR code's link").font(Type.text(14, .semibold)).foregroundColor(Theme.text)
							HStack {
								TextField("https://…", text: $link)
									.keyboardType(.URL)
									.textInputAutocapitalization(.never)
									.autocorrectionDisabled()
									.fieldStyle()
								Button("Read") { readLink(link) }
									.font(Type.text(15, .semibold))
									.disabled(!link.hasPrefix("http"))
									.frame(minWidth: 44, minHeight: 44)
							}
							.padding(.top, 8)
						}
					}
					if let error {
						Text(error).font(Type.text(14, .medium)).foregroundColor(Theme.warn)
					}
				}
				.padding(20)
			}
			.background(Theme.bg.ignoresSafeArea())
			.navigationTitle(Text("Read a receipt"))
			.navigationBarTitleDisplayMode(.inline)
			.toolbar { ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } } }
			.photosPicker(isPresented: $pickingPhoto, selection: $photoItem, matching: .images)
			.onChange(of: photoItem) { item in
				guard let item else { return }
				Task {
					if let data = try? await item.loadTransferable(type: Data.self), let image = UIImage(data: data) { readPhoto(image) }
					photoItem = nil
				}
			}
			.fullScreenCover(isPresented: $takingPhoto) {
				CameraPicker { image in
					takingPhoto = false
					if let image { readPhoto(image) }
				}
				.ignoresSafeArea()
			}
			.sheet(isPresented: $scanningQR) {
				QRScanner { code in
					scanningQR = false
					readLink(code)
				}
				.ignoresSafeArea()
			}
			.navigationDestination(isPresented: Binding(get: { draft != nil }, set: { if !$0 { draft = nil } })) {
				if let draft { ReceiptReview(store: store, draft: draft) { dismiss() } }
			}
		}
	}

	private func choice(_ title: LocalizedStringKey, _ text: LocalizedStringKey, _ icon: String, _ bg: Color, _ fg: Color, action: @escaping () -> Void) -> some View {
		Button(action: action) {
			HStack(spacing: 14) {
				Image(systemName: icon).font(.system(size: 26, weight: .semibold)).frame(width: 44)
				VStack(alignment: .leading, spacing: 2) {
					Text(title).font(Type.display(18))
					Text(text).font(Type.text(13)).opacity(0.85).multilineTextAlignment(.leading)
				}
				Spacer(minLength: 0)
			}
			.foregroundColor(fg)
			.padding(16)
			.frame(maxWidth: .infinity, minHeight: 84)
			.background(bg, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
		}
		.buttonStyle(.plain)
	}

	private func readPhoto(_ image: UIImage) {
		guard let jpeg = image.receiptJPEG() else { return }
		read { try await API.readReceipt(photo: jpeg, in: store.houseID) }
	}

	private func readLink(_ url: String) {
		let url = url.trimmingCharacters(in: .whitespacesAndNewlines)
		guard url.hasPrefix("http") else {
			error = String(localized: "That QR code isn't an NFC-e link.")
			return
		}
		read { try await API.readReceipt(nfce: url, in: store.houseID) }
	}

	private func read(_ work: @escaping () async throws -> ReceiptDraft) {
		reading = true
		error = nil
		Task {
			do { draft = try await work() } catch {
				if !HTTP.cancelled(error) { self.error = error.localizedDescription }
			}
			reading = false
		}
	}
}

extension UIImage {
	/// A receipt photo for the API: at most 1600 px on its long side, a JPEG under 4 MB.
	func receiptJPEG() -> Data? {
		let longSide = max(size.width, size.height)
		let scale = min(1, 1600 / longSide)
		let target = CGSize(width: (size.width * scale).rounded(), height: (size.height * scale).rounded())
		let format = UIGraphicsImageRendererFormat.default()
		format.scale = 1
		let resized = UIGraphicsImageRenderer(size: target, format: format).image { _ in draw(in: CGRect(origin: .zero, size: target)) }
		return resized.jpegData(compressionQuality: 0.75)
	}
}

/// The camera, for one photo.
struct CameraPicker: UIViewControllerRepresentable {
	let done: (UIImage?) -> Void

	func makeUIViewController(context: Context) -> UIImagePickerController {
		let picker = UIImagePickerController()
		picker.sourceType = .camera
		picker.delegate = context.coordinator
		return picker
	}

	func updateUIViewController(_ controller: UIImagePickerController, context: Context) {}

	func makeCoordinator() -> Coordinator { Coordinator(done: done) }

	final class Coordinator: NSObject, UIImagePickerControllerDelegate, UINavigationControllerDelegate {
		let done: (UIImage?) -> Void
		init(done: @escaping (UIImage?) -> Void) { self.done = done }

		func imagePickerController(_ picker: UIImagePickerController, didFinishPickingMediaWithInfo info: [UIImagePickerController.InfoKey: Any]) {
			done(info[.originalImage] as? UIImage)
		}

		func imagePickerControllerDidCancel(_ picker: UIImagePickerController) { done(nil) }
	}
}

/// The live camera reading a QR code (VisionKit), answering its text once.
struct QRScanner: UIViewControllerRepresentable {
	let found: (String) -> Void

	func makeUIViewController(context: Context) -> DataScannerViewController {
		let scanner = DataScannerViewController(recognizedDataTypes: [.barcode(symbologies: [.qr])], qualityLevel: .balanced,
			isHighlightingEnabled: true)
		scanner.delegate = context.coordinator
		try? scanner.startScanning()
		return scanner
	}

	func updateUIViewController(_ controller: DataScannerViewController, context: Context) {}

	func makeCoordinator() -> Coordinator { Coordinator(found: found) }

	final class Coordinator: NSObject, DataScannerViewControllerDelegate {
		let found: (String) -> Void
		private var done = false
		init(found: @escaping (String) -> Void) { self.found = found }

		func dataScanner(_ scanner: DataScannerViewController, didAdd items: [RecognizedItem], allItems: [RecognizedItem]) {
			for item in items {
				if case .barcode(let code) = item, let text = code.payloadStringValue, !done {
					done = true
					scanner.stopScanning()
					found(text)
				}
			}
		}
	}
}
