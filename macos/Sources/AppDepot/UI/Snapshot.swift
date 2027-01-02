// UI/Snapshot.swift — `APPDEPOT_SNAPSHOT=/dir .build/debug/AppDepot` renders every screen to PNG, light and
// dark, from a fixture catalog with made-up installed versions. Installs, launches and quits nothing.
import AboutKit
import AppKit
import AppShellCore
import DepotCore
import SettingsKit
import SwiftUI
import UpdaterKit

@MainActor
enum Snapshot {
    static func run(to dir: URL) async {
        try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
        let env = AppEnvironment.shared
        AppDelegate.useRepoIconInDebug()
        let model = env.model
        let apps = (try? CatalogParser.parse(Data(fixtureCatalog.utf8))) ?? []
        await env.icons.preload(apps.compactMap(\.iconUrl))
        if let history = env.history { recordHistory(in: history) }

        // Every app at its latest version, except what a state says otherwise.
        let latest = Dictionary(localApps(apps).compactMap { a in a.latest.map { (a.slug, $0.version) } }, uniquingKeysWith: { a, _ in a })
        let older = ["zentask-macos": "1.1.0", "padlet": "2.8.0", "launch-app": "1.5.1"]
        func show(_ changes: [String: String] = [:], missing: [String] = [], skipped: [String: String] = [:], error: String? = nil, apps shown: [CatalogApp]? = nil) {
            var installed = latest
            for (slug, version) in changes { installed[slug] = version }
            for slug in missing { installed[slug] = nil }
            model.applySnapshot(apps: shown ?? apps, installed: installed, skipped: skipped, refreshError: error)
        }
        func home(_ name: String, _ selection: String, filter: PlatformFilter = .device, layout: HomeLayout = .list, search: String = "",
                  size: CGSize = CGSize(width: Theme.Size.windowWidth, height: Theme.Size.windowHeight), contrast: Bool = false) async {
            model.platformFilter = filter
            model.layout = layout
            model.search = search
            model.selection = selection
            await render(dir, name, size, HomeSnapshotFrame(), toolbar: true, contrast: contrast)
        }
        let smallest = CGSize(width: Theme.Size.windowMinWidth, height: Theme.Size.windowMinHeight)

        show(older)
        await home("home-updates", "zentask")
        await home("home-updates-min", "zentask", size: smallest)
        await home("home-updates-wide", "zentask", filter: .all, layout: .grid, size: CGSize(width: 1500, height: 900))
        await home("home-updates-contrast", "zentask", contrast: true)
        await home("home-search", "zentask", search: "a")
        await home("home-search-empty", "zentask", search: "wiki")
        env.coordinator.showForSnapshot("zentask-macos", .downloading(percent: 42))
        env.coordinator.showForSnapshot("padlet", .queued)
        env.coordinator.showForSnapshot("launch-app", .failed("Quit LaunchApp to finish updating"))
        await home("home-busy", "zentask")
        await home("home-failed", "launch-app")
        await home("home-failed-min", "launch-app", size: smallest)
        await home("home-busy-min", "zentask", size: smallest)
        show(older.merging([selfSlug: "1.0.0"], uniquingKeysWith: { a, _ in a }))
        env.coordinator.showForSnapshot(selfSlug, .queued)
        await home("home-self-waiting", "app-depot")
        for slug in ["zentask-macos", "padlet", "launch-app", selfSlug] {
            // Only a finished install can be cleared.
            env.coordinator.showForSnapshot(slug, .done(version: ""))
            env.coordinator.clear(slug)
        }

        show()
        await home("home-quiet", "wisp")
        await home("home-phone", "personal-wiki", filter: .all)
        await home("home-phone-min", "personal-wiki", filter: .all, size: smallest)
        await home("home-grid", "hem", layout: .grid)
        await home("home-self", "app-depot")
        show(["padlet": "3.0.0", "quickcast": "1.4.1", "launch-app": "1.5.1"], missing: ["calslide"],
             skipped: ["quickcast": latest["quickcast"] ?? ""])
        await home("home-local-build", "padlet")
        await home("home-skipped", "quickcast")
        await home("home-not-installed", "calslide")
        await home("home-grid-marks", "calslide", layout: .grid, search: "a")
        show(missing: ["hem-macos"], error: "Couldn't refresh. Showing the list from 2 hours ago.", apps: apps.map { a in
            guard a.slug == "hem-macos" else { return a }
            var app = a
            app.latest = nil
            return app
        })
        await home("home-offline-no-release", "hem")
        model.applySnapshot(apps: [], installed: [:], skipped: [:], refreshError: "Couldn't load the app list. Check your connection and try again.")
        await home("home-empty", "hem")

        show(older)
        show(["padlet": "3.0.0", "quickcast": "1.4.1", "zentask-macos": "1.1.0", "launch-app": "1.5.1"], missing: ["calslide"],
             skipped: ["quickcast": latest["quickcast"] ?? ""])
        env.coordinator.showForSnapshot("launch-app", .failed("Quit LaunchApp to finish updating"))
        env.coordinator.showForSnapshot("devkit", .verifying)
        await render(dir, "rows", CGSize(width: Theme.Size.sidebar, height: 420), RowStates(model: model).environment(model).environment(env.icons))
        await render(dir, "history", CGSize(width: 520, height: 480), HistorySheet().environment(model).environment(env.icons).tint(Theme.accent))
        if let wiki = model.product("personal-wiki")?.product {
            await render(dir, "send-to-phone", CGSize(width: Theme.Size.sheetWidth, height: 470),
                   SendToPhoneSheet(product: wiki).environment(model).environment(env.icons).tint(Theme.accent))
        }
        await render(dir, "menubar", CGSize(width: 340, height: 300), MenuBarSnapshotView().environment(model).padding(10))

        let settings = UserDefaultsUpdateSettings(defaults: DepotDefaults.store)
        let updater = Updater(app: .appDepot, matcher: .zip(prefix: "AppDepot-"), settings: settings, transport: FixtureTransport())
        await updater.checkNow(userInitiated: true)
        let panes = [SettingsKit.SettingsPane(id: "general", title: "General", systemImage: "gearshape") {
            GeneralPane(onPaired: {}).environment(env.pairing)
        }]
        for pane in ["general", "updates", "about"] {
            await render(dir, "settings-\(pane)", CGSize(width: 760, height: 560),
                   SettingsShell(app: .appDepot, updater: updater, panes: panes, selection: .constant(pane)), toolbar: true)
        }
    }

    /// Made-up events, oldest first.
    private static func recordHistory(in history: HistoryStore) {
        func at(_ day: Int, _ hour: Int) -> Date { Date(timeIntervalSince1970: 1_798_761_600 + Double(day * 24 + hour) * 3600) }
        for slug in ["zentask-macos", "wisp", "hem-macos", "launch-app", "quickcast"] {
            history.record(DepotEvent(type: "install", appSlug: slug, toVersion: "1.0.0", at: at(-46, 12)))
        }
        history.record(DepotEvent(type: "check", message: "2 updates", at: at(-1, 4)))
        history.record(DepotEvent(type: "update", appSlug: "zentask-macos", fromVersion: "1.0.0", toVersion: "1.1.0", at: at(0, 5)))
        history.record(DepotEvent(type: "open", appSlug: "zentask-macos", toVersion: "1.1.0", at: at(0, 6)))
        history.record(DepotEvent(type: "install_failed", appSlug: "launch-app", toVersion: "1.6.0", message: "Quit LaunchApp to finish updating", at: at(1, 2)))
    }

    /// `APPDEPOT_SNAPSHOT_ONLY=home-busy,menubar` renders only names that start with one of these.
    private static let only = ProcessInfo.processInfo.environment["APPDEPOT_SNAPSHOT_ONLY"]?.split(separator: ",").map(String.init) ?? []

    private struct HomeSnapshotFrame: View {
        var body: some View {
            HomeView()
                .environment(AppEnvironment.shared.model)
                .environment(AppEnvironment.shared.icons)
                .tint(Theme.accent)
        }
    }

    /// Every way a row can end, with the keyboard on the first two.
    private struct RowStates: View {
        let model: DepotModel

        var body: some View {
            VStack(spacing: Theme.Spacing.xxs) {
                ForEach(["wisp", "personal-wiki"], id: \.self) { row($0, ring: true) }
                ForEach(["calslide", "zentask", "quickcast", "padlet", "devkit", "launch-app", "personal-wiki"], id: \.self) { row($0, ring: false) }
            }
            .padding(Theme.Spacing.s)
            .frame(maxHeight: .infinity, alignment: .top)
            .background(Theme.Palette.panel)
        }

        @ViewBuilder private func row(_ key: String, ring: Bool) -> some View {
            if let item = model.product(key) { AppListRow(item: item, selected: ring, ring: ring) {} }
        }
    }

    /// Puts a real window far off screen (so the owner never sees it), lets AppKit lay it out with its
    /// toolbar and list, then captures just that window with `screencapture -l` (window id).
    static func render<V: View>(_ dir: URL, _ name: String, _ size: CGSize, _ view: V, toolbar: Bool = false, contrast: Bool = false) async {
        guard only.isEmpty || only.contains(where: name.hasPrefix) else { return }
        for (suffix, appearance) in [("light", NSAppearance.Name.aqua), ("dark", .darkAqua)] {
            let style: NSWindow.StyleMask = toolbar ? [.titled, .closable, .miniaturizable, .resizable, .fullSizeContentView]
                                                    : [.borderless]
            let window = SnapshotWindow(contentRect: CGRect(origin: .zero, size: size), styleMask: style, backing: .buffered, defer: false)
            window.level = NSWindow.Level(rawValue: Int(CGWindowLevelForKey(.desktopWindow)))
            window.appearance = NSAppearance(named: appearance)
            window.isReleasedWhenClosed = false
            let controller = NSHostingController(rootView: view
                .frame(width: size.width, height: size.height)
                .background(Color(nsColor: .windowBackgroundColor))
                .environment(\.colorScheme, suffix == "dark" ? .dark : .light)
                .environment(\._colorSchemeContrast, contrast ? .increased : .standard))
            controller.sceneBridgingOptions = toolbar && !name.hasPrefix("home-") ? [.toolbars, .title] : []
            window.contentViewController = controller
            window.setContentSize(size)
            window.orderFrontRegardless()
            window.setFrameOrigin(SnapshotWindow.hiddenOrigin(for: window.frame.size))
            try? await Task.sleep(for: .seconds(0.2))
            // The view may have changed the title bar, and with it the window's height.
            window.setFrame(CGRect(origin: SnapshotWindow.hiddenOrigin(for: toolbar ? size : window.frame.size),
                                   size: toolbar ? size : window.frame.size), display: true)
            try? await Task.sleep(for: .seconds(0.7))
            let file = dir.appendingPathComponent("\(name)-\(suffix).png")
            let p = Process()
            p.executableURL = URL(fileURLWithPath: "/usr/sbin/screencapture")
            p.arguments = ["-x", "-o", "-l", "\(window.windowNumber)", file.path]
            try? p.run()
            p.waitUntilExit()
            print(file.path, window.frame)
            window.orderOut(nil)
            window.close()
        }
    }

    /// Sits below every other window with a single pixel on screen (a window entirely off screen
    /// can't be captured), so the owner never sees the snapshot run.
    final class SnapshotWindow: NSWindow {
        // Drawn as the window in use: coloured window buttons, full-strength controls.
        override var canBecomeKey: Bool { true }
        override var isKeyWindow: Bool { true }
        override var isMainWindow: Bool { true }

        override func constrainFrameRect(_ frameRect: NSRect, to screen: NSScreen?) -> NSRect { frameRect }

        static func hiddenOrigin(for size: NSSize) -> NSPoint {
            let screen = NSScreen.screens.first?.frame ?? .zero
            return NSPoint(x: screen.minX - size.width + 1, y: screen.minY - size.height + 1)
        }
    }

    /// App Depot's own entry, offline, for the Updates/About panes.
    struct FixtureTransport: UpdateTransport {
        func latestRelease(repo: String, userAgent: String) async throws -> Release {
            Release(tagName: "v0.1.1", body: "## Fixes\n- Update all keeps going when an app refuses to quit",
                    publishedAt: nil, assets: [.init(name: "AppDepot-0.1.1-macos.zip", url: URL(string: "https://example.invalid/a.zip")!)])
        }
        func release(repo: String, tag: String, userAgent: String) async throws -> Release {
            try await latestRelease(repo: repo, userAgent: userAgent)
        }
        func download(_ url: URL) async throws -> URL { throw URLError(.cancelled) }
    }
}
