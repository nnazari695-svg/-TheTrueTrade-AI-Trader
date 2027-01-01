import SwiftUI
import WidgetKit

struct BotWidget: Widget {
    var body: some WidgetConfiguration {
        AppIntentConfiguration(
            kind: "FreqDroidBotWidget",
            intent: SelectBotIntent.self,
            provider: BotTimelineProvider()
        ) { entry in
            BotWidgetView(entry: entry)
        }
        .configurationDisplayName("FreqDroid")
        .description("Profit, open trades and balance of one bot or all of them.")
        .supportedFamilies([.systemSmall, .systemMedium, .systemLarge])
    }
}
