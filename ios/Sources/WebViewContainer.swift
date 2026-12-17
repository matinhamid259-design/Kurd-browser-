import SwiftUI
import UIKit
import WebKit

struct WebViewContainer: UIViewRepresentable {
    let tab: IOSTab
    @ObservedObject var store: BrowserStore

    static var safariUserAgent: String {
        if UIDevice.current.userInterfaceIdiom == .pad {
            return "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15"
        }
        return "Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Mobile/15E148 Safari/604.1"
    }

    func makeCoordinator() -> Coordinator {
        Coordinator(tabId: tab.id, isPrivate: tab.isPrivate, store: store)
    }

    func makeUIView(context: Context) -> WKWebView {
        if let existing = store.webViewPool.get(tab.id) {
            if existing.customUserAgent == nil {
                existing.customUserAgent = Self.safariUserAgent
            }
            existing.navigationDelegate = context.coordinator
            existing.uiDelegate = context.coordinator
            context.coordinator.lastLoadedURL = existing.url?.absoluteString ?? tab.urlString
            context.coordinator.attach(to: existing)
            if existing.url == nil,
               tab.urlString != BrowserStore.homeURL,
               let url = URL(string: tab.urlString) {
                context.coordinator.lastLoadedURL = url.absoluteString
                existing.load(URLRequest(url: url))
            }
            return existing
        }

        let config = WKWebViewConfiguration()
        config.websiteDataStore = tab.isPrivate ? .nonPersistent() : .default()
        config.allowsInlineMediaPlayback = true
        config.mediaTypesRequiringUserActionForPlayback = []
        config.preferences.javaScriptCanOpenWindowsAutomatically = true
        config.defaultWebpagePreferences.allowsContentJavaScript = true

        let webView = WKWebView(frame: .zero, configuration: config)
        webView.customUserAgent = Self.safariUserAgent
        webView.navigationDelegate = context.coordinator
        webView.uiDelegate = context.coordinator
        webView.allowsBackForwardNavigationGestures = true

        store.webViewPool.set(webView, for: tab.id)
        context.coordinator.attach(to: webView)

        if tab.urlString != BrowserStore.homeURL, let url = URL(string: tab.urlString) {
            context.coordinator.lastLoadedURL = url.absoluteString
            webView.load(URLRequest(url: url))
        }
        return webView
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        guard tab.urlString != BrowserStore.homeURL,
              tab.urlString != context.coordinator.lastLoadedURL,
              let url = URL(string: tab.urlString),
              webView.url?.absoluteString != url.absoluteString else { return }
        context.coordinator.lastLoadedURL = url.absoluteString
        webView.load(URLRequest(url: url))
    }

    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        coordinator.detach()
    }

    final class Coordinator: NSObject, WKNavigationDelegate, WKUIDelegate {
        let tabId: UUID
        let isPrivate: Bool
        let store: BrowserStore
        var lastLoadedURL: String?
        private var observations: [NSKeyValueObservation] = []

        init(tabId: UUID, isPrivate: Bool, store: BrowserStore) {
            self.tabId = tabId
            self.isPrivate = isPrivate
            self.store = store
        }

        deinit {
            detach()
        }

        func attach(to webView: WKWebView) {
            detach()
            observations = [
                webView.observe(\.estimatedProgress, options: [.new]) { [weak self] view, _ in
                    guard let self = self else { return }
                    let value = view.estimatedProgress
                    DispatchQueue.main.async {
                        self.store.updateTab(id: self.tabId) { $0.progress = value }
                    }
                },
                webView.observe(\.isLoading, options: [.new]) { [weak self] view, _ in
                    guard let self = self else { return }
                    let loading = view.isLoading
                    DispatchQueue.main.async {
                        self.store.updateTab(id: self.tabId) { $0.isLoading = loading }
                    }
                },
                webView.observe(\.canGoBack, options: [.new]) { [weak self] view, _ in
                    guard let self = self else { return }
                    let value = view.canGoBack
                    DispatchQueue.main.async {
                        self.store.updateTab(id: self.tabId) { $0.canGoBack = value }
                    }
                },
                webView.observe(\.canGoForward, options: [.new]) { [weak self] view, _ in
                    guard let self = self else { return }
                    let value = view.canGoForward
                    DispatchQueue.main.async {
                        self.store.updateTab(id: self.tabId) { $0.canGoForward = value }
                    }
                },
                webView.observe(\.title, options: [.new]) { [weak self] view, _ in
                    guard let self = self, let title = view.title, !title.isEmpty else { return }
                    DispatchQueue.main.async {
                        self.store.updateTab(id: self.tabId) { $0.title = title }
                    }
                },
                webView.observe(\.url, options: [.new]) { [weak self] view, _ in
                    guard let self = self,
                          let current = view.url?.absoluteString,
                          !current.isEmpty,
                          current != "about:blank" else { return }
                    self.lastLoadedURL = current
                    DispatchQueue.main.async {
                        self.store.updateTab(id: self.tabId) { $0.urlString = current }
                    }
                }
            ]
        }

        func detach() {
            observations.forEach { $0.invalidate() }
            observations.removeAll()
        }

        func webView(
            _ webView: WKWebView,
            decidePolicyFor navigationAction: WKNavigationAction,
            decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
        ) {
            guard let url = navigationAction.request.url else {
                decisionHandler(.allow)
                return
            }
            if store.adBlockEnabled,
               let host = url.host?.lowercased(),
               !store.isAuthPopupHost(host),
               let pageHost = webView.url?.host?.lowercased(),
               host != pageHost,
               store.blockedAdHosts.contains(where: { host == $0 || host.hasSuffix(".\($0)") }) {
                decisionHandler(.cancel)
                return
            }
            if navigationAction.shouldPerformDownload {
                decisionHandler(.download)
                return
            }
            if let scheme = url.scheme?.lowercased(),
               !["http", "https", "about", "blob", "data"].contains(scheme) {
                decisionHandler(.cancel)
                return
            }
            decisionHandler(.allow)
        }

        func webView(
            _ webView: WKWebView,
            decidePolicyFor navigationResponse: WKNavigationResponse,
            decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void
        ) {
            if !navigationResponse.canShowMIMEType {
                decisionHandler(.download)
            } else {
                decisionHandler(.allow)
            }
        }

        func webView(_ webView: WKWebView, navigationAction: WKNavigationAction, didBecome download: WKDownload) {
            store.downloadHandler.track(download)
        }

        func webView(_ webView: WKWebView, navigationResponse: WKNavigationResponse, didBecome download: WKDownload) {
            store.downloadHandler.track(download)
        }

        func webView(_ webView: WKWebView, didStartProvisionalNavigation navigation: WKNavigation!) {
            DispatchQueue.main.async {
                self.store.updateTab(id: self.tabId) {
                    $0.isLoading = true
                    $0.errorMessage = nil
                }
            }
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            let title = webView.title ?? ""
            let url = webView.url?.absoluteString ?? ""
            let canBack = webView.canGoBack
            let canForward = webView.canGoForward
            if !url.isEmpty { lastLoadedURL = url }
            DispatchQueue.main.async {
                self.store.updateTab(id: self.tabId) {
                    $0.title = title.isEmpty ? self.store.hostDisplay(for: url) : title
                    if !url.isEmpty { $0.urlString = url }
                    $0.isLoading = false
                    $0.progress = 1.0
                    $0.canGoBack = canBack
                    $0.canGoForward = canForward
                    $0.errorMessage = nil
                }
                if !url.isEmpty {
                    self.store.recordVisit(forTabId: self.tabId, title: title, urlString: url)
                }
            }
        }

        func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
            handleError(error)
        }

        func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
            handleError(error)
        }

        func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
            webView.reload()
        }

        private func handleError(_ error: Error) {
            let nsError = error as NSError
            if nsError.domain == NSURLErrorDomain && nsError.code == NSURLErrorCancelled { return }
            if nsError.domain == "WebKitErrorDomain" && nsError.code == 102 { return }
            let message = error.localizedDescription
            DispatchQueue.main.async {
                self.store.updateTab(id: self.tabId) {
                    $0.isLoading = false
                    $0.errorMessage = message
                }
            }
        }

        func webView(
            _ webView: WKWebView,
            createWebViewWith configuration: WKWebViewConfiguration,
            for navigationAction: WKNavigationAction,
            windowFeatures: WKWindowFeatures
        ) -> WKWebView? {
            guard navigationAction.targetFrame == nil else { return nil }
            let url = navigationAction.request.url
            let host = url?.host?.lowercased() ?? ""
            let isPopupWindow = windowFeatures.width != nil ||
                windowFeatures.height != nil ||
                url == nil ||
                url?.absoluteString == "about:blank" ||
                store.isAuthPopupHost(host)

            if isPopupWindow {
                configuration.allowsInlineMediaPlayback = true
                configuration.mediaTypesRequiringUserActionForPlayback = []
                configuration.preferences.javaScriptCanOpenWindowsAutomatically = true
                let popup = WKWebView(frame: .zero, configuration: configuration)
                popup.customUserAgent = WebViewContainer.safariUserAgent
                let popupCoord = PopupWebViewCoordinator(store: store)
                popup.navigationDelegate = popupCoord
                popup.uiDelegate = popupCoord
                popup.allowsBackForwardNavigationGestures = true
                DispatchQueue.main.async {
                    self.store.presentPopupWebView(popup, coordinator: popupCoord, host: host)
                }
                return popup
            }

            if let url = url,
               let scheme = url.scheme?.lowercased(),
               scheme == "http" || scheme == "https" {
                let target = url.absoluteString
                DispatchQueue.main.async {
                    self.store.newTab(url: target, isPrivate: self.isPrivate)
                }
            }
            return nil
        }

        func webView(
            _ webView: WKWebView,
            requestMediaCapturePermissionFor origin: WKSecurityOrigin,
            initiatedByFrame frame: WKFrameInfo,
            type: WKMediaCaptureType,
            decisionHandler: @escaping (WKPermissionDecision) -> Void
        ) {
            decisionHandler(.prompt)
        }

        func webView(
            _ webView: WKWebView,
            runJavaScriptAlertPanelWithMessage message: String,
            initiatedByFrame frame: WKFrameInfo,
            completionHandler: @escaping () -> Void
        ) {
            if let scene = UIApplication.shared.connectedScenes.first(where: { $0.activationState == .foregroundActive }) as? UIWindowScene,
               let root = scene.windows.first(where: { $0.isKeyWindow })?.rootViewController {
                var top = root
                while let presented = top.presentedViewController {
                    top = presented
                }
                let alert = UIAlertController(title: nil, message: message, preferredStyle: .alert)
                alert.addAction(UIAlertAction(title: "OK", style: .default) { _ in completionHandler() })
                top.present(alert, animated: true)
            } else {
                completionHandler()
            }
        }
    }
}

final class PopupWebViewCoordinator: NSObject, WKNavigationDelegate, WKUIDelegate {
    weak var store: BrowserStore?

    init(store: BrowserStore) {
        self.store = store
    }

    func webView(
        _ webView: WKWebView,
        decidePolicyFor navigationAction: WKNavigationAction,
        decisionHandler: @escaping (WKNavigationActionPolicy) -> Void
    ) {
        guard let url = navigationAction.request.url else {
            decisionHandler(.allow)
            return
        }
        if let scheme = url.scheme?.lowercased(),
           !["http", "https", "about", "blob", "data"].contains(scheme) {
            decisionHandler(.cancel)
            return
        }
        if let host = url.host, !host.isEmpty {
            DispatchQueue.main.async { [weak self] in
                self?.store?.popupHost = host
            }
        }
        decisionHandler(.allow)
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        let host = webView.url?.host ?? ""
        if !host.isEmpty {
            DispatchQueue.main.async { [weak self] in
                self?.store?.popupHost = host
            }
        }
    }

    func webViewDidClose(_ webView: WKWebView) {
        DispatchQueue.main.async { [weak self] in
            self?.store?.closePopupWebView()
        }
    }

    func webView(
        _ webView: WKWebView,
        requestMediaCapturePermissionFor origin: WKSecurityOrigin,
        initiatedByFrame frame: WKFrameInfo,
        type: WKMediaCaptureType,
        decisionHandler: @escaping (WKPermissionDecision) -> Void
    ) {
        decisionHandler(.prompt)
    }

    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        DispatchQueue.main.async { [weak self] in
            self?.store?.closePopupWebView()
        }
    }
}

struct PopupWebViewRepresentable: UIViewRepresentable {
    let webView: WKWebView

    func makeUIView(context: Context) -> WKWebView {
        webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {}
}
