@testable import DepotCore
import Testing

private func item(_ slug: String, _ state: AppState, mode: String = "managed", latest: CatalogRelease? = rel("1.0", size: 5)) -> ProductRow {
    let a = app(slug, latest: latest, mode: mode)
    return ProductRow(product: Product(key: slug, display: a, variants: ["macos": a]), row: AppRow(app: a, state: state, launchable: true))
}

private func phoneOnly(_ slug: String, latest: CatalogRelease? = rel("1.0", size: 5)) -> ProductRow {
    let a = CatalogApp(slug: slug, name: slug, tagline: "", platform: "android", appId: "com.\(slug)", repo: "v/\(slug)", latest: latest)
    return ProductRow(product: Product(key: slug, display: a, variants: ["android": a]), row: nil)
}

private let update = AppState.updateAvailable(installed: "0.9", latest: rel("1.0", size: 5))

@Suite struct StageSplitTests {
    private let sections = HomeSections(local: [item("a", update), item("b", .upToDate(installed: "1.0")), item("c", update)], other: [phoneOnly("p")])

    @Test func updatesLeaveTheListForTheCard() {
        let home = stageSplit(sections, searching: false)
        #expect(home.stage.map(\.id) == ["a", "c"])
        #expect(home.local.map(\.id) == ["b"])
        #expect(home.other.map(\.id) == ["p"])
        #expect(home.all.map(\.id) == ["a", "c", "b", "p"])
    }
    @Test func noCardWhileSearching() {
        let home = stageSplit(sections, searching: true)
        #expect(home.stage.isEmpty)
        #expect(home.local.map(\.id) == ["a", "b", "c"])
    }
    @Test func onlyWhatAppDepotCanInstallIsOnTheCard() {
        let s = HomeSections(local: [item("wisp", .selfUpdates(installed: "0.9", latest: rel("1.0")), mode: "selfUpdates"),
                                     item("s", .skipped(installed: "0.9", latest: rel("1.0"))),
                                     item("l", .localBuild(installed: "2.0", latest: rel("1.0"))), item("n", .notInstalled)], other: [])
        #expect(stageSplit(s, searching: false).stage.isEmpty)
        #expect(stageSplit(HomeSections(local: [], other: []), searching: false).isEmpty)
    }
}

@Suite struct StageButtonTests {
    private let stage = [item("a", update), item("b", update), item("c", update)]

    @Test func coversEverythingAtRest() {
        #expect(stageButton(stage, progress: [:]) == .update(count: 3, bytes: 15))
        #expect(stageButton(stage, progress: ["a": .failed("x")]) == .update(count: 3, bytes: 15))
    }
    @Test func coversTheRestWhileOneRuns() {
        #expect(stageButton(stage, progress: ["a": .downloading(percent: 4)]) == .update(count: 2, bytes: 10))
    }
    @Test func saysUpdatingWhenNothingIsLeftToStart() {
        #expect(stageButton(stage, progress: ["a": .downloading(percent: 4), "b": .queued, "c": .failed("x")]) == .updating)
    }
}

@Suite struct RowEndTests {
    private func end(_ s: AppState, _ p: InstallProgress? = nil, canLaunch: Bool = true) -> RowEnd {
        rowEnd(cardModel(s, progress: p, canLaunch: canLaunch, latest: rel("1.0")))
    }

    @Test func aVersionWhenThereIsNothingToSay() {
        #expect(end(.upToDate(installed: "1.0")) == RowEnd(trailing: .version("1.0"), action: .open))
        #expect(rowEnd(cardModel(update, progress: nil), onCard: true) == RowEnd(trailing: .version("1.0"), action: .update))
        #expect(end(.selfUpdates(installed: "0.9", latest: rel("1.0"))) == RowEnd(trailing: .version("0.9"), action: .open))
    }
    @Test func otherStatesAreWords() {
        #expect(end(.skipped(installed: "0.9", latest: rel("1.0"))) == RowEnd(trailing: .chip(.skipped), action: .open))
        #expect(end(.localBuild(installed: "2.0", latest: rel("1.0"))) == RowEnd(trailing: .chip(.localBuild), action: nil))
        #expect(end(.noRelease(installed: nil)) == RowEnd(trailing: .chip(.noRelease), action: nil))
        #expect(end(.selfUpdates(installed: nil, latest: rel("1.0"))) == RowEnd(trailing: .chip(.selfUpdates), action: nil))
    }
    @Test func anUpdateOutsideTheCardKeepsItsButton() {
        #expect(end(update) == RowEnd(trailing: .version("1.0"), action: .update, pinned: true))
    }
    @Test func installStaysInSight() {
        #expect(end(.notInstalled) == RowEnd(trailing: .none, action: .install, pinned: true))
    }
    @Test func appDepotItselfHasNothingToOpen() {
        #expect(end(.upToDate(installed: "1.0"), canLaunch: false) == RowEnd(trailing: .version("1.0"), action: nil))
    }
    @Test func progressHasNoButtonAFailureHasOne() {
        #expect(end(update, .downloading(percent: 42)) == RowEnd(trailing: .activity(.downloading(percent: 42)), action: nil))
        #expect(end(.notInstalled, .queued) == RowEnd(trailing: .activity(.queued), action: nil))
        #expect(end(update, .failed("Quit it")) == RowEnd(trailing: .failed, action: .update))
        #expect(end(.notInstalled, .failed("No network")) == RowEnd(trailing: .failed, action: .install))
    }
    @Test func phoneOnlyAppsAreSent() {
        #expect(rowEnd(phoneOnly("p").model, canSend: true) == RowEnd(trailing: .chip(.notOnThisDevice), action: .send))
        #expect(rowEnd(phoneOnly("p").model) == RowEnd(trailing: .chip(.notOnThisDevice), action: nil))
    }
}

@Suite struct DetailTileTests {
    private let at = "2026-11-01T00:00:00Z"

    @Test func anUpdateShowsBothVersionsAndTheDownload() {
        #expect(detailTiles(item("a", update)) == [DetailTile(.installed, .version("0.9")), DetailTile(.latest, .version("1.0"), highlighted: true),
                                                   DetailTile(.download, .bytes(5))])
        #expect(detailTiles(item("a", .skipped(installed: "0.9", latest: rel("1.0", size: 5)))).map(\.highlighted) == [false, false, false])
    }
    @Test func upToDateShowsOneVersion() {
        #expect(detailTiles(item("a", .upToDate(installed: "1.0"))) == [DetailTile(.installed, .version("1.0")), DetailTile(.released, .date(at)),
                                                                       DetailTile(.size, .bytes(5))])
    }
    @Test func selfUpdatingAndLocalBuildsCompareWithTheCatalog() {
        let r = rel("1.0", size: 5)
        #expect(detailTiles(item("w", .selfUpdates(installed: "1.0", latest: r))).map(\.label) == [.installed, .released, .size])
        #expect(detailTiles(item("w", .selfUpdates(installed: "1.1", latest: r))).map(\.label) == [.installed, .latest, .released])
        #expect(detailTiles(item("w", .localBuild(installed: "1.1", latest: r))).map(\.label) == [.installed, .latest, .released])
        #expect(detailTiles(item("w", .selfUpdates(installed: nil, latest: r))).map(\.label) == [.latest, .released, .size])
    }
    @Test func notInstalledShowsTheRelease() {
        #expect(detailTiles(item("a", .notInstalled)).map(\.label) == [.latest, .released, .download])
        #expect(detailTiles(item("a", .notInstallable)).map(\.label) == [.latest, .released, .size])
        #expect(detailTiles(phoneOnly("p")).map(\.label) == [.latest, .released, .size])
    }
    @Test func whatIsUnknownIsLeftOut() {
        #expect(detailTiles(item("a", .noRelease(installed: nil), latest: nil)).isEmpty)
        #expect(detailTiles(item("a", .noRelease(installed: "0.1"), latest: nil)) == [DetailTile(.installed, .version("0.1"))])
        #expect(detailTiles(phoneOnly("p", latest: nil)).isEmpty)
        #expect(detailTiles(phoneOnly("p", latest: rel("1.0", size: 0))).map(\.label) == [.latest, .released])
    }
    @Test func aNoteOnlyForAppsLeftAlone() {
        #expect(stateNote(item("Wisp", .selfUpdates(installed: "1.0", latest: nil)).row!)?.hasPrefix("Wisp updates itself") == true)
        #expect(stateNote(item("a", .localBuild(installed: "2.0", latest: rel())).row!) != nil)
        #expect(stateNote(item("a", .upToDate(installed: "1.0")).row!) == nil)
    }
}

@Suite struct NotesBodyTests {
    @Test func dropsARepeatedFirstHeading() {
        #expect(notesBody([.heading("What's new"), .bullet("x")]) == [.bullet("x")])
        #expect(notesBody([.heading("What’s New"), .bullet("x")]) == [.bullet("x")])
    }
    @Test func keepsEveryOtherHeading() {
        #expect(notesBody([.heading("Fixes"), .bullet("x")]) == [.heading("Fixes"), .bullet("x")])
        #expect(notesBody([.bullet("x"), .heading("What's new")]) == [.bullet("x"), .heading("What's new")])
        #expect(notesBody([]).isEmpty)
    }
}

@Suite struct MoveSelectionTests {
    /// Card: u1, u2. This Mac: a b c d e. Other platforms: p q.
    private let home = HomeStage(stage: [item("u1", update), item("u2", update)],
                                 local: ["a", "b", "c", "d", "e"].map { item($0, .upToDate(installed: "1.0")) }, other: [phoneOnly("p"), phoneOnly("q")])

    private func walk(_ from: String?, _ d: MoveDirection, _ n: Int, columns: Int) -> [String?] {
        var key = from
        return (0..<n).map { _ in key = moveSelection(key, d, in: home, columns: columns); return key }
    }

    @Test func downTheListThroughEverySection() {
        #expect(walk("u1", .down, 9, columns: 1) == ["u2", "a", "b", "c", "d", "e", "p", "q", "q"])
        #expect(walk("a", .up, 3, columns: 1) == ["u2", "u1", "u1"])
    }
    @Test func sidewaysDoesNothingInAList() {
        #expect(moveSelection("b", .left, in: home, columns: 1) == "b")
        #expect(moveSelection("b", .right, in: home, columns: 1) == "b")
    }
    @Test func aGridKeepsTheColumn() {
        #expect(walk("b", .down, 3, columns: 3) == ["e", "q", "q"])
        #expect(moveSelection("c", .down, in: home, columns: 3) == "e")
        #expect(moveSelection("c", .up, in: home, columns: 3) == "u2")
        #expect(walk("u2", .right, 3, columns: 3) == ["a", "b", "c"])
        #expect(moveSelection("a", .left, in: home, columns: 3) == "u2")
    }
    @Test func startsAtTheFirstApp() {
        #expect(moveSelection(nil, .down, in: home, columns: 1) == "u1")
        #expect(moveSelection("gone", .up, in: home, columns: 1) == "u1")
        #expect(moveSelection("a", .down, in: HomeStage(stage: [], local: [], other: []), columns: 1) == nil)
    }
}
