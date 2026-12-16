import AppKit
// frame-screenshot.swift <screenshot.png> <out.png>: puts the Simulator's own iPhone 18 Pro frame (DeviceKit
// chrome "phone11", its framebuffer mask and buttons) around a 1206x2622 simulator screenshot.
let chrome = "/Library/Developer/DeviceKit/Chrome/phone11.devicechrome/Contents/Resources/"
let device = "/Library/Developer/CoreSimulator/Profiles/DeviceTypes/iPhone 18 Pro.simdevicetype/Contents/Resources/"
func pdf(_ p: String) -> NSImage { NSImage(contentsOfFile: p)! }
let shot = NSImage(contentsOfFile: CommandLine.arguments[1])!
let scale = 3.0, pad = 9.0, bezel = 17.0
let screen = NSSize(width: 402, height: 874)
let phone = NSSize(width: screen.width + 2 * bezel, height: screen.height + 2 * bezel)
let canvas = NSSize(width: phone.width + 2 * pad, height: phone.height)
let rep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: Int(canvas.width * scale), pixelsHigh: Int(canvas.height * scale), bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false, colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
rep.size = canvas
let ctx = NSGraphicsContext(bitmapImageRep: rep)!
NSGraphicsContext.current = ctx
// AppKit's origin is bottom-left; y below is from the top.
func rect(_ x: Double, _ yTop: Double, _ w: Double, _ h: Double) -> NSRect { NSRect(x: x, y: canvas.height - yTop - h, width: w, height: h) }
// Buttons, under the frame: action, volume up and down on the left; power on the right.
for (name, y) in [("Mute BTN", 160.0), ("Vol BTN", 221.0), ("Vol BTN", 300.0)] {
	let b = pdf(chrome + name + ".pdf"); b.draw(in: rect(pad - 8 + 1, y, b.size.width, b.size.height))
}
let power = pdf(chrome + "X_Power BTN.pdf")
power.draw(in: rect(canvas.width - pad + 8 - 1 - power.size.width, 262, power.size.width, power.size.height))
pdf(chrome + "PhoneComposite.pdf").draw(in: rect(pad, 0, phone.width, phone.height))
// The screen, cut to the display's shape.
let screenRep = NSBitmapImageRep(bitmapDataPlanes: nil, pixelsWide: Int(screen.width * scale), pixelsHigh: Int(screen.height * scale), bitsPerSample: 8, samplesPerPixel: 4, hasAlpha: true, isPlanar: false, colorSpaceName: .deviceRGB, bytesPerRow: 0, bitsPerPixel: 0)!
screenRep.size = screen
NSGraphicsContext.current = NSGraphicsContext(bitmapImageRep: screenRep)
shot.draw(in: NSRect(origin: .zero, size: screen))
pdf(device + "4E5532ED-1470-47D1-BDF4-7AA90C26957A.pdf").draw(in: NSRect(origin: .zero, size: screen), from: .zero, operation: .destinationIn, fraction: 1)
// The Dynamic Island, as the Simulator draws it on the iPhone 18 Pro: 94 x 36 pt, 14.5 pt from the top.
let island = NSSize(width: 94.2, height: 35.7)
NSColor.black.setFill()
NSBezierPath(roundedRect: NSRect(x: (screen.width - island.width) / 2, y: screen.height - 14.5 - island.height, width: island.width, height: island.height), xRadius: island.height / 2, yRadius: island.height / 2).fill()
NSGraphicsContext.current = ctx
let cut = NSImage(size: screen); cut.addRepresentation(screenRep)
cut.draw(in: rect(pad + bezel, bezel, screen.width, screen.height))
NSGraphicsContext.current = nil
try! rep.representation(using: .png, properties: [:])!.write(to: URL(fileURLWithPath: CommandLine.arguments[2]))
