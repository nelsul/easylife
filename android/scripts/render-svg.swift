// Renders SVGs to PNGs with AppKit (macOS 13+ reads SVG in NSImage). Used by sync-icons.sh.
//
//   swift render-svg.swift <size> <inset> <drop-background> <in.svg> <out.png> [<in.svg> <out.png> ...]
//
// <size>: the PNG's side in pixels. <inset>: the margin on each side, as a fraction of the side (the
// adaptive launcher icon keeps its drawing in the middle 72 of 108 dp). <drop-background>: 1 removes
// the SVG's <rect> background (the launcher icon's background is a colour of its own).
import AppKit

let args = CommandLine.arguments
guard args.count >= 6, (args.count - 4) % 2 == 0, let size = Int(args[1]), let inset = Double(args[2]) else {
	FileHandle.standardError.write("usage: render-svg.swift <size> <inset> <drop-background> <in.svg> <out.png> ...\n".data(using: .utf8)!)
	exit(2)
}
let dropBackground = args[3] == "1"

for i in stride(from: 4, to: args.count, by: 2) {
	var svg = try String(contentsOfFile: args[i], encoding: .utf8)
	if dropBackground, let r = svg.range(of: "<rect[^>]*/>", options: .regularExpression) { svg.removeSubrange(r) }
	guard let image = NSImage(data: Data(svg.utf8)) else {
		FileHandle.standardError.write("can't read \(args[i])\n".data(using: .utf8)!)
		exit(1)
	}
	let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: size, pixelsHigh: size, bitsPerSample: 8, samplesPerPixel: 4,
		hasAlpha: true, isPlanar: false, colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
	rep.size = NSSize(width: size, height: size)
	NSGraphicsContext.saveGraphicsState()
	NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: rep)
	NSGraphicsContext.current?.imageInterpolation = .high
	let margin = Double(size) * inset
	image.draw(in: NSRect(x: margin, y: margin, width: Double(size) - 2 * margin, height: Double(size) - 2 * margin))
	NSGraphicsContext.restoreGraphicsState()
	try rep.representation(using: .png, properties: [:])!.write(to: URL(fileURLWithPath: args[i + 1]))
}
