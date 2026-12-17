import Foundation
import SwiftUI
import WebKit

struct IOSTab: Identifiable, Equatable {
    var id: UUID = UUID()
    var title: String = "KURD Browser"
    var urlString: String = "kurd://home"
    var isPrivate: Bool = false
    var isLoading: Bool = false
    var progress: Double = 0.0
    var canGoBack: Bool = false
    var canGoForward: Bool = false
    var errorMessage: String? = nil
}

struct IOSBookmark: Identifiable, Codable, Equatable {
    var id: UUID = UUID()
    var title: String
    var urlString: String
}

struct IOSHistoryItem: Identifiable, Codable, Equatable {
    var id: UUID = UUID()
    var title: String
    var urlString: String
    var visitedAt: Date = Date()
}

struct IOSDownloadItem: Identifiable, Equatable {
    let id: UUID
    var fileName: String
    var status: String
    var localURL: URL?
    var isCompleted: Bool = false
}

enum IOSThemePreset: String, CaseIterable, Codable {
    case system, light, dark, midnight, purple

    var colorScheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark, .midnight, .purple: return .dark
        }
    }

    func label(isKurdish: Bool) -> String {
        switch self {
        case .system: return isKurdish ? "سیستەم" : "System"
        case .light: return isKurdish ? "ڕووناک" : "Light"
        case .dark: return isKurdish ? "تاریک" : "Dark"
        case .midnight: return isKurdish ? "نیوەشەو" : "Midnight"
        case .purple: return isKurdish ? "مۆر" : "Purple"
        }
    }
}

final class IOSWebViewPool {
    private var views: [UUID: WKWebView] = [:]

    func get(_ id: UUID) -> WKWebView? {
        views[id]
    }

    func set(_ webView: WKWebView, for id: UUID) {
        views[id] = webView
    }

    func remove(_ id: UUID) {
        if let existing = views.removeValue(forKey: id) {
            existing.stopLoading()
            existing.navigationDelegate = nil
            existing.uiDelegate = nil
        }
    }

    func removeAll(_ ids: [UUID]) {
        for id in ids {
            remove(id)
        }
    }
}

final class IOSDownloadHandler: NSObject, WKDownloadDelegate {
    weak var store: BrowserStore?
    private var activeIds: [ObjectIdentifier: UUID] = [:]

    func track(_ download: WKDownload) {
        download.delegate = self
    }

    func download(
        _ download: WKDownload,
        decideDestinationUsing response: URLResponse,
        suggestedFilename: String,
        completionHandler: @escaping (URL?) -> Void
    ) {
        let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
        let cleanName = suggestedFilename.isEmpty ? "download" : suggestedFilename
        let dest = uniqueFileURL(in: docs, fileName: cleanName)
        let id = UUID()
        activeIds[ObjectIdentifier(download)] = id
        let finalName = dest.lastPathComponent
        DispatchQueue.main.async { [weak self] in
            guard let store = self?.store else { return }
            let status = store.isKurdish ? "داگیردەکرێت..." : "Downloading..."
            store.downloads.insert(
                IOSDownloadItem(id: id, fileName: finalName, status: status, localURL: dest, isCompleted: false),
                at: 0
            )
        }
        completionHandler(dest)
    }

    func downloadDidFinish(_ download: WKDownload) {
        let key = ObjectIdentifier(download)
        guard let id = activeIds.removeValue(forKey: key) else { return }
        DispatchQueue.main.async { [weak self] in
            guard let store = self?.store else { return }
            let status = store.isKurdish ? "تەواوبوو" : "Completed"
            store.updateDownload(id: id, status: status, isCompleted: true)
        }
    }

    func download(_ download: WKDownload, didFailWithError error: Error, resumeData: Data?) {
        let key = ObjectIdentifier(download)
        guard let id = activeIds.removeValue(forKey: key) else { return }
        DispatchQueue.main.async { [weak self] in
            guard let store = self?.store else { return }
            let status = store.isKurdish ? "شکستی هێنا" : "Failed"
            store.updateDownload(id: id, status: status, isCompleted: false)
        }
    }

    private func uniqueFileURL(in directory: URL, fileName: String) -> URL {
        let fm = FileManager.default
        var candidate = directory.appendingPathComponent(fileName)
        if !fm.fileExists(atPath: candidate.path) { return candidate }
        let ext = candidate.pathExtension
        let base = candidate.deletingPathExtension().lastPathComponent
        var counter = 1
        while fm.fileExists(atPath: candidate.path) {
            let nextName = ext.isEmpty ? "\(base) (\(counter))" : "\(base) (\(counter)).\(ext)"
            candidate = directory.appendingPathComponent(nextName)
            counter += 1
        }
        return candidate
    }
}

private struct SavedNormalTab: Codable {
    let id: UUID
    let title: String
    let urlString: String
}

final class BrowserStore: ObservableObject {
    static let homeURL = "kurd://home"
    static let googleSignInURL = "https://accounts.google.com/"

    @Published var normalTabs: [IOSTab] = []
    @Published var privateTabs: [IOSTab] = []
    @Published var activeSessionPrivate: Bool = false
    @Published var activeTabId: UUID = UUID()
    @Published var bookmarks: [IOSBookmark] = []
    @Published var history: [IOSHistoryItem] = []
    @Published var downloads: [IOSDownloadItem] = []
    @Published var isKurdish: Bool = false { didSet { savePreferences() } }
    @Published var adBlockEnabled: Bool = true { didSet { savePreferences() } }
    @Published var themePreset: IOSThemePreset = .system { didSet { savePreferences() } }
    @Published var searchEngineBase: String = "https://duckduckgo.com/?q="
    @Published var popupWebView: WKWebView? = nil
    @Published var popupHost: String = ""
    var popupCoordinator: PopupWebViewCoordinator? = nil

    let webViewPool = IOSWebViewPool()
    let downloadHandler = IOSDownloadHandler()

    let quickLinks: [IOSBookmark] = [
        IOSBookmark(title: "DuckDuckGo", urlString: "https://duckduckgo.com"),
        IOSBookmark(title: "Kurdish Wiki", urlString: "https://ckb.wikipedia.org"),
        IOSBookmark(title: "GitHub", urlString: "https://github.com"),
        IOSBookmark(title: "YouTube", urlString: "https://m.youtube.com")
    ]

    let blockedAdHosts: Set<String> = [
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adnxs.com", "taboola.com", "outbrain.com", "criteo.com"
    ]

    let allowedAuthHosts: Set<String> = [
        "accounts.google.com", "accounts.youtube.com", "apis.google.com",
        "oauth2.googleapis.com", "ssl.gstatic.com", "myaccount.google.com",
        "login.microsoftonline.com", "login.live.com", "appleid.apple.com"
    ]

    func isAuthPopupHost(_ host: String) -> Bool {
        let lower = host.lowercased()
        return allowedAuthHosts.contains(lower) || lower.hasSuffix(".accounts.google.com")
    }

    func presentPopupWebView(_ webView: WKWebView, coordinator: PopupWebViewCoordinator, host: String) {
        if let existing = popupWebView, existing !== webView {
            existing.stopLoading()
            existing.navigationDelegate = nil
            existing.uiDelegate = nil
        }
        popupCoordinator = coordinator
        popupHost = host
        popupWebView = webView
    }

    func closePopupWebView() {
        if let existing = popupWebView {
            existing.stopLoading()
            existing.navigationDelegate = nil
            existing.uiDelegate = nil
        }
        popupWebView = nil
        popupCoordinator = nil
        popupHost = ""
    }

    private var isLoadingState = false

    private enum Keys {
        static let tabs = "kurd_ios_normal_tabs_v1"
        static let bookmarks = "kurd_ios_bookmarks_v1"
        static let history = "kurd_ios_history_v1"
        static let isKurdish = "kurd_ios_is_kurdish"
        static let adBlock = "kurd_ios_adblock"
        static let theme = "kurd_ios_theme"
    }

    init() {
        downloadHandler.store = self
        loadState()
        if normalTabs.isEmpty {
            let initial = IOSTab()
            normalTabs = [initial]
            activeTabId = initial.id
        } else {
            activeTabId = normalTabs[0].id
        }
    }

    var currentTabs: [IOSTab] { activeSessionPrivate ? privateTabs : normalTabs }
    var activeTab: IOSTab? { currentTabs.first(where: { $0.id == activeTabId }) ?? currentTabs.first }

    var isActiveBookmarked: Bool {
        guard let url = activeTab?.urlString, url != Self.homeURL else { return false }
        return bookmarks.contains { $0.urlString.caseInsensitiveCompare(url) == .orderedSame }
    }

    func resolveInput(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty || trimmed == Self.homeURL { return Self.homeURL }
        let lower = trimmed.lowercased()
        if lower.hasPrefix("http://") || lower.hasPrefix("https://") {
            return trimmed
        }
        if !trimmed.contains(" ") && trimmed.contains(".") {
            return "https://\(trimmed)"
        }
        let allowed = CharacterSet.urlQueryAllowed.subtracting(CharacterSet(charactersIn: "&+=?#"))
        let encoded = trimmed.addingPercentEncoding(withAllowedCharacters: allowed) ?? trimmed
        return "\(searchEngineBase)\(encoded)"
    }

    func navigateActive(to raw: String) {
        let resolved = resolveInput(raw)
        if resolved == Self.homeURL {
            goHome()
            return
        }
        updateTab(id: activeTabId) {
            $0.urlString = resolved
            $0.errorMessage = nil
            $0.isLoading = true
        }
        saveTabs()
    }

    func goHome() {
        webViewPool.remove(activeTabId)
        updateTab(id: activeTabId) {
            $0.urlString = Self.homeURL
            $0.title = "KURD Browser"
            $0.isLoading = false
            $0.progress = 0.0
            $0.canGoBack = false
            $0.canGoForward = false
            $0.errorMessage = nil
        }
        saveTabs()
    }

    func goBack() {
        if let webView = webViewPool.get(activeTabId), webView.canGoBack {
            webView.goBack()
        }
    }

    func goForward() {
        if let webView = webViewPool.get(activeTabId), webView.canGoForward {
            webView.goForward()
        }
    }

    func reloadOrStop() {
        guard let active = activeTab, active.urlString != Self.homeURL else { return }
        if let webView = webViewPool.get(active.id) {
            if active.isLoading {
                webView.stopLoading()
            } else if webView.url != nil {
                updateTab(id: active.id) { $0.errorMessage = nil }
                webView.reload()
            } else if let url = URL(string: active.urlString) {
                updateTab(id: active.id) { $0.errorMessage = nil }
                webView.load(URLRequest(url: url))
            }
        }
    }

    func newTab(url: String = "kurd://home", isPrivate: Bool) {
        let resolved = url == Self.homeURL ? Self.homeURL : resolveInput(url)
        let tab = IOSTab(
            title: isPrivate ? (isKurdish ? "تابی تایبەت" : "Private Tab") : "KURD Browser",
            urlString: resolved,
            isPrivate: isPrivate
        )
        if isPrivate {
            privateTabs.append(tab)
            activeSessionPrivate = true
        } else {
            normalTabs.append(tab)
            activeSessionPrivate = false
            saveTabs()
        }
        activeTabId = tab.id
    }

    func selectTab(id: UUID) {
        if normalTabs.contains(where: { $0.id == id }) {
            activeSessionPrivate = false
            activeTabId = id
        } else if privateTabs.contains(where: { $0.id == id }) {
            activeSessionPrivate = true
            activeTabId = id
        }
    }

    func closeTab(id: UUID) {
        webViewPool.remove(id)
        if let idx = privateTabs.firstIndex(where: { $0.id == id }) {
            privateTabs.remove(at: idx)
            if activeTabId == id {
                if let last = privateTabs.last {
                    activeTabId = last.id
                } else {
                    activeSessionPrivate = false
                    activeTabId = normalTabs.last?.id ?? UUID()
                }
            }
        } else if let idx = normalTabs.firstIndex(where: { $0.id == id }) {
            normalTabs.remove(at: idx)
            if normalTabs.isEmpty {
                let fresh = IOSTab()
                normalTabs = [fresh]
                activeTabId = fresh.id
            } else if activeTabId == id {
                let nextIdx = min(idx, normalTabs.count - 1)
                activeTabId = normalTabs[nextIdx].id
            }
            saveTabs()
        }
    }

    func closeAllPrivateTabs() {
        webViewPool.removeAll(privateTabs.map { $0.id })
        privateTabs.removeAll()
        if activeSessionPrivate {
            activeSessionPrivate = false
            activeTabId = normalTabs.last?.id ?? UUID()
        }
    }

    func toggleBookmarkForActive() {
        guard let active = activeTab, active.urlString != Self.homeURL else { return }
        if let idx = bookmarks.firstIndex(where: { $0.urlString.caseInsensitiveCompare(active.urlString) == .orderedSame }) {
            bookmarks.remove(at: idx)
        } else {
            let title = active.title.isEmpty ? hostDisplay(for: active.urlString) : active.title
            bookmarks.insert(IOSBookmark(title: title, urlString: active.urlString), at: 0)
        }
        saveBookmarks()
    }

    func removeBookmark(id: UUID) {
        bookmarks.removeAll { $0.id == id }
        saveBookmarks()
    }

    func recordVisit(forTabId id: UUID, title: String, urlString: String) {
        guard urlString != Self.homeURL,
              let url = URL(string: urlString),
              let scheme = url.scheme?.lowercased(),
              scheme == "http" || scheme == "https" else { return }
        if privateTabs.contains(where: { $0.id == id }) { return }
        let entryTitle = title.isEmpty ? (url.host ?? urlString) : title
        if history.first?.urlString == urlString { return }
        history.insert(IOSHistoryItem(title: entryTitle, urlString: urlString), at: 0)
        if history.count > 250 {
            history = Array(history.prefix(250))
        }
        saveHistory()
        saveTabs()
    }

    func clearHistory() {
        history.removeAll()
        saveHistory()
    }

    func updateDownload(id: UUID, status: String, isCompleted: Bool) {
        if let idx = downloads.firstIndex(where: { $0.id == id }) {
            downloads[idx].status = status
            downloads[idx].isCompleted = isCompleted
        }
    }

    func updateTab(id: UUID, mutate: (inout IOSTab) -> Void) {
        if let idx = normalTabs.firstIndex(where: { $0.id == id }) {
            mutate(&normalTabs[idx])
        } else if let idx = privateTabs.firstIndex(where: { $0.id == id }) {
            mutate(&privateTabs[idx])
        }
    }

    func hostDisplay(for urlString: String) -> String {
        if urlString == Self.homeURL {
            return isKurdish ? "سەرەتا" : "Home"
        }
        return URL(string: urlString)?.host ?? urlString
    }

    private func loadState() {
        isLoadingState = true
        defer { isLoadingState = false }
        let defaults = UserDefaults.standard
        isKurdish = defaults.bool(forKey: Keys.isKurdish)
        if defaults.object(forKey: Keys.adBlock) != nil {
            adBlockEnabled = defaults.bool(forKey: Keys.adBlock)
        }
        if let rawTheme = defaults.string(forKey: Keys.theme),
           let parsed = IOSThemePreset(rawValue: rawTheme) {
            themePreset = parsed
        }
        if let data = defaults.data(forKey: Keys.bookmarks),
           let decoded = try? JSONDecoder().decode([IOSBookmark].self, from: data) {
            bookmarks = decoded
        }
        if let data = defaults.data(forKey: Keys.history),
           let decoded = try? JSONDecoder().decode([IOSHistoryItem].self, from: data) {
            history = Array(decoded.prefix(250))
        }
        if let data = defaults.data(forKey: Keys.tabs),
           let decoded = try? JSONDecoder().decode([SavedNormalTab].self, from: data) {
            normalTabs = decoded.prefix(20).map {
                IOSTab(id: $0.id, title: $0.title, urlString: $0.urlString, isPrivate: false)
            }
        }
    }

    private func savePreferences() {
        guard !isLoadingState else { return }
        let defaults = UserDefaults.standard
        defaults.set(isKurdish, forKey: Keys.isKurdish)
        defaults.set(adBlockEnabled, forKey: Keys.adBlock)
        defaults.set(themePreset.rawValue, forKey: Keys.theme)
    }

    private func saveBookmarks() {
        if let data = try? JSONEncoder().encode(bookmarks) {
            UserDefaults.standard.set(data, forKey: Keys.bookmarks)
        }
    }

    private func saveHistory() {
        if let data = try? JSONEncoder().encode(history) {
            UserDefaults.standard.set(data, forKey: Keys.history)
        }
    }

    private func saveTabs() {
        let saved = normalTabs.prefix(20).map {
            SavedNormalTab(id: $0.id, title: $0.title, urlString: $0.urlString)
        }
        if let data = try? JSONEncoder().encode(saved) {
            UserDefaults.standard.set(data, forKey: Keys.tabs)
        }
    }
}
