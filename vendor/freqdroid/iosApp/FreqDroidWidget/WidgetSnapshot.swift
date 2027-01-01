import Foundation

/// What the app wrote for the widgets, ready to draw: `WidgetSnapshot.kt` in :feature:common,
/// which explains the fields. Keep the two the same.
struct WidgetSnapshot: Codable {
    let year: Int
    let month: Int
    let day: Int
    let palette: SnapshotPalette
    /// All bots first, then each bot.
    let cards: [WidgetCard]

    /// Whether "today" in the figures is still today at `date`: FreqTrade's days are UTC.
    func isToday(at date: Date) -> Bool {
        let parts = Calendar.utc.dateComponents([.year, .month, .day], from: date)
        return parts.year == year && parts.month == month && parts.day == day
    }
}

struct SnapshotColor: Codable {
    let day: Int
    let night: Int
}

struct SnapshotPalette: Codable {
    let background: SnapshotColor
    let text: SnapshotColor
    let muted: SnapshotColor
    let divider: SnapshotColor
    let profit: SnapshotColor
    let loss: SnapshotColor
    let line: SnapshotColor
}

struct WidgetCard: Codable {
    /// Nil for all bots.
    let botId: Int64?
    let title: String
    var message: String?
    var figures: WidgetFigures?
}

struct SnapshotAmount: Codable {
    let text: String
    let number: String
    let sign: Int
}

struct WidgetFigures: Codable {
    let state: String
    let isProblem: Bool
    let isStale: Bool
    let updatedAtMs: Int64
    let open: SnapshotAmount
    let detail: String
    let today: SnapshotAmount?
    let balance: SnapshotAmount
    let chartLabel: String
    let line: [Double]?
    let bars: [Double]?
    let rows: [SnapshotRow]
    let noRowsText: String
}

struct SnapshotRow: Codable {
    let botId: Int64
    let title: String
    let detail: String
    let profit: SnapshotAmount
    let ratio: String?
    let isStale: Bool
}

extension Calendar {
    static let utc: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = .gmt
        return calendar
    }()
}

/// The app group the app writes to. Keep in sync with `IosWidgetSnapshotWriter.kt`.
enum SnapshotStore {
    private static let appGroup = "group.com.codeskraps.freqdroid"
    private static let key = "freqdroid.widget.snapshot.v2"

    static func load() -> WidgetSnapshot? {
        guard let json = UserDefaults(suiteName: appGroup)?.string(forKey: key) else { return nil }
        return try? JSONDecoder().decode(WidgetSnapshot.self, from: Data(json.utf8))
    }
}

extension WidgetSnapshot {
    /// For the widget gallery before the app has any bots.
    static let sample: WidgetSnapshot = {
        func amount(_ number: String, _ sign: Int) -> SnapshotAmount {
            SnapshotAmount(text: "\(number) USDT", number: number, sign: sign)
        }
        func row(_ title: String, _ detail: String, _ profit: String, _ ratio: String, _ sign: Int) -> SnapshotRow {
            SnapshotRow(botId: 0, title: title, detail: detail, profit: amount(profit, sign), ratio: ratio, isStale: false)
        }
        func color(_ day: Int, _ night: Int) -> SnapshotColor { SnapshotColor(day: day, night: night) }
        let today = Calendar.utc.dateComponents([.year, .month, .day], from: .now)
        return WidgetSnapshot(
            year: today.year ?? 0, month: today.month ?? 0, day: today.day ?? 0,
            palette: SnapshotPalette(
                background: color(0xF8FAFC, 0x1E293B), text: color(0x0F172A, 0xF1F5F9),
                muted: color(0x475569, 0xCBD5E1), divider: color(0xCBD5E1, 0x334155),
                profit: color(0x08774D, 0x12BB7B), loss: color(0xC62828, 0xEF5350), line: color(0x006C80, 0x2EE0FF)
            ),
            cards: [WidgetCard(botId: nil, title: "All bots", figures: WidgetFigures(
                state: "2 live", isProblem: false, isStale: false,
                updatedAtMs: Int64(Date.now.timeIntervalSince1970 * 1000),
                open: amount("+42.18", 1), detail: "5 open", today: amount("+18.30", 1), balance: amount("2,480.50", 1),
                chartLabel: "Closed per day, USDT", line: nil,
                bars: [4, -3, 12, 6, -5, 9, 2, 5, 16, -2, 13, 4, 7, 10],
                rows: [row("Spot", "3/5", "+30.12", "+1.21%", 1), row("Futures", "2/4", "+12.06", "+0.48%", 1)],
                noRowsText: ""
            ))]
        )
    }()
}
