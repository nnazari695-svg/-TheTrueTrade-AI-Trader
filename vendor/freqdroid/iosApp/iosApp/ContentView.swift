import UIKit
import SwiftUI
import FreqDroidKit

// MARK: - Native shell
//
// SwiftUI owns navigation and the bars; shared Compose draws each route's body
// (docs/architecture.md → Navigation Flow, after Hyprr). A TabView holds a NavigationStack per tab;
// each route is a ComposeUIViewController from IosShellKt.makeRouteController. What the route
// publishes (ProvideChrome) arrives as an IosChrome and becomes .navigationTitle and .toolbar;
// its pushes and pops arrive through a BridgeNavigator and change the tab's path.
//
// Large screens (a regular width: an iPad, the opened iPhone Duo): a list opens its detail
// beside it, given the room (840 pt), as on Android's tablets and the web (IosPanes, the rules of TwoPane.kt). The detail isn't on the path: NavModel keeps it next to the entry that
// opened it, PathRouteView draws the two side by side, and the detail has a small bar of its own
// (DetailPane). A lone screen is at most IosPanes.maxPaneWidth wide, in the middle.
//
// A screen's bottom sheet (PlatformSheet) arrives through a BridgeSheetPresenter: NavModel keeps it,
// and SheetHost shows the front tab's as a SwiftUI .sheet with the screen's Compose content in it.


/// An entry on a tab's path. Identity is per push, so a route can be on the stack twice.
struct RouteEntry: Hashable {
    let id = UUID()
    let route: any CommonAppRoute
    static func == (lhs: RouteEntry, rhs: RouteEntry) -> Bool { lhs.id == rhs.id }
    func hash(into hasher: inout Hasher) { hasher.combine(id) }
}

/// A tab's path. A class, so the BridgeNavigator of any route on the stack can change it.
final class NavModel: ObservableObject {
    /// The tab's index for IosPanes: Bots 0, Pairs 1, Stats 2.
    let tab: Int32
    /// The tab's root, as an entry id, for a detail opened from it.
    let rootID = UUID()

    @Published var path: [RouteEntry] = [] {
        didSet {
            dropOrphanedDetail()
            showTopSheet()
            // Not during the change: a native back is still updating the stack.
            if tabDetail != nil { DispatchQueue.main.async { [weak self] in self?.restoreTabDetail() } }
        }
    }
    /// iPad: the route shown beside `detailOwner` (an entry on the path, or `rootID`).
    @Published private(set) var detail: RouteEntry? = nil { didSet { showTopSheet() } }
    private(set) var detailOwner: UUID? = nil
    /// The route that opened `detail`; nil when it's the tab's root.
    private var detailOwnerRoute: (any CommonAppRoute)? = nil
    /// The tab's own detail (isTabDetail) while it's a screen of its own: for what it opened (a
    /// bot's trade, a chart's order form), or with no room for two panes. It goes back beside the
    /// tab's list when that closes or there's room again (restoreTabDetail).
    private var tabDetail: RouteEntry? = nil
    /// The stack's width in points (RouteContainer).
    @Published private(set) var areaWidth: CGFloat = 0
    /// Whether the Bots tab is the one enabled bot's screen (ShellModel).
    @Published var homeIsBot = false
    /// Goes up each time the user comes to this tab from another (LocalTabVisit).
    @Published var visit: Int32 = 0
    /// A large screen (RouteContainer: a regular width): panes when there's room, a width cap,
    /// the navigation bar always shown. A compact width (an iPhone, landscape too; the folded Duo) keeps
    /// one screen at a time. Not the height: the opened Duo's screen is wide but compact in height.
    @Published private(set) var largeScreen = false

    /// The link between a bot workspace on this stack and the detail beside it (IosWorkspaceChart).
    let workspaceChart = IosWorkspaceChart()

    /// The sheet on show. A pushed screen would open underneath it, so a sheet shows only while its
    /// own screen is in front, and comes back with that screen.
    @Published private(set) var sheet: SheetEntry? = nil
    private var openSheets: [SheetEntry] = []

    init(tab: Int32) { self.tab = tab }

    func open(_ entry: SheetEntry) {
        openSheets.append(entry)
        showTopSheet()
    }

    /// The screen closed it.
    func close(_ sheet: CommonNativeSheet) {
        openSheets.removeAll { $0.sheet === sheet }
        showTopSheet()
    }

    /// The user closed it: a swipe, a tap outside or the close button.
    func dismissSheet() {
        guard let entry = sheet else { return }
        close(entry.sheet)
        entry.sheet.dismissed()
    }

    private func showTopSheet() {
        let front = path.last?.id ?? rootID
        let top = openSheets.last { $0.owner == front || (detailOwner == front && $0.owner == detail?.id) }
        if top?.id != sheet?.id { sheet = top }
    }

    /// Whether there's room for a list and its detail side by side.
    var panesFit: Bool { largeScreen && areaWidth >= CGFloat(IosPanes.shared.twoPaneMinWidth) }

    /// Whether the tab's list may open its detail by itself: there's room, and the list is what shows.
    var keepsDetail: Bool { panesFit && path.isEmpty && tabDetail == nil }

    /// Whether the detail is the tab's own, always beside its list: a bot on Bots, a chart on Pairs.
    var detailStays: Bool { detailOwner == rootID && detail.map { isTabDetail($0.route) } == true }

    /// Whether the screen `entryID` is the tab's own detail with something it opened beside it: the
    /// close there brings the tab's list back, so this one needs no back.
    func hidesBack(_ entryID: UUID) -> Bool { tabDetail?.id == entryID && detailOwner == entryID }

    private func isTabDetail(_ route: any CommonAppRoute) -> Bool {
        IosPanes.shared.isTabDetail(tab: tab, detail: route, homeIsBot: homeIsBot)
    }

    /// How `route`, opened from `owner` (nil: the root), shows: 0 over it, 1 beside it, 2 beside the bot workspace.
    func panes(for route: any CommonAppRoute, from owner: (any CommonAppRoute)?) -> Int32 {
        guard largeScreen, areaWidth > 0 else { return 0 }
        return IosPanes.shared.panes(areaWidth: Double(areaWidth), list: owner, tab: tab, detail: route, homeIsBot: homeIsBot)
    }

    /// A push from the screen `ownerID` (`ownerRoute` nil for the root): beside it when it's its detail.
    func push(_ route: any CommonAppRoute, from ownerID: UUID, ownerRoute: (any CommonAppRoute)?) {
        if panes(for: route, from: ownerRoute) != 0 {
            detailOwner = ownerID
            detailOwnerRoute = ownerRoute
            detail = RouteEntry(route: route)
        } else {
            path.append(RouteEntry(route: route))
        }
    }

    /// A push from the detail: it becomes a screen of its own, and what it opens goes beside it or over it.
    func pushFromDetail(_ route: any CommonAppRoute) {
        guard let shown = detail else {
            // It closed itself first (a run's form, for its result): in its place, beside the same list.
            push(route, from: path.last?.id ?? rootID, ownerRoute: path.last?.route)
            return
        }
        let stays = detailStays
        closeDetail()
        path.append(shown)
        push(route, from: shown.id, ownerRoute: shown.route)
        if stays { tabDetail = shown }
    }

    /// The tab's list again, with its own detail beside it, once nothing that opened is left.
    private func restoreTabDetail() {
        guard let chart = tabDetail, detail == nil, path.isEmpty || path == [chart] else { return }
        guard panes(for: chart.route, from: nil) != 0 else {
            if path.isEmpty { tabDetail = nil }
            return
        }
        tabDetail = nil
        detailOwner = rootID
        detailOwnerRoute = nil
        detail = chart
        if !path.isEmpty { path.removeAll() }
    }

    /// The detail's own close or back.
    func dismissDetail() {
        closeDetail()
        restoreTabDetail()
    }

    /// Back on the screen `ownerID`: it goes, with its detail.
    func pop(from ownerID: UUID) {
        if detailOwner == ownerID { closeDetail() }
        if !path.isEmpty { path.removeLast() }
    }

    func closeDetail() {
        detail = nil
        detailOwner = nil
        detailOwnerRoute = nil
    }

    func popToRoot() {
        closeDetail()
        path.removeAll()
    }

    func setArea(width: CGFloat, largeScreen: Bool) {
        guard width != areaWidth || largeScreen != self.largeScreen else { return }
        areaWidth = width
        self.largeScreen = largeScreen
        // Room again: the tab's own detail goes back beside its list.
        restoreTabDetail()
        // No room for two panes now (Split View, Slide Over, the Duo folded): the detail goes over its list.
        guard let shown = detail, panes(for: shown.route, from: detailOwnerRoute) == 0 else { return }
        let ownerIsTop = detailOwner == (path.last?.id ?? rootID)
        let stays = detailStays
        closeDetail()
        if ownerIsTop {
            if stays { tabDetail = shown }
            path.append(shown)
        }
    }

    /// A detail goes when the screen it's beside leaves the path (a native back, a swipe).
    private func dropOrphanedDetail() {
        guard let owner = detailOwner, owner != rootID, !path.contains(where: { $0.id == owner }) else { return }
        closeDetail()
    }
}

enum ShellTab: Hashable { case bots, pairs, stats, backtest }

/// What the shell follows from Kotlin (IosShellState): whether there are bots, deep links and
/// the theme. Kotlin calls back on the main thread.
final class ShellModel: ObservableObject {
    @Published var hasBots: Bool? = nil
    /// A backtest server is saved: the Backtest tab is there.
    @Published private(set) var hasBacktest = false
    @Published var selectedTab: ShellTab = .bots {
        didSet {
            guard selectedTab != oldValue else { return }
            switch selectedTab {
            case .bots: botsNav.visit += 1
            case .pairs: pairsNav.visit += 1
            case .stats: statsNav.visit += 1
            case .backtest: backtestNav.visit += 1
            }
        }
    }
    /// Bumped when the theme mode or primary colour changes, so colours are read again.
    @Published var themeVersion = 0
    /// The width the detail beside a bot workspace was dragged to, on every tab; 0 until it is.
    @Published private(set) var detailWidth: Double = 0
    /// The same for a list beside its detail.
    @Published private(set) var listWidth: Double = 0
    /// App lock (IosShellState.observeLock): its screen shows (locked, or choosing a new PIN). Read
    /// at once, so a locked app never shows a frame of bots.
    @Published private(set) var locked = MainViewControllerKt.shellState.lockedNow()
    @Published private(set) var lockEnabled = MainViewControllerKt.shellState.lockEnabledNow()
    /// Face ID's prompt is up: no privacy cover under it.
    @Published private(set) var authenticating = false
    /// The lock screen has asked once since it showed or the app came back from the background,
    /// so a cancelled prompt waits for the button.
    private var asked = false
    let botsNav = NavModel(tab: 0)
    let pairsNav = NavModel(tab: 1)
    let statsNav = NavModel(tab: 2)
    let backtestNav = NavModel(tab: 3)
    let setupNav = NavModel(tab: 0)
    private var started = false

    private var state: IosShellState { MainViewControllerKt.shellState }

    /// The stack in front, whose sheet shows.
    var frontNav: NavModel {
        guard hasBots == true else { return setupNav }
        switch selectedTab {
        case .bots: return botsNav
        case .pairs: return pairsNav
        case .stats: return statsNav
        case .backtest: return backtestNav
        }
    }

    /// Whether the app switcher's cover shows (LockCover), but not under Face ID's own prompt.
    func covered(in phase: ScenePhase) -> Bool { lockEnabled && phase != .active && !authenticating }

    func start() {
        guard !started else { return }
        started = true
        detailWidth = state.detailWidth
        listWidth = state.listWidth
        state.observeSaved { [weak self] any, backtest, onlyBacktest in
            guard let self else { return }
            hasBacktest = backtest.boolValue
            if !hasBacktest, selectedTab == .backtest {
                backtestNav.popToRoot()
                selectedTab = .bots
            } else if onlyBacktest.boolValue, hasBots != true {
                // Nothing else saved when the tabs show: open on it.
                selectedTab = .backtest
            }
            hasBots = any.boolValue
        }
        state.observeHomeIsBot { [weak self] homeIsBot in
            guard let self else { return }
            for nav in [botsNav, pairsNav, statsNav, backtestNav, setupNav] { nav.homeIsBot = homeIsBot.boolValue }
        }
        state.observeDeepLinks { [weak self] route in self?.follow(route) }
        state.observeTheme { [weak self] _ in self?.themeVersion += 1 }
        state.observeLock { [weak self] locked, enabled, authenticating in
            guard let self else { return }
            if !locked.boolValue { asked = false }
            self.locked = locked.boolValue
            self.lockEnabled = enabled.boolValue
            self.authenticating = authenticating.boolValue
        }
    }

    /// Asks for Face ID, when it's on, once the app is in front and locked, unless it already asked since. A
    /// turn later, so the scene phase has reached App lock first: back within Lock after, it's
    /// unlocked by then and doesn't ask.
    func askToUnlock(phase: ScenePhase) {
        if phase == .background { asked = false }
        guard phase == .active else { return }
        DispatchQueue.main.async { [self] in
            guard !asked, state.lockedNow() else { return }
            asked = true
            state.unlock()
        }
    }

    /// A notification or widget tap: the Bots tab with nothing pushed, then [route] if any.
    private func follow(_ route: (any CommonAppRoute)?) {
        selectedTab = .bots
        botsNav.popToRoot()
        if let route { botsNav.push(route, from: botsNav.rootID, ownerRoute: nil) }
    }

    /// Keeps the detail's dragged width; 0 is back to the default.
    func setDetailWidth(_ width: Double) {
        detailWidth = width
        state.detailWidth = width
    }

    func setListWidth(_ width: Double) {
        listWidth = width
        state.listWidth = width
    }

    /// The in-app choice: nil follows the system.
    var colorScheme: ColorScheme? {
        _ = themeVersion
        guard let dark = state.forcedDark() else { return nil }
        return dark.boolValue ? .dark : .light
    }

    func tint(dark: Bool) -> Color { _ = themeVersion; return Color(argb: state.tintArgb(dark: dark)) }
    func background(dark: Bool) -> Color { _ = themeVersion; return Color(argb: state.backgroundArgb(dark: dark)) }
}

extension Color {
    init(argb: Int32) {
        let v = UInt32(bitPattern: argb)
        self.init(
            .sRGB,
            red: Double((v >> 16) & 0xFF) / 255,
            green: Double((v >> 8) & 0xFF) / 255,
            blue: Double(v & 0xFF) / 255,
            opacity: Double((v >> 24) & 0xFF) / 255
        )
    }
}

// MARK: - Toolbar view models

/// A toolbar button or menu from the route's IosChrome. The id is its position and label, so an
/// unchanged toolbar keeps its views.
struct ToolbarItemVM: Identifiable {
    let id: String
    let item: IosToolbarItem
    /// Menu entries grouped where `dividerBefore` starts a new group (shown as sections).
    let sections: [[MenuEntryVM]]

    init(index: Int, item: IosToolbarItem) {
        self.id = "\(index):\(item.label)"
        self.item = item
        var groups: [[MenuEntryVM]] = []
        for (j, entry) in item.entries.enumerated() {
            let vm = MenuEntryVM(id: "\(j):\(entry.label)", entry: entry)
            if entry.dividerBefore || groups.isEmpty { groups.append([vm]) } else { groups[groups.count - 1].append(vm) }
        }
        self.sections = groups
    }
}

struct MenuEntryVM: Identifiable {
    let id: String
    let entry: IosMenuEntry
}

// MARK: - Routes

/// Hosts one route's Compose content and bridges its navigation and chrome to SwiftUI.
struct ComposeRoute: UIViewControllerRepresentable {
    let route: any CommonAppRoute
    /// Its id on the path, the stack's rootID or the detail's: whose sheets these are.
    let entryID: UUID
    let navModel: NavModel
    /// The stack's link between a bot workspace and the detail beside it.
    let workspaceChart: IosWorkspaceChart
    /// The pane beside a list (DetailPane) rather than a list or a lone screen.
    var isDetail = false
    /// iPad: what the pane beside this list shows, so the list marks the row that opened it.
    var paneDetail: (any CommonAppRoute)? = nil
    /// iPad: room for a detail beside this list, so Bots and Pairs keep one open (KeepDetailOpen).
    var panesFit = false
    /// Which visit to the tab this is (NavModel.visit).
    var visit: Int32 = 0
    let onPush: (any CommonAppRoute) -> Void
    let onPop: () -> Void
    let onPopToRoot: () -> Void
    let onChrome: (IosChrome) -> Void

    func makeCoordinator() -> IosPaneState {
        IosPaneState(chart: workspaceChart, isDetail: isDetail)
    }

    func makeUIViewController(context: Context) -> UIViewController {
        let navigator = BridgeNavigator(onPush: onPush, onPop: onPop, onPopToRoot: onPopToRoot)
        context.coordinator.setDetail(route: paneDetail)
        context.coordinator.setPanesFit(fit: panesFit)
        context.coordinator.setVisit(number: visit)
        // From a composition effect too: hop, as with the chrome.
        let sheets = BridgeSheetPresenter(
            onPresent: { [weak navModel, entryID] sheet in
                DispatchQueue.main.async { navModel?.open(SheetEntry(sheet: sheet, owner: entryID, navigator: navigator)) }
            },
            onClose: { [weak navModel] sheet in
                DispatchQueue.main.async { navModel?.close(sheet) }
            }
        )
        return IosShellKt.makeRouteController(route: route, navigator: navigator, pane: context.coordinator, sheets: sheets) { chrome in
            // Published from a composition effect: hop so SwiftUI state isn't changed mid-update.
            DispatchQueue.main.async { onChrome(chrome) }
        }
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {
        context.coordinator.setDetail(route: paneDetail)
        context.coordinator.setPanesFit(fit: panesFit)
        context.coordinator.setVisit(number: visit)
    }
}

/// What a route published (ProvideChrome), for a bar.
struct ChromeState {
    var title = ""
    var subtitle: String? = nil
    var subtitleDotArgb: Int32 = 0
    var subtitleAfterDot: String? = nil
    var titleIsPair = false
    var barHidden = false
    var barColorArgb: Int32 = 0
    var items: [ToolbarItemVM] = []

    init() {}

    init(_ chrome: IosChrome) {
        title = chrome.title
        subtitle = chrome.subtitle
        subtitleDotArgb = chrome.subtitleDotArgb
        subtitleAfterDot = chrome.subtitleAfterDot
        titleIsPair = chrome.titleIsPair
        barHidden = chrome.barHidden
        barColorArgb = chrome.barColorArgb
        items = chrome.items.enumerated().map { ToolbarItemVM(index: $0.offset, item: $0.element) }
    }

    var hasSecondLine: Bool { subtitle != nil || subtitleDotArgb != 0 }

    /// The title; a pair ("BTC/USDT") with its quote smaller, regular weight and dimmed, as the
    /// app draws pairs everywhere (`pairAnnotated`).
    var titleText: Text {
        guard titleIsPair, let slash = title.firstIndex(of: "/"), slash != title.startIndex else {
            return Text(title)
        }
        let base = Text(String(title[..<slash]))
        let quote = Text(String(title[slash...]))
            .font(.subheadline.weight(.regular))
            .foregroundStyle(.secondary)
        return Text("\(base)\(quote)")
    }
}

/// The title and its second line: the state, the Bot screen's connection dot
/// (ScreenChrome.subtitleDot) and the last update.
struct ChromeTitleView: View {
    let chrome: ChromeState
    var alignment: HorizontalAlignment = .center

    var body: some View {
        VStack(alignment: alignment, spacing: 0) {
            chrome.titleText.font(.headline).lineLimit(1)
            if chrome.hasSecondLine {
                HStack(spacing: 5) {
                    if let subtitle = chrome.subtitle {
                        Text(subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    }
                    if chrome.subtitleDotArgb != 0 {
                        Circle().fill(Color(argb: chrome.subtitleDotArgb)).frame(width: 7, height: 7)
                    }
                    if let after = chrome.subtitleAfterDot {
                        Text(after).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
            }
        }
    }
}

/// A route's toolbar buttons and menus.
struct ChromeItemsView: View {
    let items: [ToolbarItemVM]

    var body: some View {
        ForEach(items) { vm in
            if vm.item.isMenu {
                ChromeMenuView(vm: vm)
            } else {
                ChromeButtonView(item: vm.item)
            }
        }
    }
}

/// A route on a stack, with its published chrome as the native bar. On iPad, the detail it
/// opened (NavModel.detail) beside it.
struct PathRouteView: View {
    let route: any CommonAppRoute
    /// Its id on the path, or the stack's rootID.
    let entryID: UUID
    @ObservedObject var navModel: NavModel
    /// A tab's root rather than a pushed screen.
    let isTabRoot: Bool

    @EnvironmentObject private var shell: ShellModel
    @Environment(\.colorScheme) private var colorScheme
    @State private var chrome = ChromeState()
    /// While the divider is dragged, the width of the pane it sizes: the detail beside a workspace, else the list.
    @State private var draggedWidth: Double? = nil

    /// The route as IosPanes knows it: nil for the tab's root.
    private var ownerRoute: (any CommonAppRoute)? { isTabRoot ? nil : route }

    /// The detail beside this screen, and how (1 beside a list, 2 beside the bot workspace).
    private var shownDetail: (entry: RouteEntry, panes: Int32)? {
        guard navModel.detailOwner == entryID, let detail = navModel.detail else { return nil }
        let panes = navModel.panes(for: detail.route, from: ownerRoute)
        return panes == 0 ? nil : (detail, panes)
    }

    /// A lone screen's width on a large screen: at most IosPanes.maxPaneWidth unless it fills the width.
    private var maxWidth: CGFloat {
        guard navModel.largeScreen, navModel.areaWidth > 0,
              !IosPanes.shared.fillsWidth(areaWidth: Double(navModel.areaWidth), route: ownerRoute, tab: navModel.tab, homeIsBot: navModel.homeIsBot)
        else { return .infinity }
        return CGFloat(IosPanes.shared.maxPaneWidth)
    }

    var body: some View {
        let detail = shownDetail
        let besideWorkspace = detail?.panes == 2
        let split = detail.map {
            besideWorkspace
                ? IosPanes.shared.detailSplit(areaWidth: Double(navModel.areaWidth), list: ownerRoute, saved: shell.detailWidth)
                : IosPanes.shared.listSplit(areaWidth: Double(navModel.areaWidth), detail: $0.entry.route, saved: shell.listWidth)
        }
        let paneWidth = split.map { CGFloat(draggedWidth ?? $0.width) }
        let listWidth = besideWorkspace ? nil : paneWidth
        HStack(spacing: 0) {
            // First, whatever the layout, so the route's Compose controller stays the same one.
            ComposeRoute(
                route: route,
                entryID: entryID,
                navModel: navModel,
                workspaceChart: navModel.workspaceChart,
                paneDetail: detail?.entry.route,
                panesFit: isTabRoot ? navModel.keepsDetail : navModel.panesFit,
                visit: navModel.visit,
                onPush: { [navModel, entryID, ownerRoute] in navModel.push($0, from: entryID, ownerRoute: ownerRoute) },
                onPop: { [navModel, entryID] in navModel.pop(from: entryID) },
                onPopToRoot: { [navModel] in navModel.popToRoot() }
            ) { chrome = ChromeState($0) }
            .frame(width: listWidth)
            // Not .infinity for a list beside a detail: the two would share the width half and half.
            .frame(maxWidth: detail == nil ? maxWidth : listWidth ?? .infinity)
            if let detail {
                Divider()
                    .overlay {
                        if let split, split.resizable {
                            PaneDividerHandle(split: split, sizesLeft: !besideWorkspace, width: $draggedWidth) {
                                if besideWorkspace { shell.setDetailWidth($0) } else { shell.setListWidth($0) }
                            }
                        }
                    }
                    // Over both panes, which its touch area overlaps.
                    .zIndex(1)
                DetailPane(entry: detail.entry, navModel: navModel)
                    .frame(width: besideWorkspace ? paneWidth : nil)
                    .frame(maxWidth: detail.panes == 2 ? nil : .infinity)
                    // Another detail is another screen, not this one updated.
                    .id(detail.entry.id)
            }
        }
        .frame(maxWidth: .infinity)
        // Every route runs to the bottom edge, as a native list does: a tab root under the
        // floating tab bar, a pushed screen under the home indicator. Compose gets the inset
        // as LocalBottomBarPadding (PlatformRouteChrome.ios.kt) and pads its list's end by it.
        .ignoresSafeArea(.container, edges: .bottom)
        .background(shell.background(dark: colorScheme == .dark).ignoresSafeArea())
        // A bar colour (ScreenChrome.barColor) fills the bar and the status bar above it; a band
        // of that colour at the top of the content continues it (the Bots tab's summary).
        .toolbarBackground(chrome.barColorArgb != 0 ? Color(argb: chrome.barColorArgb) : .clear, for: .navigationBar)
        .toolbarBackground(chrome.barColorArgb != 0 ? .visible : .automatic, for: .navigationBar)
        // Not hidden on a large screen: there the tab bar floats at the top, and without a
        // navigation bar to make room for it, it covers the top of a tab with its own header
        // (Pairs' search, Stats' chips). Hyprr does the same on iPad.
        .toolbar(chrome.barHidden && !navModel.largeScreen ? .hidden : .automatic, for: .navigationBar)
        .navigationBarBackButtonHidden(detail != nil && navModel.hidesBack(entryID))
        .navigationTitle(chrome.title)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if chrome.hasSecondLine || chrome.titleIsPair {
                ToolbarItem(placement: .principal) { ChromeTitleView(chrome: chrome) }
            }
            ToolbarItemGroup(placement: .topBarTrailing) { ChromeItemsView(items: chrome.items) }
        }
    }
}

/// The grip on the divider between a screen and its detail: dragged, it resizes the list, or the
/// detail beside a bot workspace, within `split`; a double tap puts it back. The same as Compose's
/// ResizablePanes, for the one divider SwiftUI draws.
struct PaneDividerHandle: View {
    let split: IosPaneSplit
    /// Whether `split` is the pane on the left (the list) or on the right (the detail).
    let sizesLeft: Bool
    /// The pane's width during a drag, nil otherwise.
    @Binding var width: Double?
    /// The width to keep, 0 for the default.
    let onResize: (Double) -> Void

    @State private var hovered = false
    /// Resets by itself when the system cancels the drag.
    @GestureState private var dragging = false

    private func clamp(_ value: Double) -> Double { min(max(value, split.min), split.max) }
    private func dragged(_ drag: DragGesture.Value) -> Double {
        clamp(split.width + (sizesLeft ? drag.translation.width : -drag.translation.width))
    }

    var body: some View {
        Capsule()
            .fill(dragging || hovered ? AnyShapeStyle(.tint) : AnyShapeStyle(Color.secondary.opacity(0.6)))
            .frame(width: 3, height: 28)
            .frame(width: 24)
            .frame(maxHeight: .infinity)
            .contentShape(Rectangle())
            .onHover { hovered = $0 }
            .onTapGesture(count: 2) { onResize(0) }
            // Global: the handle moves with the drag.
            .gesture(
                DragGesture(minimumDistance: 3, coordinateSpace: .global)
                    .updating($dragging) { _, state, _ in state = true }
                    .onChanged { width = dragged($0) }
                    .onEnded {
                        onResize(dragged($0))
                        width = nil
                    }
            )
            .onChange(of: dragging) { _, isDragging in if !isDragging { width = nil } }
            .accessibilityElement()
            .accessibilityLabel(sizesLeft ? "Resize the list" : "Resize the pane on the right")
            .accessibilityValue("\(Int(split.width))")
            .accessibilityAdjustableAction { direction in
                onResize(clamp(split.width + (direction == .increment ? 40 : -40)))
            }
    }
}

/// A large screen: a detail beside its list, with a bar of its own: close (not for the tab's own
/// detail, which is always there), its title and its actions.
struct DetailPane: View {
    let entry: RouteEntry
    let navModel: NavModel

    @State private var chrome = ChromeState()

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 14) {
                if !navModel.detailStays {
                    Button { navModel.dismissDetail() } label: {
                        Image(systemName: "xmark").font(.body.weight(.semibold))
                    }
                    .accessibilityLabel("Close")
                }
                ChromeTitleView(chrome: chrome, alignment: .leading)
                Spacer(minLength: 8)
                ChromeItemsView(items: chrome.items)
            }
            .padding(.horizontal, 16)
            .frame(height: 52)
            .background(chrome.barColorArgb != 0 ? Color(argb: chrome.barColorArgb) : .clear)
            ComposeRoute(
                route: entry.route,
                entryID: entry.id,
                navModel: navModel,
                workspaceChart: navModel.workspaceChart,
                isDetail: true,
                onPush: { [navModel] in navModel.pushFromDetail($0) },
                onPop: { [navModel] in navModel.dismissDetail() },
                onPopToRoot: { [navModel] in navModel.popToRoot() }
            ) { chrome = ChromeState($0) }
        }
    }
}

struct ChromeButtonView: View {
    let item: IosToolbarItem

    var body: some View {
        Button(action: item.onClick) {
            Image(systemName: item.symbol ?? "questionmark")
                .overlay(alignment: .topTrailing) {
                    if item.badge > 0 {
                        Text(item.badge > 99 ? "99+" : "\(item.badge)")
                            .font(.caption2.bold())
                            .foregroundStyle(.white)
                            .padding(.horizontal, 4)
                            .background(Capsule().fill(.red))
                            .offset(x: 10, y: -8)
                    }
                }
        }
        .disabled(!item.enabled)
        .foregroundStyle(item.destructive ? AnyShapeStyle(.red) : AnyShapeStyle(.tint))
        // The explicit style above overrides SwiftUI's own dimming of a disabled button.
        .opacity(item.enabled ? 1 : 0.35)
        .accessibilityLabel(item.badge > 0 ? "\(item.label), \(item.badge)" : item.label)
    }
}

struct ChromeMenuView: View {
    let vm: ToolbarItemVM

    var body: some View {
        Menu {
            ForEach(Array(vm.sections.enumerated()), id: \.offset) { _, section in
                Section {
                    ForEach(section) { e in
                        Button(role: e.entry.destructive ? .destructive : nil, action: e.entry.onClick) {
                            if e.entry.checked {
                                Label(e.entry.label, systemImage: "checkmark")
                            } else {
                                Text(e.entry.label)
                            }
                        }
                        .disabled(!e.entry.enabled)
                    }
                }
            }
        } label: {
            if let symbol = vm.item.symbol {
                Image(systemName: symbol)
            } else {
                HStack(spacing: 2) {
                    Text(vm.item.label).lineLimit(1)
                    Image(systemName: "chevron.down").font(.caption2)
                }
            }
        }
        .accessibilityLabel(vm.item.label)
    }
}

/// One tab: a NavigationStack from its root route, pushing routes natively.
struct RouteContainer: View {
    let rootRoute: any CommonAppRoute
    @ObservedObject var navModel: NavModel
    var isTabRoot = true

    @Environment(\.horizontalSizeClass) private var horizontalSizeClass

    private var largeScreen: Bool { horizontalSizeClass == .regular }

    var body: some View {
        NavigationStack(path: $navModel.path) {
            PathRouteView(route: rootRoute, entryID: navModel.rootID, navModel: navModel, isTabRoot: isTabRoot)
                .navigationDestination(for: RouteEntry.self) { entry in
                    PathRouteView(route: entry.route, entryID: entry.id, navModel: navModel, isTabRoot: false)
                        // One popped and pushed in its place in one go is another screen, not the same one updated.
                        .id(entry.id)
                }
        }
        // The panes follow the stack's width and the size classes (rotation, Split View, the Duo's hinge).
        .onGeometryChange(for: CGFloat.self) { $0.size.width } action: { navModel.setArea(width: $0, largeScreen: largeScreen) }
        .onChange(of: largeScreen) { _, large in navModel.setArea(width: navModel.areaWidth, largeScreen: large) }
        // Tab bar only on the tab's root (by depth: steadier than per-destination hiding).
        .toolbar(navModel.path.isEmpty ? .automatic : .hidden, for: .tabBar)
    }
}

// MARK: - Sheets

/// A sheet a screen has open (PlatformSheet in Kotlin).
struct SheetEntry: Identifiable {
    let id = UUID()
    let sheet: CommonNativeSheet
    /// The screen's entry: ComposeRoute.entryID.
    let owner: UUID
    /// The screen's own, for what the sheet's content pushes.
    let navigator: BridgeNavigator
}

/// Hosts an open sheet's Compose content.
struct ComposeSheet: UIViewControllerRepresentable {
    let entry: SheetEntry
    let isExpanded: () -> Bool
    let onStepUp: () -> Void
    let onStepDown: () -> Void
    let onHeader: (CommonSheetHeader) -> Void
    let onHeight: (CGFloat) -> Void

    func makeUIViewController(context: Context) -> UIViewController {
        IosShellKt.makeSheetController(
            sheet: entry.sheet,
            navigator: entry.navigator,
            isExpanded: { KotlinBoolean(bool: isExpanded()) },
            onStepUp: onStepUp,
            onStepDown: onStepDown,
            // From composition and layout: hop, as with a route's chrome.
            onHeader: { header in DispatchQueue.main.async { onHeader(header) } },
            onHeight: { height in DispatchQueue.main.async { onHeight(CGFloat(truncating: height)) } }
        )
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {}
}

/// A native sheet around shared content: its title bar, and its height (SheetSize in Kotlin).
struct SheetView: View {
    let entry: SheetEntry
    let navModel: NavModel

    @EnvironmentObject private var shell: ShellModel
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.scenePhase) private var scenePhase
    @State private var header: CommonSheetHeader? = nil
    @State private var detent: PresentationDetent = .medium
    /// The content's height, and the title bar's above it.
    @State private var contentHeight: CGFloat = 200
    @State private var barHeight: CGFloat = 64

    private var size: CommonSheetSize { entry.sheet.size }
    private var canDismiss: Bool { header?.dismissible ?? true }

    var body: some View {
        NavigationStack {
            ComposeSheet(
                entry: entry,
                isExpanded: { size != .half || detent == .large },
                onStepUp: { withAnimation { detent = .large } },
                onStepDown: {
                    if size == .half && detent == .large { withAnimation { detent = .medium } } else { navModel.dismissSheet() }
                },
                onHeader: { header = $0 },
                onHeight: { contentHeight = $0 }
            )
            // A list runs behind the home indicator, and ends above it (LocalBottomBarPadding).
            .ignoresSafeArea(.container, edges: size == .content ? [] : .bottom)
            .onGeometryChange(for: CGFloat.self) { $0.safeAreaInsets.top } action: { if $0 > 0 { barHeight = $0 } }
            .navigationTitle(header?.title ?? "")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button { navModel.dismissSheet() } label: { Image(systemName: "xmark") }
                        .accessibilityLabel("Close")
                        .disabled(!canDismiss)
                }
                if let label = header?.actionLabel {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button(label) { entry.sheet.runAction() }.disabled(header?.actionEnabled != true)
                    }
                }
            }
        }
        .modifier(SheetHeight(size: size, height: contentHeight + barHeight, detent: $detent))
        .presentationDragIndicator(.visible)
        .interactiveDismissDisabled(!canDismiss)
        .tint(shell.tint(dark: colorScheme == .dark))
        .preferredColorScheme(shell.colorScheme)
        // A sheet is above ContentView's lock screen and cover, so it has a cover of its own.
        .overlay { if shell.locked || shell.covered(in: scenePhase) { LockCover() } }
    }
}

/// The heights a sheet stops at: its content's, half and full, or full.
private struct SheetHeight: ViewModifier {
    let size: CommonSheetSize
    let height: CGFloat
    @Binding var detent: PresentationDetent

    func body(content: Content) -> some View {
        if size == .content {
            content.presentationDetents([.height(height)])
        } else if size == .half {
            content.presentationDetents([.medium, .large], selection: $detent)
        } else {
            content.presentationDetents([.large])
        }
    }
}

/// Shows the open sheet of the stack in front. One for all tabs, so a deep link to another tab
/// takes the sheet away with the tab. Not while locked: it would be above the PIN screen. It's back
/// once the app is unlocked.
struct SheetHost: ViewModifier {
    @ObservedObject var navModel: NavModel
    @ObservedObject var shell: ShellModel

    func body(content: Content) -> some View {
        content.sheet(item: Binding(
            get: { shell.locked ? nil : navModel.sheet },
            // SwiftUI also clears it as the lock takes the sheet away: only the user closes it for good.
            set: { if $0 == nil && !shell.locked { navModel.dismissSheet() } }
        )) { entry in
            SheetView(entry: entry, navModel: navModel)
        }
    }
}

// MARK: - Root

/// The tabs, or on first run (no bots) Add Bot on its own.
struct RootShell: View {
    @EnvironmentObject private var shell: ShellModel
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        Group {
            switch shell.hasBots {
            case .none:
                shell.background(dark: colorScheme == .dark).ignoresSafeArea()
            case .some(false):
                RouteContainer(rootRoute: IosRoutes.shared.addBot(), navModel: shell.setupNav, isTabRoot: false)
            case .some(true):
                tabs
            }
        }
        .tint(shell.tint(dark: colorScheme == .dark))
        .modifier(SheetHost(navModel: shell.frontNav, shell: shell))
    }

    private var tabs: some View {
        TabView(selection: $shell.selectedTab) {
            RouteContainer(rootRoute: IosRoutes.shared.bots(), navModel: shell.botsNav)
                .tabItem { Label("Bots", image: "BotsTab") } // the FreqDroid robot, as on Android
                .tag(ShellTab.bots)
            RouteContainer(rootRoute: IosRoutes.shared.pairs(), navModel: shell.pairsNav)
                .tabItem { Label("Pairs", systemImage: "chart.line.uptrend.xyaxis") }
                .tag(ShellTab.pairs)
            RouteContainer(rootRoute: IosRoutes.shared.stats(), navModel: shell.statsNav)
                .tabItem { Label("Stats", systemImage: "chart.bar.fill") }
                .tag(ShellTab.stats)
            if shell.hasBacktest {
                RouteContainer(rootRoute: IosRoutes.shared.backtest(), navModel: shell.backtestNav)
                    .tabItem { Label("Backtest", systemImage: "flask.fill") }
                    .tag(ShellTab.backtest)
            }
        }
        .modifier(MinimizeTabBarOnScroll())
    }
}

/// iOS 26's floating tab bar shrinks while a list scrolls down, as the Android bar hides.
struct MinimizeTabBarOnScroll: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content.tabBarMinimizeBehavior(.onScrollDown)
        } else {
            content
        }
    }
}

struct ContentView: View {
    @StateObject private var shell = ShellModel()
    @Environment(\.scenePhase) private var scenePhase

    var body: some View {
        ZStack {
            RootShell()
                .accessibilityHidden(shell.locked)
            // App lock's PIN screen (shared Compose), above the native bars.
            if shell.locked {
                LockScreen().ignoresSafeArea()
            }
            // While the app isn't active, the cover the app switcher shows.
            if shell.covered(in: scenePhase) {
                LockCover()
            }
        }
        .environmentObject(shell)
        .preferredColorScheme(shell.colorScheme)
        .onAppear {
            shell.start()
            shell.askToUnlock(phase: scenePhase)
        }
        .onChange(of: scenePhase) { _, phase in shell.askToUnlock(phase: phase) }
        .onChange(of: shell.locked) { _, _ in shell.askToUnlock(phase: scenePhase) }
    }
}

/// App lock's screen: the PIN pad, Face ID's key and "Forgot PIN?" (AppLockOverlay in Kotlin).
struct LockScreen: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController { IosShellKt.makeLockController() }
    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}

/// The cover the app switcher shows while App lock is on: nothing of the app's.
struct LockCover: View {
    @EnvironmentObject private var shell: ShellModel
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let dark = colorScheme == .dark
        ZStack {
            shell.background(dark: dark).ignoresSafeArea()
            Image(systemName: "lock.fill")
                .font(.system(size: 44))
                .foregroundStyle(shell.tint(dark: dark))
        }
    }
}
