using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.Wpf;

namespace KurdBrowser.Windows
{
    public partial class MainWindow : Window
    {
        private sealed class DesktopTab
        {
            public string Id { get; init; } = Guid.NewGuid().ToString();
            public string Title { get; set; } = "New Tab";
            public string Url { get; set; } = "https://duckduckgo.com";
            public bool IsPrivate { get; init; }
            public WebView2 View { get; init; } = new WebView2();
        }

        private sealed class LocalBookmark
        {
            public string Title { get; init; } = string.Empty;
            public string Url { get; init; } = string.Empty;
        }

        private sealed class LocalHistoryEntry
        {
            public string Title { get; init; } = string.Empty;
            public string Url { get; init; } = string.Empty;
            public DateTime VisitedAt { get; init; } = DateTime.Now;
        }

        private sealed class LocalDownloadEntry
        {
            public string FileName { get; init; } = string.Empty;
            public string Status { get; set; } = "Downloading";
        }

        private readonly List<DesktopTab> _tabs = new();
        private readonly List<LocalBookmark> _bookmarks = new()
        {
            new LocalBookmark { Title = "DuckDuckGo", Url = "https://duckduckgo.com" },
            new LocalBookmark { Title = "Kurdish Wiki", Url = "https://ckb.wikipedia.org" },
            new LocalBookmark { Title = "GitHub", Url = "https://github.com" }
        };
        private readonly List<LocalHistoryEntry> _history = new();
        private readonly List<LocalDownloadEntry> _downloads = new();
        private readonly HashSet<string> _blockedAdHosts = new(StringComparer.OrdinalIgnoreCase)
        {
            "doubleclick.net", "googlesyndication.com", "googleadservices.com", "adnxs.com", "taboola.com", "outbrain.com"
        };

        private string? _activeTabId;
        private bool _isKurdish;
        private int _themeIndex;
        private string _activeSideMode = "";

        public MainWindow()
        {
            InitializeComponent();
            RenderBookmarkBar();
            _ = CreateTabAsync("https://duckduckgo.com", isPrivate: false);
        }

        private async System.Threading.Tasks.Task CreateTabAsync(string url, bool isPrivate)
        {
            var tab = new DesktopTab { Url = url, IsPrivate = isPrivate, Title = isPrivate ? "Private Tab" : "KURD Browser" };
            _tabs.Add(tab);
            _activeTabId = tab.Id;

            WebViewHostGrid.Children.Clear();
            WebViewHostGrid.Children.Add(tab.View);
            RenderTabStrip();

            var userDataFolder = Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "KurdBrowser",
                isPrivate ? $"Private_{tab.Id}" : "DefaultProfile"
            );
            var env = await CoreWebView2Environment.CreateAsync(null, userDataFolder);
            await tab.View.EnsureCoreWebView2Async(env);

            tab.View.CoreWebView2.Settings.AreDefaultContextMenusEnabled = true;
            tab.View.CoreWebView2.AddWebResourceRequestedFilter("*", CoreWebView2WebResourceContext.All);
            tab.View.CoreWebView2.WebResourceRequested += (_, args) =>
            {
                if (Uri.TryCreate(args.Request.Uri, UriKind.Absolute, out var reqUri) &&
                    _blockedAdHosts.Any(b => reqUri.Host.EndsWith(b, StringComparison.OrdinalIgnoreCase)))
                {
                    args.Response = env.CreateWebResourceResponse(null, 403, "Blocked", "");
                }
            };

            tab.View.CoreWebView2.NewWindowRequested += (_, args) =>
            {
                args.Handled = true;
                _ = CreateTabAsync(args.Uri, tab.IsPrivate);
            };

            tab.View.CoreWebView2.DownloadStarting += (_, args) =>
            {
                var entry = new LocalDownloadEntry { FileName = Path.GetFileName(args.ResultFilePath), Status = "Downloading" };
                _downloads.Insert(0, entry);
                args.DownloadOperation.StateChanged += (op, _) =>
                {
                    if (op is CoreWebView2DownloadOperation downloadOp)
                    {
                        entry.Status = downloadOp.State.ToString();
                        Dispatcher.Invoke(() => { if (_activeSideMode == "downloads") RefreshSidePanel(); });
                    }
                };
            };

            tab.View.CoreWebView2.DocumentTitleChanged += (_, _) =>
            {
                tab.Title = tab.View.CoreWebView2.DocumentTitle;
                RenderTabStrip();
            };

            tab.View.CoreWebView2.NavigationCompleted += (_, _) =>
            {
                var currentUrl = tab.View.Source?.ToString() ?? url;
                tab.Url = currentUrl;
                if (tab.Id == _activeTabId) AddressBox.Text = currentUrl;
                if (!tab.IsPrivate)
                {
                    _history.Insert(0, new LocalHistoryEntry { Title = tab.Title, Url = currentUrl });
                }
                RenderTabStrip();
            };

            tab.View.Source = new Uri(url);
            AddressBox.Text = url;
        }

        private DesktopTab? ActiveTab => _tabs.FirstOrDefault(t => t.Id == _activeTabId);

        private void SelectTab(string tabId)
        {
            _activeTabId = tabId;
            var tab = ActiveTab;
            if (tab == null) return;
            WebViewHostGrid.Children.Clear();
            WebViewHostGrid.Children.Add(tab.View);
            AddressBox.Text = tab.Url;
            RenderTabStrip();
        }

        private void CloseTab(string tabId)
        {
            var tab = _tabs.FirstOrDefault(t => t.Id == tabId);
            if (tab == null) return;
            _tabs.Remove(tab);
            tab.View.Dispose();
            if (_tabs.Count == 0)
            {
                _ = CreateTabAsync("https://duckduckgo.com", false);
                return;
            }
            if (_activeTabId == tabId) SelectTab(_tabs.Last().Id);
            else RenderTabStrip();
        }

        private void RenderTabStrip()
        {
            TabStripPanel.Children.Clear();
            foreach (var tab in _tabs)
            {
                var isSelected = tab.Id == _activeTabId;
                var border = new Border
                {
                    CornerRadius = new CornerRadius(8),
                    Margin = new Thickness(0, 0, 6, 0),
                    Padding = new Thickness(10, 4, 6, 4),
                    Background = new SolidColorBrush((Color)ColorConverter.ConvertFromString(
                        isSelected ? (tab.IsPrivate ? "#392359" : "#1A2236") : "#12192B"))
                };
                var row = new StackPanel { Orientation = Orientation.Horizontal };
                var titleText = new TextBlock
                {
                    Text = (tab.IsPrivate ? "🕶 " : "") + tab.Title,
                    MaxWidth = 150,
                    TextTrimming = TextTrimming.CharacterEllipsis,
                    VerticalAlignment = VerticalAlignment.Center,
                    Foreground = Brushes.White
                };
                titleText.MouseLeftButtonUp += (_, _) => SelectTab(tab.Id);
                var closeBtn = new Button
                {
                    Content = "✕",
                    Margin = new Thickness(6, 0, 0, 0),
                    Background = Brushes.Transparent,
                    Foreground = Brushes.LightGray,
                    BorderThickness = new Thickness(0)
                };
                closeBtn.Click += (_, _) => CloseTab(tab.Id);
                row.Children.Add(titleText);
                row.Children.Add(closeBtn);
                border.Child = row;
                TabStripPanel.Children.Add(border);
            }
        }

        private void RenderBookmarkBar()
        {
            BookmarkBarPanel.Children.Clear();
            foreach (var bm in _bookmarks)
            {
                var btn = new Button
                {
                    Content = bm.Title,
                    Padding = new Thickness(10, 2, 10, 2),
                    Margin = new Thickness(0, 0, 6, 0),
                    Background = Brushes.Transparent,
                    Foreground = Brushes.LightGray,
                    BorderThickness = new Thickness(0)
                };
                btn.Click += (_, _) => NavigateActive(bm.Url);
                BookmarkBarPanel.Children.Add(btn);
            }
        }

        private void NavigateActive(string raw)
        {
            var tab = ActiveTab;
            if (tab == null || string.IsNullOrWhiteSpace(raw)) return;
            var target = raw.Contains("://") || (raw.Contains('.') && !raw.Contains(' '))
                ? (raw.StartsWith("http", StringComparison.OrdinalIgnoreCase) ? raw : $"https://{raw}")
                : $"https://duckduckgo.com/?q={Uri.EscapeDataString(raw)}";
            tab.View.Source = new Uri(target);
        }

        private void OnAddressBoxKeyDown(object sender, KeyEventArgs e)
        {
            if (e.Key == Key.Enter) NavigateActive(AddressBox.Text);
        }

        private void OnNewNormalTabClick(object sender, RoutedEventArgs e) => _ = CreateTabAsync("https://duckduckgo.com", false);
        private void OnNewPrivateTabClick(object sender, RoutedEventArgs e) => _ = CreateTabAsync("https://duckduckgo.com", true);
        private void OnBackClick(object sender, RoutedEventArgs e) { if (ActiveTab?.View.CanGoBack == true) ActiveTab.View.GoBack(); }
        private void OnForwardClick(object sender, RoutedEventArgs e) { if (ActiveTab?.View.CanGoForward == true) ActiveTab.View.GoForward(); }
        private void OnReloadClick(object sender, RoutedEventArgs e) => ActiveTab?.View.Reload();
        private void OnHomeClick(object sender, RoutedEventArgs e) => NavigateActive("https://duckduckgo.com");

        private void OnAddBookmarkClick(object sender, RoutedEventArgs e)
        {
            var tab = ActiveTab;
            if (tab == null) return;
            if (_bookmarks.All(b => b.Url != tab.Url))
            {
                _bookmarks.Add(new LocalBookmark { Title = tab.Title, Url = tab.Url });
                RenderBookmarkBar();
            }
        }

        private void OnToggleLanguageClick(object sender, RoutedEventArgs e)
        {
            _isKurdish = !_isKurdish;
            RootGrid.FlowDirection = _isKurdish ? FlowDirection.RightToLeft : FlowDirection.LeftToRight;
            Title = _isKurdish ? "وێبگەڕی کورد" : "KURD Browser";
        }

        private void OnCycleThemeClick(object sender, RoutedEventArgs e)
        {
            _themeIndex = (_themeIndex + 1) % 4;
            var hex = _themeIndex switch { 1 => "#05070B", 2 => "#130D21", 3 => "#F7F9FC", _ => "#12192B" };
            Background = new SolidColorBrush((Color)ColorConverter.ConvertFromString(hex));
            Foreground = _themeIndex == 3 ? Brushes.Black : Brushes.White;
        }

        private void OnShowDownloadsClick(object sender, RoutedEventArgs e) { _activeSideMode = "downloads"; RefreshSidePanel(); }
        private void OnShowHistoryClick(object sender, RoutedEventArgs e) { _activeSideMode = "history"; RefreshSidePanel(); }
        private void OnCloseSidePanelClick(object sender, RoutedEventArgs e) { SidePanel.Visibility = Visibility.Collapsed; }

        private void RefreshSidePanel()
        {
            SidePanel.Visibility = Visibility.Visible;
            SidePanelList.Items.Clear();
            if (_activeSideMode == "downloads")
            {
                SidePanelTitle.Text = _isKurdish ? "داگرتنەکان" : "Downloads";
                foreach (var d in _downloads) SidePanelList.Items.Add($"{d.FileName} — {d.Status}");
            }
            else
            {
                SidePanelTitle.Text = _isKurdish ? "مێژوو" : "History";
                foreach (var h in _history) SidePanelList.Items.Add($"{h.Title} ({h.Url})");
            }
        }

        private void OnSidePanelItemDoubleClick(object sender, MouseButtonEventArgs e)
        {
            if (_activeSideMode == "history" && SidePanelList.SelectedIndex >= 0 && SidePanelList.SelectedIndex < _history.Count)
            {
                NavigateActive(_history[SidePanelList.SelectedIndex].Url);
            }
        }
    }
}
