using System.Diagnostics;
using System.Reflection;
using System.Text.Json;
using CmlLib.Core;
using CmlLib.Core.Auth;
using CmlLib.Core.Installers;
using CmlLib.Core.ModLoaders.FabricMC;
using CmlLib.Core.ProcessBuilder;

namespace VisualModLauncher;

internal static class Program
{
    [STAThread]
    private static void Main()
    {
        ApplicationConfiguration.Initialize();
        Application.Run(new MainForm());
    }
}

internal sealed class MainForm : Form
{
    private const string McVersion = "26.3";
    private const string ModFileName = "visualmod.jar"; // имя файла в папке mods
    // Ссылка на jar мода (например, GitHub Release или ваш хостинг). ЗАМЕНИТЕ на свою.
    private const string ModUrl = "https://github.com/OWNER/REPO/releases/latest/download/visualmod.jar";
    private const int RamMb = 4096;

    private static readonly string GameDir = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".visualmod");
    private static readonly string SettingsPath = Path.Combine(GameDir, "launcher.json");

    private readonly TextBox _nameBox = new() { Width = 260, Text = "Player" };
    private readonly Button _playBtn = new() { Text = "Играть", Width = 120, Height = 32 };
    private readonly ProgressBar _bar = new() { Width = 320, Height = 18 };
    private readonly Label _status = new() { Text = "Готов", AutoSize = true };

    public MainForm()
    {
        Text = $"Visual Mod Launcher — {McVersion}";
        ClientSize = new Size(360, 190);
        FormBorderStyle = FormBorderStyle.FixedSingle;
        MaximizeBox = false;
        StartPosition = FormStartPosition.CenterScreen;

        var label = new Label { Text = "Ник:", AutoSize = true, Left = 50, Top = 18 };
        _nameBox.Left = 50; _nameBox.Top = 40;
        _playBtn.Left = 50; _playBtn.Top = 80;
        _bar.Left = 20; _bar.Top = 128;
        _status.Left = 20; _status.Top = 155;

        Controls.AddRange(new Control[] { label, _nameBox, _playBtn, _bar, _status });

        LoadSettings();
        _playBtn.Click += async (_, _) => await PlayAsync();
    }

    private void LoadSettings()
    {
        try
        {
            if (!File.Exists(SettingsPath)) return;
            using var doc = JsonDocument.Parse(File.ReadAllText(SettingsPath));
            if (doc.RootElement.TryGetProperty("name", out var n))
                _nameBox.Text = n.GetString() ?? "Player";
        }
        catch { /* игнорируем битые настройки */ }
    }

    private void SaveSettings()
    {
        Directory.CreateDirectory(GameDir);
        File.WriteAllText(SettingsPath, JsonSerializer.Serialize(new { name = _nameBox.Text.Trim() }));
    }

    private async Task PlayAsync()
    {
        var name = _nameBox.Text.Trim();
        if (name.Length < 3 || name.Length > 16 || !name.All(c => char.IsAsciiLetterOrDigit(c) || c == '_'))
        {
            MessageBox.Show("Ник: 3–16 символов, латиница/цифры/_", "Ошибка");
            return;
        }

        _playBtn.Enabled = false;
        try
        {
            SaveSettings();
            Directory.CreateDirectory(GameDir);

            var path = new MinecraftPath(GameDir);
            var launcher = new MinecraftLauncher(path);

            SetStatus("Установка Fabric...");
            var fabric = new FabricInstaller(new HttpClient());
            var versionName = await fabric.Install(McVersion, path);

            SetStatus("Установка модов...");
            var modsDir = Path.Combine(GameDir, "mods");
            Directory.CreateDirectory(modsDir);
            await DownloadModAsync(modsDir);
            await EnsureFabricApiAsync(modsDir);

            var fileProgress = new Progress<InstallerProgressChangedEventArgs>(e =>
            {
                _bar.Maximum = Math.Max(e.TotalTasks, 1);
                _bar.Value = Math.Min(e.ProgressedTasks, _bar.Maximum);
                SetStatus($"{e.Name} ({e.ProgressedTasks}/{e.TotalTasks})");
            });

            var option = new MLaunchOption
            {
                Session = MSession.CreateOfflineSession(name),
                MaximumRamMb = RamMb,
            };

            SetStatus("Установка игры и запуск...");
            var process = await launcher.InstallAndBuildProcessAsync(versionName, option, fileProgress);
            process.StartInfo.WorkingDirectory = GameDir;
            process.StartInfo.CreateNoWindow = true;
            process.StartInfo.UseShellExecute = false;
            process.Start();

            SetStatus("Игра запущена");
            await Task.Delay(3000);
            Close();
        }
        catch (Exception ex)
        {
            SetStatus("Ошибка");
            MessageBox.Show(ex.ToString(), "Ошибка");
            _playBtn.Enabled = true;
        }
    }

    private void SetStatus(string text) => _status.Text = text;

    private static async Task DownloadModAsync(string modsDir)
    {
        var target = Path.Combine(modsDir, ModFileName);
        var temp = target + ".tmp";
        try
        {
            using var http = new HttpClient { Timeout = TimeSpan.FromSeconds(60) };
            http.DefaultRequestHeaders.UserAgent.ParseAdd("visualmod-launcher/1.0");
            var bytes = await http.GetByteArrayAsync(ModUrl);
            await File.WriteAllBytesAsync(temp, bytes);
            File.Move(temp, target, overwrite: true);
        }
        catch (Exception ex)
        {
            if (File.Exists(temp)) File.Delete(temp);
            // Если скачать не вышло, но старая версия уже лежит в mods — продолжаем с ней
            if (!File.Exists(target))
                throw new InvalidOperationException($"Не удалось скачать мод с {ModUrl}: {ex.Message}");
        }
    }

    private static async Task EnsureFabricApiAsync(string modsDir)
    {
        if (Directory.GetFiles(modsDir, "fabric-api*.jar").Length > 0) return;

        using var http = new HttpClient();
        http.DefaultRequestHeaders.UserAgent.ParseAdd("visualmod-launcher/1.0");

        var url = "https://api.modrinth.com/v2/project/fabric-api/version" +
                  $"?game_versions={Uri.EscapeDataString($"[\"{McVersion}\"]")}" +
                  $"&loaders={Uri.EscapeDataString("[\"fabric\"]")}";

        using var doc = JsonDocument.Parse(await http.GetStringAsync(url));
        if (doc.RootElement.GetArrayLength() == 0)
            throw new InvalidOperationException($"Fabric API для {McVersion} не найден на Modrinth");

        var files = doc.RootElement[0].GetProperty("files");
        var chosen = files[0];
        foreach (var f in files.EnumerateArray())
        {
            if (f.TryGetProperty("primary", out var p) && p.GetBoolean()) { chosen = f; break; }
        }

        var fileName = chosen.GetProperty("filename").GetString()!;
        var bytes = await http.GetByteArrayAsync(chosen.GetProperty("url").GetString()!);
        await File.WriteAllBytesAsync(Path.Combine(modsDir, fileName), bytes);
    }
}
