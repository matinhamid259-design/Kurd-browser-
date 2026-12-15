import Foundation
import WebKit

struct IOSTab: Identifiable {
    let id = UUID()
    var title: String = "KURD Browser"
    var urlString: String = "kurd://home"
    var isPrivate: Bool = false
    var isLoading: Bool = false
    var progress: Double = 0.0
    var canGoBack: Bool = false
    var canGoForward: Bool = false
}

struct IOSBookmark: Identifiable, Codable {
    var id = UUID()
    var title: String
    var urlString: String
    var folder: String = "General"
}

struct IOSHistoryItem: Identifiable, Codable {
    var id = UUID()
    var title: String
    var urlString: String
    var visitedAt: Date = Date()
}

struct IOSDownloadItem: Identifiable {
    let id = UUID()
    var fileName: String
    var status: String
    var localURL: URL?
}

enum IOSThemePreset: String, CaseIterable {
    case system, light, dark, midnight, purple
}

final class BrowserStore: ObservableObject {
    @Published var normalTabs: [IOSTab] = [IOSTab()]
    @Published var privateTabs: [IOSTab] = []
    @Published var activeSessionPrivate: Bool = false
    @Published var activeTabId: UUID
    @Published var bookmarks: [IOSBookmark] = []
    @Published var history: [IOSHistoryItem] = []
    @Published var downloads: [IOSDownloadItem] = []
    @Published var isKurdish: Bool = false
    @Published var adBlockEnabled: Bool = true
    @Published var recordHistory: Bool = true
    @Published var themePreset: IOSThemePreset = .system
    @Published var searchEngineBase: String = "https://duckduckgo.com/?q="

    let blockedAdHosts: Set<String> = [
        "doubleclick.net", "googlesyndication.com", "googleadservices.com",
        "adnxs.com", "taboola.com", "outbrain.com", "criteo.com"
    ]

    init() {
        self.activeTabId = normalTabs[0].id
    }

    var currentTabs: [IOSTab] { activeSessionPrivate ? privateTabs : normalTabs }
    var activeTab: IOSTab? { currentTabs.first(where: { $0.id == activeTabId }) ?? currentTabs.first }

    func resolveInput(_ raw: String) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty || trimmed == "kurd://home" { return "kurd://home" }
        if trimmed.lowercased().hasPrefix("http://") || trimmed.lowercased().hasPrefix("https://") {
            return trimmed
        }
        if !trimmed.contains(" ") && trimmed.contains(".") {
            return "https://\(trimmed)"
        }
        let encoded = trimmed.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? trimmed
        return "\(searchEngineBase)\(encoded)"
    }

    func navigateActive(to raw: String) {
        let resolved = resolveInput(raw)
        updateTab(id: activeTabId) { $0.urlString = resolved }
    }

    func newTab(url: String = "kurd://home", isPrivate: Bool) {
        let tab = IOSTab(urlString: url, isPrivate: isPrivate)
        if isPrivate {
            privateTabs.append(tab)
            activeSessionPrivate = true
        } else {
            normalTabs.append(tab)
            activeSessionPrivate = false
        }
        activeTabId = tab.id
    }

    func closeTab(id: UUID) {
        if activeSessionPrivate {
            privateTabs.removeAll { $0.id == id }
            if privateTabs.isEmpty {
                activeSessionPrivate = false
                activeTabId = normalTabs.last?.id ?? UUID()
            } else {
                activeTabId = privateTabs.last!.id
            }
        } else {
            normalTabs.removeAll { $0.id == id }
            if normalTabs.isEmpty {
                let fresh = IOSTab()
                normalTabs = [fresh]
                activeTabId = fresh.id
            } else {
                activeTabId = normalTabs.last!.id
            }
        }
    }

    func recordVisit(title: String, urlString: String) {
        guard !activeSessionPrivate, recordHistory, urlString != "kurd://home" else { return }
        history.insert(IOSHistoryItem(title: title.isEmpty ? urlString : title, urlString: urlString), at: 0)
    }

    func updateTab(id: UUID, mutate: (inout IOSTab) -> Void) {
        if let idx = normalTabs.firstIndex(where: { $0.id == id }) {
            mutate(&normalTabs[idx])
        } else if let idx = privateTabs.firstIndex(where: { $0.id == id }) {
            mutate(&privateTabs[idx])
        }
    }
}
