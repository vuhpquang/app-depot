// UI/WindowChrome.swift — the main window has no title bar of its own: the list panel carries the window
// buttons. An empty unified toolbar makes the title bar tall enough to centre them in the panel's first line;
// full screen has no window buttons, so the toolbar is hidden there.
import AppKit
import SwiftUI

struct WindowChrome: NSViewRepresentable {
    func makeNSView(context: Context) -> NSView { TitleBarView() }
    func updateNSView(_ view: NSView, context: Context) {}

    private final class TitleBarView: NSView {
        private var observers: [NSObjectProtocol] = []

        override func viewDidMoveToWindow() {
            super.viewDidMoveToWindow()
            observers.forEach(NotificationCenter.default.removeObserver)
            observers = []
            guard let window else { return }
            window.styleMask.insert(.fullSizeContentView)
            window.titlebarAppearsTransparent = true
            window.titleVisibility = .hidden
            window.titlebarSeparatorStyle = .none
            let toolbar = NSToolbar(identifier: "appdepot.main")
            toolbar.allowsUserCustomization = false
            window.toolbar = toolbar
            window.toolbarStyle = .unified
            toolbar.isVisible = !window.styleMask.contains(.fullScreen)
            // Hidden, not removed: a new toolbar after full screen leaves the window buttons in the corner.
            for (name, shown) in [(NSWindow.willEnterFullScreenNotification, false), (NSWindow.didExitFullScreenNotification, true)] {
                observers.append(NotificationCenter.default.addObserver(forName: name, object: window, queue: .main) { [weak window] _ in
                    MainActor.assumeIsolated { window?.toolbar?.isVisible = shown }
                })
            }
        }
    }
}
