import DepotCore
import Testing

/// When the result of an install stops being news (same cases as Android's InstallAttemptTest).
@Suite struct InstallAttemptTests {
    let update = InstallAttempt(from: "0.5.0", to: "1.0.0")
    let firstInstall = InstallAttempt(from: nil, to: "1.0.0")

    @Test func aFailureStaysWhileNothingHasChanged() {
        #expect(!attemptIsOver(update, installed: "0.5.0", latest: "1.0.0"))
        #expect(!attemptIsOver(firstInstall, installed: nil, latest: "1.0.0"))
    }

    @Test func itIsOverOnceTheMacHasThatVersionOrANewerOne() {
        #expect(attemptIsOver(update, installed: "1.0.0", latest: "1.0.0"))
        #expect(attemptIsOver(update, installed: "1.0.1", latest: "1.0.0"))
        #expect(attemptIsOver(firstInstall, installed: "1.0.0", latest: "1.0.0"))
    }

    @Test func anotherVersionThatIsStillTooOldDoesNotEndIt() {
        #expect(!attemptIsOver(update, installed: "0.6.0", latest: "1.0.0"))
        #expect(!attemptIsOver(firstInstall, installed: "0.5.0", latest: "1.0.0"))
    }

    @Test func itIsOverOnceTheAppIsGoneOrTheCatalogMovedOn() {
        #expect(attemptIsOver(update, installed: nil, latest: "1.0.0"))
        #expect(attemptIsOver(update, installed: "0.5.0", latest: "1.0.1"))
        #expect(attemptIsOver(update, installed: "0.5.0", latest: nil))
    }
}
