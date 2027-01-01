import DepotCore
import Testing

@Suite struct VersionsTests {
    @Test func numericNotLexical() { #expect(Versions.compare("0.15.10", "0.15.2") > 0) }
    @Test func equalWithMissingSegments() { #expect(Versions.compare("1.2", "1.2.0") == 0) }
    @Test func lessThan() { #expect(Versions.compare("0.15.1", "0.15.2") < 0) }
    @Test func fullVersionIsNewerThanEveryZeroVersion() {
        for v in ["0.1.0", "0.2.4", "0.99.99"] { #expect(Versions.compare("1.0.0", v) > 0) }
    }
    @Test func ignoresSuffixAndPrefix() { #expect(Versions.compare("v1.2.3", "1.2.3-debug") == 0) }
}
