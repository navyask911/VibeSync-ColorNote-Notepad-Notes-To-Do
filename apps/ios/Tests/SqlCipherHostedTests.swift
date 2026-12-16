import XCTest
import VibeSyncShared

final class SqlCipherHostedTests: XCTestCase {
    func testKeychainBackedPersistenceFtsEncryptionAndColdOpenLatency() throws {
        let databaseName = "vibesync-ios-hosted-\(UUID().uuidString).db"
        let result = try IosSqlCipherHostedTestHarness()
            .runDatabaseRoundTripAndMeasure(databaseName: databaseName)

        XCTAssertLessThan(
            result.queryOnlyMilliseconds,
            300.0,
            "iOS query-only latency must remain below 300 ms"
        )
        XCTAssertLessThan(
            result.openAndQueryMilliseconds,
            300.0,
            "iOS open + initialization + first query latency must remain below 300 ms"
        )

        print("IOS_COLD_BOOT_QUERY_ONLY_NS=\(result.queryOnlyNanos)")
        print("IOS_COLD_BOOT_QUERY_ONLY_MS=\(result.queryOnlyMilliseconds)")
        print("IOS_COLD_BOOT_OPEN_AND_QUERY_NS=\(result.openAndQueryNanos)")
        print("IOS_COLD_BOOT_OPEN_AND_QUERY_MS=\(result.openAndQueryMilliseconds)")
    }

    func testMissingAndMalformedKeyFailClosed() throws {
        let databaseName = "vibesync-ios-hosted-fail-closed-\(UUID().uuidString).db"
        try IosSqlCipherHostedTestHarness()
            .verifyMissingAndMalformedKeyFailClosed(databaseName: databaseName)
    }
}
