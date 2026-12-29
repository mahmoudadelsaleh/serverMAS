using System;
using System.IO;
using System.Windows.Forms;
using Microsoft.Win32;

namespace MasClient
{
    internal static class Program
    {
        [STAThread]
        private static void Main()
        {
            // The embedded browser has to behave like IE11 or the video tag does nothing.
            try
            {
                using (RegistryKey key = Registry.CurrentUser.CreateSubKey(
                    @"Software\Microsoft\Internet Explorer\Main\FeatureControl\FEATURE_BROWSER_EMULATION"))
                {
                    if (key != null)
                    {
                        key.SetValue(Path.GetFileName(Application.ExecutablePath), 11001, RegistryValueKind.DWord);
                    }
                }
            }
            catch (Exception)
            {
            }

            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.Run(new MainForm());
        }
    }
}
