using System;
using System.Linq;
using System.Windows;
using System.Windows.Threading;

namespace KurdBrowser.Windows
{
    public partial class App : Application
    {
        protected override void OnStartup(StartupEventArgs e)
        {
            base.OnStartup(e);
            DispatcherUnhandledException += OnDispatcherUnhandledException;

            var initialUrl = e.Args.FirstOrDefault(arg =>
                !string.IsNullOrWhiteSpace(arg) && !arg.StartsWith("-", StringComparison.Ordinal));

            var window = new MainWindow(initialUrl);
            MainWindow = window;
            window.Show();
        }

        private void OnDispatcherUnhandledException(object sender, DispatcherUnhandledExceptionEventArgs e)
        {
            e.Handled = true;
            MessageBox.Show(
                $"KURD Browser encountered an unexpected error:\n\n{e.Exception.Message}",
                "KURD Browser",
                MessageBoxButton.OK,
                MessageBoxImage.Warning);
        }
    }
}
