using System.Diagnostics;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Runtime.InteropServices;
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

/// <summary>
/// Лаунчер "Aurora": безрамочное окно, анимированный фон, стеклянные карточки,
/// светящаяся кнопка запуска. Логика запуска (Fabric + мод + Fabric API) осталась прежней.
/// Весь интерфейс рисуется вручную на одной поверхности, только поле ника — настоящий TextBox.
/// </summary>
internal sealed class MainForm : Form
{
    // ───────────────────────── параметры запуска (как в оригинале) ─────────────────────────
    private const string McVersion = "26.3";
    private const string ModFileName = "visualmod.jar";
    // Ссылка на jar мода (в сборке OWNER/REPO заменяется на ваш репозиторий автоматически).
    private const string ModUrl = "https://github.com/OWNER/REPO/releases/latest/download/visualmod.jar";

    private static readonly string GameDir = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".visualmod");
    private static readonly string SettingsPath = Path.Combine(GameDir, "launcher.json");

    private static readonly int[] RamOptions = { 2048, 4096, 6144, 8192 };
    private int ramMb = 4096;

    // ───────────────────────── перетаскивание окна ─────────────────────────
    [DllImport("user32.dll")] private static extern bool ReleaseCapture();
    [DllImport("user32.dll")] private static extern IntPtr SendMessage(IntPtr hWnd, int msg, int wParam, int lParam);
    private const int WM_NCLBUTTONDOWN = 0xA1, HTCAPTION = 2;

    // ───────────────────────── размеры ─────────────────────────
    private const int W = 940, H = 580, SidebarW = 224;
    private const float CX = SidebarW + 36;        // левый край контента
    private const float CW = W - SidebarW - 72;    // ширина контента

    // ───────────────────────── темы ─────────────────────────
    private sealed record Theme(string Name, Color A, Color B);

    private static readonly Theme[] Themes =
    {
        new("Фиолет", Color.FromArgb(139, 92, 246), Color.FromArgb(236, 72, 153)),
        new("Океан",  Color.FromArgb(34, 211, 238), Color.FromArgb(99, 102, 241)),
        new("Закат",  Color.FromArgb(251, 146, 60), Color.FromArgb(244, 63, 94)),
        new("Мята",   Color.FromArgb(52, 211, 153), Color.FromArgb(34, 211, 238)),
    };

    private static readonly Color Muted = Color.FromArgb(150, 160, 185);
    private static readonly Color FieldBg = Color.FromArgb(24, 24, 38);
    private static readonly Color ErrorRed = Color.FromArgb(248, 113, 113);

    // Возможности мода (только описание, мод управляется из игры по Right Shift)
    private static readonly (string Name, string Desc)[] ModFeatures =
    {
        ("Full Bright",        "Яркость без ламп и факелов"),
        ("Hitbox Customizer",  "Рамка вокруг существ поблизости"),
        ("Zoom",               "Приближение с настройкой FOV"),
        ("Performance Boost",  "Пресет настроек для FPS"),
        ("Render Tweaks",      "Без огня, тошноты и тряски"),
        ("Keystrokes",         "WASD, мышь и CPS на экране"),
        ("World Tweaks",       "Своё время и погода"),
        ("HUD",                "FPS, координаты, компас, броня"),
    };

    private sealed class Particle
    {
        public float X, Y, Vx, Vy, R;
        public int A;
    }

    // ───────────────────────── состояние ─────────────────────────
    private readonly List<(RectangleF R, string Id)> hits = new();
    private readonly Dictionary<string, float> anim = new();
    private readonly List<Particle> particles = new();
    private readonly Random rnd = new();
    private readonly System.Windows.Forms.Timer timer = new() { Interval = 16 };

    private string? hover;
    private int page, themeIndex, tick;
    private Color curA, curB;
    private bool busy, closeAfter = true, statusIsError;
    private string status = "";

    private readonly TextBox nameBox = new()
    {
        BorderStyle = BorderStyle.None,
        MaxLength = 16,
        Text = "Player",
        BackColor = FieldBg,
        ForeColor = Color.White,
        Font = new Font("Segoe UI Semibold", 12.5f),
    };

    // ───────────────────────── шрифты ─────────────────────────
    private readonly Font fTitle = new("Segoe UI", 44f, FontStyle.Bold);
    private readonly Font fH1 = new("Segoe UI", 24f, FontStyle.Bold);
    private readonly Font fBody = new("Segoe UI", 10.5f);
    private readonly Font fBodyB = new("Segoe UI Semibold", 11f);
    private readonly Font fSmall = new("Segoe UI", 9f);
    private readonly Font fTiny = new("Segoe UI Semibold", 8f);
    private readonly Font fStat = new("Segoe UI Semibold", 17f);
    private readonly Font fBtn = new("Segoe UI", 15f, FontStyle.Bold);
    private readonly Font fLogo = new("Segoe UI", 20f, FontStyle.Bold);
    private readonly Font fBrand = new("Segoe UI Semibold", 12f);
    private readonly Font fIcon = new("Segoe MDL2 Assets", 14f);

    public MainForm()
    {
        Text = $"ThunderVisual Launcher — {McVersion}";
        AutoScaleMode = AutoScaleMode.None;
        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.CenterScreen;
        ClientSize = new Size(W, H);
        BackColor = Color.FromArgb(11, 11, 20);
        DoubleBuffered = true;
        SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.UserPaint | ControlStyles.OptimizedDoubleBuffer, true);

        using (var p = Round(new RectangleF(0, 0, W, H), 18))
            Region = new Region(p);

        // поле ника: настоящий TextBox поверх нарисованной карточки
        nameBox.SetBounds((int)CX + 18, 226 + 24, (int)CW - 36, 24);
        nameBox.KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Enter)
            {
                e.SuppressKeyPress = true;
                _ = PlayAsync();
            }
        };
        Controls.Add(nameBox);

        LoadSettings();
        curA = Themes[themeIndex].A;
        curB = Themes[themeIndex].B;

        for (int i = 0; i < 48; i++) particles.Add(NewParticle(true));

        timer.Tick += (_, _) => Step();
        timer.Start();
    }

    protected override void OnFormClosed(FormClosedEventArgs e)
    {
        timer.Stop();
        timer.Dispose();
        base.OnFormClosed(e);
    }

    // ───────────────────────── настройки лаунчера ─────────────────────────
    private void LoadSettings()
    {
        try
        {
            if (!File.Exists(SettingsPath)) return;
            using var doc = JsonDocument.Parse(File.ReadAllText(SettingsPath));
            var root = doc.RootElement;
            if (root.TryGetProperty("name", out var n))
                nameBox.Text = n.GetString() ?? "Player";
            if (root.TryGetProperty("theme", out var t) && t.TryGetInt32(out var ti))
                themeIndex = Math.Clamp(ti, 0, Themes.Length - 1);
            if (root.TryGetProperty("ram", out var r) && r.TryGetInt32(out var ri) && RamOptions.Contains(ri))
                ramMb = ri;
            if (root.TryGetProperty("closeAfter", out var c) &&
                (c.ValueKind == JsonValueKind.True || c.ValueKind == JsonValueKind.False))
                closeAfter = c.GetBoolean();
        }
        catch { /* игнорируем битые настройки */ }
    }

    private void SaveSettings()
    {
        try
        {
            Directory.CreateDirectory(GameDir);
            File.WriteAllText(SettingsPath, JsonSerializer.Serialize(new
            {
                name = nameBox.Text.Trim(),
                theme = themeIndex,
                ram = ramMb,
                closeAfter,
            }));
        }
        catch { /* не критично */ }
    }

    // ───────────────────────── запуск игры (логика оригинала) ─────────────────────────
    private void SetStatus(string text, bool error = false)
    {
        status = text;
        statusIsError = error;
    }

    private async Task PlayAsync()
    {
        if (busy) return;

        var name = nameBox.Text.Trim();
        if (name.Length < 3 || name.Length > 16 || !name.All(c => char.IsAsciiLetterOrDigit(c) || c == '_'))
        {
            SetStatus("Ник: 3–16 символов, латиница, цифры или _", true);
            nameBox.Focus();
            return;
        }

        busy = true;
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

            var option = new MLaunchOption
            {
                Session = MSession.CreateOfflineSession(name),
                MaximumRamMb = ramMb,
            };

            SetStatus("Установка игры и запуск (первый раз долго)...");
            var process = await launcher.InstallAndBuildProcessAsync(versionName, option);
            process.StartInfo.WorkingDirectory = GameDir;
            process.StartInfo.CreateNoWindow = true;
            process.StartInfo.UseShellExecute = false;
            process.Start();

            SetStatus("Игра запущена");
            await Task.Delay(3000);
            if (closeAfter) Close();
        }
        catch (Exception ex)
        {
            SetStatus("Ошибка запуска. Подробности в окне.", true);
            MessageBox.Show(ex.ToString(), "Ошибка");
        }
        finally
        {
            busy = false;
        }
    }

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
            // Если скачать не вышло, но старая версия уже лежит в mods, продолжаем с ней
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

    // ───────────────────────── анимация ─────────────────────────
    private Particle NewParticle(bool anywhere) => new()
    {
        X = rnd.Next(W),
        Y = anywhere ? rnd.Next(H) : H + 10,
        Vx = (float)(rnd.NextDouble() - 0.5) * 0.4f,
        Vy = -(0.15f + (float)rnd.NextDouble() * 0.4f),
        R = 1f + (float)rnd.NextDouble() * 1.8f,
        A = 40 + rnd.Next(110),
    };

    private void Step()
    {
        tick++;

        curA = Mix(curA, Themes[themeIndex].A, 0.1f);
        curB = Mix(curB, Themes[themeIndex].B, 0.1f);

        foreach (var p in particles)
        {
            p.X += p.Vx;
            p.Y += p.Vy;
            if (p.Y < -10 || p.X < -10 || p.X > W + 10)
            {
                p.X = rnd.Next(W);
                p.Y = H + 10;
            }
        }

        bool showName = page == 0;
        if (nameBox.Visible != showName) nameBox.Visible = showName;
        if (nameBox.ReadOnly != busy) nameBox.ReadOnly = busy;

        Invalidate();
    }

    private void HandleClick(string id)
    {
        switch (id)
        {
            case "close": Close(); break;
            case "min": WindowState = FormWindowState.Minimized; break;
            case "launch": _ = PlayAsync(); break;
            case "name": nameBox.Focus(); break;
            case "set:close": closeAfter = !closeAfter; SaveSettings(); break;
            default:
                if (id.StartsWith("nav")) page = int.Parse(id[3..]);
                else if (id.StartsWith("theme:")) { themeIndex = int.Parse(id[6..]); SaveSettings(); }
                else if (id.StartsWith("ram:")) { ramMb = RamOptions[int.Parse(id[4..])]; SaveSettings(); }
                break;
        }
    }

    // ───────────────────────── мышь ─────────────────────────
    protected override void OnMouseMove(MouseEventArgs e)
    {
        base.OnMouseMove(e);
        string? h = null;
        for (int i = hits.Count - 1; i >= 0; i--)
        {
            if (hits[i].R.Contains(e.Location)) { h = hits[i].Id; break; }
        }
        hover = h;
        Cursor = h != null ? Cursors.Hand : Cursors.Default;
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        base.OnMouseLeave(e);
        hover = null;
    }

    protected override void OnMouseDown(MouseEventArgs e)
    {
        base.OnMouseDown(e);
        if (e.Button == MouseButtons.Left && hover == null && e.Y < 80)
        {
            ReleaseCapture();
            SendMessage(Handle, WM_NCLBUTTONDOWN, HTCAPTION, 0);
        }
    }

    protected override void OnMouseClick(MouseEventArgs e)
    {
        base.OnMouseClick(e);
        if (e.Button == MouseButtons.Left && hover != null) HandleClick(hover);
    }

    // ───────────────────────── рисование ─────────────────────────
    protected override void OnPaintBackground(PaintEventArgs e) { }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.TextRenderingHint = TextRenderingHint.AntiAliasGridFit;
        g.PixelOffsetMode = PixelOffsetMode.HighQuality;

        hits.Clear();

        DrawBackground(g);
        DrawSidebar(g);
        DrawWindowButtons(g);

        switch (page)
        {
            case 0: DrawHome(g); break;
            case 1: DrawMod(g); break;
            default: DrawSettings(g); break;
        }

        StrokeRound(g, new RectangleF(0.5f, 0.5f, W - 1, H - 1), 18, Alpha(Color.White, 28));
    }

    private void DrawBackground(Graphics g)
    {
        g.Clear(Color.FromArgb(11, 11, 20));
        float t = tick / 60f;

        Blob(g, W * 0.30f + (float)Math.Sin(t * 0.5) * 90, H * 0.15f + (float)Math.Cos(t * 0.4) * 50, 380, curA, 70);
        Blob(g, W * 0.88f + (float)Math.Cos(t * 0.35) * 70, H * 0.90f + (float)Math.Sin(t * 0.45) * 60, 420, curB, 60);

        for (int i = 0; i < particles.Count; i++)
        {
            var a = particles[i];
            for (int j = i + 1; j < particles.Count; j++)
            {
                var b = particles[j];
                float dx = a.X - b.X, dy = a.Y - b.Y;
                float d = (float)Math.Sqrt(dx * dx + dy * dy);
                if (d < 120)
                {
                    using var pen = new Pen(Alpha(Color.White, (int)((1 - d / 120f) * 34)), 1f);
                    g.DrawLine(pen, a.X, a.Y, b.X, b.Y);
                }
            }
        }
        foreach (var p in particles)
        {
            using var br = new SolidBrush(Alpha(Mix(Color.White, curA, 0.4f), p.A));
            g.FillEllipse(br, p.X - p.R, p.Y - p.R, p.R * 2, p.R * 2);
        }
    }

    private static void Blob(Graphics g, float cx, float cy, float r, Color c, int a)
    {
        using var path = new GraphicsPath();
        path.AddEllipse(cx - r, cy - r, r * 2, r * 2);
        using var pg = new PathGradientBrush(path)
        {
            CenterColor = Alpha(c, a),
            SurroundColors = new[] { Alpha(c, 0) },
        };
        g.FillPath(pg, path);
    }

    private void DrawSidebar(Graphics g)
    {
        using (var b = new SolidBrush(Color.FromArgb(150, 8, 8, 16)))
            g.FillRectangle(b, 0, 0, SidebarW, H);
        using (var p = new Pen(Alpha(Color.White, 22)))
            g.DrawLine(p, SidebarW, 0, SidebarW, H);

        var logo = new RectangleF(24, 28, 44, 44);
        Glow(g, logo, 12, curA, 1.3f);
        using (var br = new LinearGradientBrush(logo, curA, curB, 45f))
            FillRound(g, logo, 12, br);
        Txt(g, "V", fLogo, Color.White, logo, StringAlignment.Center);
        Txt(g, "THUNDERVISUAL", fBrand, Color.White, new RectangleF(78, 30, 140, 22));
        Txt(g, "LAUNCHER", fTiny, Muted, new RectangleF(78, 50, 140, 18));

        string[] names = { "Играть", "Мод", "Настройки" };
        string[] icons = { "\uE768", "\uE71D", "\uE713" };
        for (int i = 0; i < names.Length; i++)
        {
            var r = new RectangleF(16, 120 + i * 54, SidebarW - 32, 44);
            string id = "nav" + i;
            hits.Add((r, id));

            float s = Smooth("sel" + i, page == i ? 1 : 0);
            float hv = Smooth("hov:" + id, hover == id ? 1 : 0);

            if (s > 0.01f)
            {
                using (var br = new LinearGradientBrush(r, Alpha(curA, (int)(70 * s)), Alpha(curB, (int)(28 * s)), 0f))
                    FillRound(g, r, 12, br);
                StrokeRound(g, r, 12, Alpha(curA, (int)(100 * s)));
                FillRound(g, new RectangleF(r.X - 12, r.Y + 12, 4, 20), 2, Alpha(curA, (int)(255 * s)));
            }
            else if (hv > 0.01f)
            {
                FillRound(g, r, 12, Alpha(Color.White, (int)(12 * hv)));
            }

            var col = Mix(Muted, Color.White, Math.Max(s, hv));
            Txt(g, icons[i], fIcon, col, new RectangleF(r.X + 12, r.Y, 30, r.Height), StringAlignment.Center);
            Txt(g, names[i], fBodyB, col, new RectangleF(r.X + 52, r.Y, r.Width - 60, r.Height));
        }

        Txt(g, "Minecraft " + McVersion + " · Fabric", fSmall, Muted, new RectangleF(24, H - 46, 190, 20));
    }

    private void DrawWindowButtons(Graphics g)
    {
        WinBtn(g, "min", W - 100);
        WinBtn(g, "close", W - 56);
    }

    private void WinBtn(Graphics g, string id, float x)
    {
        var r = new RectangleF(x, 14, 36, 28);
        hits.Add((r, id));
        float hv = Smooth("hov:" + id, hover == id ? 1 : 0);
        bool close = id == "close";

        FillRound(g, r, 8, Alpha(close ? Color.FromArgb(239, 68, 68) : Color.White, (int)(hv * (close ? 200 : 30))));
        using var pen = new Pen(Mix(Muted, Color.White, hv), 1.6f);
        float cx = r.X + r.Width / 2, cy = r.Y + r.Height / 2;
        if (!close) g.DrawLine(pen, cx - 5, cy + 1, cx + 5, cy + 1);
        else
        {
            g.DrawLine(pen, cx - 5, cy - 5, cx + 5, cy + 5);
            g.DrawLine(pen, cx + 5, cy - 5, cx - 5, cy + 5);
        }
    }

    // ───────────────────────── страницы ─────────────────────────
    private void DrawHome(Graphics g)
    {
        float pulse = (float)(Math.Sin(tick * 0.07) + 1) / 2;

        // чип статуса
        var chip = new RectangleF(CX, 66, 190, 28);
        FillRound(g, chip, 14, Alpha(Color.White, 12));
        StrokeRound(g, chip, 14, Alpha(Color.White, 28));
        var dot = busy ? Color.FromArgb(251, 191, 36) : Color.FromArgb(52, 211, 153);
        using (var halo = new SolidBrush(Alpha(dot, (int)(40 + 50 * pulse))))
            g.FillEllipse(halo, CX + 10, 73, 14, 14);
        using (var core = new SolidBrush(dot))
            g.FillEllipse(core, CX + 13, 76, 8, 8);
        Txt(g, busy ? "ИДЁТ ЗАПУСК" : "ГОТОВ К ЗАПУСКУ", fTiny, Color.White, new RectangleF(CX + 32, 66, 150, 28));

        // заголовок
        GradTxt(g, "ThunderVisual", fTitle, new RectangleF(CX, 104, CW, 76));
        Txt(g, "Шейдеры, свечение и плавные анимации — всё в один клик.",
            fBody, Muted, new RectangleF(CX, 184, CW, 28));

        // поле ника (сам TextBox лежит поверх этой карточки)
        var field = new RectangleF(CX, 226, CW, 52);
        hits.Add((field, "name"));
        float focus = Smooth("focus", nameBox.Focused ? 1 : 0);
        if (focus > 0.01f) Glow(g, field, 14, curA, focus * 0.8f);
        FillRound(g, field, 14, FieldBg);
        StrokeRound(g, field, 14, Mix(Alpha(Color.White, 34), curA, focus), 1f + focus);
        Txt(g, "НИК В ИГРЕ", fTiny, Muted, new RectangleF(field.X + 18, field.Y + 6, 200, 16));

        // карточки
        var stats = new[]
        {
            ("MINECRAFT", McVersion),
            ("ЗАГРУЗЧИК", "Fabric"),
            ("ПАМЯТЬ", $"{ramMb / 1024} ГБ"),
        };
        float cw = (CW - 32) / 3;
        for (int i = 0; i < stats.Length; i++)
        {
            var r = new RectangleF(CX + i * (cw + 16), 292, cw, 64);
            Card(g, r, 16, 0);
            Txt(g, stats[i].Item1, fTiny, Muted, new RectangleF(r.X + 18, r.Y + 10, r.Width - 36, 16));
            Txt(g, stats[i].Item2, fStat, Color.White, new RectangleF(r.X + 18, r.Y + 26, r.Width - 36, 30));
        }

        // кнопка запуска
        var btn = new RectangleF(CX, 374, CW, 66);
        hits.Add((btn, "launch"));
        float hv = Smooth("hov:launch", hover == "launch" && !busy ? 1 : 0);

        Glow(g, btn, 20, curA, busy ? 1.4f : 2.2f + pulse * 1.6f + hv * 1.5f);

        using (var clip = Round(btn, 20))
        {
            if (!busy)
            {
                using (var br = new LinearGradientBrush(btn, Mix(curA, Color.White, hv * 0.15f), curB, 0f))
                    FillRound(g, btn, 20, br);

                g.SetClip(clip, CombineMode.Replace);
                float sx = btn.X - 200 + (tick * 5 % (btn.Width + 400));
                using (var shine = new SolidBrush(Alpha(Color.White, 28)))
                    g.FillPolygon(shine, new[]
                    {
                        new PointF(sx, btn.Bottom), new PointF(sx + 60, btn.Bottom),
                        new PointF(sx + 120, btn.Y), new PointF(sx + 60, btn.Y),
                    });
                g.ResetClip();
            }
            else
            {
                // идёт загрузка: бегущая световая полоса
                FillRound(g, btn, 20, Alpha(Color.White, 14));
                g.SetClip(clip, CombineMode.Replace);
                float bw = 260;
                float bx = btn.X - bw + (tick * 6 % (btn.Width + bw));
                var left = new RectangleF(bx, btn.Y, bw / 2, btn.Height);
                var right = new RectangleF(bx + bw / 2, btn.Y, bw / 2, btn.Height);
                using (var b1 = new LinearGradientBrush(left, Alpha(curA, 0), Alpha(curA, 200), 0f))
                    g.FillRectangle(b1, left);
                using (var b2 = new LinearGradientBrush(right, Alpha(curB, 200), Alpha(curB, 0), 0f))
                    g.FillRectangle(b2, right);
                g.ResetClip();
            }
        }

        if (!busy)
        {
            const string label = "ИГРАТЬ";
            float tw = g.MeasureString(label, fBtn).Width;
            float startX = btn.X + (btn.Width - (tw + 34)) / 2;
            float cy = btn.Y + btn.Height / 2;
            using (var tri = new SolidBrush(Color.White))
                g.FillPolygon(tri, new[] { new PointF(startX, cy - 9), new PointF(startX + 16, cy), new PointF(startX, cy + 9) });
            Txt(g, label, fBtn, Color.White, new RectangleF(startX + 28, btn.Y, tw + 10, btn.Height));
        }
        else
        {
            Txt(g, "ЗАПУСК…", fBtn, Color.White, btn, StringAlignment.Center);
        }

        string hint = status.Length > 0 ? status : "Мод и Fabric API скачаются сами. Первый запуск может занять несколько минут.";
        Txt(g, hint, fBody, statusIsError ? ErrorRed : Muted, new RectangleF(CX, 452, CW, 28));
    }

    private void DrawMod(Graphics g)
    {
        Header(g, "Возможности мода", "В игре меню открывается на Right Shift: ЛКМ включает функцию, ПКМ открывает её настройки.");

        float cardW = (CW - 16) / 2;
        for (int i = 0; i < ModFeatures.Length; i++)
        {
            int col = i % 2, row = i / 2;
            var r = new RectangleF(CX + col * (cardW + 16), 150 + row * 82, cardW, 70);
            string id = "feat:" + i;
            hits.Add((r, id));

            float hv = Smooth("hov:" + id, hover == id ? 1 : 0);
            Card(g, r, 16, hv);

            var ico = new RectangleF(r.X + 16, r.Y + 15, 40, 40);
            using (var br = new LinearGradientBrush(ico, curA, curB, 45f))
                FillRound(g, ico, 12, br);
            Txt(g, ModFeatures[i].Name[..1], fBodyB, Color.White, ico, StringAlignment.Center);

            Txt(g, ModFeatures[i].Name, fBodyB, Color.White, new RectangleF(r.X + 70, r.Y + 14, r.Width - 84, 24));
            Txt(g, ModFeatures[i].Desc, fSmall, Muted, new RectangleF(r.X + 70, r.Y + 38, r.Width - 84, 20));
        }
    }

    private void DrawSettings(Graphics g)
    {
        Header(g, "Настройки", "Цвета и память игры сохраняются автоматически.");

        Txt(g, "ЦВЕТОВАЯ ТЕМА", fTiny, Muted, new RectangleF(CX, 146, 200, 18));
        float sw = (CW - 48) / 4;
        for (int i = 0; i < Themes.Length; i++)
        {
            var r = new RectangleF(CX + i * (sw + 16), 172, sw, 92);
            string id = "theme:" + i;
            hits.Add((r, id));

            float hv = Smooth("hov:" + id, hover == id ? 1 : 0);
            float sel = Smooth("tsel" + i, themeIndex == i ? 1 : 0);

            if (sel > 0.01f) Glow(g, r, 16, Themes[i].A, sel * 1.2f);
            Card(g, r, 16, hv);
            if (sel > 0.01f) StrokeRound(g, r, 16, Alpha(Themes[i].A, (int)(200 * sel)), 2f);

            var bar = new RectangleF(r.X + 14, r.Y + 14, r.Width - 28, 30);
            using (var br = new LinearGradientBrush(bar, Themes[i].A, Themes[i].B, 0f))
                FillRound(g, bar, 10, br);
            Txt(g, Themes[i].Name, fBodyB, Color.White, new RectangleF(r.X + 14, r.Y + 52, r.Width - 28, 28));
        }

        Txt(g, "ПАМЯТЬ ИГРЫ", fTiny, Muted, new RectangleF(CX, 284, 200, 18));
        for (int i = 0; i < RamOptions.Length; i++)
        {
            var r = new RectangleF(CX + i * (sw + 16), 308, sw, 52);
            string id = "ram:" + i;
            hits.Add((r, id));

            float hv = Smooth("hov:" + id, hover == id ? 1 : 0);
            float sel = Smooth("rsel" + i, ramMb == RamOptions[i] ? 1 : 0);

            Card(g, r, 14, hv);
            if (sel > 0.01f)
            {
                using (var br = new LinearGradientBrush(r, Alpha(curA, (int)(70 * sel)), Alpha(curB, (int)(35 * sel)), 0f))
                    FillRound(g, r, 14, br);
                StrokeRound(g, r, 14, Alpha(curA, (int)(200 * sel)), 1.5f);
            }
            Txt(g, $"{RamOptions[i] / 1024} ГБ", fBodyB, Color.White, r, StringAlignment.Center);
        }

        Txt(g, "ПОВЕДЕНИЕ", fTiny, Muted, new RectangleF(CX, 380, 200, 18));
        Row(g, "set:close", 404, "Закрывать лаунчер после запуска", "Окно исчезнет через пару секунд после старта игры", closeAfter);
    }

    private void Row(Graphics g, string id, float y, string title, string desc, bool on)
    {
        var r = new RectangleF(CX, y, CW, 64);
        hits.Add((r, id));
        float hv = Smooth("hov:" + id, hover == id ? 1 : 0);
        Card(g, r, 16, hv);
        Txt(g, title, fBodyB, Color.White, new RectangleF(r.X + 20, r.Y + 10, r.Width - 120, 24));
        Txt(g, desc, fSmall, Muted, new RectangleF(r.X + 20, r.Y + 34, r.Width - 120, 20));
        Toggle(g, new RectangleF(r.Right - 66, r.Y + 20, 46, 24), id, on);
    }

    private void Header(Graphics g, string title, string sub)
    {
        Txt(g, title, fH1, Color.White, new RectangleF(CX, 60, CW, 44));
        Txt(g, sub, fBody, Muted, new RectangleF(CX, 104, CW, 24));
    }

    // ───────────────────────── виджеты ─────────────────────────
    private void Card(Graphics g, RectangleF r, float rad, float hv)
    {
        FillRound(g, r, rad, Alpha(Color.White, (int)(10 + 10 * hv)));
        StrokeRound(g, r, rad, Alpha(Color.White, (int)(22 + 22 * hv)));
    }

    private float Toggle(Graphics g, RectangleF r, string key, bool on)
    {
        float v = Smooth("tg:" + key, on ? 1 : 0, 0.22f);
        if (v > 0.01f) Glow(g, r, 12, curA, v * 0.9f);
        FillRound(g, r, 12, Mix(Color.FromArgb(70, 255, 255, 255), curA, v));
        float kx = r.X + 3 + v * (r.Width - 6 - 18);
        using var br = new SolidBrush(Color.White);
        g.FillEllipse(br, kx, r.Y + 3, 18, 18);
        return v;
    }

    private static void Glow(Graphics g, RectangleF r, float rad, Color c, float strength)
    {
        for (int i = 6; i >= 1; i--)
        {
            var rr = RectangleF.Inflate(r, i * 3, i * 3);
            FillRound(g, rr, rad + i * 3, Alpha(c, (int)(strength * 7)));
        }
    }

    // ───────────────────────── помощники ─────────────────────────
    private float Smooth(string key, float target, float speed = 0.16f)
    {
        anim.TryGetValue(key, out var v);
        v += (target - v) * speed;
        if (Math.Abs(target - v) < 0.002f) v = target;
        anim[key] = v;
        return v;
    }

    private static Color Alpha(Color c, int a) => Color.FromArgb(Math.Clamp(a, 0, 255), c);

    private static Color Mix(Color a, Color b, float t) => Color.FromArgb(
        Math.Clamp((int)Math.Round(a.A + (b.A - a.A) * t), 0, 255),
        Math.Clamp((int)Math.Round(a.R + (b.R - a.R) * t), 0, 255),
        Math.Clamp((int)Math.Round(a.G + (b.G - a.G) * t), 0, 255),
        Math.Clamp((int)Math.Round(a.B + (b.B - a.B) * t), 0, 255));

    private static GraphicsPath Round(RectangleF r, float rad)
    {
        rad = Math.Max(0.01f, Math.Min(rad, Math.Min(r.Width, r.Height) / 2));
        float d = rad * 2;
        var p = new GraphicsPath();
        p.AddArc(r.X, r.Y, d, d, 180, 90);
        p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
        p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
        p.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
        p.CloseFigure();
        return p;
    }

    private static void FillRound(Graphics g, RectangleF r, float rad, Brush b)
    {
        using var p = Round(r, rad);
        g.FillPath(b, p);
    }

    private static void FillRound(Graphics g, RectangleF r, float rad, Color c)
    {
        using var b = new SolidBrush(c);
        FillRound(g, r, rad, b);
    }

    private static void StrokeRound(Graphics g, RectangleF r, float rad, Color c, float w = 1f)
    {
        using var p = Round(r, rad);
        using var pen = new Pen(c, w);
        g.DrawPath(pen, p);
    }

    private static void Txt(Graphics g, string s, Font f, Color c, RectangleF r,
        StringAlignment h = StringAlignment.Near, StringAlignment v = StringAlignment.Center, bool wrap = false)
    {
        using var br = new SolidBrush(c);
        using var sf = new StringFormat(wrap ? (StringFormatFlags)0 : StringFormatFlags.NoWrap)
        {
            Alignment = h,
            LineAlignment = v,
            Trimming = StringTrimming.EllipsisCharacter,
        };
        g.DrawString(s, f, br, r, sf);
    }

    private void GradTxt(Graphics g, string s, Font f, RectangleF r)
    {
        var size = g.MeasureString(s, f);
        var gr = new RectangleF(r.X, r.Y, Math.Max(1, size.Width), r.Height);
        using var br = new LinearGradientBrush(gr, curA, curB, 0f);
        using var sf = new StringFormat(StringFormatFlags.NoWrap) { LineAlignment = StringAlignment.Center };
        g.DrawString(s, f, br, r, sf);
    }
}
// END OF FILE
