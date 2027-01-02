// UI/HistoryView.swift — every check, install, update and failure, newest first: the sheet with all apps, and the
// lines of one app's History card.
import DepotCore
import SwiftUI

struct HistoryLine: View {
    enum Style {
        /// In the sheet: names the app, the time at the end of the line.
        case sheet
        /// In an app's own card: the time under the words.
        case card
    }

    let row: HistoryRow
    let style: Style
    @Environment(DepotModel.self) private var depot

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: Theme.Spacing.s) {
            Image(systemName: icon)
                .foregroundStyle(failed ? Theme.Palette.danger : Theme.Palette.primaryText)
                .frame(width: Theme.Spacing.l)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: Theme.Spacing.xxs) {
                Text(title).font(style == .card ? .body.weight(.medium) : .body)
                if let message = row.message, failed {
                    Text(message).font(.callout).foregroundStyle(Theme.Palette.secondary).fixedSize(horizontal: false, vertical: true)
                }
                if style == .card { time }
            }
            if style == .sheet {
                Spacer()
                time
            }
        }
        .accessibilityElement(children: .combine)
    }

    private var failed: Bool { row.type == "install_failed" }

    private var time: some View {
        Text(row.at.formatted(date: .abbreviated, time: .shortened)).font(.callout).foregroundStyle(Theme.Palette.secondary)
    }

    private var appName: String {
        guard let slug = row.appSlug else { return "" }
        return depot.apps.first { $0.slug == slug }?.name ?? slug
    }

    private var title: String {
        let prefix = style == .sheet && !appName.isEmpty ? "\(appName): " : ""
        switch row.type {
        case "check": return "Checked for updates" + (row.message.map { " · \($0)" } ?? "")
        case "install": return prefix + "Installed \(row.toVersion ?? "")"
        case "update" where style == .card, "self_update" where style == .card: return "Updated to \(row.toVersion ?? "?")"
        case "update": return prefix + "Updated \(row.fromVersion ?? "?") → \(row.toVersion ?? "?")"
        case "self_update": return "App Depot updated \(row.fromVersion ?? "?") → \(row.toVersion ?? "?")"
        case "install_failed": return prefix + "Couldn't install \(row.toVersion ?? "")"
        case "open": return prefix + "Opened"
        case "uninstall": return prefix + "Moved to the Trash"
        default: return prefix + row.type
        }
    }

    private var icon: String {
        switch row.type {
        case "check": return "arrow.clockwise"
        case "install", "update", "self_update": return style == .card ? "checkmark" : "checkmark.circle"
        case "install_failed": return "exclamationmark.triangle"
        case "open": return "arrow.up.forward.app"
        case "uninstall": return "trash"
        default: return "circle"
        }
    }
}

struct HistorySheet: View {
    @Environment(DepotModel.self) private var depot
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let rows = (depot.history?.recent(limit: 300) ?? []).filter { $0.type != "depot_started" }
        VStack(alignment: .leading, spacing: 0) {
            Text("History").font(.title2.bold()).padding(Theme.Spacing.l)
            Divider()
            if rows.isEmpty {
                ContentUnavailableView("Nothing yet", systemImage: "clock",
                                       description: Text("Checks, installs and updates show up here."))
                    .frame(maxHeight: .infinity)
            } else {
                List(rows) { HistoryLine(row: $0, style: .sheet) }
            }
            Divider()
            HStack {
                Spacer()
                Button("Done") { dismiss() }.keyboardShortcut(.defaultAction)
            }
            .padding(Theme.Spacing.m)
        }
        .frame(width: 520, height: 480)
    }
}
