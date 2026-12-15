import SwiftUI

struct ContentView: View {
    @EnvironmentObject var store: BrowserStore
    @State private var addressInput: String = ""
    @State private var showTabs = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                HStack(spacing: 8) {
                    TextField(store.isKurdish ? "گەڕان یان ناونیشان بنووسە" : "Search DuckDuckGo or enter address", text: $addressInput)
                        .textFieldStyle(.roundedBorder)
                        .autocorrectionDisabled()
                        .textInputAutocapitalization(.never)
                        .onSubmit {
                            store.navigateActive(to: addressInput)
                        }

                    Button {
                        showTabs = true
                    } label: {
                        Text("\(store.currentTabs.count)")
                            .font(.caption.bold())
                            .padding(.horizontal, 8)
                            .padding(.vertical, 5)
                            .overlay(RoundedRectangle(cornerRadius: 6).stroke(Color.primary, lineWidth: 1.5))
                    }

                    Menu {
                        Button(store.isKurdish ? "تابی نوێ" : "New Tab") { store.newTab(isPrivate: false) }
                        Button(store.isKurdish ? "تابی تایبەت" : "New Private Tab") { store.newTab(isPrivate: true) }
                        Button(store.isKurdish ? "گۆڕینی زمان (کوردی / EN)" : "Switch Language (EN / کوردی)") {
                            store.isKurdish.toggle()
                        }
                    } label: {
                        Image(systemName: "ellipsis.circle")
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)

                if let active = store.activeTab {
                    if active.urlString == "kurd://home" {
                        VStack(spacing: 16) {
                            Spacer()
                            Image(systemName: "sun.max.fill")
                                .font(.system(size: 56))
                                .foregroundStyle(.yellow)
                            Text(store.isKurdish ? "وێبگەڕی کورد" : "KURD Browser")
                                .font(.title.bold())
                            Text(store.activeSessionPrivate ? (store.isKurdish ? "گەڕانی تایبەت" : "Private Browsing") : (store.isKurdish ? "گەڕانێکی خێرا و بێ ڕێکلام" : "Fast, private, ad-free browsing"))
                                .foregroundStyle(.secondary)
                            Spacer()
                        }
                    } else {
                        WebViewContainer(tab: active, store: store)
                    }
                }
            }
            .sheet(isPresented: $showTabs) {
                List {
                    ForEach(store.currentTabs) { tab in
                        Button(tab.title) {
                            store.activeTabId = tab.id
                            showTabs = false
                        }
                    }
                }
            }
        }
    }
}
