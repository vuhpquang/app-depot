// UI/AppRow.swift — one app in the list (a slim row) and in the grid (an icon tile), plus its context menu.
// What ends a row is `rowEnd` in DepotCore: a version or a word, and a button under the pointer or the keyboard.
import DepotCore
import SwiftUI

struct AppListRow: View {
    let item: ProductRow
    let selected: Bool
    /// The keyboard is on this row.
    let ring: Bool
    /// On the green card of updates.
    var onStage = false
    let pick: () -> Void
    @Environment(DepotModel.self) private var depot
    @State private var hovering = false

    var body: some View {
        let end = depot.end(item, onCard: onStage)
        HStack(spacing: Theme.Spacing.s + Theme.Spacing.xxs) {
            AppIconView(app: item.app, size: Theme.Size.slimIcon)
            Text(item.app.name).font(.body.weight(.medium)).lineLimit(1)
            Spacer(minLength: Theme.Spacing.xs)
            if let action = end.action, hovering || ring || end.pinned {
                if case .failed = end.trailing { failure }
                Button(action.title(failed: end.trailing == .failed)) { depot.perform(action, on: item) }
                    .buttonStyle(PillButtonStyle(action != .open ? .filled : selected && !onStage ? .quiet : .tonal, .small))
                    .focusable(false)
                    .help(help(action))
            } else {
                trailing(end.trailing)
            }
        }
        .padding(.leading, Theme.Spacing.s + Theme.Spacing.xxs)
        .padding(.trailing, Theme.Spacing.s)
        .frame(height: Theme.Size.row)
        .foregroundStyle(onStage && !selected ? Theme.Palette.onStage : Theme.Palette.text)
        .background { if selected { shape.fill(onStage ? Theme.Palette.background : Theme.Palette.selection) } }
        .overlay { if ring { shape.strokeBorder(Theme.Palette.primary, lineWidth: 2) } }
        .contentShape(shape)
        .onHover { hovering = $0 }
        .rowBehaviour(item, end, selected: selected, label: label(end), pick: pick)
        .id(item.id)
    }

    private var shape: RoundedRectangle { RoundedRectangle(cornerRadius: Theme.Radius.row, style: .continuous) }

    private var failure: some View {
        Image(systemName: "exclamationmark.triangle.fill")
            .foregroundStyle(Theme.Palette.danger)
            .help(depot.card(item).error ?? "")
    }

    @ViewBuilder private func trailing(_ t: RowTrailing) -> some View {
        switch t {
        case let .version(v): words(v)
        case let .chip(chip): words(chip.title)
        case let .activity(a): words(a.short)
        case .failed: failure.padding(.trailing, Theme.Spacing.xxs)
        case .none: EmptyView()
        }
    }

    private func words(_ s: String) -> some View {
        Text(s)
            .font(.callout.weight(onStage ? .semibold : .regular))
            .monospacedDigit()
            .foregroundStyle(onStage ? AnyShapeStyle(.foreground) : AnyShapeStyle(Theme.Palette.secondary))
            .lineLimit(1)
            .fixedSize()
            .padding(.trailing, Theme.Spacing.xxs)
    }

    private func help(_ action: RowAction) -> String {
        switch action {
        case .install, .update: return item.row.flatMap(downloadBytes).map { "Download \(Format.bytes($0))" } ?? ""
        case .open: return "Open \(item.app.name)"
        case .send: return "Show a QR code to install \(item.app.name) on your phone"
        }
    }

    private func label(_ end: RowEnd) -> String { AppTile.label(item, end, depot.card(item)) }
}

/// An app in the grid: the icon says which, a mark on its corner says when there is something to do.
struct AppTile: View {
    let item: ProductRow
    let selected: Bool
    let ring: Bool
    let pick: () -> Void
    @Environment(DepotModel.self) private var depot

    var body: some View {
        let end = depot.end(item)
        VStack(spacing: Theme.Spacing.xs + Theme.Spacing.xxs) {
            AppIconView(app: item.app, size: Theme.Size.tileIcon)
                .overlay(alignment: .bottomTrailing) { mark(end).offset(x: Theme.Spacing.xs, y: Theme.Spacing.xxs) }
            Text(item.app.name).font(.subheadline.weight(.medium)).lineLimit(1)
        }
        .padding(.horizontal, Theme.Spacing.xs)
        .padding(.vertical, Theme.Spacing.s + Theme.Spacing.xxs)
        .frame(maxWidth: .infinity)
        .background { if selected { shape.fill(Theme.Palette.selection) } }
        .overlay { if ring { shape.strokeBorder(Theme.Palette.primary, lineWidth: 2) } }
        .contentShape(shape)
        .help(Self.label(item, end, depot.card(item)))
        .rowBehaviour(item, end, selected: selected, label: Self.label(item, end, depot.card(item)), pick: pick)
    }

    private var shape: RoundedRectangle { RoundedRectangle(cornerRadius: Theme.Radius.tile, style: .continuous) }

    @ViewBuilder private func mark(_ end: RowEnd) -> some View {
        switch (end.trailing, end.action) {
        case (.activity, _): symbol("arrow.down.circle.dotted", Theme.Palette.primaryText)
        case (.failed, _): symbol("exclamationmark.triangle.fill", Theme.Palette.danger)
        case (_, .install), (_, .update): symbol("arrow.down.circle.fill", Theme.Palette.primaryText)
        default: EmptyView()
        }
    }

    private func symbol(_ name: String, _ ink: Color) -> some View {
        Image(systemName: name).font(.body).foregroundStyle(ink).background(Theme.Palette.panel, in: Circle()).accessibilityHidden(true)
    }

    /// The row in one sentence: VoiceOver, and the tile's tooltip.
    static func label(_ item: ProductRow, _ end: RowEnd, _ m: CardModel) -> String {
        let state: String = switch end.trailing {
        case let .activity(a): a.short
        case .failed: m.error ?? "Failed"
        case .version, .chip, .none: m.chip?.title ?? "Not installed"
        }
        let version = versionLine(m)
        return [item.app.name, version, state].filter { !$0.isEmpty }.joined(separator: ", ")
    }
}

private extension View {
    /// Click selects, double click opens, right click has the rest; VoiceOver gets one button per app with the
    /// row's action as a named action.
    func rowBehaviour(_ item: ProductRow, _ end: RowEnd, selected: Bool, label: String, pick: @escaping () -> Void) -> some View {
        modifier(RowBehaviour(item: item, end: end, selected: selected, label: label, pick: pick))
    }
}

private struct RowBehaviour: ViewModifier {
    let item: ProductRow
    let end: RowEnd
    let selected: Bool
    let label: String
    let pick: () -> Void
    @Environment(DepotModel.self) private var depot

    func body(content: Content) -> some View {
        content
            .onTapGesture(perform: pick)
            .simultaneousGesture(TapGesture(count: 2).onEnded { depot.doubleClick(item) })
            .contextMenu { ProductContextMenu(item: item) }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel(label)
            .accessibilityAddTraits(selected ? [.isButton, .isSelected] : .isButton)
            .accessibilityAction(.default, pick)
            .accessibilityActions {
                if let action = end.action { Button(action.title(failed: end.trailing == .failed)) { depot.perform(action, on: item) } }
            }
    }
}

// MARK: Menus

/// The macOS row's menu, or Send to phone / Open on the web for a product that isn't for this Mac.
struct ProductContextMenu: View {
    let item: ProductRow
    /// Left out when the button beside the menu already does it.
    var withoutMain = false
    @Environment(DepotModel.self) private var depot
    @Environment(\.openURL) private var openURL

    var body: some View {
        if let row = item.row {
            AppContextMenu(row: row, withoutOpen: withoutMain && depot.card(row).action == .open)
        } else {
            ForEach(remoteActions(item.product, local: macPlatform), id: \.self) { action in
                switch action {
                case .sendToPhone:
                    if !withoutMain { Button("Send to Phone…") { depot.sendToPhone = item.product } }
                case let .openOnWeb(url):
                    Button("Open on the Web") { if let u = URL(string: url) { openURL(u) } }
                }
            }
        }
    }
}

struct AppContextMenu: View {
    let row: AppRow
    var withoutOpen = false
    @Environment(DepotModel.self) private var depot
    @Environment(\.openURL) private var openURL

    var body: some View {
        ForEach(menuActions(row).filter { !(withoutOpen && $0 == .open) }, id: \.self) { action in
            switch action {
            case .open:
                Button("Open \(row.app.name)") { depot.open(row.app) }
            case .uninstall:
                Button("Move to Trash…") { depot.confirmUninstall = row.app }
            case .share:
                if let url = depot.shareURL(row.app) {
                    ShareLink(item: url, subject: Text(row.app.name), message: Text(shareText(row.app) ?? row.app.name)) {
                        Text("Share Link…")
                    }
                }
            case .releasePage:
                Button("Open Release Page") { if let url = depot.releasePage(row.app) { openURL(url) } }
            }
        }
        if case .updateAvailable = row.state, ReplaceGuard.canInstall(row.app, state: row.state) {
            Divider()
            Button("Skip This Version") { depot.skip(row.app) }
        }
        if case .skipped = row.state {
            Divider()
            Button("Undo Skip") { depot.undoSkip(row.app) }
        }
    }
}
