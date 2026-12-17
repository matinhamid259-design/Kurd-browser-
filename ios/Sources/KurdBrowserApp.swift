import SwiftUI

@main
struct KurdBrowserApp: App {
    @StateObject private var store = BrowserStore()

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(store)
                .environment(\.layoutDirection, store.isKurdish ? .rightToLeft : .leftToRight)
                .preferredColorScheme(store.themePreset.colorScheme)
                .onOpenURL { url in
                    guard let scheme = url.scheme?.lowercased(),
                          scheme == "http" || scheme == "https" else { return }
                    store.newTab(url: url.absoluteString, isPrivate: false)
                }
        }
    }
}
