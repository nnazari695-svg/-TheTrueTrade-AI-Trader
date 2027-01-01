import SwiftUI
import UserNotifications
import WidgetKit
import FreqDroidKit

@main
struct iOSApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) var appDelegate
    @Environment(\.scenePhase) private var scenePhase

    init() {
        // First, before Koin, so crashes while starting up are reported too (Release builds only)
        CrashReporting.start()

        BackgroundRefresh.register()

        MainViewControllerKt.doInitKoin(push: PushPlatform.shared)

        let bridge = MainViewControllerKt.sharedBridge
        bridge.onScheduleChangedCallback = { active, secs in
            let interval = active.boolValue ? secs.doubleValue : nil
            Task { @MainActor in BackgroundRefresh.setNtfyInterval(interval) }
        }

        MainViewControllerKt.widgetBridge.onSnapshotUpdatedCallback = {
            WidgetCenter.shared.reloadAllTimelines()
        }
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .onOpenURL { url in handleWidgetURL(url) }
        }
        .onChange(of: scenePhase) { _, newPhase in
            // The bots' websockets live while the app is in front; .inactive (Control Centre, the
            // app switcher) keeps them open.
            if newPhase == .active {
                MainViewControllerKt.sharedBridge.setForeground(active: true)
            } else if newPhase == .background {
                MainViewControllerKt.sharedBridge.setForeground(active: false)
                // The home screen is next: the widgets get the latest, and a widget just added its refresh.
                MainViewControllerKt.widgetBridge.save { _ in }
                Task { await BackgroundRefresh.schedule() }
            }
            if newPhase == .active {
                MainViewControllerKt.sharedBridge.importPushInbox { _ in }
                MainViewControllerKt.sharedBridge.performPoll { _ in }
                MainViewControllerKt.sharedBridge.performTradeSync { _ in }
                MainViewControllerKt.widgetBridge.refresh { _ in }
            }
        }
    }
}

// MARK: - AppDelegate (UNUserNotificationCenterDelegate)

class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {

    func application(
        _ application: UIApplication,
        didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]? = nil
    ) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }

    // APNs answers the registerForRemoteNotifications() that PushPlatform makes for the push relay.
    func application(
        _ application: UIApplication,
        didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data
    ) {
        PushPlatform.shared.didRegister(deviceToken: deviceToken)
    }

    func application(
        _ application: UIApplication,
        didFailToRegisterForRemoteNotificationsWithError error: Error
    ) {
        PushPlatform.shared.didFailToRegister(error)
    }

    /// A relay push, which iOS shows by itself: its `content-available` wakes the app for the widgets.
    /// Not when the user has force-quit the app, and not for every push if there are many.
    func application(
        _ application: UIApplication,
        didReceiveRemoteNotification userInfo: [AnyHashable: Any],
        fetchCompletionHandler completionHandler: @escaping (UIBackgroundFetchResult) -> Void
    ) {
        Task { @MainActor in completionHandler(await BackgroundRefresh.afterPush()) }
    }

    /// Called when the user taps a notification while the app is in the foreground OR background.
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        // A relay push the extension filed while the app was closed: in the list before it opens.
        MainViewControllerKt.sharedBridge.importPushInbox { _ in }
        MainViewControllerKt.sharedBridge.handleNotificationTap()
        completionHandler()
    }

    /// Allow notifications to show as banners even when the app is foregrounded.
    func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        if notification.request.content.userInfo["freqdroid_push"] != nil {
            MainViewControllerKt.sharedBridge.importPushInbox { _ in }
        }
        completionHandler([.banner, .sound])
    }
}

// MARK: - Widget deep link handling

/// Routes `freqdroid://widget/summary` and `freqdroid://widget/bot?id=<Long>`
/// into the shared `WidgetDeepLinkStore`, which the shell follows (ContentView.swift).
private func handleWidgetURL(_ url: URL) {
    guard url.scheme == "freqdroid", url.host == "widget" else { return }
    let bridge = MainViewControllerKt.widgetBridge
    let path = url.path

    if path.hasPrefix("/summary") {
        bridge.postSummaryDeepLink()
    } else if path.hasPrefix("/bot") {
        let comps = URLComponents(url: url, resolvingAgainstBaseURL: false)
        let idValue = comps?.queryItems?.first(where: { $0.name == "id" })?.value
        if let idValue, let id = Int64(idValue) {
            bridge.postBotDeepLink(botId: id)
        }
    }
}
