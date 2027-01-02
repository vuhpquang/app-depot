import Foundation

// What the main window shows, as pure decisions: which apps sit on the updates card, what ends a row, the
// three large tiles, the order the arrow keys follow. The views only draw the answers.

// MARK: The updates card

/// The list split in three: the card with every pending update, this Mac's other apps, other platforms.
public struct HomeStage: Equatable, Sendable {
    public var stage: [ProductRow]
    public var local: [ProductRow]
    public var other: [ProductRow]
    public init(stage: [ProductRow], local: [ProductRow], other: [ProductRow]) {
        self.stage = stage; self.local = local; self.other = other
    }
    public var isEmpty: Bool { stage.isEmpty && local.isEmpty && other.isEmpty }
    public var all: [ProductRow] { stage + local + other }
}

/// Apps with an update App Depot can install leave the list for the card. While searching there is no card:
/// its Update all would cover more than the results.
public func stageSplit(_ sections: HomeSections, searching: Bool) -> HomeStage {
    guard !searching else { return HomeStage(stage: [], local: sections.local, other: sections.other) }
    let onStage: (ProductRow) -> Bool = { item in
        item.row.map { $0.state.isUpdateAvailable && ReplaceGuard.canInstall($0.app, state: $0.state) } ?? false
    }
    return HomeStage(stage: sections.local.filter(onStage), local: sections.local.filter { !onStage($0) }, other: sections.other)
}

/// The button under the card's apps.
public enum StageButton: Equatable, Sendable { case update(count: Int, bytes: Int64), updating }

/// Update all covers what isn't running yet. With nothing left to start it says "Updating…"; apps that failed
/// wait for that run to end before they are offered again.
public func stageButton(_ stage: [ProductRow], progress: [String: InstallProgress]) -> StageButton {
    let of: (ProductRow) -> InstallProgress? = { progress[$0.app.slug] }
    let running = stage.contains { isBusy(of($0)) }
    let waiting = stage.filter { item in
        if case .failed = of(item) { return !running }
        return !isBusy(of(item))
    }
    if running && waiting.isEmpty { return .updating }
    return .update(count: waiting.count, bytes: waiting.reduce(0) { $0 + (downloadBytes($1) ?? 0) })
}

// MARK: The end of a row

/// What a row, Return and a double click do.
public enum RowAction: Equatable, Sendable { case install, update, open, send }

/// The words or the number at the end of a row.
public enum RowTrailing: Equatable, Sendable {
    case version(String)
    case chip(CardChip)
    case activity(CardActivity)
    case failed
    case none
}

public struct RowEnd: Equatable, Sendable {
    public var trailing: RowTrailing
    /// Takes the place of `trailing` under the pointer or the keyboard, always when `pinned`.
    public var action: RowAction?
    public var pinned: Bool
    public init(trailing: RowTrailing, action: RowAction?, pinned: Bool = false) {
        self.trailing = trailing; self.action = action; self.pinned = pinned
    }
}

/// A version says "nothing to do here"; every other state is a word. An app that isn't installed keeps its
/// Install button in sight, and so does an update that isn't `onCard` (search results), where its version alone
/// would read as up to date. `canSend`: a phone-only app with a download to send.
public func rowEnd(_ m: CardModel, canSend: Bool = false, onCard: Bool = false) -> RowEnd {
    if let activity = m.activity { return RowEnd(trailing: .activity(activity), action: nil) }
    let action: RowAction? = switch m.action {
    case .install: .install
    case .update: .update
    case .open: .open
    case nil: canSend ? .send : nil
    }
    if m.error != nil { return RowEnd(trailing: .failed, action: action) }
    switch m.chip {
    case nil: return RowEnd(trailing: .none, action: action, pinned: action == .install)
    case .upToDate: return RowEnd(trailing: m.installed.map(RowTrailing.version) ?? .none, action: action)
    case .updateAvailable: return RowEnd(trailing: m.latest.map(RowTrailing.version) ?? .none, action: action, pinned: !onCard)
    // Its own version, or the word when this Mac doesn't have it.
    case .selfUpdates: return RowEnd(trailing: m.installed.map(RowTrailing.version) ?? .chip(.selfUpdates), action: action)
    case let chip?: return RowEnd(trailing: .chip(chip), action: action)
    }
}

// MARK: The large tiles

public enum TileLabel: Equatable, Sendable { case installed, latest, download, released, size }

public enum TileValue: Equatable, Sendable {
    case version(String)
    /// ISO-8601, as the catalog has it.
    case date(String)
    case bytes(Int64)
}

public struct DetailTile: Equatable, Sendable {
    public var label: TileLabel
    public var value: TileValue
    /// The new version of a pending update.
    public var highlighted: Bool
    public init(_ label: TileLabel, _ value: TileValue, highlighted: Bool = false) {
        self.label = label; self.value = value; self.highlighted = highlighted
    }
}

/// Version and size of the app shown, at most three. Two versions only when they differ.
public func detailTiles(_ item: ProductRow) -> [DetailTile] {
    guard let row = item.row else { return releaseTiles(item.product.display.latest, size: .size) }
    switch row.state {
    case let .updateAvailable(installed, latest):
        return [DetailTile(.installed, .version(installed)), DetailTile(.latest, .version(latest.version), highlighted: true)]
            + sizeTile(latest, .download)
    case let .skipped(installed, latest):
        return [DetailTile(.installed, .version(installed)), DetailTile(.latest, .version(latest.version))] + sizeTile(latest, .download)
    case let .upToDate(installed):
        return installedTiles(installed, row.app.latest)
    case let .localBuild(installed, latest):
        return installedTiles(installed, latest)
    case let .selfUpdates(installed?, latest):
        return installedTiles(installed, latest)
    case let .noRelease(installed):
        return installed.map { [DetailTile(.installed, .version($0))] } ?? []
    case .notInstalled:
        return releaseTiles(row.app.latest, size: .download)
    case .selfUpdates(nil, _), .notInstallable:
        return releaseTiles(row.app.latest, size: .size)
    }
}

private func installedTiles(_ installed: String, _ latest: CatalogRelease?) -> [DetailTile] {
    guard let latest else { return [DetailTile(.installed, .version(installed))] }
    // The date and size belong to the catalog's release: next to another installed version they would mislead.
    guard Versions.compare(installed, latest.version) == 0 else {
        return [DetailTile(.installed, .version(installed)), DetailTile(.latest, .version(latest.version)),
                DetailTile(.released, .date(latest.publishedAt))]
    }
    return [DetailTile(.installed, .version(installed)), DetailTile(.released, .date(latest.publishedAt))] + sizeTile(latest, .size)
}

private func releaseTiles(_ latest: CatalogRelease?, size: TileLabel) -> [DetailTile] {
    guard let latest else { return [] }
    return [DetailTile(.latest, .version(latest.version)), DetailTile(.released, .date(latest.publishedAt))] + sizeTile(latest, size)
}

private func sizeTile(_ r: CatalogRelease, _ label: TileLabel) -> [DetailTile] {
    r.size > 0 ? [DetailTile(label, .bytes(r.size))] : []
}

/// Said on demand, behind the (i): why App Depot leaves this app alone.
public func stateNote(_ row: AppRow) -> String? {
    switch row.state {
    case .selfUpdates: return "\(row.app.name) updates itself. App Depot never installs or replaces it."
    case .localBuild: return "This copy is newer than the latest release, so App Depot leaves it alone."
    default: return nil
    }
}

/// The notes under "What's new in X": a first heading that says "What's new" again is dropped.
public func notesBody(_ items: [NoteItem]) -> [NoteItem] {
    guard case let .heading(title)? = items.first else { return items }
    let plain = title.replacingOccurrences(of: "’", with: "'").lowercased()
    return plain == "what's new" ? Array(items.dropFirst()) : items
}

// MARK: Keyboard

public enum MoveDirection: Equatable, Sendable { case up, down, left, right }

/// Where an arrow key goes from `key`. The card is one column; the two sections have `columns`. Up and down
/// keep the column as far as the next line has one, left and right follow the reading order.
/// Nothing selected (or something not listed) → the first app; at an end → stays.
public func moveSelection(_ key: String?, _ direction: MoveDirection, in home: HomeStage, columns: Int) -> String? {
    let keys: ([ProductRow]) -> [String] = { $0.map(\.product.key) }
    let lines = home.stage.map { [$0.product.key] } + chunks(keys(home.local), columns) + chunks(keys(home.other), columns)
    guard let first = lines.first?.first else { return nil }
    guard let key, let line = lines.firstIndex(where: { $0.contains(key) }), let column = lines[line].firstIndex(of: key) else { return first }
    switch direction {
    case .up, .down:
        let next = line + (direction == .down ? 1 : -1)
        guard lines.indices.contains(next) else { return key }
        return lines[next][min(column, lines[next].count - 1)]
    case .left, .right:
        guard columns > 1 else { return key }
        let flat = lines.flatMap { $0 }, next = flat.firstIndex(of: key)! + (direction == .right ? 1 : -1)
        return flat.indices.contains(next) ? flat[next] : key
    }
}

private func chunks(_ keys: [String], _ size: Int) -> [[String]] {
    stride(from: 0, to: keys.count, by: max(size, 1)).map { Array(keys[$0..<min($0 + max(size, 1), keys.count)]) }
}
