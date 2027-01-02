// UI/Components.swift — small shared pieces: words for states, buttons, badges, the progress bar.
import DepotCore
import SwiftUI

enum Format {
    static func bytes(_ n: Int64) -> String { ByteCountFormatter.string(fromByteCount: n, countStyle: .file) }

    static func date(_ iso: String) -> String? {
        let f = ISO8601DateFormatter()
        f.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        let d = f.date(from: iso) ?? ISO8601DateFormatter().date(from: iso)
        return d?.formatted(date: .abbreviated, time: .omitted)
    }
}

// MARK: Words

extension CardChip {
    var title: String {
        switch self {
        case .upToDate: return "Up to date"
        case .updateAvailable: return "Update available"
        case .skipped: return "Skipped"
        case .localBuild: return "Local build"
        case .noRelease: return "No release yet"
        case .notInstallable: return "Not available here"
        case .selfUpdates: return "Updates itself"
        case .notOnThisDevice: return "Not for Mac"
        }
    }

    /// The banner leaves out what its button already says.
    var showsInBanner: Bool { self != .upToDate && self != .updateAvailable }
}

extension CardActivity {
    /// The phase, in the banner; the percentage stands at the other end of the bar.
    var title: String {
        switch self {
        case .queued: return "Waiting"
        case .downloading: return "Downloading"
        case .verifying: return "Checking"
        case .installing: return "Installing"
        }
    }

    /// The same in a row, where only one word fits.
    var short: String { if case let .downloading(p) = self { "\(p)%" } else { title } }

    /// The download is the part that takes time; the bar stays full while the file is checked and installed.
    var fraction: Double {
        switch self {
        case .queued: return 0
        case let .downloading(p): return Double(p) / 100
        case .verifying, .installing: return 1
        }
    }
}

extension RowAction {
    func title(failed: Bool) -> String {
        switch self {
        case .install: return failed ? "Try again" : "Install"
        case .update: return failed ? "Try again" : "Update"
        case .open: return "Open"
        case .send: return "Send"
        }
    }
}

// MARK: Buttons

/// Every button of the main window: a capsule, or one end of a connected pair.
struct PillButtonStyle: ButtonStyle {
    enum Kind { case filled, tonal, quiet }
    enum Metric {
        case small, stage, large

        var height: CGFloat {
            switch self {
            case .small: Theme.Size.smallButton
            case .stage: Theme.Size.stageButton
            case .large: Theme.Size.button
            }
        }
        var padding: CGFloat {
            switch self {
            case .small: Theme.Spacing.m
            case .stage: Theme.Spacing.l
            case .large: Theme.Spacing.l + Theme.Spacing.xs
            }
        }
    }

    private let kind: Kind, metric: Metric, edge: HorizontalEdge?

    init(_ kind: Kind, _ metric: Metric, edge: HorizontalEdge? = nil) {
        self.kind = kind; self.metric = metric; self.edge = edge
    }

    func makeBody(configuration: Configuration) -> some View { Pill(configuration: configuration, kind: kind, metric: metric, edge: edge) }

    private struct Pill: View {
        let configuration: Configuration
        let kind: Kind
        let metric: Metric
        let edge: HorizontalEdge?
        @Environment(\.isEnabled) private var enabled
        @Environment(\.colorSchemeContrast) private var contrast
        @State private var hovering = false

        var body: some View {
            let shape = UnevenRoundedRectangle.connected(metric.height / 2, edge: edge)
            configuration.label
                .lineLimit(1)
                .modifier(PillFont(small: metric == .small))
                .foregroundStyle(ink)
                // The chevron half of a pair is narrower than a button with a title.
                .padding(.horizontal, edge == .trailing ? Theme.Spacing.m : metric.padding)
                .frame(height: metric.height)
                .background(fill, in: shape)
                .overlay { shape.fill(ink).opacity(configuration.isPressed ? 0.16 : hovering && enabled ? 0.08 : 0) }
                .overlay { if contrast == .increased { shape.strokeBorder(ink, lineWidth: 1) } }
                .contentShape(shape)
                .contentShape(.focusEffect, shape)
                .opacity(enabled ? 1 : 0.5)
                .onHover { hovering = $0 }
        }

        private var fill: Color {
            switch kind {
            case .filled: Theme.Palette.primary
            case .tonal: Theme.Palette.tonal
            case .quiet: Theme.Palette.background
            }
        }
        private var ink: Color {
            switch kind {
            case .filled: Theme.Palette.onPrimary
            case .tonal: Theme.Palette.onTonal
            case .quiet: Theme.Palette.text
            }
        }
    }
}

private struct PillFont: ViewModifier {
    let small: Bool

    func body(content: Content) -> some View {
        if small { content.font(.callout.weight(.semibold)) } else { content.textRole(.button) }
    }
}

/// The main action with everything else for the app behind its second half.
struct SplitButton<Items: View>: View {
    let title: String
    let kind: PillButtonStyle.Kind
    var help: String = ""
    let action: () -> Void
    @ViewBuilder let menu: Items

    var body: some View {
        HStack(spacing: Theme.Spacing.xxs) {
            Button(title, action: action).buttonStyle(PillButtonStyle(kind, .large, edge: .leading)).help(help)
            Menu { menu } label: { Label("More actions", systemImage: "chevron.down").labelStyle(.iconOnly) }
                .menuStyle(.button)
                .buttonStyle(PillButtonStyle(kind, .large, edge: .trailing))
                .menuIndicator(.hidden)
                .help("More actions")
        }
        .fixedSize()
    }
}

/// One sentence on demand: a tooltip, and the same words on a click for the keyboard and VoiceOver.
struct InfoButton: View {
    let text: String
    @State private var showing = false

    var body: some View {
        Button { showing = true } label: { Label("Why?", systemImage: "info.circle").labelStyle(.iconOnly).contentShape(Circle()) }
            .buttonStyle(.plain)
            .foregroundStyle(Theme.Palette.secondary)
            .help(text)
            .accessibilityHint(text)
            .popover(isPresented: $showing, arrowEdge: .bottom) {
                Text(text)
                    .frame(width: Theme.Size.noteWidth, alignment: .leading)
                    .fixedSize(horizontal: false, vertical: true)
                    .padding(Theme.Spacing.l)
            }
    }
}

// MARK: Badges

/// An app's state in the banner, in words.
struct StateChip: View {
    let title: String

    var body: some View {
        Text(title)
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(Theme.Palette.text)
            .padding(.horizontal, Theme.Spacing.s + Theme.Spacing.xxs)
            .frame(height: Theme.Size.badge)
            .background(Theme.Palette.background, in: Capsule())
            .fixedSize()
    }
}

/// Capsule labels for the platforms a product ships on, this Mac's first and tinted ("macOS", "Android").
struct PlatformBadges: View {
    let product: Product

    var body: some View {
        HStack(spacing: Theme.Spacing.xs + Theme.Spacing.xxs) {
            ForEach(product.platforms(local: macPlatform), id: \.self) { platform in
                let ink = platform == macPlatform ? Theme.Palette.primaryText : Theme.Palette.secondary
                Text(platformLabel(platform))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(ink)
                    .padding(.horizontal, Theme.Spacing.s)
                    .frame(height: Theme.Size.badge)
                    .overlay { Capsule().strokeBorder(ink, lineWidth: 1) }
                    .fixedSize()
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("Available for " + product.platforms(local: macPlatform).map(platformLabel).joined(separator: " and "))
    }
}

// MARK: Progress

/// The thick bar of an install: what is happening, how far, and the bar under both.
struct InstallProgressView: View {
    let title: String
    let activity: CardActivity

    var body: some View {
        VStack(spacing: Theme.Spacing.s) {
            HStack {
                Text(title)
                Spacer()
                if case let .downloading(p) = activity { Text("\(p)%").monospacedDigit() }
            }
            .textRole(.button)
            GeometryReader { box in
                Capsule().fill(Theme.Palette.track)
                Capsule().fill(Theme.Palette.primary)
                    .frame(width: max(activity.fraction * box.size.width, activity.fraction > 0 ? box.size.height : 0))
                    .motion(activity.fraction)
            }
            .frame(height: Theme.Size.progressHeight)
        }
        .frame(maxWidth: Theme.Size.progressWidth)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(title)
        .accessibilityValue(activity.fraction > 0 && activity.fraction < 1 ? "\(Int(activity.fraction * 100)) percent" : "")
        .accessibilityAddTraits(.updatesFrequently)
    }
}
