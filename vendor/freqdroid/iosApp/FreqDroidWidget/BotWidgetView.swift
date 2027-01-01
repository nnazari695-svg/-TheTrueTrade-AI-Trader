import SwiftUI
import WidgetKit

/// The same designs as Android's `BotWidgetContent.kt`.
struct BotWidgetView: View {
    let entry: BotEntry
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let colors = WidgetColors(palette: (entry.snapshot ?? .sample).palette, scheme: colorScheme)
        content(colors)
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
            .foregroundStyle(colors.text)
            .containerBackground(colors.background, for: .widget)
            .widgetURL(link(to: entry.botId))
    }

    @ViewBuilder
    private func content(_ colors: WidgetColors) -> some View {
        if let snapshot = entry.snapshot {
            if let card = snapshot.cards.first(where: { $0.botId == entry.botId }) {
                if let figures = card.figures {
                    FiguresView(
                        title: card.title, figures: figures, colors: colors, date: entry.date,
                        today: snapshot.isToday(at: entry.date) ? figures.today : nil
                    )
                } else {
                    MessageView(title: card.title, message: card.message ?? "", colors: colors)
                }
            } else {
                MessageView(title: "Bot removed", message: "Hold the widget and tap Edit Widget to choose another", colors: colors)
            }
        } else {
            MessageView(title: "FreqDroid", message: "Open the app to load your bots", colors: colors)
        }
    }
}

/// Handled by `handleWidgetURL` in iOSApp.swift.
private func link(to botId: Int64?) -> URL? {
    URL(string: botId.map { "freqdroid://widget/bot?id=\($0)" } ?? "freqdroid://widget/summary")
}

// MARK: - Colours

struct WidgetColors {
    let background, text, muted, divider, profit, loss, line: Color

    init(palette: SnapshotPalette, scheme: ColorScheme) {
        func color(_ pair: SnapshotColor) -> Color {
            let rgb = scheme == .dark ? pair.night : pair.day
            return Color(
                red: Double(rgb >> 16 & 0xFF) / 255, green: Double(rgb >> 8 & 0xFF) / 255, blue: Double(rgb & 0xFF) / 255
            )
        }
        background = color(palette.background)
        text = color(palette.text)
        muted = color(palette.muted)
        divider = color(palette.divider)
        profit = color(palette.profit)
        loss = color(palette.loss)
        line = color(palette.line)
    }

    func of(_ amount: SnapshotAmount, isStale: Bool) -> Color {
        if isStale { return muted }
        return amount.sign > 0 ? profit : amount.sign < 0 ? loss : text
    }
}

// MARK: - Layouts

private struct FiguresView: View {
    let title: String
    let figures: WidgetFigures
    let colors: WidgetColors
    let date: Date
    let today: SnapshotAmount?
    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch family {
        case .systemSmall: small
        case .systemMedium: medium
        default: large
        }
    }

    private var small: some View {
        VStack(alignment: .leading, spacing: 1) {
            name
            stateAndTime
            Spacer(minLength: 4)
            Text("Open profit").font(.caption).foregroundStyle(colors.muted)
            // Without its currency where it doesn't fit.
            ViewThatFits(in: .horizontal) {
                headline(figures.open.text)
                headline(figures.open.number)
            }
            .font(.title3.bold())
            Text(figures.detail).font(.caption).foregroundStyle(colors.muted)
            todayLine.padding(.top, 4)
        }
        .lineLimit(1)
        .minimumScaleFactor(0.8)
    }

    private var medium: some View {
        VStack(alignment: .leading, spacing: 2) {
            header
            headlineRow
            ProfitChart(figures: figures, colors: colors).padding(.vertical, 2)
            footer
        }
        .lineLimit(1)
    }

    private var large: some View {
        VStack(alignment: .leading, spacing: 2) {
            header
            headlineRow
            ProfitChart(figures: figures, colors: colors).padding(.vertical, 4)
            footer
            colors.divider.frame(height: 1).padding(.vertical, 4)
            if figures.rows.isEmpty {
                Text(figures.noRowsText).font(.caption).foregroundStyle(colors.muted)
            } else {
                rows
            }
        }
        .lineLimit(1)
    }

    private var header: some View {
        HStack {
            name
            Spacer(minLength: 6)
            stateAndTime.layoutPriority(1)
        }
    }

    private var name: some View { Text(title).font(.subheadline.bold()) }

    /// "Live · 14:05", with what's wrong in the loss colour; the day if it wasn't `date`'s.
    private var stateAndTime: some View {
        let fetched = Date(timeIntervalSince1970: Double(figures.updatedAtMs) / 1000)
        let time = Calendar.current.isDate(fetched, inSameDayAs: date)
            ? fetched.formatted(date: .omitted, time: .shortened)
            : fetched.formatted(.dateTime.day().month())
        return Text("\(Text(figures.state).foregroundStyle(figures.isProblem ? colors.loss : colors.muted)) · \(time)")
            .font(.caption)
            .foregroundStyle(colors.muted)
    }

    private func headline(_ text: String) -> some View {
        Text(text)
            .foregroundStyle(colors.of(figures.open, isStale: figures.isStale))
            .widgetAccentable()
            .privacySensitive()
    }

    private var headlineRow: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(alignment: .firstTextBaseline) {
                headline(figures.open.text).font(.title3.bold()).layoutPriority(1)
                Spacer(minLength: 6)
                todayLine
            }
            Text("Open profit · \(figures.detail)").font(.caption).foregroundStyle(colors.muted)
        }
    }

    @ViewBuilder
    private var todayLine: some View {
        if let today {
            labelled("Today", today.text, colors.of(today, isStale: figures.isStale))
        }
    }

    private var footer: some View {
        HStack {
            Text(figures.chartLabel).font(.caption).foregroundStyle(colors.muted)
            Spacer(minLength: 6)
            labelled("Balance", figures.balance.text, colors.text).layoutPriority(1)
        }
    }

    private func labelled(_ label: String, _ value: String, _ color: Color) -> some View {
        HStack(spacing: 4) {
            Text(label).foregroundStyle(colors.muted)
            Text(value).bold().foregroundStyle(color).privacySensitive()
        }
        .font(.caption)
    }

    /// As many as fit under a readable chart: a widget can't scroll.
    private var rows: some View {
        let most = 6
        let shown = figures.rows.count > most ? Array(figures.rows.prefix(most - 1)) : figures.rows
        return VStack(alignment: .leading, spacing: 5) {
            ForEach(Array(shown.enumerated()), id: \.offset) { _, row in
                if let url = link(to: row.botId) {
                    Link(destination: url) { rowView(row) }
                }
            }
            if figures.rows.count > shown.count {
                Text("+\(figures.rows.count - shown.count) more").font(.caption).foregroundStyle(colors.muted)
            }
        }
    }

    private func rowView(_ row: SnapshotRow) -> some View {
        let color = colors.of(row.profit, isStale: row.isStale)
        return HStack(spacing: 6) {
            Text(row.title).bold().foregroundStyle(colors.text)
            Text(row.detail).foregroundStyle(colors.muted)
            Spacer(minLength: 6)
            Group {
                // As a position card: the percentage first, then the amount.
                if let ratio = row.ratio {
                    Text(ratio).bold()
                    Text(row.profit.text)
                } else {
                    Text(row.profit.text).bold()
                }
            }
            .foregroundStyle(color)
            .privacySensitive()
        }
        .font(.caption)
    }
}

/// A line adding up from 0, or a bar a day, as Android's `WidgetCharts.kt` draws them. Takes the
/// room it's given.
private struct ProfitChart: View {
    let figures: WidgetFigures
    let colors: WidgetColors

    var body: some View {
        ZStack {
            if let line = figures.line {
                LineShape(points: line, isFilled: true).fill(colors.line.opacity(0.18))
                LineShape(points: line, isFilled: false)
                    .stroke(colors.line, style: StrokeStyle(lineWidth: 2, lineCap: .round, lineJoin: .round))
            } else if let bars = figures.bars {
                BarsShape(values: bars, isPositive: true).fill(colors.profit)
                BarsShape(values: bars, isPositive: false).fill(colors.loss)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(figures.chartLabel)
        .accessibilityHidden(figures.line == nil && figures.bars == nil)
    }
}

/// Where values go in a chart that always has 0 in it.
private struct ProfitScale {
    private let top: Double
    private let range: Double
    private let rect: CGRect

    init(_ values: [Double], in rect: CGRect) {
        top = max(values.max() ?? 0, 0)
        let bottom = min(values.min() ?? 0, 0)
        range = top > bottom ? top - bottom : 1
        self.rect = rect
    }

    func y(_ value: Double) -> CGFloat { rect.minY + (top - value) / range * rect.height }
}

private struct LineShape: Shape {
    let points: [Double]
    /// Down, or up, to 0.
    let isFilled: Bool

    func path(in rect: CGRect) -> Path {
        // Room for half the line's width at the top and the bottom.
        let scale = ProfitScale(points, in: rect.insetBy(dx: 0, dy: 1))
        let step = rect.width / CGFloat(max(points.count - 1, 1))
        var path = Path()
        path.addLines(points.enumerated().map { CGPoint(x: rect.minX + CGFloat($0) * step, y: scale.y($1)) })
        if isFilled {
            path.addLine(to: CGPoint(x: rect.maxX, y: scale.y(0)))
            path.addLine(to: CGPoint(x: rect.minX, y: scale.y(0)))
            path.closeSubpath()
        }
        return path
    }
}

private struct BarsShape: Shape {
    let values: [Double]
    /// The bars above 0, or the ones below.
    let isPositive: Bool

    func path(in rect: CGRect) -> Path {
        let scale = ProfitScale(values, in: rect)
        let slot = rect.width / CGFloat(max(values.count, 1))
        let zero = scale.y(0)
        var path = Path()
        for (day, value) in values.enumerated() where value != 0 && (value > 0) == isPositive {
            let length = max(abs(scale.y(value) - zero), 1)
            path.addRect(CGRect(
                x: rect.minX + (CGFloat(day) + 0.15) * slot, y: isPositive ? zero - length : zero,
                width: slot * 0.7, height: length
            ))
        }
        return path
    }
}

private struct MessageView: View {
    let title: String
    let message: String
    let colors: WidgetColors

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title).font(.subheadline.bold()).lineLimit(1)
            Text(message).font(.caption).foregroundStyle(colors.muted)
        }
        .frame(maxHeight: .infinity)
    }
}
