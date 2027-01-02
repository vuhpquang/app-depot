// UI/AppDetailView.swift — the app shown: the banner (what it is and what to do with it), three large tiles
// (versions and size), then What's new and this app's history side by side, one under the other when narrow.
// An app with no Mac build has the same page with "Not for Mac" and Send to phone.
import DepotCore
import SwiftUI

struct ProductDetailView: View {
    let item: ProductRow
    @Environment(DepotModel.self) private var depot

    var body: some View {
        GeometryReader { box in
            ScrollView {
                VStack(spacing: Theme.Spacing.s) {
                    DetailBanner(item: item, compact: box.size.width < Theme.Size.twoColumns)
                    DetailTiles(tiles: detailTiles(item))
                    CardColumns(spacing: Theme.Spacing.s, side: Theme.Size.historyWidth, twoColumns: Theme.Size.twoColumns) {
                        if let release = item.app.latest { NotesCard(release: release) }
                        if !history.isEmpty { HistoryCard(rows: history) }
                    }
                }
                .padding([.vertical, .trailing], Theme.Spacing.s)
                // The cards reach the bottom of the window, and grow past it with long notes.
                .frame(minHeight: box.size.height, alignment: .top)
            }
            .scrollEdgeEffectHidden(true, for: .all)
            .scrollBounceBehavior(.basedOnSize)
        }
    }

    /// What changed on this Mac; the History window also has every time the app was opened.
    private var history: [HistoryRow] {
        guard let row = item.row else { return [] }
        let all = depot.history?.recent(limit: 200, appSlug: row.app.slug) ?? []
        return Array(all.filter { $0.type != "depot_started" && $0.type != "open" }.prefix(20))
    }
}

// MARK: Banner

private struct DetailBanner: View {
    let item: ProductRow
    let compact: Bool
    @Environment(DepotModel.self) private var depot
    @Environment(\.openURL) private var openURL

    var body: some View {
        let m = depot.card(item)
        HStack(spacing: Theme.Spacing.xl) {
            AppIconView(app: item.app, size: compact ? Theme.Size.bannerIconCompact : Theme.Size.bannerIcon)
                .frame(width: burst, height: burst)
                .background(Theme.Palette.burst, in: BurstShape())
            VStack(alignment: .leading, spacing: 0) {
                Text(item.app.name)
                    .textRole(.bannerTitle)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                    .accessibilityAddTraits(.isHeader)
                Text(item.app.tagline).font(.title3).foregroundStyle(Theme.Palette.onTonal).lineLimit(1)
                badges(m).padding(.top, Theme.Spacing.s + Theme.Spacing.xxs)
                actions(m).padding(.top, Theme.Spacing.l)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.leading, Theme.Spacing.xl)
        .padding(.trailing, Theme.Spacing.xl)
        .padding(.vertical, Theme.Spacing.l)
        .frame(minHeight: Theme.Size.banner)
        .surface(Theme.Palette.band, in: RoundedRectangle(cornerRadius: Theme.Radius.banner, style: .continuous))
        .motion(m)
    }

    private var burst: CGFloat { compact ? Theme.Size.burstCompact : Theme.Size.burst }

    private func badges(_ m: CardModel) -> some View {
        HStack(spacing: Theme.Spacing.s) {
            PlatformBadges(product: item.product)
            if let chip = m.chip {
                if chip.showsInBanner { StateChip(title: chip.title) }
            } else {
                StateChip(title: "Not installed")
            }
            if let note = item.row.flatMap(stateNote) { InfoButton(text: note) }
            if !compact, let also = alsoOnLine(item.product, local: macPlatform) {
                Text(also).font(.callout).foregroundStyle(Theme.Palette.secondary).lineLimit(1)
            }
        }
    }

    @ViewBuilder private func actions(_ m: CardModel) -> some View {
        if let activity = m.activity {
            // App Depot waiting for the other updates says so.
            let waiting = item.app.slug == selfSlug ? selfWaitingLine(progress: depot.coordinator.progress) : nil
            InstallProgressView(title: waiting ?? activity.title, activity: activity)
                .frame(minHeight: Theme.Size.button)
        } else {
            HStack(spacing: Theme.Spacing.m) {
                buttons(m)
                if let error = m.error {
                    Label(error, systemImage: "exclamationmark.triangle.fill")
                        .font(.body.weight(.medium))
                        .foregroundStyle(Theme.Palette.danger)
                        .lineLimit(3)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }
        }
    }

    @ViewBuilder private func buttons(_ m: CardModel) -> some View {
        if let row = item.row {
            switch m.action {
            case .install, .update:
                SplitButton(title: title(row, m), kind: .filled) { depot.install(row.app) } menu: { ProductContextMenu(item: item, withoutMain: true) }
            case .open:
                SplitButton(title: "Open", kind: .quiet, help: "Open \(row.app.name)") { depot.open(row.app) } menu: {
                    ProductContextMenu(item: item, withoutMain: true)
                }
            case nil:
                Menu { ProductContextMenu(item: item) } label: { Label("More", systemImage: "ellipsis") }
                    .menuStyle(.button)
                    .buttonStyle(PillButtonStyle(.quiet, .large))
                    .menuIndicator(.hidden)
                    .fixedSize()
            }
        } else {
            let remote = remoteActions(item.product, local: macPlatform)
            if case .sendToPhone = remote.first {
                SplitButton(title: "Send to phone", kind: .filled, help: "Show a QR code to install \(item.app.name) on your phone") {
                    depot.sendToPhone = item.product
                } menu: { ProductContextMenu(item: item, withoutMain: true) }
            } else if case let .openOnWeb(url)? = remote.first, let u = URL(string: url) {
                Button("Open on the web") { openURL(u) }.buttonStyle(PillButtonStyle(.quiet, .large))
            }
        }
    }

    private func title(_ row: AppRow, _ m: CardModel) -> String {
        if m.error != nil { return "Try again" }
        let verb = m.action == .install ? "Install" : "Update"
        return downloadBytes(row).flatMap { $0 > 0 ? "\(verb) · \(Format.bytes($0))" : nil } ?? verb
    }
}

// MARK: Tiles

/// The versions and the size, large enough to read at a glance.
private struct DetailTiles: View {
    let tiles: [DetailTile]

    var body: some View {
        let shown = tiles.compactMap { tile in text(tile.value).map { (tile, $0) } }
        if !shown.isEmpty {
            HStack(spacing: Theme.Spacing.xxs) {
                ForEach(Array(shown.enumerated()), id: \.offset) { i, tile in
                    TileView(title: title(tile.0.label), value: tile.1, highlighted: tile.0.highlighted, shape: shape(i, of: shown.count))
                }
            }
            .fixedSize(horizontal: false, vertical: true)
        }
    }

    private func shape(_ i: Int, of count: Int) -> UnevenRoundedRectangle {
        if count == 1 { return .connected(Theme.Radius.block, edge: nil) }
        if i == 0 { return .connected(Theme.Radius.block, edge: .leading) }
        return i == count - 1 ? .connected(Theme.Radius.block, edge: .trailing) : .middle
    }

    private func title(_ label: TileLabel) -> String {
        switch label {
        case .installed: "Installed"
        case .latest: "Latest"
        case .download: "Download"
        case .released: "Released"
        case .size: "Size"
        }
    }

    private func text(_ value: TileValue) -> String? {
        switch value {
        case let .version(v): v
        case let .date(iso): Format.date(iso)
        case let .bytes(n): Format.bytes(n)
        }
    }
}

private struct TileView: View {
    let title: String
    let value: String
    let highlighted: Bool
    let shape: UnevenRoundedRectangle

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.xxs) {
            Text(title)
                .font(.body.weight(.medium))
                .foregroundStyle(highlighted ? Theme.Palette.onStage : Theme.Palette.secondary)
            Text(value)
                .textRole(.tileValue)
                .monospacedDigit()
                .lineLimit(1)
                .minimumScaleFactor(0.55)
                .foregroundStyle(highlighted ? Theme.Palette.onStage : Theme.Palette.text)
        }
        .padding(.horizontal, Theme.Spacing.l + Theme.Spacing.xs)
        .padding(.vertical, Theme.Spacing.l)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .surface(highlighted ? Theme.Palette.stage : Theme.Palette.card, in: shape)
        .accessibilityElement(children: .combine)
    }
}

// MARK: What's new and history

/// Two cards side by side, the second `side` wide, both as tall as the space or the longer one; under each
/// other when the row is narrower than `twoColumns`. One card takes the whole width.
private struct CardColumns: Layout {
    let spacing: CGFloat
    let side: CGFloat
    let twoColumns: CGFloat

    private func widths(_ total: CGFloat, _ count: Int) -> [CGFloat] {
        guard count > 1, total >= twoColumns else { return Array(repeating: total, count: count) }
        return [total - side - spacing, side]
    }

    private func ideal(_ subviews: Subviews, _ widths: [CGFloat]) -> [CGFloat] {
        zip(subviews, widths).map { $0.sizeThatFits(ProposedViewSize(width: $1, height: nil)).height }
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        guard !subviews.isEmpty else { return CGSize(width: proposal.width ?? 0, height: 0) }
        let total = proposal.width ?? twoColumns
        let heights = ideal(subviews, widths(total, subviews.count))
        let needed = total >= twoColumns ? heights.max() ?? 0 : heights.reduce(0, +) + spacing * CGFloat(heights.count - 1)
        let offered = proposal.height.flatMap { $0.isFinite ? $0 : nil } ?? 0
        return CGSize(width: total, height: max(needed, offered))
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let widths = widths(bounds.width, subviews.count)
        var heights = Array(repeating: bounds.height, count: subviews.count)
        let stacked = bounds.width < twoColumns
        if stacked {
            heights = ideal(subviews, widths)
            // The last card takes what is left, down to the bottom of the window.
            if let last = heights.indices.last { heights[last] = bounds.height - heights.dropLast().reduce(0) { $0 + $1 + spacing } }
        }
        var origin = bounds.origin
        for (i, view) in subviews.enumerated() {
            view.place(at: origin, proposal: ProposedViewSize(width: widths[i], height: heights[i]))
            if stacked { origin.y += heights[i] + spacing } else { origin.x += widths[i] + spacing }
        }
    }
}

private struct DetailCard<Trailing: View, Content: View>: View {
    let title: String
    @ViewBuilder let trailing: Trailing
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.m) {
            HStack(alignment: .firstTextBaseline) {
                Text(title).font(.title2.weight(.semibold)).lineLimit(1).accessibilityAddTraits(.isHeader)
                Spacer(minLength: Theme.Spacing.s)
                trailing
            }
            content
        }
        .padding(.horizontal, Theme.Spacing.l + Theme.Spacing.xs)
        .padding(.vertical, Theme.Spacing.l)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
        .surface(Theme.Palette.card, in: RoundedRectangle(cornerRadius: Theme.Radius.block, style: .continuous))
    }
}

private struct NotesCard: View {
    let release: CatalogRelease

    var body: some View {
        let items = notesBody(parseReleaseNotes(release.notes))
        DetailCard(title: "What’s new in \(release.version)") {
            if let date = Format.date(release.publishedAt) {
                Text(date).font(.callout).foregroundStyle(Theme.Palette.secondary).fixedSize()
            }
        } content: {
            if items.isEmpty {
                Text("No release notes").foregroundStyle(Theme.Palette.secondary)
            } else {
                NotesView(items: items)
            }
        }
    }
}

private struct HistoryCard: View {
    let rows: [HistoryRow]

    var body: some View {
        DetailCard(title: "History") {} content: {
            VStack(alignment: .leading, spacing: Theme.Spacing.m) {
                ForEach(rows) { HistoryLine(row: $0, style: .card) }
            }
        }
    }
}

/// Release notes: headings and bullets only, everything else plain text (never interpreted).
struct NotesView: View {
    let items: [NoteItem]

    var body: some View {
        VStack(alignment: .leading, spacing: Theme.Spacing.s) {
            ForEach(Array(items.enumerated()), id: \.offset) { i, item in
                switch item {
                case let .heading(t):
                    Text(verbatim: t).textRole(.button).padding(.top, i > 0 ? Theme.Spacing.xs : 0).accessibilityAddTraits(.isHeader)
                case let .bullet(t):
                    HStack(alignment: .firstTextBaseline, spacing: Theme.Spacing.s) {
                        Circle().fill(Theme.Palette.primaryText)
                            .frame(width: Theme.Size.bullet, height: Theme.Size.bullet)
                            .alignmentGuide(.firstTextBaseline) { $0[VerticalAlignment.center] + Theme.Size.bullet }
                            .accessibilityHidden(true)
                        text(t)
                    }
                case let .text(t):
                    text(t)
                }
            }
        }
        .textSelection(.enabled)
        // A comfortable measure on a wide window.
        .frame(maxWidth: Theme.Size.measure, alignment: .leading)
    }

    private func text(_ t: String) -> some View {
        Text(verbatim: t).textRole(.reading).lineSpacing(Theme.Spacing.xxs).fixedSize(horizontal: false, vertical: true)
    }
}
