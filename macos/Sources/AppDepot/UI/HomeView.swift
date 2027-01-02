// UI/HomeView.swift — the main window ("Băng rộng", 2027-01-02): a floating panel with the slim list on the
// left, the app shown on the right. The list is the whole catalog grouped into products; the filter
// ("This Mac" / "All", ⌘1 / ⌘2) hides or shows apps with no Mac build, which then come last.
// Panel, top to bottom: sort and ⋯, search (⌘F), filter, the card with every pending update, the other apps.
import DepotCore
import SwiftUI

enum HomeFocus: Hashable { case search, list }

struct HomeView: View {
    @Environment(DepotModel.self) private var depot
    @FocusState private var focus: HomeFocus?

    var body: some View {
        @Bindable var depot = depot
        let home = depot.home
        let shown = depot.shown(home)
        HStack(spacing: Theme.Spacing.s) {
            AppsPanel(home: home, shown: shown?.product.key, focus: $focus)
                .frame(width: Theme.Size.sidebar)
                .padding([.leading, .vertical], Theme.Spacing.s)
            Group {
                if let shown {
                    ProductDetailView(item: shown).id(shown.product.key)
                } else {
                    EmptyDetail()
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
        .ignoresSafeArea()
        .background(Theme.Palette.background.ignoresSafeArea())
        .background(WindowChrome())
        .foregroundStyle(Theme.Palette.text)
        .frame(minWidth: Theme.Size.windowMinWidth, minHeight: Theme.Size.windowMinHeight)
        // Not `defaultFocus`: with it, moving the focus to the search field ends up on the list.
        .task { focus = .list }
        .onChange(of: depot.findRequests) { focus = .search }
        .alert(item: $depot.confirmUninstall) { app in
            Alert(title: Text("Move \(app.name) to the Trash?"), message: Text(DepotModel.uninstallMessage(app)),
                  primaryButton: .destructive(Text("Move to Trash")) { Task { await depot.uninstall(app) } },
                  secondaryButton: .cancel())
        }
        .sheet(isPresented: $depot.showHistory) { HistorySheet() }
        .sheet(item: $depot.sendToPhone) { product in
            SendToPhoneSheet(product: product).environment(depot)
        }
        .onReceive(NotificationCenter.default.publisher(for: NSApplication.didBecomeActiveNotification)) { _ in
            depot.rescanInstalled()
        }
    }
}

private struct EmptyDetail: View {
    @Environment(DepotModel.self) private var depot

    var body: some View {
        if depot.isRefreshing {
            ProgressView()
        } else {
            ContentUnavailableView {
                Label(depot.refreshError ?? "No apps yet", systemImage: "shippingbox")
            } actions: {
                Button("Try again") { Task { await depot.refresh() } }.buttonStyle(PillButtonStyle(.filled, .large))
            }
        }
    }
}

// MARK: The panel

private struct AppsPanel: View {
    let home: HomeStage
    let shown: String?
    @FocusState.Binding var focus: HomeFocus?
    @Environment(DepotModel.self) private var depot

    var body: some View {
        VStack(spacing: Theme.Spacing.s) {
            PanelTools()
            SearchField(focus: $focus) { enterList() }
                .padding(.horizontal, Theme.Spacing.s + Theme.Spacing.xxs)
            PlatformFilterBar()
                .padding(.horizontal, Theme.Spacing.s + Theme.Spacing.xxs)
            if let error = depot.refreshError, !depot.allApps.isEmpty { PanelNote(text: error, symbol: "wifi.exclamationmark") }
            if let notice = depot.notice {
                PanelNote(text: notice, symbol: "info.circle") { depot.notice = nil }
                    .task(id: notice) {
                        try? await Task.sleep(for: .seconds(8))
                        if !Task.isCancelled { depot.notice = nil }
                    }
            }
            if home.isEmpty { empty } else { AppsList(home: home, shown: shown, focus: $focus) }
        }
        .frame(maxHeight: .infinity, alignment: .top)
        .background(Theme.Palette.panel)
        .clipShape(shape)
        .overlay { shape.strokeBorder(Theme.Palette.line, lineWidth: 1) }
        .motion(depot.refreshError)
        .motion(depot.notice)
    }

    private var shape: RoundedRectangle { RoundedRectangle(cornerRadius: Theme.Radius.panel, style: .continuous) }

    /// From the search field on to the results; the first one when the app shown isn't among them.
    private func enterList() {
        guard let first = home.all.first else { return }
        if !home.all.contains(where: { $0.id == shown }) { depot.selection = first.id }
        focus = .list
    }

    private var empty: some View {
        VStack(spacing: Theme.Spacing.m) {
            if !depot.search.isEmpty {
                Text("No apps match “\(depot.search)”")
                if depot.platformFilter == .device && depot.filterCounts.all > depot.filterCounts.device {
                    Button("Search all apps") { depot.platformFilter = .all }.buttonStyle(PillButtonStyle(.tonal, .small))
                }
            } else if depot.platformFilter == .device && depot.filterCounts.all > 0 {
                Text("Nothing for this Mac yet")
                Button("Show all apps") { depot.platformFilter = .all }.buttonStyle(PillButtonStyle(.tonal, .small))
            } else {
                Text(depot.statusLine)
            }
        }
        .foregroundStyle(Theme.Palette.secondary)
        .multilineTextAlignment(.center)
        .padding(.horizontal, Theme.Spacing.l)
        .padding(.top, Theme.Spacing.xl)
        .frame(maxWidth: .infinity)
    }
}

/// Sort and ⋯, level with the window buttons.
private struct PanelTools: View {
    @Environment(DepotModel.self) private var depot
    @Environment(\.openSettings) private var openSettings

    var body: some View {
        HStack(spacing: Theme.Spacing.s) {
            Spacer()
            if depot.isRefreshing { ProgressView().controlSize(.small).accessibilityLabel("Checking for updates") }
            HStack(spacing: 0) {
                Menu { SortPicker(depot: depot).pickerStyle(.inline) } label: { icon("line.3.horizontal.decrease", "Sort") }
                    .help("Sort apps")
                Menu {
                    LayoutPicker(depot: depot)
                    Divider()
                    Button("Check for Updates") { AppEnvironment.shared.checkForUpdates() }.keyboardShortcut("r").disabled(depot.isRefreshing)
                    Button("History") { depot.showHistory = true }.keyboardShortcut("y")
                    Divider()
                    Button("Settings…") { openSettings() }.keyboardShortcut(",")
                } label: { icon("ellipsis", "More") }
                    .help("More")
            }
            .menuStyle(.button)
            .buttonStyle(.plain)
            .menuIndicator(.hidden)
            .padding(.horizontal, Theme.Spacing.xs)
            .glassEffect(.regular.interactive(), in: .capsule)
        }
        .padding(.horizontal, Theme.Spacing.s)
        // The panel starts below the window's top edge; the window buttons are centred in the title bar.
        .frame(height: Theme.Size.titleBar - 2 * Theme.Spacing.s)
    }

    private func icon(_ symbol: String, _ label: String) -> some View {
        Label(label, systemImage: symbol)
            .labelStyle(.iconOnly)
            .font(.body.weight(.medium))
            .frame(width: Theme.Size.field, height: Theme.Size.segment)
            .contentShape(Rectangle())
    }
}

struct LayoutPicker: View {
    @Bindable var depot: DepotModel

    var body: some View {
        Picker("Layout", selection: $depot.layout) {
            Label("As List", systemImage: "list.bullet").tag(HomeLayout.list)
            Label("As Grid", systemImage: "square.grid.3x3").tag(HomeLayout.grid)
        }
        .pickerStyle(.inline)
        .labelsHidden()
    }
}

struct SortPicker: View {
    @Bindable var depot: DepotModel

    var body: some View {
        Picker("Sort by", selection: $depot.sort) {
            Text("Updates first").tag(DepotCore.SortOrder.updatesFirst)
            Text("Name").tag(DepotCore.SortOrder.name)
            Text("Recently released").tag(DepotCore.SortOrder.recentlyReleased)
        }
        .pickerStyle(.inline)
    }
}

private struct SearchField: View {
    @FocusState.Binding var focus: HomeFocus?
    let onEnter: () -> Void
    @Environment(DepotModel.self) private var depot

    var body: some View {
        @Bindable var depot = depot
        HStack(spacing: Theme.Spacing.s) {
            Image(systemName: "magnifyingglass").foregroundStyle(Theme.Palette.secondary).accessibilityHidden(true)
            TextField("Search apps", text: $depot.search, prompt: Text("Search apps").foregroundStyle(Theme.Palette.secondary))
                .textFieldStyle(.plain)
                .focused($focus, equals: .search)
                // ↓ and Return go on in the results; Esc clears, then leaves.
                .onKeyPress(.downArrow) { onEnter(); return .handled }
                .onSubmit(onEnter)
                .onExitCommand { if depot.search.isEmpty { focus = .list } else { depot.search = "" } }
            if !depot.search.isEmpty {
                Button { depot.search = "" } label: { Label("Clear search", systemImage: "xmark.circle.fill").labelStyle(.iconOnly) }
                    .buttonStyle(.plain)
                    .foregroundStyle(Theme.Palette.secondary)
            }
        }
        .padding(.horizontal, Theme.Spacing.m)
        .frame(height: Theme.Size.field)
        .surface(Theme.Palette.well, in: Capsule())
        .overlay { if focus == .search { Capsule().strokeBorder(Theme.Palette.primary, lineWidth: 2) } }
        .contentShape(Capsule())
        .onTapGesture { focus = .search }
    }
}

/// "This Mac · N" | "All · M" (⌘1 / ⌘2), two connected pills, persisted as `appdepot.ui.platformFilter`.
private struct PlatformFilterBar: View {
    @Environment(DepotModel.self) private var depot

    var body: some View {
        let counts = depot.filterCounts
        HStack(spacing: Theme.Spacing.xxs) {
            segment(.device, "This Mac · \(counts.device)", "laptopcomputer", edge: .leading).help("Apps for this Mac (⌘1)")
            segment(.all, "All · \(counts.all)", "square.grid.2x2", edge: .trailing).help("Every app, Android ones included (⌘2)")
        }
        .accessibilityElement(children: .contain)
        .accessibilityLabel("Platforms")
        .motion(depot.platformFilter)
    }

    private func segment(_ filter: PlatformFilter, _ title: String, _ symbol: String, edge: HorizontalEdge) -> some View {
        let on = depot.platformFilter == filter
        let round = Theme.Size.segment / 2
        let shape = UnevenRoundedRectangle.connected(round, edge: on ? nil : edge)
        return Button { depot.platformFilter = filter } label: {
            HStack(spacing: Theme.Spacing.xs + Theme.Spacing.xxs) {
                Image(systemName: on ? "checkmark" : symbol).accessibilityHidden(true)
                Text(title).monospacedDigit()
            }
            .font(.callout.weight(.semibold))
            .lineLimit(1)
            .foregroundStyle(on ? Theme.Palette.onPrimary : Theme.Palette.text)
            .frame(maxWidth: .infinity)
            .frame(height: Theme.Size.segment)
            .surface(on ? Theme.Palette.primary : Theme.Palette.well, in: shape)
            .contentShape(shape)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(on ? .isSelected : [])
    }
}

/// One line under the filter: the list is an old copy, or what the last action came to.
private struct PanelNote: View {
    let text: String
    let symbol: String
    var onClose: (() -> Void)?

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: Theme.Spacing.s) {
            Image(systemName: symbol).accessibilityHidden(true)
            Text(text).fixedSize(horizontal: false, vertical: true).frame(maxWidth: .infinity, alignment: .leading)
            if let onClose {
                Button(action: onClose) { Label("Dismiss", systemImage: "xmark").labelStyle(.iconOnly) }.buttonStyle(.plain)
            }
        }
        .font(.callout)
        .foregroundStyle(Theme.Palette.secondary)
        .padding(.horizontal, Theme.Spacing.l + Theme.Spacing.xxs)
    }
}

// MARK: The list

/// One focus stop: the arrow keys move the selection through the card and both sections, Return does what the
/// row's button does. The ring shows only when the keyboard moved it, as in a browser.
private struct AppsList: View {
    let home: HomeStage
    let shown: String?
    @FocusState.Binding var focus: HomeFocus?
    @Environment(DepotModel.self) private var depot
    @State private var byKeyboard = false

    var body: some View {
        ScrollViewReader { scroll in
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if !home.stage.isEmpty {
                        StageCard(items: home.stage, row: row).padding(.top, Theme.Spacing.xxs)
                    }
                    section("On this Mac", home.local)
                    section("Other platforms", home.other)
                }
                .padding(.horizontal, Theme.Spacing.s)
                .padding(.bottom, Theme.Spacing.s)
                .motion(home.all.map(\.id) + [String(home.stage.count)])
                .motion(shown, Theme.Motion.quick)
            }
            .scrollEdgeEffectHidden(true, for: .all)
            .focusable()
            .focused($focus, equals: .list)
            .focusEffectDisabled()
            .onMoveCommand { move($0, scroll) }
            .onKeyPress(.return) { act() }
            .onChange(of: focus) { _, now in if now != .list { byKeyboard = false } }
            .accessibilityLabel("Apps")
        }
    }

    @ViewBuilder private func section(_ title: String, _ items: [ProductRow]) -> some View {
        if !items.isEmpty {
            Text(title)
                .font(.callout.weight(.semibold))
                .foregroundStyle(Theme.Palette.secondary)
                .padding(.leading, Theme.Spacing.s + Theme.Spacing.xxs)
                .padding(.top, Theme.Spacing.m)
                .padding(.bottom, Theme.Spacing.xs)
                .accessibilityAddTraits(.isHeader)
            if depot.layout == .list {
                ForEach(items) { row($0) }
            } else {
                LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: Theme.Spacing.xxs), count: Theme.Size.gridColumns),
                          spacing: Theme.Spacing.xxs) {
                    ForEach(items) { item in
                        AppTile(item: item, selected: item.id == shown, ring: ring(item)) { pick(item) }.id(item.id)
                    }
                }
            }
        }
    }

    private func row(_ item: ProductRow) -> AppListRow {
        AppListRow(item: item, selected: item.id == shown, ring: ring(item), onStage: home.stage.contains { $0.id == item.id }) { pick(item) }
    }

    private func ring(_ item: ProductRow) -> Bool { byKeyboard && focus == .list && item.id == shown }

    private func pick(_ item: ProductRow) {
        byKeyboard = false
        depot.selection = item.id
        focus = .list
    }

    private func move(_ direction: MoveCommandDirection, _ scroll: ScrollViewProxy) {
        let d: MoveDirection? = switch direction {
        case .up: .up
        case .down: .down
        case .left: .left
        case .right: .right
        @unknown default: nil
        }
        guard let d, let next = moveSelection(shown, d, in: home, columns: depot.layout == .grid ? Theme.Size.gridColumns : 1) else { return }
        byKeyboard = true
        depot.selection = next
        scroll.scrollTo(next)
    }

    private func act() -> KeyPress.Result {
        guard let item = home.all.first(where: { $0.id == shown }), let action = depot.end(item).action else { return .ignored }
        depot.perform(action, on: item)
        return .handled
    }
}

/// Every pending update on one green card, with Update all under them.
private struct StageCard: View {
    let items: [ProductRow]
    let row: (ProductRow) -> AppListRow
    @Environment(DepotModel.self) private var depot

    var body: some View {
        VStack(spacing: 0) {
            ForEach(items) { row($0) }
            Group {
                switch stageButton(items, progress: depot.coordinator.progress) {
                case .updating:
                    Text("Updating…").font(.body.weight(.semibold))
                case let .update(count, bytes):
                    Button {
                        depot.updateAll()
                    } label: {
                        Text((count == 1 ? "Update" : "Update all") + (bytes > 0 ? " · \(Format.bytes(bytes))" : "")).frame(maxWidth: .infinity)
                    }
                    .buttonStyle(PillButtonStyle(.filled, .stage))
                }
            }
            .frame(maxWidth: .infinity)
            .frame(height: Theme.Size.stageButton)
            .padding(.top, Theme.Spacing.xs)
        }
        .padding(Theme.Radius.stage - Theme.Radius.row)
        .foregroundStyle(Theme.Palette.onStage)
        .background(Theme.Palette.stage, in: RoundedRectangle(cornerRadius: Theme.Radius.stage, style: .continuous))
        .accessibilityElement(children: .contain)
        .accessibilityLabel(depot.statusLine)
    }
}
