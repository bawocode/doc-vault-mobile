import SwiftUI
import Shared

@main
struct iOSApp: App {
    init() {
        #if DEBUG
        MainViewControllerKt.doInitKoinIos(isDebug: true, appVersion: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0")
        #else
        MainViewControllerKt.doInitKoinIos(isDebug: false, appVersion: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "0")
        #endif
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
