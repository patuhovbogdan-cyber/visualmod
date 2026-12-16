using System.Diagnostics;
using System.Drawing.Drawing2D;
using System.Drawing.Text;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text.Json;
using CmlLib.Core;
using CmlLib.Core.Auth;
using CmlLib.Core.ModLoaders.FabricMC;
using CmlLib.Core.ProcessBuilder;

namespace VisualModLauncher;

internal static class Program
{
    [STAThread]
    private static void Main()
    {
        Application.SetHighDpiMode(HighDpiMode.DpiUnaware);
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        Application.Run(new MainForm());
    }
}

// ---------------------------------------------------------------- тема

internal static class T
{
    public static readonly Color Bg1 = Color.FromArgb(0x16, 0x14, 0x1E);
    public static readonly Color Bg2 = Color.FromArgb(0x0E, 0x0D, 0x13);
    public static readonly Color Card = Color.FromArgb(0x1A, 0x19, 0x22);
    public static readonly Color CardBorder = Color.FromArgb(0x2A, 0x28, 0x36);
    public static readonly Color InputBg = Color.FromArgb(0x23, 0x21, 0x2C);
    public static readonly Color Ghost = Color.FromArgb(0x2D, 0x2B, 0x38);
    public static readonly Color A = Color.FromArgb(0xA8, 0x55, 0xF7);
    public static readonly Color B = Color.FromArgb(0x22, 0xD3, 0xEE);
    public static readonly Color Text = Color.White;
    public static readonly Color Dark = Color.FromArgb(0x12, 0x12, 0x18);
    public static readonly Color Muted = Color.FromArgb(0x9C, 0xA3, 0xAF);
    public static readonly Color Green = Color.FromArgb(0x4A, 0xDE, 0x80);
    public static readonly Color Red = Color.FromArgb(0xF8, 0x71, 0x71);

    public static readonly Font Title = new("Segoe UI", 15f, FontStyle.Bold);
    public static readonly Font H2 = new("Segoe UI", 12f, FontStyle.Bold);
    public static readonly Font Body = new("Segoe UI", 10f);
    public static readonly Font Small = new("Segoe UI", 9f);
    public static readonly Font Label = new("Segoe UI", 8f, FontStyle.Bold);
    public static readonly Font Big = new("Segoe UI", 13f, FontStyle.Bold);
    public static readonly Font FInput = new("Segoe UI", 11f);
}

internal static class Gfx
{
    public static GraphicsPath Round(RectangleF r, float rad)
    {
        var p = new GraphicsPath();
        float d = rad * 2f;
        if (rad <= 0.5f || r.Width < d || r.Height < d)
        {
            p.AddRectangle(r);
            return p;
        }
        p.AddArc(r.X, r.Y, d, d, 180, 90);
        p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
        p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
        p.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
        p.CloseFigure();
        return p;
    }

    public static void FillRound(Graphics g, Brush b, RectangleF r, float rad)
    {
        using var p = Round(r, rad);
        g.FillPath(b, p);
    }

    public static void StrokeRound(Graphics g, Color c, RectangleF r, float rad, float w = 1f)
    {
        using var p = Round(r, rad);
        using var pen = new Pen(c, w);
        g.DrawPath(pen, p);
    }

    public static Color Lerp(Color a, Color b, float t)
    {
        t = Math.Clamp(t, 0f, 1f);
        return Color.FromArgb(
            (int)(a.A + (b.A - a.A) * t),
            (int)(a.R + (b.R - a.R) * t),
            (int)(a.G + (b.G - a.G) * t),
            (int)(a.B + (b.B - a.B) * t));
    }

    public static void Smooth(Graphics g)
    {
        g.SmoothingMode = SmoothingMode.AntiAlias;
        g.PixelOffsetMode = PixelOffsetMode.HighQuality;
        g.TextRenderingHint = TextRenderingHint.ClearTypeGridFit;
    }

    public static void Text(Graphics g, string s, Font f, Color c, Rectangle r, TextFormatFlags fl)
    {
        TextRenderer.DrawText(g, s, f, r, c, fl | TextFormatFlags.NoPadding | TextFormatFlags.NoPrefix);
    }

    public static void TextAt(Graphics g, string s, Font f, Color c, int x, int y)
    {
        TextRenderer.DrawText(g, s, f, new Point(x, y), c, TextFormatFlags.NoPadding | TextFormatFlags.NoPrefix);
    }

    public static int Measure(string s, Font f)
    {
        return TextRenderer.MeasureText(s, f, Size.Empty, TextFormatFlags.NoPadding | TextFormatFlags.NoPrefix).Width;
    }

    public static void Glow(Graphics g, float cx, float cy, float radius, Color c, int alpha)
    {
        using var path = new GraphicsPath();
        path.AddEllipse(cx - radius, cy - radius, radius * 2, radius * 2);
        using var pb = new PathGradientBrush(path)
        {
            CenterColor = Color.FromArgb(alpha, c),
            SurroundColors = new[] { Color.FromArgb(0, c) }
        };
        g.FillPath(pb, path);
    }
}

// ---------------------------------------------------------------- свои элементы управления

internal sealed class GlowButton : Control
{
    public bool Primary { get; set; }
    private float _hover;
    private bool _over;
    private bool _down;
    private readonly System.Windows.Forms.Timer _t = new() { Interval = 15 };

    public GlowButton()
    {
        SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer
                 | ControlStyles.UserPaint | ControlStyles.ResizeRedraw, true);
        Cursor = Cursors.Hand;
        BackColor = T.Card;
        _t.Tick += (_, _) =>
        {
            float target = _over && Enabled ? 1f : 0f;
            _hover += (target - _hover) * 0.25f;
            if (Math.Abs(target - _hover) < 0.01f)
            {
                _hover = target;
                _t.Stop();
            }
            Invalidate();
        };
    }

    protected override void OnMouseEnter(EventArgs e) { _over = true; _t.Start(); base.OnMouseEnter(e); }
    protected override void OnMouseLeave(EventArgs e) { _over = false; _down = false; _t.Start(); base.OnMouseLeave(e); }
    protected override void OnMouseDown(MouseEventArgs e) { _down = true; Invalidate(); base.OnMouseDown(e); }
    protected override void OnMouseUp(MouseEventArgs e) { _down = false; Invalidate(); base.OnMouseUp(e); }
    protected override void OnEnabledChanged(EventArgs e) { Invalidate(); base.OnEnabledChanged(e); }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        Gfx.Smooth(g);
        g.Clear(BackColor);
        if (Width < 12 || Height < 12) return;

        if (Primary)
        {
            var r = new RectangleF(6, 6, Width - 12, Height - 12);
            if (Enabled)
            {
                for (int i = 3; i >= 1; i--)
                {
                    var gr = r;
                    gr.Inflate(i * 2f, i * 2f);
                    using var gb = new SolidBrush(Color.FromArgb((int)(8 + 14 * _hover), T.A));
                    Gfx.FillRound(g, gb, gr, 14 + i * 2);
                }
                var cA = Gfx.Lerp(T.A, Color.White, 0.10f * _hover);
                var cB = Gfx.Lerp(T.B, Color.White, 0.10f * _hover);
                using var br = new LinearGradientBrush(r, cA, cB, 0f);
                var rr = r;
                if (_down) rr.Inflate(-1.5f, -1.5f);
                Gfx.FillRound(g, br, rr, 14);
            }
            else
            {
                using var br = new SolidBrush(T.Ghost);
                Gfx.FillRound(g, br, r, 14);
            }
            var tc = Enabled ? T.Dark : T.Muted;
            Gfx.Text(g, Text, T.Big, tc, Rectangle.Round(r), TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
        }
        else
        {
            var r = new RectangleF(1, 1, Width - 3, Height - 3);
            var fill = Gfx.Lerp(T.Ghost, Color.FromArgb(0x3A, 0x37, 0x4A), _hover);
            using (var br = new SolidBrush(fill)) Gfx.FillRound(g, br, r, 8);
            Gfx.StrokeRound(g, Gfx.Lerp(T.CardBorder, T.A, _hover * 0.8f), r, 8);
            var tc = Enabled ? T.Text : T.Muted;
            Gfx.Text(g, Text, T.Small, tc, Rectangle.Round(r), TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
        }
    }

    protected override void Dispose(bool disposing)
    {
        if (disposing) _t.Dispose();
        base.Dispose(disposing);
    }
}

internal sealed class FancyProgress : Control
{
    public double Value { get; set; }
    public double DisplayValue { get; private set; }
    public bool Indeterminate { get; set; }
    public string Status { get; set; } = "";
    public string Right { get; set; } = "";
    public Color StatusColor { get; set; } = T.Muted;

    public FancyProgress()
    {
        SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer
                 | ControlStyles.UserPaint | ControlStyles.ResizeRedraw, true);
        BackColor = T.Card;
    }

    public void Step()
    {
        DisplayValue += (Value - DisplayValue) * 0.2;
        Invalidate();
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        Gfx.Smooth(g);
        g.Clear(BackColor);
        if (Width < 80) return;

        var fl = TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis;
        Gfx.Text(g, Status, T.Small, StatusColor, new Rectangle(0, 0, Width - 60, 20), fl);
        Gfx.Text(g, Right, T.Small, T.Muted, new Rectangle(Width - 60, 0, 60, 20),
            TextFormatFlags.Right | TextFormatFlags.VerticalCenter);

        var bar = new RectangleF(0, 28, Width, 10);
        using (var tb = new SolidBrush(T.InputBg)) Gfx.FillRound(g, tb, bar, 5);

        using var clip = Gfx.Round(bar, 5);
        g.SetClip(clip);
        if (Indeterminate)
        {
            float segW = Width * 0.35f;
            float pos = (Environment.TickCount % 1500) / 1500f * (Width + segW) - segW;
            var seg = new RectangleF(pos, bar.Y, segW, bar.Height);
            using var br = new LinearGradientBrush(seg, T.A, T.B, 0f);
            g.FillRectangle(br, seg);
        }
        else
        {
            float w = (float)(Math.Clamp(DisplayValue, 0.0, 1.0) * Width);
            if (w >= 2f)
            {
                var fill = new RectangleF(0, bar.Y, w, bar.Height);
                using var br = new LinearGradientBrush(new RectangleF(0, bar.Y, Math.Max(w, 2f), bar.Height), T.A, T.B, 0f);
                g.FillRectangle(br, fill);
                // блик
                float shine = (Environment.TickCount % 2000) / 2000f * (w + 60) - 60;
                using var sb = new SolidBrush(Color.FromArgb(40, Color.White));
                g.FillRectangle(sb, shine, bar.Y, 40, bar.Height);
            }
        }
        g.ResetClip();
    }
}

internal sealed class RamSlider : Control
{
    public int Min { get; set; } = 2;
    public int Max { get; set; } = 12;
    private int _v = 4;
    private bool _drag;
    public event Action? ValueChanged;

    public int Value
    {
        get => _v;
        set
        {
            int n = Math.Clamp(value, Min, Max);
            if (n == _v) return;
            _v = n;
            Invalidate();
            ValueChanged?.Invoke();
        }
    }

    public RamSlider()
    {
        SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer
                 | ControlStyles.UserPaint | ControlStyles.ResizeRedraw, true);
        Cursor = Cursors.Hand;
        BackColor = T.Card;
    }

    private void SetFromX(int x)
    {
        float f = (x - 12f) / Math.Max(1f, Width - 24f);
        Value = Min + (int)Math.Round(Math.Clamp(f, 0f, 1f) * (Max - Min));
    }

    protected override void OnMouseDown(MouseEventArgs e) { _drag = true; SetFromX(e.X); base.OnMouseDown(e); }
    protected override void OnMouseMove(MouseEventArgs e) { if (_drag) SetFromX(e.X); base.OnMouseMove(e); }
    protected override void OnMouseUp(MouseEventArgs e) { _drag = false; base.OnMouseUp(e); }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        Gfx.Smooth(g);
        g.Clear(BackColor);
        if (Width < 40) return;

        float x0 = 12f;
        float x1 = Width - 12f;
        float cy = Height / 2f;
        float frac = (_v - Min) / (float)Math.Max(1, Max - Min);
        float tx = x0 + (x1 - x0) * frac;

        var track = new RectangleF(x0, cy - 3, x1 - x0, 6);
        using (var tb = new SolidBrush(T.InputBg)) Gfx.FillRound(g, tb, track, 3);

        if (tx - x0 >= 2)
        {
            var fill = new RectangleF(x0, cy - 3, tx - x0, 6);
            using var br = new LinearGradientBrush(new RectangleF(x0, cy - 3, Math.Max(tx - x0, 2f), 6), T.A, T.B, 0f);
            Gfx.FillRound(g, br, fill, 3);
        }

        for (int i = Min; i <= Max; i++)
        {
            float px = x0 + (x1 - x0) * ((i - Min) / (float)Math.Max(1, Max - Min));
            using var tk = new SolidBrush(i <= _v ? Color.FromArgb(120, T.B) : Color.FromArgb(60, Color.White));
            g.FillRectangle(tk, px - 0.5f, cy + 8, 1, 4);
        }

        for (int i = 3; i >= 1; i--)
        {
            using var gb = new SolidBrush(Color.FromArgb(14, T.A));
            g.FillEllipse(gb, tx - 8 - i * 2, cy - 8 - i * 2, 16 + i * 4, 16 + i * 4);
        }
        using (var wb = new SolidBrush(Color.White)) g.FillEllipse(wb, tx - 8, cy - 8, 16, 16);
        using (var pen = new Pen(T.A, 3f)) g.DrawEllipse(pen, tx - 6, cy - 6, 12, 12);
    }
}

internal sealed class SwitchControl : Control
{
    private bool _on;
    public event Action? Changed;

    public bool On
    {
        get => _on;
        set
        {
            if (_on == value) return;
            _on = value;
            Invalidate();
            Changed?.Invoke();
        }
    }

    public SwitchControl()
    {
        SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer
                 | ControlStyles.UserPaint | ControlStyles.ResizeRedraw, true);
        Cursor = Cursors.Hand;
        BackColor = T.Card;
    }

    protected override void OnClick(EventArgs e)
    {
        On = !On;
        base.OnClick(e);
    }

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        Gfx.Smooth(g);
        g.Clear(BackColor);
        var r = new RectangleF(1, 1, Width - 3, Height - 3);
        if (_on)
        {
            using var br = new LinearGradientBrush(r, T.A, T.B, 0f);
            Gfx.FillRound(g, br, r, r.Height / 2);
        }
        else
        {
            using var br = new SolidBrush(T.Ghost);
            Gfx.FillRound(g, br, r, r.Height / 2);
        }
        float d = r.Height - 6;
        float kx = _on ? r.Right - d - 3 : r.X + 3;
        using var kb = new SolidBrush(_on ? Color.White : Color.FromArgb(0x6B, 0x68, 0x7B));
        g.FillEllipse(kb, kx, r.Y + 3, d, d);
    }
}

// ---------------------------------------------------------------- главное окно

internal sealed class MainForm : Form
{
    private const string McVersion = "26.3";
    private const string ModFileName = "visualmod.jar";
    // В сборке OWNER/REPO заменяется на ваш репозиторий автоматически.
    private const string ModUrl = "https://github.com/OWNER/REPO/releases/latest/download/visualmod.jar";

    private static readonly string GameDir = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".visualmod");
    private static readonly string SettingsPath = Path.Combine(GameDir, "launcher.json");
    private static readonly string LogPath = Path.Combine(GameDir, "launcher.log");

    private static readonly string[] Chips =
    {
        "Full Bright", "Hitbox", "Zoom", "Potions HUD", "Keystrokes", "Click Pearl",
        "Item Swap", "Binds", "Configs", "Compass", "Armor HUD", "HUD Editor"
    };

    [DllImport("user32.dll")] private static extern bool ReleaseCapture();
    [DllImport("user32.dll")] private static extern IntPtr SendMessage(IntPtr hWnd, int msg, int wParam, int lParam);

    private readonly TextBox _name;
    private readonly RamSlider _ram;
    private readonly SwitchControl _closeAfter;
    private readonly GlowButton _play;
    private readonly GlowButton _open;
    private readonly GlowButton _update;
    private readonly FancyProgress _prog;
    private readonly System.Windows.Forms.Timer _anim;

    private float _phase;
    private bool _busy;
    private bool _nameError;
    private int _hover; // 0 = нет, 1 = свернуть, 2 = закрыть
    private Rectangle _minRect;
    private Rectangle _closeRect;

    private const int CardY = 88;
    private const int RightX = 332;
    private const int RightW = 484;
    private const int CardH = 388;

    public MainForm()
    {
        Text = "Visual Mod Launcher";
        ClientSize = new Size(840, 500);
        FormBorderStyle = FormBorderStyle.None;
        StartPosition = FormStartPosition.CenterScreen;
        BackColor = T.Bg2;
        DoubleBuffered = true;

        int cx = RightX + 24;
        int cw = RightW - 48;

        _name = new TextBox
        {
            BorderStyle = BorderStyle.None,
            BackColor = T.InputBg,
            ForeColor = T.Text,
            Font = T.FInput,
            MaxLength = 16,
            Width = cw - 28,
            Text = "Player"
        };
        _name.Location = new Point(cx + 14, CardY + 44 + (38 - _name.Height) / 2);
        _name.GotFocus += (_, _) => Invalidate();
        _name.LostFocus += (_, _) => Invalidate();
        _name.TextChanged += (_, _) => { _nameError = false; Invalidate(); };
        _name.KeyDown += (_, e) =>
        {
            if (e.KeyCode == Keys.Enter)
            {
                e.SuppressKeyPress = true;
                _ = PlayAsync();
            }
        };

        _ram = new RamSlider { Bounds = new Rectangle(cx, CardY + 122, cw, 30), Value = 4 };
        _ram.ValueChanged += () => Invalidate();

        _closeAfter = new SwitchControl { Bounds = new Rectangle(cx + cw - 44, CardY + 168, 44, 24), On = true };

        _play = new GlowButton { Primary = true, Text = "PLAY", Bounds = new Rectangle(cx - 6, CardY + 204, cw + 12, 68) };
        _play.Click += async (_, _) => await PlayAsync();

        _prog = new FancyProgress { Bounds = new Rectangle(cx, CardY + 284, cw, 42), Status = "Ready to play" };

        _open = new GlowButton { Text = "Open folder", Bounds = new Rectangle(cx, CardY + 342, 140, 30) };
        _open.Click += (_, _) => OpenFolder();

        _update = new GlowButton { Text = "Update mod", Bounds = new Rectangle(cx + 150, CardY + 342, 130, 30) };
        _update.Click += async (_, _) => await UpdateModOnlyAsync();

        Controls.AddRange(new Control[] { _name, _ram, _closeAfter, _play, _prog, _open, _update });

        _closeRect = new Rectangle(Width - 24 - 34, 22, 34, 28);
        _minRect = new Rectangle(_closeRect.X - 40, 22, 34, 28);

        LoadSettings();
        UpdateRegion();

        _anim = new System.Windows.Forms.Timer { Interval = 33 };
        _anim.Tick += (_, _) =>
        {
            _phase += 0.03f;
            _prog.Step();
            Invalidate(new Rectangle(0, 0, Width, Height), false);
        };
        _anim.Start();
    }

    // ------------------------------------------------------------ окно

    private void UpdateRegion()
    {
        using var path = Gfx.Round(new RectangleF(0, 0, Width, Height), 16);
        Region?.Dispose();
        Region = new Region(path);
    }

    protected override void OnSizeChanged(EventArgs e)
    {
        base.OnSizeChanged(e);
        if (Width > 0 && Height > 0) UpdateRegion();
    }

    protected override void OnFormClosed(FormClosedEventArgs e)
    {
        _anim.Stop();
        _anim.Dispose();
        base.OnFormClosed(e);
    }

    protected override void OnMouseMove(MouseEventArgs e)
    {
        int h = _closeRect.Contains(e.Location) ? 2 : (_minRect.Contains(e.Location) ? 1 : 0);
        if (h != _hover)
        {
            _hover = h;
            Cursor = h > 0 ? Cursors.Hand : Cursors.Default;
            Invalidate(new Rectangle(_minRect.X - 4, 10, 100, 50));
        }
        base.OnMouseMove(e);
    }

    protected override void OnMouseLeave(EventArgs e)
    {
        if (_hover != 0)
        {
            _hover = 0;
            Invalidate(new Rectangle(_minRect.X - 4, 10, 100, 50));
        }
        base.OnMouseLeave(e);
    }

    protected override void OnMouseDown(MouseEventArgs e)
    {
        if (e.Button == MouseButtons.Left)
        {
            if (_closeRect.Contains(e.Location))
            {
                Close();
                return;
            }
            if (_minRect.Contains(e.Location))
            {
                WindowState = FormWindowState.Minimized;
                return;
            }
            if (e.Y < 80)
            {
                ReleaseCapture();
                SendMessage(Handle, 0xA1, 0x2, 0);
            }
        }
        base.OnMouseDown(e);
    }

    // ------------------------------------------------------------ отрисовка

    protected override void OnPaint(PaintEventArgs e)
    {
        var g = e.Graphics;
        Gfx.Smooth(g);

        using (var bg = new LinearGradientBrush(new Rectangle(0, 0, Width, Height), T.Bg1, T.Bg2, 90f))
            g.FillRectangle(bg, 0, 0, Width, Height);

        Gfx.Glow(g, Width * 0.22f + (float)Math.Sin(_phase) * 40f, 130f + (float)Math.Cos(_phase * 0.8f) * 30f, 270f, T.A, 40);
        Gfx.Glow(g, Width * 0.86f + (float)Math.Cos(_phase * 0.7f) * 50f, Height * 0.78f + (float)Math.Sin(_phase * 0.9f) * 30f, 300f, T.B, 28);

        DrawHeader(g);
        DrawLeftCard(g);
        DrawRightCard(g);

        Gfx.StrokeRound(g, T.CardBorder, new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f), 16);
    }

    private void DrawHeader(Graphics g)
    {
        // логотип-ромб
        var pts = new[]
        {
            new PointF(48, 26), new PointF(60, 38), new PointF(48, 50), new PointF(36, 38)
        };
        using (var lb = new LinearGradientBrush(new RectangleF(36, 26, 24, 24), T.A, T.B, 45f))
            g.FillPolygon(lb, pts);

        using (var tb = new LinearGradientBrush(new RectangleF(70, 20, 190, 30), T.A, T.B, 0f))
            g.DrawString("VISUAL MOD", T.Title, tb, 70, 20);
        Gfx.TextAt(g, "Minecraft " + McVersion + "  ·  Fabric", T.Small, T.Muted, 71, 46);

        DrawHeaderBtn(g, _minRect, "–", _hover == 1, false);
        DrawHeaderBtn(g, _closeRect, "×", _hover == 2, true);
    }

    private static void DrawHeaderBtn(Graphics g, Rectangle r, string s, bool hover, bool danger)
    {
        if (hover)
        {
            var c = danger ? Color.FromArgb(0x55, T.Red) : Color.FromArgb(0x30, Color.White);
            using var br = new SolidBrush(c);
            Gfx.FillRound(g, br, r, 8);
        }
        Gfx.Text(g, s, T.H2, hover && danger ? T.Text : T.Muted, r,
            TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
    }

    private void DrawCard(Graphics g, RectangleF r)
    {
        using (var br = new SolidBrush(T.Card)) Gfx.FillRound(g, br, r, 14);
        Gfx.StrokeRound(g, T.CardBorder, r, 14);
        var line = new RectangleF(r.X + 22, r.Y, r.Width - 44, 2);
        using var lb = new LinearGradientBrush(line, T.A, T.B, 0f);
        g.FillRectangle(lb, line);
    }

    private void DrawLeftCard(Graphics g)
    {
        int lx = 24, ly = CardY, lw = 292, lh = CardH;
        DrawCard(g, new RectangleF(lx, ly, lw, lh));

        Gfx.TextAt(g, "What's inside", T.H2, T.Text, lx + 20, ly + 20);
        Gfx.TextAt(g, "Everything is built into the mod", T.Small, T.Muted, lx + 20, ly + 42);

        int chipX = lx + 20;
        int chipY = ly + 76;
        int maxX = lx + lw - 20;
        foreach (var chip in Chips)
        {
            int tw = Gfx.Measure(chip, T.Small);
            int w = tw + 34;
            if (chipX + w > maxX)
            {
                chipX = lx + 20;
                chipY += 34;
            }
            var cr = new RectangleF(chipX, chipY, w, 26);
            using (var br = new SolidBrush(T.InputBg)) Gfx.FillRound(g, br, cr, 13);
            using (var db = new LinearGradientBrush(new RectangleF(chipX + 10, chipY + 10, 7, 7), T.A, T.B, 45f))
                g.FillEllipse(db, chipX + 10, chipY + 10, 7, 7);
            Gfx.TextAt(g, chip, T.Small, T.Text, chipX + 24, chipY + 5);
            chipX += w + 8;
        }

        string[] infos =
        {
            "Minecraft " + McVersion + " + Fabric",
            "Fabric API installs automatically",
            "Mod updates on every launch"
        };
        int by = ly + lh - 110;
        using (var sep = new SolidBrush(Color.FromArgb(40, Color.White)))
            g.FillRectangle(sep, lx + 20, by - 12, lw - 40, 1);
        for (int i = 0; i < infos.Length; i++)
        {
            int y = by + i * 28;
            using var db = new LinearGradientBrush(new RectangleF(lx + 20, y + 5, 8, 8), T.A, T.B, 45f);
            g.FillEllipse(db, lx + 20, y + 5, 8, 8);
            Gfx.TextAt(g, infos[i], T.Small, T.Muted, lx + 38, y + 2);
        }
    }

    private void DrawRightCard(Graphics g)
    {
        DrawCard(g, new RectangleF(RightX, CardY, RightW, CardH));
        int cx = RightX + 24;
        int cw = RightW - 48;

        Gfx.TextAt(g, "NICKNAME", T.Label, T.Muted, cx, CardY + 22);
        var inputRect = new RectangleF(cx, CardY + 44, cw, 38);
        using (var br = new SolidBrush(T.InputBg)) Gfx.FillRound(g, br, inputRect, 10);
        var border = _nameError ? T.Red : (_name.Focused ? T.A : T.CardBorder);
        Gfx.StrokeRound(g, border, inputRect, 10, _name.Focused || _nameError ? 1.5f : 1f);

        Gfx.TextAt(g, "MEMORY", T.Label, T.Muted, cx, CardY + 100);
        Gfx.Text(g, _ram.Value + " GB", T.Body, T.A, new Rectangle(cx, CardY + 98, cw, 18),
            TextFormatFlags.Right | TextFormatFlags.VerticalCenter);

        Gfx.TextAt(g, "Close launcher after start", T.Body, T.Text, cx, CardY + 171);
    }

    // ------------------------------------------------------------ настройки

    private void LoadSettings()
    {
        try
        {
            if (!File.Exists(SettingsPath)) return;
            using var doc = JsonDocument.Parse(File.ReadAllText(SettingsPath));
            var root = doc.RootElement;
            if (root.TryGetProperty("name", out var n)) _name.Text = n.GetString() ?? "Player";
            if (root.TryGetProperty("ram", out var r) && r.TryGetInt32(out int ram)) _ram.Value = ram;
            if (root.TryGetProperty("closeAfter", out var c)) _closeAfter.On = c.GetBoolean();
        }
        catch { /* битые настройки игнорируем */ }
    }

    private void SaveSettings(string name)
    {
        try
        {
            Directory.CreateDirectory(GameDir);
            File.WriteAllText(SettingsPath, JsonSerializer.Serialize(new
            {
                name,
                ram = _ram.Value,
                closeAfter = _closeAfter.On
            }));
        }
        catch { }
    }

    private static void Log(string text)
    {
        try
        {
            Directory.CreateDirectory(GameDir);
            File.AppendAllText(LogPath, "[" + DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss") + "] " + text + Environment.NewLine);
        }
        catch { }
    }

    // ------------------------------------------------------------ статус и прогресс

    private void SetStatus(string text, Color? color = null)
    {
        _prog.Status = text;
        _prog.StatusColor = color ?? T.Muted;
        _prog.Invalidate();
    }

    private void HookProgress(MinecraftLauncher launcher)
    {
        try
        {
            var ev = launcher.GetType().GetEvent("FileProgressChanged");
            if (ev?.EventHandlerType is not { IsGenericType: true } handlerType) return;
            var argType = handlerType.GetGenericArguments()[0];
            var method = typeof(MainForm)
                .GetMethod(nameof(OnFileProgress), BindingFlags.Instance | BindingFlags.NonPublic)!
                .MakeGenericMethod(argType);
            var del = Delegate.CreateDelegate(handlerType, this, method);
            ev.AddEventHandler(launcher, del);
        }
        catch (Exception ex)
        {
            Log("Progress hook failed: " + ex.Message);
        }
    }

    private void OnFileProgress<T>(object? sender, T e)
    {
        try
        {
            var t = typeof(T);
            int done = Convert.ToInt32(t.GetProperty("ProgressedTasks")?.GetValue(e) ?? 0);
            int total = Convert.ToInt32(t.GetProperty("TotalTasks")?.GetValue(e) ?? 0);
            if (total <= 0 || IsDisposed || !IsHandleCreated) return;
            BeginInvoke(new Action(() =>
            {
                _prog.Indeterminate = false;
                _prog.Value = Math.Min(1.0, done / (double)total);
                _prog.Right = (int)(_prog.Value * 100) + "%";
            }));
        }
        catch { }
    }

    // ------------------------------------------------------------ действия

    private static bool ValidName(string name)
    {
        return name.Length >= 3 && name.Length <= 16 && name.All(c => char.IsAsciiLetterOrDigit(c) || c == '_');
    }

    private void OpenFolder()
    {
        try
        {
            Directory.CreateDirectory(GameDir);
            Process.Start("explorer.exe", GameDir);
        }
        catch (Exception ex)
        {
            SetStatus("Cannot open folder: " + ex.Message, T.Red);
        }
    }

    private async Task UpdateModOnlyAsync()
    {
        if (_busy) return;
        _busy = true;
        _update.Enabled = false;
        _prog.Indeterminate = true;
        _prog.Right = "";
        try
        {
            SetStatus("Updating mod...");
            var modsDir = Path.Combine(GameDir, "mods");
            Directory.CreateDirectory(modsDir);
            bool ok = await DownloadModAsync(modsDir);
            _prog.Indeterminate = false;
            _prog.Value = ok ? 1 : 0;
            SetStatus(ok ? "Mod updated to the latest build" : "GitHub is unreachable, using the local copy",
                ok ? T.Green : T.Red);
        }
        catch (Exception ex)
        {
            _prog.Indeterminate = false;
            Log(ex.ToString());
            SetStatus("Error: " + ex.Message, T.Red);
        }
        finally
        {
            _busy = false;
            if (!IsDisposed) _update.Enabled = true;
        }
    }

    private async Task PlayAsync()
    {
        if (_busy) return;

        var name = _name.Text.Trim();
        if (!ValidName(name))
        {
            _nameError = true;
            SetStatus("Nickname: 3-16 characters, letters, digits and _", T.Red);
            Invalidate();
            return;
        }

        _busy = true;
        _play.Text = "LAUNCHING...";
        _play.Enabled = false;
        _update.Enabled = false;
        _prog.Indeterminate = true;
        _prog.Value = 0;
        _prog.Right = "";
        SetStatus("Preparing...");

        try
        {
            SaveSettings(name);
            Directory.CreateDirectory(GameDir);

            var path = new MinecraftPath(GameDir);
            var launcher = new MinecraftLauncher(path);
            HookProgress(launcher);

            SetStatus("Installing Fabric...");
            var fabric = new FabricInstaller(new HttpClient());
            var versionName = await fabric.Install(McVersion, path);

            SetStatus("Updating mods...");
            var modsDir = Path.Combine(GameDir, "mods");
            Directory.CreateDirectory(modsDir);
            await DownloadModAsync(modsDir);
            await EnsureFabricApiAsync(modsDir);

            var option = new MLaunchOption
            {
                Session = MSession.CreateOfflineSession(name),
                MaximumRamMb = _ram.Value * 1024,
            };

            SetStatus("Downloading game files (the first launch takes a while)...");
            var process = await launcher.InstallAndBuildProcessAsync(versionName, option);
            process.StartInfo.WorkingDirectory = GameDir;
            process.StartInfo.CreateNoWindow = true;
            process.StartInfo.UseShellExecute = false;
            process.Start();

            _prog.Indeterminate = false;
            _prog.Value = 1;
            _prog.Right = "100%";
            SetStatus("Game started. Have fun!", T.Green);

            await Task.Delay(2500);
            if (_closeAfter.On)
            {
                Close();
                return;
            }
        }
        catch (Exception ex)
        {
            _prog.Indeterminate = false;
            _prog.Value = 0;
            _prog.Right = "";
            Log(ex.ToString());
            SetStatus("Error: " + ex.Message, T.Red);
            MessageBox.Show(ex.Message + "\n\nDetails: " + LogPath, "Launch error",
                MessageBoxButtons.OK, MessageBoxIcon.Error);
        }
        finally
        {
            _busy = false;
            if (!IsDisposed)
            {
                _play.Text = "PLAY";
                _play.Enabled = true;
                _update.Enabled = true;
            }
        }
    }

    // ------------------------------------------------------------ загрузки

    /// <summary>true, если свежий мод скачан; false, если не вышло, но локальная копия есть.</summary>
    private static async Task<bool> DownloadModAsync(string modsDir)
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
            return true;
        }
        catch (Exception ex)
        {
            if (File.Exists(temp)) File.Delete(temp);
            Log("Mod download failed: " + ex.Message);
            // Если скачать не вышло, но старая версия уже лежит в mods, продолжаем с ней
            if (!File.Exists(target))
                throw new InvalidOperationException("Could not download the mod from GitHub: " + ex.Message);
            return false;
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
            throw new InvalidOperationException("Fabric API for " + McVersion + " was not found on Modrinth");

        var files = doc.RootElement[0].GetProperty("files");
        var chosen = files[0];
        foreach (var f in files.EnumerateArray())
        {
            if (f.TryGetProperty("primary", out var p) && p.GetBoolean())
            {
                chosen = f;
                break;
            }
        }

        var fileName = chosen.GetProperty("filename").GetString()!;
        var bytes = await http.GetByteArrayAsync(chosen.GetProperty("url").GetString()!);
        await File.WriteAllBytesAsync(Path.Combine(modsDir, fileName), bytes);
    }
}
// END OF FILE
