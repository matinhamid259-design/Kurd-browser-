import SwiftUI

@main
struct KurdBrowserApp: App {
    @StateObject private var store = BrowserStore()

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(store)
                .environment(\.layoutDirection, store.isKurdish ? .rightToLeft : .leftToRight)
        }
    }
}
