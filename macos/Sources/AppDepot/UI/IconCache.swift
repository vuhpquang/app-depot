// UI/IconCache.swift — app icons from the catalog `iconUrl`, cached on disk
// (`Caches/com.vuhpquang.appdepot/icons/<sha256(url)>.png`, refetched after 7 days). A letter tile shows
// while loading or when there is no icon.
import AppKit
import DepotCore
import Observation
import SwiftUI

@MainActor
@Observable
final class IconCache {
    private(set) var images: [String: NSImage] = [:]
    @ObservationIgnored private var loading: Set<String> = []
    @ObservationIgnored let dir: URL
    @ObservationIgnored let maxAge: TimeInterval = 7 * 24 * 3600

    init(dir: URL = DepotPaths.iconCache) { self.dir = dir }

    /// A pure read: views call this from `body`, so it must not change state (loading is `load`, started
    /// from `.task`; mutating observed state during a view update dropped some rows' icons).
    func image(for url: String?) -> NSImage? { url.flatMap { images[$0] } }

    func load(_ url: String) {
        guard !loading.contains(url), images[url] == nil else { return }
        loading.insert(url)
        let file = dir.appendingPathComponent(iconFileName(url))
        let attrs = try? FileManager.default.attributesOfItem(atPath: file.path)
        let fresh = ((attrs?[.modificationDate] as? Date).map { Date().timeIntervalSince($0) < maxAge }) ?? false
        if let img = NSImage(contentsOf: file) {
            images[url] = img
            if fresh { loading.remove(url); return }
        }
        Task {
            defer { loading.remove(url) }
            guard let remote = URL(string: url), remote.scheme == "https" else { return }
            guard let (data, response) = try? await URLSession.shared.data(from: remote),
                  (response as? HTTPURLResponse)?.statusCode == 200, data.count < 2_000_000,
                  let img = NSImage(data: data) else { return }
            try? FileManager.default.createDirectory(at: dir, withIntermediateDirectories: true)
            try? data.write(to: file, options: .atomic)
            images[url] = img
        }
    }

    @ObservationIgnored private var installed: [String: (changed: Date?, image: NSImage)] = [:]

    /// An installed app's icon drawn from its large version at every size: macOS keeps a different drawing for the
    /// small ones (older icons sit on a grey plate there). Read again when the bundle changes.
    func installedIcon(_ path: String) -> NSImage {
        let changed = (try? FileManager.default.attributesOfItem(atPath: path)[.modificationDate]) as? Date
        if let known = installed[path], known.changed == changed { return known.image }
        let icon = NSWorkspace.shared.icon(forFile: path)
        var box = NSRect(x: 0, y: 0, width: 256, height: 256)
        let image = icon.cgImage(forProposedRect: &box, context: nil, hints: nil).map { NSImage(cgImage: $0, size: box.size) } ?? icon
        installed[path] = (changed, image)
        return image
    }

    /// Waits until the given icons are loaded (snapshot runs), at most `timeout`.
    func preload(_ urls: [String], timeout: Duration = .seconds(8)) async {
        urls.forEach(load)
        let deadline = ContinuousClock.now + timeout
        while ContinuousClock.now < deadline, urls.contains(where: { images[$0] == nil }) {
            try? await Task.sleep(for: .milliseconds(100))
        }
    }
}

/// The app's icon, or a letter tile in the accent colour.
struct AppIconView: View {
    let app: CatalogApp
    let size: CGFloat
    @Environment(IconCache.self) private var icons
    @Environment(DepotModel.self) private var depot

    private var source: IconSource {
        iconSource(installedPath: depot.installedURLs[app.slug]?.path.nilUnlessExists, catalogURL: app.iconUrl)
    }

    var body: some View {
        let source = source
        Group {
            if case let .installed(path) = source {
                Image(nsImage: icons.installedIcon(path)).resizable().interpolation(.high)
                    .aspectRatio(contentMode: .fit)
            } else if case let .catalog(url) = source, let img = icons.image(for: url) {
                Image(nsImage: img).resizable().interpolation(.high).aspectRatio(contentMode: .fit)
            } else {
                RoundedRectangle(cornerRadius: size * 0.225, style: .continuous)
                    .fill(Theme.accent.gradient)
                    .overlay {
                        Text(String(app.name.prefix(1)).uppercased())
                            .font(.system(size: size * 0.48, weight: .semibold, design: .rounded))
                            .foregroundStyle(Theme.Palette.onPrimary)
                    }
                    .padding(size * 0.08)
            }
        }
        .frame(width: size, height: size)
        .task(id: source) { if case let .catalog(url) = source { icons.load(url) } }
        .accessibilityHidden(true)
    }
}

private extension String {
    var nilUnlessExists: String? { FileManager.default.fileExists(atPath: self) ? self : nil }
}
