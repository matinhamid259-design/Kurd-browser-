using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Text.Json;
using System.Threading.Tasks;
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
        private const string HomeUrl = "https://duckduckgo.com";
        private const string WebView2DownloadUrl = "https://go.microsoft.com/fwlink/p/?LinkId=2124703";

        private sealed class DesktopTab
        {
            public string Id { get; init; } = Guid.NewGuid().ToString();
            public string Title { get; set; } = "New Tab";
            public string Url { get; set; } = HomeUrl;
            public bool IsPrivate { get; init; }
            public bool IsReady { get; set; }
            public bool IsLoading { get; set; }
            public WebView2 View { get; init; } = new WebView2();
        }

        private sealed class LocalBookmark
        {
            public string Title { get; set; } = string.Empty;
            public string Url { get; set; } = string.Empty;
        }

        private sealed class LocalHistoryEntry
        {
            public string Title { get; set; } = string.Empty;
            public string Url { get; set; } = string.Empty;
            public DateTime VisitedAt { get; set; } = DateTime.Now;
        }

        private sealed class LocalDownloadEntry
        {
            public string FileName { get; init; } = string.Empty;
            public string FullPath { get; init; } = string.Empty;
            public string Status { get; set; } = "Downloading";
        }

        private sealed class LocalPrefs
        {
            public bool IsKurdish { get; set; }
            public int ThemeIndex { get; set; }
        }

        private readonly string _appDataDir = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "KurdBrowser");

        private readonly List<DesktopTab> _tabs = new();
        private readonly List<LocalBookmark> _bookmarks = new();
        private readonly List<LocalHistoryEntry> _history = new();
        private readonly List<LocalDownloadEntry> _downloads = new();
        private readonly HashSet<string> _blockedAdHosts = new(StringComparer.OrdinalIgnoreCase)
        {
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "adnxs.com",
            "taboola.com",
            "outbrain.com"
        };
        private static readonly HashSet<string> _allowedAuthHosts = new(StringComparer.OrdinalIgnoreCase)
        {
            "accounts.google.com",
            "accounts.youtube.com",
            "apis.google.com",
            "oauth2.googleapis.com",
            "ssl.gstatic.com",
            "myaccount.google.com",
            "login.microsoftonline.com",
            "login.live.com",
            "appleid.apple.com"
        };

        private static bool IsAuthPopupHost(string host) =>
            _allowedAuthHosts.Contains(host) ||
            host.EndsWith(".accounts.google.com", StringComparison.OrdinalIgnoreCase);

        private Task<CoreWebView2Environment>? _defaultEnvTask;
        private string? _activeTabId;
        private bool _isKurdish;
        private int _themeIndex;
        private string _activeSideMode = string.Empty;

        public MainWindow(string? initialUrl = null)
        {
            InitializeComponent();
            LoadData();
            ApplyTheme();
            ApplyLanguage();
            RenderBookmarkBar();

            var startUrl = NormalizeUrlOrSearch(initialUrl ?? HomeUrl);
            _ = CreateTabAsync(startUrl, isPrivate: false);
        }

        private Task<CoreWebView2Environment> GetSharedEnvironmentAsync()
        {
            if (_defaultEnvTask == null || _defaultEnvTask.IsFaulted || _defaultEnvTask.IsCanceled)
            {
                var userDataFolder = Path.Combine(_appDataDir, "DefaultProfile");
                Directory.CreateDirectory(userDataFolder);
                _defaultEnvTask = CoreWebView2Environment.CreateAsync(null, userDataFolder);
            }
            return _defaultEnvTask;
        }

        private async Task CreateTabAsync(string url, bool isPrivate)
        {
            var safeUrl = NormalizeUrlOrSearch(url);
            var tab = new DesktopTab
            {
                Url = safeUrl,
                IsPrivate = isPrivate,
                Title = isPrivate
                    ? (_isKurdish ? "تابی تایبەت" : "Private Tab")
                    : (_isKurdish ? "وێبگەڕی کورد" : "KURD Browser"),
                IsLoading = true
            };

            _tabs.Add(tab);
            WebViewHostGrid.Children.Add(tab.View);
            SelectTab(tab.Id);

            try
            {
                var env = await GetSharedEnvironmentAsync();
                if (!_tabs.Contains(tab)) return;

                if (isPrivate)
                {
                    var options = env.CreateCoreWebView2ControllerOptions();
                    options.IsInPrivateModeEnabled = true;
                    await tab.View.EnsureCoreWebView2Async(env, options);
                }
                else
                {
                    await tab.View.EnsureCoreWebView2Async(env);
                }

                if (!_tabs.Contains(tab) || tab.View.CoreWebView2 == null) return;

                WebView2ErrorOverlay.Visibility = Visibility.Collapsed;
                tab.IsReady = true;

                var core = tab.View.CoreWebView2;
                core.Settings.AreDefaultContextMenusEnabled = true;
                core.Settings.AreDevToolsEnabled = true;
                core.Settings.IsStatusBarEnabled = true;
                core.AddWebResourceRequestedFilter("*", CoreWebView2WebResourceContext.All);

                core.WebResourceRequested += (_, args) =>
                {
                    if (Uri.TryCreate(args.Request.Uri, UriKind.Absolute, out var reqUri) &&
                        !IsAuthPopupHost(reqUri.Host) &&
                        _blockedAdHosts.Any(b =>
                            reqUri.Host.Equals(b, StringComparison.OrdinalIgnoreCase) ||
                            reqUri.Host.EndsWith("." + b, StringComparison.OrdinalIgnoreCase)))
                    {
                        args.Response = env.CreateWebResourceResponse(null, 403, "Blocked", string.Empty);
                    }
                };

                core.NewWindowRequested += (_, args) =>
                {
                    if (Uri.TryCreate(args.Uri, UriKind.Absolute, out var targetUri) &&
                        (targetUri.Scheme == Uri.UriSchemeHttp || targetUri.Scheme == Uri.UriSchemeHttps))
                    {
                        // Let WebView2 handle OAuth/sized popups natively so window.opener and shared cookies work.
                        if ((args.WindowFeatures != null && args.WindowFeatures.HasSize) ||
                            IsAuthPopupHost(targetUri.Host))
                        {
                            return;
                        }
                        args.Handled = true;
                        _ = CreateTabAsync(targetUri.ToString(), tab.IsPrivate);
                    }
                };

                core.PermissionRequested += (_, args) =>
                {
                    if (args.PermissionKind == CoreWebView2PermissionKind.Camera ||
                        args.PermissionKind == CoreWebView2PermissionKind.Microphone ||
                        args.PermissionKind == CoreWebView2PermissionKind.Geolocation ||
                        args.PermissionKind == CoreWebView2PermissionKind.Notifications)
                    {
                        args.SavesInProfile = !tab.IsPrivate;
                        args.State = CoreWebView2PermissionState.Default;
                    }
                };

                core.DownloadStarting += (_, args) =>
                {
                    var fullPath = args.ResultFilePath ?? string.Empty;
                    var entry = new LocalDownloadEntry
                    {
                        FileName = string.IsNullOrWhiteSpace(fullPath) ? "download" : Path.GetFileName(fullPath),
                        FullPath = fullPath,
                        Status = _isKurdish ? "داگیردەکرێت" : "Downloading"
                    };
                    _downloads.Insert(0, entry);
                    if (_activeSideMode == "downloads") RefreshSidePanel();

                    args.DownloadOperation.StateChanged += (op, _) =>
                    {
                        if (op is CoreWebView2DownloadOperation downloadOp)
                        {
                            entry.Status = downloadOp.State.ToString();
                            Dispatcher.BeginInvoke(() =>
                            {
                                if (_activeSideMode == "downloads") RefreshSidePanel();
                            });
                        }
                    };
                };

                core.DocumentTitleChanged += (_, _) =>
                {
                    var title = core.DocumentTitle;
                    if (!string.IsNullOrWhiteSpace(title))
                    {
                        tab.Title = title;
                        RenderTabStrip();
                    }
                };

                core.NavigationStarting += (_, args) =>
                {
                    tab.IsLoading = true;
                    if (!string.IsNullOrWhiteSpace(args.Uri))
                    {
                        tab.Url = args.Uri;
                        if (tab.Id == _activeTabId) AddressBox.Text = args.Uri;
                    }
                    UpdateNavigationChrome();
                };

                core.NavigationCompleted += (_, _) =>
                {
                    tab.IsLoading = false;
                    var currentUrl = tab.View.Source?.ToString() ?? tab.Url;
                    tab.Url = currentUrl;
                    if (tab.Id == _activeTabId) AddressBox.Text = currentUrl;
                    if (!tab.IsPrivate &&
                        Uri.TryCreate(currentUrl, UriKind.Absolute, out var visited) &&
                        (visited.Scheme == Uri.UriSchemeHttp || visited.Scheme == Uri.UriSchemeHttps))
                    {
                        _history.Insert(0, new LocalHistoryEntry
                        {
                            Title = string.IsNullOrWhiteSpace(tab.Title) ? visited.Host : tab.Title,
                            Url = currentUrl,
                            VisitedAt = DateTime.Now
                        });
                        if (_history.Count > 300) _history.RemoveRange(300, _history.Count - 300);
                        SaveData();
                        if (_activeSideMode == "history") RefreshSidePanel();
                    }
                    UpdateNavigationChrome();
                    RenderTabStrip();
                };

                core.Navigate(safeUrl);
            }
            catch (WebView2RuntimeNotFoundException)
            {
                tab.IsLoading = false;
                ShowWebView2Error(missingRuntime: true, detail: null);
            }
            catch (Exception ex)
            {
                tab.IsLoading = false;
                ShowWebView2Error(missingRuntime: false, detail: ex.Message);
            }
        }

        private void ShowWebView2Error(bool missingRuntime, string? detail)
        {
            ErrorTitleText.Text = missingRuntime
                ? (_isKurdish ? "پێویستە WebView2 دابمەزرێنیت" : "WebView2 Runtime Required")
                : (_isKurdish ? "هەڵە لە بارکردنی وێبگەڕ" : "Unable to Start Web Engine");
            ErrorBodyText.Text = missingRuntime
                ? "KURD Browser uses Microsoft Edge WebView2 to display websites on Windows 10 and 11. Click Download WebView2 to install it from Microsoft, then click Retry."
                : $"Could not initialize Microsoft Edge WebView2: {detail}";
            BtnInstallWebView2.Visibility = missingRuntime ? Visibility.Visible : Visibility.Collapsed;
            WebView2ErrorOverlay.Visibility = Visibility.Visible;
            UpdateNavigationChrome();
        }

        private DesktopTab? ActiveTab => _tabs.FirstOrDefault(t => t.Id == _activeTabId);

        private void SelectTab(string tabId)
        {
            _activeTabId = tabId;
            foreach (var t in _tabs)
            {
                t.View.Visibility = t.Id == tabId ? Visibility.Visible : Visibility.Collapsed;
            }
            var tab = ActiveTab;
            if (tab != null)
            {
                AddressBox.Text = tab.Url;
            }
            UpdateNavigationChrome();
            RenderTabStrip();
        }

        private void CloseTab(string tabId)
        {
            var tab = _tabs.FirstOrDefault(t => t.Id == tabId);
            if (tab == null) return;
            var index = _tabs.IndexOf(tab);
            _tabs.RemoveAt(index);
            WebViewHostGrid.Children.Remove(tab.View);
            try { tab.View.Dispose(); } catch { }

            if (_tabs.Count == 0)
            {
                _ = CreateTabAsync(HomeUrl, isPrivate: false);
                return;
            }

            if (_activeTabId == tabId)
            {
                var nextIndex = Math.Min(index, _tabs.Count - 1);
                SelectTab(_tabs[nextIndex].Id);
            }
            else
            {
                RenderTabStrip();
            }
        }

        private void UpdateNavigationChrome()
        {
            var tab = ActiveTab;
            var ready = tab?.IsReady == true && tab.View.CoreWebView2 != null;
            BtnBack.IsEnabled = ready && tab!.View.CanGoBack;
            BtnForward.IsEnabled = ready && tab!.View.CanGoForward;
            BtnReload.IsEnabled = ready;
            LoadProgressBar.Visibility = tab?.IsLoading == true ? Visibility.Visible : Visibility.Collapsed;
        }

        private void RenderTabStrip()
        {
            TabStripPanel.Children.Clear();
            var isLight = _themeIndex == 3;
            foreach (var tab in _tabs)
            {
                var isSelected = tab.Id == _activeTabId;
                var bgHex = isSelected
                    ? (tab.IsPrivate ? "#4C1D95" : (isLight ? "#FFFFFF" : "#1E293B"))
                    : (isLight ? "#DCE3EE" : "#12192B");
                var fgBrush = (isLight && !tab.IsPrivate) ? BrushFromHex("#0F172A") : Brushes.White;
                var border = new Border
                {
                    CornerRadius = new CornerRadius(8),
                    Margin = new Thickness(0, 0, 6, 0),
                    Padding = new Thickness(10, 4, 6, 4),
                    Background = BrushFromHex(bgHex),
                    Cursor = Cursors.Hand
                };
                var row = new StackPanel { Orientation = Orientation.Horizontal };
                var titleText = new TextBlock
                {
                    Text = (tab.IsPrivate ? "[P] " : string.Empty) + tab.Title,
                    MaxWidth = 170,
                    TextTrimming = TextTrimming.CharacterEllipsis,
                    VerticalAlignment = VerticalAlignment.Center,
                    Foreground = fgBrush,
                    FontSize = 12.5
                };
                border.MouseLeftButtonUp += (_, _) => SelectTab(tab.Id);
                var closeBtn = new Button
                {
                    Content = "\u2715",
                    Margin = new Thickness(8, 0, 0, 0),
                    Width = 20,
                    Height = 20,
                    Background = Brushes.Transparent,
                    Foreground = (isLight && !tab.IsPrivate) ? BrushFromHex("#475569") : Brushes.LightGray,
                    BorderThickness = new Thickness(0),
                    Cursor = Cursors.Hand
                };
                closeBtn.Click += (_, e) =>
                {
                    e.Handled = true;
                    CloseTab(tab.Id);
                };
                row.Children.Add(titleText);
                row.Children.Add(closeBtn);
                border.Child = row;
                TabStripPanel.Children.Add(border);
            }
        }

        private void RenderBookmarkBar()
        {
            BookmarkBarPanel.Children.Clear();
            var fgBrush = _themeIndex == 3 ? BrushFromHex("#1E293B") : BrushFromHex("#CBD5E1");
            foreach (var bm in _bookmarks)
            {
                var btn = new Button
                {
                    Content = bm.Title,
                    Padding = new Thickness(10, 2, 10, 2),
                    Margin = new Thickness(0, 0, 6, 0),
                    Background = Brushes.Transparent,
                    Foreground = fgBrush,
                    BorderThickness = new Thickness(0),
                    Cursor = Cursors.Hand,
                    ToolTip = bm.Url
                };
                btn.Click += (_, _) => NavigateActive(bm.Url);
                BookmarkBarPanel.Children.Add(btn);
            }
        }

        private static string NormalizeUrlOrSearch(string raw)
        {
            var trimmed = raw.Trim();
            if (string.IsNullOrEmpty(trimmed)) return HomeUrl;
            if (trimmed.Contains("://", StringComparison.Ordinal) ||
                (trimmed.Contains('.') && !trimmed.Contains(' ')))
            {
                var candidate = trimmed.StartsWith("http://", StringComparison.OrdinalIgnoreCase) ||
                                trimmed.StartsWith("https://", StringComparison.OrdinalIgnoreCase)
                    ? trimmed
                    : $"https://{trimmed}";
                if (Uri.TryCreate(candidate, UriKind.Absolute, out var uri) &&
                    (uri.Scheme == Uri.UriSchemeHttp || uri.Scheme == Uri.UriSchemeHttps))
                {
                    return uri.ToString();
                }
            }
            return $"{HomeUrl}/?q={Uri.EscapeDataString(trimmed)}";
        }

        private void NavigateActive(string raw)
        {
            var tab = ActiveTab;
            if (tab == null || string.IsNullOrWhiteSpace(raw)) return;
            var target = NormalizeUrlOrSearch(raw);
            tab.Url = target;
            AddressBox.Text = target;
            if (tab.IsReady && tab.View.CoreWebView2 != null)
            {
                tab.View.CoreWebView2.Navigate(target);
            }
            else
            {
                _ = CreateTabAsync(target, tab.IsPrivate);
            }
        }

        private void OnAddressBoxKeyDown(object sender, KeyEventArgs e)
        {
            if (e.Key == Key.Enter)
            {
                NavigateActive(AddressBox.Text);
                e.Handled = true;
            }
        }

        private void OnAddressBoxGotFocus(object sender, KeyboardFocusChangedEventArgs e)
        {
            AddressBox.SelectAll();
        }

        private void OnWindowPreviewKeyDown(object sender, KeyEventArgs e)
        {
            var ctrl = (Keyboard.Modifiers & ModifierKeys.Control) == ModifierKeys.Control;
            var shift = (Keyboard.Modifiers & ModifierKeys.Shift) == ModifierKeys.Shift;
            var alt = (Keyboard.Modifiers & ModifierKeys.Alt) == ModifierKeys.Alt;
            var key = e.Key == Key.System ? e.SystemKey : e.Key;

            if (ctrl && !shift && key == Key.T)
            {
                _ = CreateTabAsync(HomeUrl, isPrivate: false);
                e.Handled = true;
            }
            else if (ctrl && shift && key == Key.N)
            {
                _ = CreateTabAsync(HomeUrl, isPrivate: true);
                e.Handled = true;
            }
            else if (ctrl && key == Key.W && _activeTabId != null)
            {
                CloseTab(_activeTabId);
                e.Handled = true;
            }
            else if ((ctrl && key == Key.L) || (alt && key == Key.D))
            {
                AddressBox.Focus();
                AddressBox.SelectAll();
                e.Handled = true;
            }
            else if ((ctrl && key == Key.R) || key == Key.F5)
            {
                if (ActiveTab?.IsReady == true) ActiveTab.View.Reload();
                e.Handled = true;
            }
            else if (ctrl && key == Key.J)
            {
                ToggleSidePanel("downloads");
                e.Handled = true;
            }
            else if (ctrl && key == Key.H)
            {
                ToggleSidePanel("history");
                e.Handled = true;
            }
            else if (ctrl && key == Key.D)
            {
                OnAddBookmarkClick(sender, new RoutedEventArgs());
                e.Handled = true;
            }
            else if (alt && key == Key.Left)
            {
                if (ActiveTab?.IsReady == true && ActiveTab.View.CanGoBack) ActiveTab.View.GoBack();
                e.Handled = true;
            }
            else if (alt && key == Key.Right)
            {
                if (ActiveTab?.IsReady == true && ActiveTab.View.CanGoForward) ActiveTab.View.GoForward();
                e.Handled = true;
            }
            else if (key == Key.Escape && SidePanel.Visibility == Visibility.Visible)
            {
                SidePanel.Visibility = Visibility.Collapsed;
                _activeSideMode = string.Empty;
                e.Handled = true;
            }
        }

        private void OnNewNormalTabClick(object sender, RoutedEventArgs e) => _ = CreateTabAsync(HomeUrl, isPrivate: false);
        private void OnNewPrivateTabClick(object sender, RoutedEventArgs e) => _ = CreateTabAsync(HomeUrl, isPrivate: true);
        private void OnBackClick(object sender, RoutedEventArgs e) { if (ActiveTab?.IsReady == true && ActiveTab.View.CanGoBack) ActiveTab.View.GoBack(); }
        private void OnForwardClick(object sender, RoutedEventArgs e) { if (ActiveTab?.IsReady == true && ActiveTab.View.CanGoForward) ActiveTab.View.GoForward(); }
        private void OnReloadClick(object sender, RoutedEventArgs e) { if (ActiveTab?.IsReady == true) ActiveTab.View.Reload(); }
        private void OnHomeClick(object sender, RoutedEventArgs e) => NavigateActive(HomeUrl);

        private void OnAddBookmarkClick(object sender, RoutedEventArgs e)
        {
            var tab = ActiveTab;
            if (tab == null || string.IsNullOrWhiteSpace(tab.Url)) return;
            var existing = _bookmarks.FirstOrDefault(b => b.Url.Equals(tab.Url, StringComparison.OrdinalIgnoreCase));
            if (existing != null)
            {
                _bookmarks.Remove(existing);
            }
            else
            {
                _bookmarks.Add(new LocalBookmark
                {
                    Title = string.IsNullOrWhiteSpace(tab.Title) ? tab.Url : tab.Title,
                    Url = tab.Url
                });
            }
            SaveData();
            RenderBookmarkBar();
        }

        private void OnToggleLanguageClick(object sender, RoutedEventArgs e)
        {
            _isKurdish = !_isKurdish;
            ApplyLanguage();
            SaveData();
        }

        private void ApplyLanguage()
        {
            RootGrid.FlowDirection = _isKurdish ? FlowDirection.RightToLeft : FlowDirection.LeftToRight;
            AddressBox.FlowDirection = FlowDirection.LeftToRight;
            Title = _isKurdish ? "وێبگەڕی کورد" : "KURD Browser";
            BtnNewTab.Content = _isKurdish ? "+ تاب" : "+ Tab";
            BtnNewPrivate.Content = _isKurdish ? "+ تایبەت" : "+ Private";
            BtnDownloads.Content = _isKurdish ? "داگرتنەکان" : "Downloads";
            BtnHistory.Content = _isKurdish ? "مێژوو" : "History";
            BtnTheme.Content = _isKurdish ? "ڕووکار" : "Theme";
            if (!string.IsNullOrEmpty(_activeSideMode)) RefreshSidePanel();
        }

        private void OnCycleThemeClick(object sender, RoutedEventArgs e)
        {
            _themeIndex = (_themeIndex + 1) % 4;
            ApplyTheme();
            SaveData();
        }

        private void ApplyTheme()
        {
            var (stripHex, navHex, barHex, surfaceHex, borderHex, fgHex) = _themeIndex switch
            {
                1 => ("#030508", "#0A0D14", "#0E121B", "#151A26", "#252C3D", "#F8FAFC"), // Midnight
                2 => ("#0E081A", "#160E29", "#1B1233", "#251945", "#3B2866", "#F8FAFC"), // Purple
                3 => ("#E2E8F0", "#F1F5F9", "#E8EEF5", "#FFFFFF", "#CBD5E1", "#0F172A"), // Light
                _ => ("#0B101B", "#12192B", "#161E31", "#1A2236", "#334155", "#F8FAFC")  // Navy
            };

            var fg = BrushFromHex(fgHex);
            var surface = BrushFromHex(surfaceHex);
            var border = BrushFromHex(borderHex);

            Background = BrushFromHex(navHex);
            Foreground = fg;
            TabStripBar.Background = BrushFromHex(stripHex);
            NavBar.Background = BrushFromHex(navHex);
            BookmarkBar.Background = BrushFromHex(barHex);
            AddressBorder.Background = surface;
            AddressBorder.BorderBrush = border;
            AddressBox.Foreground = fg;
            SidePanel.Background = surface;
            SidePanel.BorderBrush = border;
            SidePanelTitle.Foreground = fg;
            SidePanelList.Foreground = fg;
            WebView2ErrorOverlay.Background = BrushFromHex(navHex);
            ErrorTitleText.Foreground = fg;
            ErrorBodyText.Foreground = _themeIndex == 3 ? BrushFromHex("#334155") : BrushFromHex("#CBD5E1");

            foreach (var btn in new[] { BtnNewTab, BtnBack, BtnForward, BtnReload, BtnDownloads, BtnHistory, BtnTheme, BtnSideAction, BtnRetryWebView2 })
            {
                btn.Background = surface;
                btn.Foreground = fg;
            }
            BtnHome.Background = surface;
            BtnBookmark.Background = surface;
            BtnLangToggle.Background = surface;
            BtnCloseSidePanel.Foreground = fg;

            RenderTabStrip();
            RenderBookmarkBar();
        }

        private void ToggleSidePanel(string mode)
        {
            if (_activeSideMode == mode && SidePanel.Visibility == Visibility.Visible)
            {
                SidePanel.Visibility = Visibility.Collapsed;
                _activeSideMode = string.Empty;
                return;
            }
            _activeSideMode = mode;
            RefreshSidePanel();
        }

        private void OnShowDownloadsClick(object sender, RoutedEventArgs e) => ToggleSidePanel("downloads");
        private void OnShowHistoryClick(object sender, RoutedEventArgs e) => ToggleSidePanel("history");
        private void OnCloseSidePanelClick(object sender, RoutedEventArgs e)
        {
            SidePanel.Visibility = Visibility.Collapsed;
            _activeSideMode = string.Empty;
        }

        private void RefreshSidePanel()
        {
            SidePanel.Visibility = Visibility.Visible;
            SidePanelList.Items.Clear();
            if (_activeSideMode == "downloads")
            {
                SidePanelTitle.Text = _isKurdish ? "داگرتنەکان" : "Downloads";
                BtnSideAction.Content = _isKurdish ? "کردنەوەی فۆڵدەری داگرتن" : "Open Downloads Folder";
                foreach (var d in _downloads)
                {
                    SidePanelList.Items.Add($"{d.FileName} — {d.Status}");
                }
            }
            else
            {
                SidePanelTitle.Text = _isKurdish ? "مێژوو" : "History";
                BtnSideAction.Content = _isKurdish ? "سڕینەوەی مێژوو" : "Clear History";
                foreach (var h in _history)
                {
                    SidePanelList.Items.Add($"{h.Title}\n{h.Url}");
                }
            }
        }

        private void OnSideActionClick(object sender, RoutedEventArgs e)
        {
            if (_activeSideMode == "downloads")
            {
                var downloadsDir = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.UserProfile),
                    "Downloads");
                if (Directory.Exists(downloadsDir))
                {
                    OpenWithShell(downloadsDir);
                }
            }
            else if (_activeSideMode == "history")
            {
                _history.Clear();
                SaveData();
                RefreshSidePanel();
            }
        }

        private void OnSidePanelItemDoubleClick(object sender, MouseButtonEventArgs e)
        {
            var idx = SidePanelList.SelectedIndex;
            if (idx < 0) return;
            if (_activeSideMode == "history" && idx < _history.Count)
            {
                NavigateActive(_history[idx].Url);
            }
            else if (_activeSideMode == "downloads" && idx < _downloads.Count)
            {
                var path = _downloads[idx].FullPath;
                if (!string.IsNullOrWhiteSpace(path) && File.Exists(path))
                {
                    OpenWithShell(path);
                }
            }
        }

        private void OnInstallWebView2Click(object sender, RoutedEventArgs e) => OpenWithShell(WebView2DownloadUrl);

        private void OnRetryWebView2Click(object sender, RoutedEventArgs e)
        {
            _defaultEnvTask = null;
            WebView2ErrorOverlay.Visibility = Visibility.Collapsed;
            var current = ActiveTab;
            var url = current?.Url ?? HomeUrl;
            var isPrivate = current?.IsPrivate ?? false;
            if (current != null && !current.IsReady)
            {
                _tabs.Remove(current);
                WebViewHostGrid.Children.Remove(current.View);
                try { current.View.Dispose(); } catch { }
            }
            _ = CreateTabAsync(url, isPrivate);
        }

        private static void OpenWithShell(string target)
        {
            try
            {
                Process.Start(new ProcessStartInfo(target) { UseShellExecute = true });
            }
            catch
            {
                // Ignore if OS has no default handler or target was removed.
            }
        }

        private void LoadData()
        {
            try
            {
                Directory.CreateDirectory(_appDataDir);
                var bmPath = Path.Combine(_appDataDir, "bookmarks.json");
                if (File.Exists(bmPath))
                {
                    var loaded = JsonSerializer.Deserialize<List<LocalBookmark>>(File.ReadAllText(bmPath));
                    if (loaded != null && loaded.Count > 0) _bookmarks.AddRange(loaded);
                }

                var histPath = Path.Combine(_appDataDir, "history.json");
                if (File.Exists(histPath))
                {
                    var loaded = JsonSerializer.Deserialize<List<LocalHistoryEntry>>(File.ReadAllText(histPath));
                    if (loaded != null) _history.AddRange(loaded.Take(300));
                }

                var prefsPath = Path.Combine(_appDataDir, "prefs.json");
                if (File.Exists(prefsPath))
                {
                    var prefs = JsonSerializer.Deserialize<LocalPrefs>(File.ReadAllText(prefsPath));
                    if (prefs != null)
                    {
                        _isKurdish = prefs.IsKurdish;
                        _themeIndex = Math.Clamp(prefs.ThemeIndex, 0, 3);
                    }
                }
            }
            catch
            {
                // Ignore corrupt local files and fall back to defaults.
            }

            if (_bookmarks.Count == 0)
            {
                _bookmarks.Add(new LocalBookmark { Title = "DuckDuckGo", Url = "https://duckduckgo.com" });
                _bookmarks.Add(new LocalBookmark { Title = "Google Sign-In", Url = "https://accounts.google.com" });
                _bookmarks.Add(new LocalBookmark { Title = "Kurdish Wiki", Url = "https://ckb.wikipedia.org" });
                _bookmarks.Add(new LocalBookmark { Title = "GitHub", Url = "https://github.com" });
            }
        }

        private void SaveData()
        {
            try
            {
                Directory.CreateDirectory(_appDataDir);
                File.WriteAllText(Path.Combine(_appDataDir, "bookmarks.json"), JsonSerializer.Serialize(_bookmarks));
                File.WriteAllText(Path.Combine(_appDataDir, "history.json"), JsonSerializer.Serialize(_history.Take(300).ToList()));
                File.WriteAllText(Path.Combine(_appDataDir, "prefs.json"), JsonSerializer.Serialize(new LocalPrefs
                {
                    IsKurdish = _isKurdish,
                    ThemeIndex = _themeIndex
                }));
            }
            catch
            {
                // Ignore disk write errors to keep browsing responsive.
            }
        }

        protected override void OnClosed(EventArgs e)
        {
            SaveData();
            foreach (var tab in _tabs)
            {
                try { tab.View.Dispose(); } catch { }
            }
            base.OnClosed(e);
        }

        private static SolidColorBrush BrushFromHex(string hex) =>
            new SolidColorBrush((Color)ColorConverter.ConvertFromString(hex)!);
    }
}
