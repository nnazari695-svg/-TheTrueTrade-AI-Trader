import BackgroundTasks
import FreqDroidKit
import UIKit
import WidgetKit

/// The app's background refresh: polls ntfy and fetches what the widgets show.
///
/// One task for both, since iOS lets an app queue a single refresh. It's queued while ntfy is
/// polled in the background or a widget is on the home screen, and iOS decides when it really
/// runs: the intervals are the soonest.
@MainActor
enum BackgroundRefresh {
    private static let taskId = IosNtfyDeliveryCoordinatorKt.IOS_NTFY_BG_TASK_ID
    private static let widgetInterval: TimeInterval = 15 * 60

    /// Nil when ntfy isn't polled in the background.
    private static var ntfyInterval: TimeInterval?

    /// Before the app finishes launching, as BGTaskScheduler asks.
    static func register() {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: taskId, using: .main) { task in
            MainActor.assumeIsolated { run(task) }
        }
    }

    static func setNtfyInterval(_ interval: TimeInterval?) {
        ntfyInterval = interval
        Task { await schedule() }
    }

    /// Queues the next run, replacing the one queued, or cancels it when nothing needs it.
    static func schedule() async {
        guard let interval = [ntfyInterval, await hasWidgets() ? widgetInterval : nil].compactMap({ $0 }).min() else {
            BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: taskId)
            return
        }
        let request = BGAppRefreshTaskRequest(identifier: taskId)
        request.earliestBeginDate = Date(timeIntervalSinceNow: interval)
        do {
            try BGTaskScheduler.shared.submit(request)
        } catch {
            // It always fails in the simulator.
            print("FreqDroid: background refresh not queued: \(error)")
        }
    }

    /// A relay push woke the app (`content-available`, pushRelay/apns.py): fetches what the widgets show.
    static func afterPush() async -> UIBackgroundFetchResult {
        guard await hasWidgets() else { return .noData }
        return await withCheckedContinuation { done in
            MainViewControllerKt.widgetBridge.refreshAfterPush {
                done.resume(returning: $0.boolValue ? .newData : .failed)
            }
        }
    }

    private static func hasWidgets() async -> Bool {
        await !((try? WidgetCenter.shared.currentConfigurations()) ?? []).isEmpty
    }

    private static func run(_ task: BGTask) {
        var isDone = false
        func finish(_ success: Bool) {
            guard !isDone else { return }
            isDone = true
            task.setTaskCompleted(success: success)
        }
        // Out of time: what was fetched so far is kept.
        task.expirationHandler = { Task { @MainActor in finish(false) } }
        Task {
            // First, so the next run is queued even if this one is cut short.
            await schedule()
            async let polled = poll()
            async let refreshed = refreshWidgets()
            let results = await [polled, refreshed]
            finish(results.allSatisfy { $0 })
        }
    }

    private static func poll() async -> Bool {
        await withCheckedContinuation { done in
            MainViewControllerKt.sharedBridge.performScheduledPoll { done.resume(returning: $0.boolValue) }
        }
    }

    private static func refreshWidgets() async -> Bool {
        await withCheckedContinuation { done in
            MainViewControllerKt.widgetBridge.refresh { done.resume(returning: $0.boolValue) }
        }
    }
}
