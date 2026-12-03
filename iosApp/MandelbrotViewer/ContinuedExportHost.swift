import BackgroundTasks
import Foundation
import Shared

/// iOS 26's continued-processing task for the export queue, behind the interface the Kotlin side
/// declares (ContinuedProcessing.kt). In Swift because Kotlin/Native links Objective-C classes
/// strongly: BGContinuedProcessingTask named in Kotlin would stop the app launching on iOS 17-25,
/// where Swift links it weakly behind @available.
///
/// What the system expects, and why each line is here:
/// - every submission gets a fresh identifier under the wildcard in Info.plist
///   (BGTaskSchedulerPermittedIdentifiers: <bundle id>.export.*); an identifier is tracked by the
///   system until its UI clears, and registering one twice ends the app;
/// - submit only from the foreground, in the tap that starts the work; strategy .fail, because
///   the fallback - parking while the app is away - is ours anyway;
/// - submit can return without error and the launch handler still never run (iOS 26): a two-second
///   watchdog treats that as a refusal;
/// - progress has to keep moving or the task is ended as stalled; the Kotlin side reports it once
///   a second;
/// - the expiration handler runs on any thread, for the system ending the task and for the person
///   pressing Stop alike, and must return at once.
@available(iOS 26.0, *)
final class ContinuedExportHost: NSObject, ContinuedProcessingHost {
    private var task: BGContinuedProcessingTask?
    private var currentId: String?
    private var listener: ContinuedProcessingListener?
    private var done: Int64 = 1
    private var total: Int64 = 2

    func begin(title: String, subtitle: String, listener: ContinuedProcessingListener) {
        dispatchPrecondition(condition: .onQueue(.main))
        // Still winding up the last task (end() clears it on the next turn of the main queue):
        // say so, so the Kotlin side does not wait for an answer that never comes.
        guard currentId == nil, let bundleId = Bundle.main.bundleIdentifier else {
            listener.onRefused(reason: "the previous task is still ending")
            return
        }
        let id = "\(bundleId).export.\(UUID().uuidString)"
        currentId = id
        self.listener = listener
        let registered = BGTaskScheduler.shared.register(forTaskWithIdentifier: id, using: .main) { [weak self] started in
            guard let continued = started as? BGContinuedProcessingTask else {
                started.setTaskCompleted(success: true)
                return
            }
            // A task that arrives after the watchdog gave up, or after the work ended, is not wanted.
            guard let self, self.currentId == id, self.task == nil else {
                continued.setTaskCompleted(success: true)
                return
            }
            self.attach(continued)
        }
        guard registered else {
            refuse("the identifier is not permitted")
            return
        }
        let request = BGContinuedProcessingTaskRequest(identifier: id, title: title, subtitle: subtitle)
        request.strategy = .fail
        do {
            try BGTaskScheduler.shared.submit(request)
        } catch {
            refuse("\(error)")
            return
        }
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) { [weak self] in
            guard let self, self.currentId == id, self.task == nil else { return }
            BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: id)
            self.refuse("the task did not start")
        }
    }

    private func attach(_ continued: BGContinuedProcessingTask) {
        let listener = self.listener
        continued.expirationHandler = { listener?.onExpired() }
        continued.progress.totalUnitCount = total
        continued.progress.completedUnitCount = done
        task = continued
        listener?.onAttached()
    }

    func progress(completed: Int64, total: Int64) {
        DispatchQueue.main.async {
            guard completed > self.done else { return }
            self.done = completed
            self.total = max(total, completed + 1)
            guard let progress = self.task?.progress else { return }
            progress.totalUnitCount = self.total
            progress.completedUnitCount = self.done
        }
    }

    func retitle(title: String, subtitle: String) {
        DispatchQueue.main.async { self.task?.updateTitle(title, subtitle: subtitle) }
    }

    func end(success: Bool) {
        DispatchQueue.main.async {
            if let task = self.task {
                // A bar left short of full can read as "Failed" in the system's UI.
                if success { task.progress.completedUnitCount = task.progress.totalUnitCount }
                task.setTaskCompleted(success: success)
            } else if let id = self.currentId {
                BGTaskScheduler.shared.cancel(taskRequestWithIdentifier: id)
            }
            self.task = nil
            self.currentId = nil
            self.listener = nil
            self.done = 1
            self.total = 2
        }
    }

    private func refuse(_ reason: String) {
        currentId = nil
        let listener = self.listener
        self.listener = nil
        listener?.onRefused(reason: reason)
    }
}
