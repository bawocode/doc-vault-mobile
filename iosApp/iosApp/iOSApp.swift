import SwiftUI
import Shared

@main
struct iOSApp: App {
    init() {
        #if DEBUG
        MainViewControllerKt.doInitKoinIos(isDebug: true)
        #else
        MainViewControllerKt.doInitKoinIos(isDebug: false)
        #endif
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
