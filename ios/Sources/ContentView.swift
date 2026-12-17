import SwiftUI
import WebKit

private enum LibrarySection: Int, CaseIterable {
    case bookmarks, history, downloads
}

struct ContentView: View {
    @EnvironmentObject var store: BrowserStore
    @State private var addressInput: String = ""
    @State private var showTabs = false
    @State private var showLibrary = false
    @State private var librarySection: LibrarySection = .bookmarks
    @FocusState private var isAddressFocused: Bool

    private var chromeBackground: Color {
        if store.activeSessionPrivate {
            return Color(red: 0.14, green: 0.09, blue: 0.24)
        }
        switch store.themePreset {
        case .midnight: return Color(red: 0.03, green: 0.04, blue: 0.07)
        case .purple: return Color(red: 0.09, green: 0.06, blue: 0.16)
        default: return Color(.systemBackground)
        }
    }

    private var surfaceBackground: Color {
        if store.activeSessionPrivate {
            return Color(red: 0.22, green: 0.15, blue: 0.35)
        }
        switch store.themePreset {
        case .midnight: return Color(red: 0.09, green: 0.11, blue: 0.16)
        case .purple: return Color(red: 0.16, green: 0.11, blue: 0.28)
        default: return Color(.secondarySystemBackground)
        }
    }

    var body: some View {
        VStack(spacing: 0) {
            addressBar
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(chromeBackground)

            if let active = store.activeTab, active.isLoading, active.urlString != BrowserStore.homeURL {
                ProgressView(value: max(0.05, min(1.0, active.progress)))
                    .progressViewStyle(.linear)
                    .tint(.green)
            } else {
                Divider().opacity(0.4)
            }

            ZStack {
                chromeBackground.ignoresSafeArea()
                if let active = store.activeTab {
                    if active.urlString == BrowserStore.homeURL {
                        homeView(isPrivate: active.isPrivate)
                    } else {
                        WebViewContainer(tab: active, store: store)
                            .id(active.id)

                        if let error = active.errorMessage {
                            errorOverlay(message: error)
                        }
                    }
                }
            }

            Divider().opacity(0.4)
            bottomBar
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
                .background(chromeBackground)
        }
        .background(chromeBackground.ignoresSafeArea())
        .onAppear { syncAddressField() }
        .onChange(of: store.activeTabId) { _, _ in syncAddressField() }
        .onChange(of: store.activeTab?.urlString) { _, _ in
            if !isAddressFocused { syncAddressField() }
        }
        .onChange(of: showTabs) { _, isOpen in
            if !isOpen && store.activeSessionPrivate && store.privateTabs.isEmpty {
                store.activeSessionPrivate = false
                if let fallback = store.normalTabs.last?.id {
                    store.activeTabId = fallback
                }
            }
        }
        .sheet(isPresented: $showTabs) {
            tabSwitcherSheet
        }
        .sheet(isPresented: $showLibrary) {
            librarySheet
        }
        .overlay {
            if let popup = store.popupWebView {
                popupOverlay(popup)
            }
        }
    }

    private func popupOverlay(_ webView: WKWebView) -> some View {
        VStack(spacing: 0) {
            HStack(spacing: 8) {
                Image(systemName: "lock.fill")
                    .font(.footnote)
                    .foregroundStyle(.green)
                Text(store.popupHost.isEmpty ? (store.isKurdish ? "چوونەژوورەوە" : "Sign in") : store.popupHost)
                    .font(.subheadline.weight(.semibold))
                    .lineLimit(1)
                Spacer()
                Button {
                    store.closePopupWebView()
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.title3)
                        .foregroundStyle(.secondary)
                        .frame(width: 36, height: 36)
                }
                .accessibilityLabel(store.isKurdish ? "داخستن" : "Close")
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 8)
            .background(chromeBackground)
            Divider()
            PopupWebViewRepresentable(webView: webView)
                .id(ObjectIdentifier(webView))
        }
        .background(chromeBackground.ignoresSafeArea())
    }

    private var addressBar: some View {
        HStack(spacing: 8) {
            HStack(spacing: 6) {
                Image(systemName: leadingBarIcon)
                    .font(.footnote)
                    .foregroundStyle(store.activeSessionPrivate ? .purple : .secondary)

                TextField(
                    store.isKurdish ? "گەڕان یان ناونیشان بنووسە" : "Search or enter website",
                    text: $addressInput
                )
                .environment(\.layoutDirection, .leftToRight)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .keyboardType(.webSearch)
                .submitLabel(.go)
                .focused($isAddressFocused)
                .onSubmit {
                    isAddressFocused = false
                    store.navigateActive(to: addressInput)
                }

                if isAddressFocused && !addressInput.isEmpty {
                    Button {
                        addressInput = ""
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(.secondary)
                    }
                    .accessibilityLabel("Clear address")
                }
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 8)
            .background(surfaceBackground)
            .clipShape(RoundedRectangle(cornerRadius: 12))

            Button {
                store.toggleBookmarkForActive()
            } label: {
                Image(systemName: store.isActiveBookmarked ? "star.fill" : "star")
                    .foregroundStyle(store.isActiveBookmarked ? .yellow : .primary)
                    .frame(width: 34, height: 34)
            }
            .disabled(store.activeTab?.urlString == BrowserStore.homeURL)
            .accessibilityLabel("Bookmark page")

            Menu {
                Button {
                    store.newTab(isPrivate: false)
                } label: {
                    Label(store.isKurdish ? "تابی نوێ" : "New Tab", systemImage: "plus")
                }
                Button {
                    store.newTab(isPrivate: true)
                } label: {
                    Label(store.isKurdish ? "تابی تایبەت" : "New Private Tab", systemImage: "eye.slash")
                }
                Button {
                    store.newTab(url: BrowserStore.googleSignInURL, isPrivate: false)
                } label: {
                    Label(store.isKurdish ? "چوونەژوورەوە بە گووگڵ" : "Sign in to Google", systemImage: "person.crop.circle")
                }
                Divider()
                Button {
                    store.adBlockEnabled.toggle()
                } label: {
                    Label(
                        store.adBlockEnabled
                            ? (store.isKurdish ? "ڕێگری ڕێکلام: چالاکە" : "Ad Blocker: On")
                            : (store.isKurdish ? "ڕێگری ڕێکلام: ناچالاکە" : "Ad Blocker: Off"),
                        systemImage: store.adBlockEnabled ? "shield.fill" : "shield.slash"
                    )
                }
                Menu {
                    ForEach(IOSThemePreset.allCases, id: \.self) { preset in
                        Button {
                            store.themePreset = preset
                        } label: {
                            if store.themePreset == preset {
                                Label(preset.label(isKurdish: store.isKurdish), systemImage: "checkmark")
                            } else {
                                Text(preset.label(isKurdish: store.isKurdish))
                            }
                        }
                    }
                } label: {
                    Label(store.isKurdish ? "ڕووکار" : "Theme", systemImage: "paintpalette")
                }
                Button {
                    store.isKurdish.toggle()
                } label: {
                    Label(
                        store.isKurdish ? "English (EN)" : "کوردی (سۆرانی)",
                        systemImage: "globe"
                    )
                }
            } label: {
                Image(systemName: "ellipsis.circle")
                    .font(.title3)
                    .frame(width: 34, height: 34)
            }
            .accessibilityLabel("Browser menu")
        }
    }

    private var leadingBarIcon: String {
        if store.activeSessionPrivate { return "eye.slash.fill" }
        if let url = store.activeTab?.urlString, url.hasPrefix("https://") { return "lock.fill" }
        return "globe"
    }

    private func homeView(isPrivate: Bool) -> some View {
        ScrollView {
            VStack(spacing: 22) {
                Spacer(minLength: 28)

                Image("KurdLogo")
                    .resizable()
                    .scaledToFit()
                    .frame(width: 84, height: 84)
                    .clipShape(RoundedRectangle(cornerRadius: 20))
                    .shadow(radius: 8)

                VStack(spacing: 6) {
                    Text(store.isKurdish ? "وێبگەڕی کورد" : "KURD Browser")
                        .font(.title.bold())
                    Text(
                        isPrivate
                            ? (store.isKurdish ? "گەڕانی تایبەت — مێژوو پاشەکەوت ناکرێت" : "Private Browsing — history is not saved")
                            : (store.isKurdish ? "گەڕانێکی خێرا و بێ ڕێکلام" : "Fast, private, ad-free browsing")
                    )
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .multilineTextAlignment(.center)
                }

                LazyVGrid(columns: [GridItem(.adaptive(minimum: 140), spacing: 12)], spacing: 12) {
                    ForEach(store.quickLinks) { link in
                        Button {
                            store.navigateActive(to: link.urlString)
                        } label: {
                            HStack {
                                Image(systemName: "globe")
                                    .foregroundStyle(.green)
                                Text(link.title)
                                    .lineLimit(1)
                                    .foregroundStyle(.primary)
                                Spacer()
                            }
                            .padding(12)
                            .background(surfaceBackground)
                            .clipShape(RoundedRectangle(cornerRadius: 12))
                        }
                    }
                }
                .padding(.horizontal, 16)

                if !store.bookmarks.isEmpty {
                    VStack(alignment: .leading, spacing: 10) {
                        Text(store.isKurdish ? "دڵخوازەکان" : "Bookmarks")
                            .font(.headline)
                            .padding(.horizontal, 16)
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 140), spacing: 12)], spacing: 12) {
                            ForEach(store.bookmarks.prefix(8)) { bm in
                                Button {
                                    store.navigateActive(to: bm.urlString)
                                } label: {
                                    HStack {
                                        Image(systemName: "star.fill")
                                            .foregroundStyle(.yellow)
                                            .font(.caption)
                                        Text(bm.title)
                                            .lineLimit(1)
                                            .foregroundStyle(.primary)
                                        Spacer()
                                    }
                                    .padding(12)
                                    .background(surfaceBackground)
                                    .clipShape(RoundedRectangle(cornerRadius: 12))
                                }
                            }
                        }
                        .padding(.horizontal, 16)
                    }
                }

                Spacer(minLength: 24)
            }
            .frame(maxWidth: 620)
            .frame(maxWidth: .infinity)
        }
    }

    private func errorOverlay(message: String) -> some View {
        VStack(spacing: 14) {
            Image(systemName: "exclamationmark.triangle.fill")
                .font(.largeTitle)
                .foregroundStyle(.orange)
            Text(store.isKurdish ? "لاپەڕەکە بارنەکرا" : "Page could not be loaded")
                .font(.headline)
            Text(message)
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 24)
            Button(store.isKurdish ? "هەوڵبدەرەوە" : "Retry") {
                store.reloadOrStop()
            }
            .buttonStyle(.borderedProminent)
            .tint(.green)
        }
        .padding(24)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(chromeBackground.opacity(0.96))
    }

    private var bottomBar: some View {
        HStack {
            Button { store.goBack() } label: {
                Image(systemName: "chevron.backward").frame(width: 40, height: 34)
            }
            .disabled(store.activeTab?.canGoBack != true)
            .accessibilityLabel("Back")

            Spacer()

            Button { store.goForward() } label: {
                Image(systemName: "chevron.forward").frame(width: 40, height: 34)
            }
            .disabled(store.activeTab?.canGoForward != true)
            .accessibilityLabel("Forward")

            Spacer()

            Button { store.reloadOrStop() } label: {
                Image(systemName: store.activeTab?.isLoading == true ? "xmark" : "arrow.clockwise")
                    .frame(width: 40, height: 34)
            }
            .disabled(store.activeTab?.urlString == BrowserStore.homeURL)
            .accessibilityLabel(store.activeTab?.isLoading == true ? "Stop" : "Reload")

            Spacer()

            Button { store.goHome() } label: {
                Image(systemName: "house").frame(width: 40, height: 34)
            }
            .accessibilityLabel("Home")

            Spacer()

            Button { showLibrary = true } label: {
                Image(systemName: "book").frame(width: 40, height: 34)
            }
            .accessibilityLabel("Bookmarks, history and downloads")

            Spacer()

            if let active = store.activeTab,
               active.urlString != BrowserStore.homeURL,
               let shareURL = URL(string: active.urlString) {
                ShareLink(item: shareURL) {
                    Image(systemName: "square.and.arrow.up").frame(width: 40, height: 34)
                }
                .accessibilityLabel("Share page")
                Spacer()
            }

            Button { showTabs = true } label: {
                Text("\(store.currentTabs.count)")
                    .font(.caption.bold())
                    .frame(minWidth: 24, minHeight: 24)
                    .padding(.horizontal, 4)
                    .overlay(RoundedRectangle(cornerRadius: 6).stroke(Color.primary, lineWidth: 1.5))
            }
            .frame(width: 40, height: 34)
            .accessibilityLabel("Show tabs")
        }
    }

    private var tabSwitcherSheet: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("Session", selection: $store.activeSessionPrivate) {
                    Text(store.isKurdish ? "تابەکان (\(store.normalTabs.count))" : "Tabs (\(store.normalTabs.count))")
                        .tag(false)
                    Text(store.isKurdish ? "تایبەت (\(store.privateTabs.count))" : "Private (\(store.privateTabs.count))")
                        .tag(true)
                }
                .pickerStyle(.segmented)
                .padding()

                List {
                    ForEach(store.currentTabs) { tab in
                        HStack {
                            Button {
                                store.selectTab(id: tab.id)
                                showTabs = false
                            } label: {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(tab.title.isEmpty ? "KURD Browser" : tab.title)
                                        .fontWeight(tab.id == store.activeTabId ? .semibold : .regular)
                                        .foregroundStyle(.primary)
                                        .lineLimit(1)
                                    Text(store.hostDisplay(for: tab.urlString))
                                        .font(.caption)
                                        .foregroundStyle(.secondary)
                                        .lineLimit(1)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                            }
                            .buttonStyle(.plain)

                            Button {
                                store.closeTab(id: tab.id)
                            } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .foregroundStyle(.secondary)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .onDelete { offsets in
                        let ids = offsets.map { store.currentTabs[$0].id }
                        ids.forEach { store.closeTab(id: $0) }
                    }
                }
                .listStyle(.insetGrouped)
            }
            .navigationTitle(store.isKurdish ? "تابەکان" : "Tabs")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    if store.activeSessionPrivate && !store.privateTabs.isEmpty {
                        Button(store.isKurdish ? "داخستنی هەمووی" : "Close All", role: .destructive) {
                            store.closeAllPrivateTabs()
                        }
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button(store.isKurdish ? "تەواو" : "Done") { showTabs = false }
                }
                ToolbarItem(placement: .bottomBar) {
                    Button {
                        store.newTab(isPrivate: store.activeSessionPrivate)
                        showTabs = false
                    } label: {
                        Label(
                            store.activeSessionPrivate
                                ? (store.isKurdish ? "تابی تایبەتی نوێ" : "New Private Tab")
                                : (store.isKurdish ? "تابی نوێ" : "New Tab"),
                            systemImage: "plus.circle.fill"
                        )
                    }
                }
            }
        }
    }

    private var librarySheet: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("Library", selection: $librarySection) {
                    Text(store.isKurdish ? "دڵخوازەکان" : "Bookmarks").tag(LibrarySection.bookmarks)
                    Text(store.isKurdish ? "مێژوو" : "History").tag(LibrarySection.history)
                    Text(store.isKurdish ? "داگرتنەکان" : "Downloads").tag(LibrarySection.downloads)
                }
                .pickerStyle(.segmented)
                .padding()

                List {
                    switch librarySection {
                    case .bookmarks:
                        if store.bookmarks.isEmpty {
                            Text(store.isKurdish ? "هیچ دڵخوازێک نییە" : "No bookmarks yet")
                                .foregroundStyle(.secondary)
                        } else {
                            ForEach(store.bookmarks) { bm in
                                Button {
                                    store.navigateActive(to: bm.urlString)
                                    showLibrary = false
                                } label: {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(bm.title).foregroundStyle(.primary).lineLimit(1)
                                        Text(bm.urlString).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                    }
                                }
                            }
                            .onDelete { offsets in
                                let ids = offsets.map { store.bookmarks[$0].id }
                                ids.forEach { store.removeBookmark(id: $0) }
                            }
                        }

                    case .history:
                        if store.history.isEmpty {
                            Text(store.isKurdish ? "مێژوو بەتاڵە" : "No browsing history")
                                .foregroundStyle(.secondary)
                        } else {
                            ForEach(store.history) { item in
                                Button {
                                    store.navigateActive(to: item.urlString)
                                    showLibrary = false
                                } label: {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(item.title).foregroundStyle(.primary).lineLimit(1)
                                        Text(item.urlString).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                                    }
                                }
                            }
                        }

                    case .downloads:
                        Section {
                            if store.downloads.isEmpty {
                                Text(store.isKurdish ? "هیچ داگرتنێک نییە" : "No downloads yet")
                                    .foregroundStyle(.secondary)
                            } else {
                                ForEach(store.downloads) { item in
                                    HStack {
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(item.fileName).lineLimit(1)
                                            Text(item.status).font(.caption).foregroundStyle(.secondary)
                                        }
                                        Spacer()
                                        if item.isCompleted, let fileURL = item.localURL {
                                            ShareLink(item: fileURL) {
                                                Image(systemName: "square.and.arrow.up")
                                            }
                                        }
                                    }
                                }
                            }
                        } footer: {
                            Text(
                                store.isKurdish
                                    ? "فایلە داگیراوەکان لە بەرنامەی Files ← KURD Browser پاشەکەوت دەکرێن."
                                    : "Downloaded files are saved in the Files app under On My iPhone → KURD Browser."
                            )
                        }
                    }
                }
                .listStyle(.insetGrouped)
            }
            .navigationTitle(store.isKurdish ? "کتێبخانە" : "Library")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    if librarySection == .history && !store.history.isEmpty {
                        Button(store.isKurdish ? "سڕینەوە" : "Clear", role: .destructive) {
                            store.clearHistory()
                        }
                    }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button(store.isKurdish ? "تەواو" : "Done") { showLibrary = false }
                }
            }
        }
    }

    private func syncAddressField() {
        guard let url = store.activeTab?.urlString, url != BrowserStore.homeURL else {
            addressInput = ""
            return
        }
        addressInput = url
    }
}
