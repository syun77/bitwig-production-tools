import AppKit
import ApplicationServices
import ScreenCaptureKit

@main struct Probe {
    static func main() async throws {
        let args = CommandLine.arguments
        let action = args.dropFirst().first ?? "list"
        let screenAllowed = CGPreflightScreenCaptureAccess()
        let inputAllowed = AXIsProcessTrusted()
        print("screenCapture=\(screenAllowed) accessibility=\(inputAllowed)")
        if action == "request" {
            print("screenCapture=\(CGRequestScreenCaptureAccess())")
            return
        }
        if ["activate", "click"].contains(action), let app = NSRunningApplication.runningApplications(withBundleIdentifier: "com.bitwig.studio").first {
            _ = app.activate()
            try await Task.sleep(for: .milliseconds(700))
        }
        let options: CGWindowListOption = [.optionOnScreenOnly, .excludeDesktopElements]
        let windows = CGWindowListCopyWindowInfo(options, kCGNullWindowID) as? [[String: Any]] ?? []
        let bitwig = windows.filter {
            let owner = $0[kCGWindowOwnerName as String] as? String ?? ""
            let title = $0[kCGWindowName as String] as? String ?? ""
            return owner.localizedCaseInsensitiveContains("bitwig") || title.contains("NeuralNote") || (owner == "Finder" && title == "bounce")
        }
        for window in bitwig {
            let fields = [kCGWindowNumber, kCGWindowOwnerPID, kCGWindowOwnerName, kCGWindowName, kCGWindowBounds] as [CFString]
            print(fields.map { key in "\(key): \(window[key as String] ?? "-")" }.joined(separator: "  "))
        }
        if ((action == "open-path" && args.count == 3) || (action == "save-path" && args.count == 4)), inputAllowed,
           let front = NSWorkspace.shared.frontmostApplication,
           front.localizedName?.localizedCaseInsensitiveContains("Bitwig") == true {
            func key(_ code: CGKeyCode, _ flags: CGEventFlags = [], _ value: String? = nil) {
                for down in [true, false] {
                    guard let event = CGEvent(keyboardEventSource: nil, virtualKey: code, keyDown: down) else { continue }
                    event.flags = flags
                    if let value {
                        let units = Array(value.utf16)
                        event.keyboardSetUnicodeString(stringLength: units.count, unicodeString: units)
                    }
                    event.post(tap: .cghidEventTap)
                }
            }
            let expectedTitle = action == "save-path" ? "Export MIDI" : "Select Audio File"
            guard bitwig.first?[kCGWindowName as String] as? String == expectedTitle else { return }
            if action == "save-path" {
                key(0, [.maskCommand])
                for char in args[3] { key(0, [], String(char)) }
            }
            key(5, [.maskCommand, .maskShift])
            try await Task.sleep(for: .milliseconds(400))
            for char in args[2] { key(0, [], String(char)) }
            try await Task.sleep(for: .milliseconds(400))
            key(36)
            return
        }
        guard args.count >= 3, let id = UInt32(args[2]),
              let window = bitwig.first(where: { $0[kCGWindowNumber as String] as? UInt32 == id }),
              let bounds = window[kCGWindowBounds as String] as? NSDictionary,
              let rect = CGRect(dictionaryRepresentation: bounds as CFDictionary) else { return }
        if action == "capture", args.count == 4 {
            let content = try await SCShareableContent.excludingDesktopWindows(true, onScreenWindowsOnly: true)
            guard let target = content.windows.first(where: { $0.windowID == id }) else { return }
            let settings = SCStreamConfiguration()
            settings.width = Int(rect.width * 2)
            settings.height = Int(rect.height * 2)
            settings.showsCursor = false
            let image = try await SCScreenshotManager.captureImage(
                contentFilter: SCContentFilter(desktopIndependentWindow: target), configuration: settings)
            try NSBitmapImageRep(cgImage: image).representation(using: .png, properties: [:])!
                .write(to: URL(fileURLWithPath: args[3]))
        } else if action == "drag", args.count == 8, inputAllowed,
                  let x = Double(args[3]), let y = Double(args[4]),
                  x >= 0, y >= 0, x < rect.width, y < rect.height,
                  let destinationID = UInt32(args[5]),
                  let destination = bitwig.first(where: { $0[kCGWindowNumber as String] as? UInt32 == destinationID }),
                  let destinationBounds = destination[kCGWindowBounds as String] as? NSDictionary,
                  let destinationRect = CGRect(dictionaryRepresentation: destinationBounds as CFDictionary),
                  let dx = Double(args[6]), let dy = Double(args[7]),
                  dx >= 0, dy >= 0, dx < destinationRect.width, dy < destinationRect.height {
            let start = CGPoint(x: rect.minX + x, y: rect.minY + y)
            let end = CGPoint(x: destinationRect.minX + dx, y: destinationRect.minY + dy)
            let source = CGEventSource(stateID: .hidSystemState)
            var last = start
            func post(_ type: CGEventType, at point: CGPoint) {
                guard let event = CGEvent(mouseEventSource: source, mouseType: type, mouseCursorPosition: point, mouseButton: .left) else { return }
                event.setIntegerValueField(.mouseEventNumber, value: 202)
                event.setIntegerValueField(.mouseEventClickState, value: 1)
                event.setIntegerValueField(.mouseEventDeltaX, value: Int64(point.x - last.x))
                event.setIntegerValueField(.mouseEventDeltaY, value: Int64(point.y - last.y))
                last = point
                event.post(tap: .cghidEventTap)
            }
            post(.mouseMoved, at: start)
            post(.leftMouseDown, at: start)
            try await Task.sleep(for: .milliseconds(150))
            for step in 1...25 {
                let fraction = CGFloat(step) / 25
                post(.leftMouseDragged, at: CGPoint(x: start.x + (end.x - start.x) * fraction,
                                                    y: start.y + (end.y - start.y) * fraction))
                try await Task.sleep(for: .milliseconds(20))
            }
            try await Task.sleep(for: .milliseconds(180))
            post(.leftMouseUp, at: end)
        } else if action == "click", args.count == 5, inputAllowed,
                  let x = Double(args[3]), let y = Double(args[4]),
                  x >= 0, y >= 0, x < rect.width, y < rect.height {
            let point = CGPoint(x: rect.minX + x, y: rect.minY + y)
            guard let top = bitwig.first(where: { item in
                guard (item[kCGWindowAlpha as String] as? Double ?? 1) > 0,
                      let bounds = item[kCGWindowBounds as String] as? NSDictionary,
                      let frame = CGRect(dictionaryRepresentation: bounds as CFDictionary) else { return false }
                return frame.contains(point)
            }), top[kCGWindowNumber as String] as? UInt32 == id else {
                print("Target is not frontmost at the click position")
                return
            }
            CGEvent(mouseEventSource: nil, mouseType: .leftMouseDown, mouseCursorPosition: point, mouseButton: .left)?.post(tap: .cghidEventTap)
            try await Task.sleep(for: .milliseconds(100))
            CGEvent(mouseEventSource: nil, mouseType: .leftMouseUp, mouseCursorPosition: point, mouseButton: .left)?.post(tap: .cghidEventTap)
        }
    }
}
