import SwiftUI
import WebKit

struct WebViewContainer: UIViewRepresentable {
    let tab: IOSTab
    @ObservedObject var store: BrowserStore

    func makeCoordinator() -> Coordinator {
        Coordinator(tabId: tab.id, store: store)
    }

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = tab.isPrivate ? .nonPersistent() : .default()
        config.allowsInlineMediaPlayback = true

        let webView = WKWebView(frame: .zero, configuration: config)
        webView.navigationDelegate = context.coordinator
        webView.allowsBackForwardNavigationGestures = true
        return webView
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        if tab.urlString != "kurd://home",
           let url = URL(string: tab.urlString),
           webView.url?.absoluteString != url.absoluteString {
            webView.load(URLRequest(url: url))
        }
    }

    final class Coordinator: NSObject, WKNavigationDelegate, WKDownloadDelegate {
        let tabId: UUID
        let store: BrowserStore

        init(tabId: UUID, store: BrowserStore) {
            self.tabId = tabId
            self.store = store
        }

        func webView(_ webView: WKWebView, decidePolicyFor navigationAction: WKNavigationAction, decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
            if store.adBlockEnabled,
               let host = navigationAction.request.url?.host?.lowercased(),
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
            decisionHandler(.allow)
        }

        func webView(_ webView: WKWebView, navigationAction: WKNavigationAction, didBecome download: WKDownload) {
            download.delegate = self
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            let title = webView.title ?? ""
            let url = webView.url?.absoluteString ?? ""
            DispatchQueue.main.async {
                self.store.updateTab(id: self.tabId) {
                    $0.title = title.isEmpty ? url : title
                    $0.urlString = url
                    $0.isLoading = false
                    $0.canGoBack = webView.canGoBack
                    $0.canGoForward = webView.canGoForward
                }
                self.store.recordVisit(title: title, urlString: url)
            }
        }

        func download(_ download: WKDownload, decideDestinationUsing response: URLResponse, suggestedFilename: String, completionHandler: @escaping (URL?) -> Void) {
            let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
            let dest = docs.appendingPathComponent(suggestedFilename)
            DispatchQueue.main.async {
                self.store.downloads.insert(IOSDownloadItem(fileName: suggestedFilename, status: "Downloading", localURL: dest), at: 0)
            }
            completionHandler(dest)
        }

        func downloadDidFinish(_ download: WKDownload) {
            DispatchQueue.main.async {
                if !self.store.downloads.isEmpty {
                    self.store.downloads[0].status = "Completed"
                }
            }
        }
    }
}
