using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Reflection;
using System.Text.RegularExpressions;
using System.Threading;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Markup;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Shapes;
using System.Windows.Threading;
using Forms = System.Windows.Forms;

[assembly: AssemblyTitle("SurroundLink by STC")]
[assembly: AssemblyCompany("Shardul Technologies Corporation")]
[assembly: AssemblyVersion("0.3.0.0")]

namespace SurroundLink {
 class Adapter {
    public string Label;
    public IPAddress Address, Mask;
    public List<IPAddress> Gateways = new List<IPAddress>();
    public override string ToString() {
        var gw = Gateways.Count > 0 ? " (gw " + Gateways[0] + ")" : "";
        return Label + " · " + Address + gw;
    }
 }

 sealed class AudioDeviceItem {
    public string Flow;
    public string Id;
    public string Name;
    public bool IsDefault;
    public int Rate;
    public double MinPeriodMs;
    public bool VirtualCandidate;
    public override string ToString() {
        var tag = VirtualCandidate ? "Virtual · " : (IsDefault ? "Default · " : "");
        return tag + Name + " (" + Rate + " Hz)";
    }
 }

 sealed class BtDeviceItem {
    public string Address;
    public string Name;
    public bool Connected;
    public bool Authenticated;
    public override string ToString() {
        return Name + " · " + Address + (Connected ? " (Connected)" : "");
    }
 }

 sealed class ChoiceItem {
    public string Id;
    public string Label;
    public ChoiceItem(string id, string label) { Id = id; Label = label; }
    public override string ToString() { return Label; }
 }

 class Desktop {
    static readonly Dictionary<string, string> ModeDescriptions = new Dictionary<string, string> {
        { "Cinema", "Cinema: warm stereo ambience extraction (120 Hz–7 kHz) for movies and TV." },
        { "Anime", "Anime: crisp dialogue-safe side presence (90 Hz–10 kHz) for animation." },
        { "Music", "Music: gentle warm rear ambience (5 kHz low-pass) preserving front stereo stage." },
        { "Gaming", "Gaming: raw zero-filter (L - R)/2 side extraction for minimal processing delay." },
        { "Mirror", "Mirror: mono (L + R)/2 test feed (not surround) for verifying path and acoustic calibration." }
    };

    static readonly Dictionary<string, string> OpModeDescriptions = new Dictionary<string, string> {
        { "realtime", "Real-Time: Oboe/AAudio + encrypted UDP 5 ms (~18 ms target ring) for lowest latency." },
        { "cinema", "Synchronized Cinema: Oboe/AAudio + bidirectional front/rear sync alignment (~28 ms target ring)." },
        { "gaming", "Gaming: Minimal 14 ms target ring with Oboe/AAudio + UDP 5 ms." },
        { "max_stability", "Maximum Stability: Wider 110–240 ms adaptive buffer for congested Wi-Fi." },
        { "compat", "Compatibility: v0.2.1 TLS TCP + standard AudioTrack buffering." }
    };

    readonly string root = AppDomain.CurrentDomain.BaseDirectory;
    readonly Window window;
    readonly Forms.NotifyIcon tray;
    readonly Forms.ToolStripMenuItem trayStatusItem, trayMuteItem;
    readonly DispatcherTimer timer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(3) };
    readonly DispatcherTimer delayDebounceTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(120) };
    readonly TrustedStore trusted = new TrustedStore();
    readonly List<string> logLines = new List<string>();
    readonly EventWaitHandle activateEvent = new EventWaitHandle(false, EventResetMode.AutoReset, "Local\\STC.SurroundLink.Activate");
    Process host, hotspot;
    Pairing pair;
    Phone pendingPhone;
    string ticket, code, activeTransportMode = "wifi", activeDeviceFp = "";
    int attempts;
    double currentCalOffsetMs;
    bool exiting, muted, syncingSliders, connectedStream, shownTrayHint, calibrating;
    string currentMode = "Cinema";
    string currentOpMode = "cinema";

    T Get<T>(string name) where T : class { return (T)window.FindName(name); }
    void Later(Action a) { if (!exiting) window.Dispatcher.BeginInvoke(a); }
    void Click(string name, Action a) {
        Get<Button>(name).Click += (s, e) => { try { a(); } catch (Exception ex) { SetState(ex.Message, "Error", "#E06C75"); } };
    }

    static string JsonStr(string line, string key) {
        var m = Regex.Match(line, "\"" + Regex.Escape(key) + "\":\"([^\"]*)\"");
        return m.Success ? m.Groups[1].Value.Replace("\\\\", "\\").Replace("\\\"", "\"") : "";
    }

    static bool JsonBool(string line, string key) {
        var m = Regex.Match(line, "\"" + Regex.Escape(key) + "\":(true|false)");
        return m.Success && m.Groups[1].Value == "true";
    }

    static double JsonNum(string line, string key, double defVal) {
        var m = Regex.Match(line, "\"" + Regex.Escape(key) + "\":([0-9]+(?:\\.[0-9]+)?)");
        double v;
        return (m.Success && double.TryParse(m.Groups[1].Value, NumberStyles.Float, CultureInfo.InvariantCulture, out v)) ? v : defVal;
    }

    void Log(string message) {
        if (string.IsNullOrWhiteSpace(message)) return;
        var entry = DateTime.Now.ToString("HH:mm:ss") + "  " + message;
        logLines.Add(entry);
        if (logLines.Count > 120) logLines.RemoveAt(0);
        var box = Get<TextBox>("DiagLog");
        if (box != null) {
            box.Text = string.Join(Environment.NewLine, logLines);
            box.ScrollToEnd();
        }
    }

    void SetState(string text, string badge = null, string colorHex = "#7BD8BF") {
        Get<TextBlock>("State").Text = text;
        if (badge != null) {
            Get<TextBlock>("StatusBadgeText").Text = badge;
            Get<TextBlock>("RailStatus").Text = badge;
            var brush = (Brush)new BrushConverter().ConvertFromString(colorHex);
            Get<TextBlock>("StatusBadgeText").Foreground = brush;
            Get<TextBlock>("RailStatus").Foreground = brush;
        }
        trayStatusItem.Text = "Status: " + (badge ?? text);
    }

    void UpdateRoomDiagram(bool active, string phoneLabel) {
        var rect = Get<Rectangle>("RoomPhoneRect");
        var dot = Get<Ellipse>("RoomPhoneDot");
        var lbl = Get<TextBlock>("RoomPhoneLabel");
        var sub = Get<TextBlock>("RoomPhoneSub");
        var fsub = Get<TextBlock>("RoomFrontSub");
        bool controlled = Get<CheckBox>("ControlledRoutingBox").IsChecked == true;
        fsub.Text = controlled ? "Controlled FrontRenderer" : "Local speakers (loopback)";
        var stroke = (Brush)new BrushConverter().ConvertFromString(active ? "#7BD8BF" : "#4A5560");
        var fill = (Brush)new BrushConverter().ConvertFromString(active ? "#192C29" : "#171A20");
        var textBrush = (Brush)new BrushConverter().ConvertFromString(active ? "#F2F5F7" : "#9DA8B3");
        rect.Stroke = stroke;
        rect.Fill = fill;
        dot.Fill = stroke;
        lbl.Foreground = textBrush;
        lbl.Text = active ? "Rear phone · " + phoneLabel : "Rear phone · Not connected";
        sub.Text = active ? "Authenticated rear playback active" : "Make your phone discoverable to pair";
    }

    void Page(string id, string title, string navName) {
        foreach (string p in new[] { "Overview", "DevicesPage", "Studio", "Calibration", "Connections", "Metrics", "Info" })
            Get<StackPanel>(p).Visibility = p == id ? Visibility.Visible : Visibility.Collapsed;
        foreach (string n in new[] { "NavOverview", "NavDevices", "NavStudio", "NavCalibration", "NavConnections", "NavMetrics", "NavInfo" }) {
            var btn = Get<Button>(n);
            btn.Background = n == navName ? (Brush)new BrushConverter().ConvertFromString("#20252C") : Brushes.Transparent;
            btn.Foreground = (Brush)new BrushConverter().ConvertFromString(n == navName ? "#7BD8BF" : "#9DA8B3");
        }
        Get<TextBlock>("Title").Text = title;
    }

    public Desktop(string capturePage, string capturePath) {
        using (var stream = Assembly.GetExecutingAssembly().GetManifestResourceStream("Shell.xaml"))
            window = (Window)XamlReader.Load(stream);

        tray = new Forms.NotifyIcon {
            Text = "SurroundLink by STC",
            Icon = System.Drawing.Icon.ExtractAssociatedIcon(Assembly.GetExecutingAssembly().Location),
            Visible = true
        };
        var menu = new Forms.ContextMenuStrip();
        trayStatusItem = new Forms.ToolStripMenuItem("Status: Ready") { Enabled = false };
        trayMuteItem = new Forms.ToolStripMenuItem("Mute rear speaker", null, (s, e) => Later(ToggleMute));
        menu.Items.Add(trayStatusItem);
        menu.Items.Add(new Forms.ToolStripSeparator());
        menu.Items.Add("Open SurroundLink", null, (s, e) => Restore());
        menu.Items.Add("Find speakers", null, (s, e) => Later(() => { try { Start(); } catch (Exception ex) { SetState(ex.Message, "Error", "#E06C75"); } }));
        menu.Items.Add(trayMuteItem);
        menu.Items.Add("End session", null, (s, e) => Later(End));
        menu.Items.Add(new Forms.ToolStripSeparator());
        menu.Items.Add("Exit", null, (s, e) => { exiting = true; window.Close(); });
        tray.ContextMenuStrip = menu;
        tray.DoubleClick += (s, e) => Restore();
        tray.MouseClick += (s, e) => { if (e.Button == Forms.MouseButtons.Left) Restore(); };

        new Thread(() => {
            while (!exiting) {
                if (activateEvent.WaitOne(500) && !exiting) Later(Restore);
            }
        }) { IsBackground = true }.Start();

        window.Closing += (s, e) => {
            if (!exiting) {
                e.Cancel = true;
                window.Hide();
                if (!shownTrayHint) {
                    shownTrayHint = true;
                    tray.ShowBalloonTip(2500, "SurroundLink by STC", "Running in the system tray. Click the tray icon or Desktop shortcut to reopen.", Forms.ToolTipIcon.Info);
                }
            } else {
                End();
                tray.Dispose();
                activateEvent.Dispose();
            }
        };

        Click("NavOverview", () => Page("Overview", "Listening room", "NavOverview"));
        Click("NavDevices", () => Page("DevicesPage", "My Devices", "NavDevices"));
        Click("NavStudio", () => Page("Studio", "Surround Studio", "NavStudio"));
        Click("NavCalibration", () => Page("Calibration", "Calibration", "NavCalibration"));
        Click("NavConnections", () => Page("Connections", "Connectivity", "NavConnections"));
        Click("NavMetrics", () => Page("Metrics", "Diagnostics", "NavMetrics"));
        Click("NavInfo", () => Page("Info", "Settings & About", "NavInfo"));

        Click("Refresh", Adapters);
        Click("RefreshAudioDevBtn", RefreshAudioDevices);
        Click("SoundSettingsBtn", () => Process.Start("ms-settings:sound"));
        Click("BtRefreshBtn", RefreshBluetoothDevices);
        Click("BtConnectBtn", StartBluetooth);
        Click("BtSettingsBtn", () => Process.Start("ms-settings:bluetooth"));
        Click("Search", Start);
        Click("DevScanBtn", Start);
        Click("Stop", End);
        Click("DevDisconnectBtn", End);
        Click("Hotspot", () => Process.Start("ms-settings:network-mobilehotspot"));
        Click("Private", Private);
        Click("Manual", ShowManualPairing);
        Click("Invite", () => InviteSelected(Get<ComboBox>("Devices").SelectedItem as Phone));
        Click("DevConnectBtn", () => InviteSelected(Get<ListBox>("NearbyList").SelectedItem as Phone ?? Get<ComboBox>("Devices").SelectedItem as Phone));
        Click("MuteBtn", ToggleMute);
        Click("TestChimeBtn", SendTestChime);
        Click("CalibrationTestBtn", SendTestChime);
        Click("DevTestBtn", SendTestChime);
        Click("DelayResetBtn", () => { Get<Slider>("DelaySlider").Value = 0; });
        Click("AutoCalBtn", RunAutoCalibration);
        Click("ClearCalBtn", ClearSavedCalibration);
        Click("DevRenameBtn", RenameTrusted);
        Click("DevAutoBtn", ToggleTrustedAuto);
        Click("DevForgetBtn", ForgetTrusted);

        var modeBox = Get<ComboBox>("ModeSelect");
        foreach (var m in new[] { "Cinema", "Anime", "Music", "Gaming", "Mirror" }) modeBox.Items.Add(m);
        modeBox.SelectedIndex = 0;
        modeBox.SelectionChanged += (s, e) => {
            var m = modeBox.SelectedItem as string;
            if (m == null) return;
            currentMode = m;
            string desc;
            if (ModeDescriptions.TryGetValue(m, out desc)) Get<TextBlock>("ModeDesc").Text = desc;
            SendHost("MODE " + m);
        };

        var opBox = Get<ComboBox>("OpModeSelect");
        opBox.Items.Add(new ChoiceItem("cinema", "Synchronized Cinema (Recommended)"));
        opBox.Items.Add(new ChoiceItem("realtime", "Real-Time (Lowest Latency)"));
        opBox.Items.Add(new ChoiceItem("gaming", "Gaming (Ultra-Low Buffer)"));
        opBox.Items.Add(new ChoiceItem("max_stability", "Maximum Stability (Wide Buffer)"));
        opBox.Items.Add(new ChoiceItem("compat", "Compatibility (v0.2.1 TCP + AudioTrack)"));
        opBox.SelectedIndex = 0;
        opBox.SelectionChanged += (s, e) => {
            var item = opBox.SelectedItem as ChoiceItem;
            if (item == null) return;
            currentOpMode = item.Id;
            string desc;
            if (OpModeDescriptions.TryGetValue(item.Id, out desc)) Get<TextBlock>("OpModeDesc").Text = desc;
            SendHost("OPMODE " + item.Id);
            UpdateSyncSummaryBanner();
        };

        var tpBox = Get<ComboBox>("TransportSelect");
        tpBox.Items.Add(new ChoiceItem("auto", "Automatic (Wi-Fi UDP AES-GCM)"));
        tpBox.Items.Add(new ChoiceItem("udp", "Wi-Fi UDP (Low Latency)"));
        tpBox.Items.Add(new ChoiceItem("tcp", "Wi-Fi TCP (TLS Compatibility)"));
        tpBox.SelectedIndex = 0;
        tpBox.SelectionChanged += (s, e) => UpdateSyncSummaryBanner();

        var codecBox = Get<ComboBox>("CodecSelect");
        codecBox.Items.Add(new ChoiceItem("auto", "Automatic (PCM16 LAN)"));
        codecBox.Items.Add(new ChoiceItem("pcm", "PCM16 (Zero Codec Latency)"));
        codecBox.Items.Add(new ChoiceItem("opus", "Opus (5 ms 96 kbps Compressed)"));
        codecBox.SelectedIndex = 0;

        Get<CheckBox>("AutoSyncBox").Checked += (s, e) => SendHost("AUTOSYNC 1");
        Get<CheckBox>("AutoSyncBox").Unchecked += (s, e) => SendHost("AUTOSYNC 0");
        Get<CheckBox>("ControlledRoutingBox").Checked += (s, e) => ValidateRoutingSelection();
        Get<CheckBox>("ControlledRoutingBox").Unchecked += (s, e) => ValidateRoutingSelection();
        Get<ComboBox>("CaptureDeviceSelect").SelectionChanged += (s, e) => ValidateRoutingSelection();
        Get<ComboBox>("FrontDeviceSelect").SelectionChanged += (s, e) => ValidateRoutingSelection();

        HookSliders();
        RefreshTrustedList();
        Adapters();
        RefreshAudioDevices();
        RefreshBluetoothDevices();
        Page("Overview", "Listening room", "NavOverview");
        UpdateRoomDiagram(false, "");
        UpdateSyncSummaryBanner();

        timer.Tick += (s, e) => {
            if (pair != null) {
                try { pair.Scan(); }
                catch (SocketException ex) { SetState(ex.Message, "Error", "#E06C75"); }
                PruneNearby();
            }
        };

        if (capturePath != null) {
            window.ContentRendered += (s, e) => {
                if (!string.IsNullOrEmpty(capturePage)) {
                    if (capturePage == "Overview") Page("Overview", "Listening room", "NavOverview");
                    else if (capturePage == "Devices") Page("DevicesPage", "My Devices", "NavDevices");
                    else if (capturePage == "Studio") Page("Studio", "Surround Studio", "NavStudio");
                    else if (capturePage == "Calibration") Page("Calibration", "Calibration", "NavCalibration");
                    else if (capturePage == "Connections") Page("Connections", "Connectivity", "NavConnections");
                    else if (capturePage == "Metrics") Page("Metrics", "Diagnostics", "NavMetrics");
                    else if (capturePage == "Info") Page("Info", "Settings & About", "NavInfo");
                }
                window.Dispatcher.BeginInvoke(DispatcherPriority.ApplicationIdle, new Action(() => {
                    window.UpdateLayout();
                    var bmp = new RenderTargetBitmap((int)window.ActualWidth, (int)window.ActualHeight, 96, 96, PixelFormats.Pbgra32);
                    bmp.Render(window);
                    var png = new PngBitmapEncoder();
                    png.Frames.Add(BitmapFrame.Create(bmp));
                    using (var f = File.Create(capturePath)) png.Save(f);
                    exiting = true;
                    window.Close();
                }));
            };
        }

        new Application().Run(window);
    }

    string SelectedId(string comboName, string fallback) {
        var c = Get<ComboBox>(comboName).SelectedItem as ChoiceItem;
        return c != null ? c.Id : fallback;
    }

    void UpdateSyncSummaryBanner() {
        bool ctrl = Get<CheckBox>("ControlledRoutingBox").IsChecked == true;
        string tp = SelectedId("TransportSelect", "auto");
        string tpLbl = activeTransportMode == "bluetooth" ? "BT RFCOMM" : (tp == "tcp" ? "Wi-Fi TCP" : "Wi-Fi UDP");
        Get<TextBlock>("SyncSummaryText").Text =
            "Routing: " + (ctrl ? "Controlled Front" : "WASAPI Loopback") + " · " + tpLbl + " · " + currentOpMode;
        UpdateRoomDiagram(connectedStream, pendingPhone != null ? pendingPhone.Name : "Galaxy / Android");
    }

    void ValidateRoutingSelection() {
        bool ctrl = Get<CheckBox>("ControlledRoutingBox").IsChecked == true;
        var cap = Get<ComboBox>("CaptureDeviceSelect").SelectedItem as AudioDeviceItem;
        var front = Get<ComboBox>("FrontDeviceSelect").SelectedItem as AudioDeviceItem;
        var status = Get<TextBlock>("RoutingStatusText");
        if (!ctrl) {
            status.Foreground = (Brush)new BrushConverter().ConvertFromString("#9DA8B3");
            status.Text = "WASAPI Loopback mode active. Select Controlled Routing above with a virtual capture endpoint and separate physical front speakers to enable automatic front/rear time alignment.";
        } else if (cap == null || front == null) {
            status.Foreground = (Brush)new BrushConverter().ConvertFromString("#E5A94C");
            status.Text = "Select both a virtual capture endpoint and physical front speakers.";
        } else if (string.Equals(cap.Id, front.Id, StringComparison.OrdinalIgnoreCase)) {
            status.Foreground = (Brush)new BrushConverter().ConvertFromString("#E06C75");
            status.Text = "Feedback-loop guard: Capture endpoint and Physical front speaker CANNOT be the same device.";
        } else {
            status.Foreground = (Brush)new BrushConverter().ConvertFromString("#7BD8BF");
            status.Text = "Ready: " + cap.Name + " -> FrontRenderer (" + front.Name + ") + synchronized rear stream.";
        }
        UpdateSyncSummaryBanner();
    }

    void RefreshAudioDevices() {
        var capBox = Get<ComboBox>("CaptureDeviceSelect");
        var frontBox = Get<ComboBox>("FrontDeviceSelect");
        capBox.Items.Clear();
        frontBox.Items.Clear();
        string exe = System.IO.Path.Combine(root, "engine/build/Capture.exe");
        if (!File.Exists(exe)) return;
        try {
            var p = Process.Start(new ProcessStartInfo(exe, "--list-devices") {
                UseShellExecute = false, RedirectStandardOutput = true, CreateNoWindow = true
            });
            string output = p.StandardOutput.ReadToEnd();
            p.WaitForExit(4000);
            foreach (var raw in output.Split(new[] { '\n', '\r' }, StringSplitOptions.RemoveEmptyEntries)) {
                if (JsonStr(raw, "flow") != "render") continue;
                var dev = new AudioDeviceItem {
                    Flow = "render",
                    Id = JsonStr(raw, "id"),
                    Name = JsonStr(raw, "name"),
                    IsDefault = JsonBool(raw, "default"),
                    Rate = (int)JsonNum(raw, "rate", 48000),
                    MinPeriodMs = JsonNum(raw, "minPeriodMs", 10.0),
                    VirtualCandidate = JsonBool(raw, "virtualCandidate")
                };
                if (string.IsNullOrEmpty(dev.Id)) continue;
                capBox.Items.Add(dev);
                frontBox.Items.Add(dev);
            }
        } catch { }
        int virtIdx = -1, physIdx = -1;
        for (int i = 0; i < capBox.Items.Count; i++) {
            var d = (AudioDeviceItem)capBox.Items[i];
            if (d.VirtualCandidate && virtIdx < 0) virtIdx = i;
            if (!d.VirtualCandidate && (d.IsDefault || physIdx < 0)) physIdx = i;
        }
        if (capBox.Items.Count > 0) capBox.SelectedIndex = virtIdx >= 0 ? virtIdx : 0;
        if (frontBox.Items.Count > 0) {
            if (physIdx >= 0 && physIdx != capBox.SelectedIndex) frontBox.SelectedIndex = physIdx;
            else if (frontBox.Items.Count > 1) frontBox.SelectedIndex = capBox.SelectedIndex == 0 ? 1 : 0;
            else frontBox.SelectedIndex = 0;
        }
        ValidateRoutingSelection();
    }

    void RefreshBluetoothDevices() {
        var box = Get<ComboBox>("BtDeviceSelect");
        box.Items.Clear();
        string exe = System.IO.Path.Combine(root, "engine/build/BluetoothHelper.exe");
        if (!File.Exists(exe)) return;
        try {
            var p = Process.Start(new ProcessStartInfo(exe, "--list") {
                UseShellExecute = false, RedirectStandardOutput = true, CreateNoWindow = true
            });
            string output = p.StandardOutput.ReadToEnd();
            p.WaitForExit(4000);
            foreach (var raw in output.Split(new[] { '\n', '\r' }, StringSplitOptions.RemoveEmptyEntries)) {
                var item = new BtDeviceItem {
                    Address = JsonStr(raw, "address"),
                    Name = JsonStr(raw, "name"),
                    Connected = JsonBool(raw, "connected"),
                    Authenticated = JsonBool(raw, "authenticated")
                };
                if (!string.IsNullOrEmpty(item.Address)) box.Items.Add(item);
            }
        } catch { }
        if (box.Items.Count > 0) box.SelectedIndex = 0;
    }

    void HookSliders() {
        var gainMain = Get<Slider>("Gain");
        var gainQuick = Get<Slider>("GainQuick");
        var widthMain = Get<Slider>("Width");
        var widthQuick = Get<Slider>("WidthQuick");
        var delaySlider = Get<Slider>("DelaySlider");

        gainMain.ValueChanged += (s, e) => {
            if (syncingSliders) return;
            syncingSliders = true;
            gainQuick.Value = gainMain.Value;
            syncingSliders = false;
            UpdateAudioReadouts();
            SendLevels();
        };
        gainQuick.ValueChanged += (s, e) => {
            if (syncingSliders) return;
            syncingSliders = true;
            gainMain.Value = gainQuick.Value;
            syncingSliders = false;
            UpdateAudioReadouts();
            SendLevels();
        };
        widthMain.ValueChanged += (s, e) => {
            if (syncingSliders) return;
            syncingSliders = true;
            widthQuick.Value = widthMain.Value;
            syncingSliders = false;
            UpdateAudioReadouts();
            SendLevels();
        };
        widthQuick.ValueChanged += (s, e) => {
            if (syncingSliders) return;
            syncingSliders = true;
            widthMain.Value = widthQuick.Value;
            syncingSliders = false;
            UpdateAudioReadouts();
            SendLevels();
        };
        delayDebounceTimer.Tick += (s, e) => {
            delayDebounceTimer.Stop();
            int ms = (int)Math.Round(delaySlider.Value);
            SendHost("DELAY " + ms);
        };
        delaySlider.ValueChanged += (s, e) => {
            int ms = (int)Math.Round(delaySlider.Value);
            Get<TextBlock>("DelayText").Text = (ms > 0 ? "+" : "") + ms + " ms";
            delayDebounceTimer.Stop();
            delayDebounceTimer.Start();
        };
        UpdateAudioReadouts();
    }

    void UpdateAudioReadouts() {
        var g = (int)Math.Round(Get<Slider>("Gain").Value);
        var w = (int)Math.Round(Get<Slider>("Width").Value);
        Get<TextBlock>("GainText").Text = muted ? g + "% (Muted)" : g + "%";
        Get<TextBlock>("GainQuickText").Text = muted ? g + "% (Muted)" : g + "%";
        Get<TextBlock>("WidthText").Text = w + "%";
        Get<TextBlock>("WidthQuickText").Text = w + "%";
    }

    void Restore() {
        window.Show();
        if (window.WindowState == WindowState.Minimized) window.WindowState = WindowState.Normal;
        window.Topmost = true;
        window.Topmost = false;
        window.Activate();
        window.Focus();
    }

    void Adapters() {
        if (host != null) { SetState("End the session before switching adapters.", "Connected", "#7BD8BF"); return; }
        var list = Get<ComboBox>("Adapters");
        list.Items.Clear();
        foreach (var n in NetworkInterface.GetAllNetworkInterfaces()
                .Where(a => a.OperationalStatus == OperationalStatus.Up && a.NetworkInterfaceType != NetworkInterfaceType.Loopback)
                .OrderByDescending(a => a.NetworkInterfaceType == NetworkInterfaceType.Wireless80211 && a.GetIPProperties().GatewayAddresses.Count > 0)
                .ThenByDescending(a => a.NetworkInterfaceType == NetworkInterfaceType.Wireless80211)) {
            var props = n.GetIPProperties();
            var gws = props.GatewayAddresses.Select(g => g.Address).Where(ip => ip.AddressFamily == AddressFamily.InterNetwork).ToList();
            foreach (var ip in props.UnicastAddresses.Where(a => a.Address.AddressFamily == AddressFamily.InterNetwork && a.IPv4Mask != null))
                list.Items.Add(new Adapter { Label = n.Name, Address = ip.Address, Mask = ip.IPv4Mask, Gateways = gws });
        }
        if (list.Items.Count > 0) list.SelectedIndex = 0;
    }

    Process Spawn(string path, string args, Action<Process, string> output, Action<Process> ended) {
        var p = new Process {
            StartInfo = new ProcessStartInfo(path, args) {
                WorkingDirectory = root,
                UseShellExecute = false,
                CreateNoWindow = true,
                RedirectStandardOutput = true,
                RedirectStandardError = true,
                RedirectStandardInput = true
            },
            EnableRaisingEvents = true
        };
        p.OutputDataReceived += (s, e) => { if (e.Data != null) Later(() => output(p, e.Data)); };
        p.ErrorDataReceived += (s, e) => {
            if (e.Data != null) Later(() => {
                if (p == host || p == hotspot) {
                    Get<TextBlock>("Values").Text = e.Data;
                    Log("stderr: " + e.Data);
                }
            });
        };
        p.Exited += (s, e) => Later(() => ended(p));
        p.Start();
        try { ProcessGroup.Own(p); } catch { p.Kill(); throw; }
        p.BeginOutputReadLine();
        p.BeginErrorReadLine();
        return p;
    }

    void Private() {
        if (hotspot != null) throw new InvalidOperationException("Private network is already starting or active.");
        int count = ++attempts;
        bool ready = false;
        hotspot = Spawn(System.IO.Path.Combine(root, "engine/build/PrivateNetwork.exe"), "",
            (p, line) => {
                if (p != hotspot) return;
                if (line.StartsWith("SSID:")) {
                    ready = true;
                    Get<TextBlock>("Instructions").Text = line;
                    Log("Private Wi-Fi SSID ready");
                } else if (line.StartsWith("Wi-Fi password:")) {
                    Get<TextBlock>("Instructions").Text += "\n" + line;
                    Adapters();
                    SetState("Private Wi-Fi is ready. Join it on your phone.", "Private Wi-Fi", "#7BD8BF");
                }
            },
            p => {
                if (p == hotspot) {
                    hotspot = null;
                    Get<TextBlock>("Instructions").Text = "";
                    Log("Private Wi-Fi stopped");
                    SetState("Private Wi-Fi stopped. Phone hotspot and Windows hotspot remain available.", "Idle", "#9DA8B3");
                }
            });
        SetState("Starting private Wi-Fi…", "Preparing", "#E5A94C");
        Log("Starting PrivateNetwork.exe");
        var timeout = new DispatcherTimer { Interval = TimeSpan.FromSeconds(20) };
        timeout.Tick += (s, e) => {
            timeout.Stop();
            if (!ready && count == attempts && hotspot != null) {
                Kill(hotspot);
                Log("Private Wi-Fi timed out after 20 s");
                SetState("Private Wi-Fi timed out. Use Phone Hotspot or Windows hotspot settings.", "Fallback ready", "#E5A94C");
            }
        };
        timeout.Start();
    }

    string BuildRoutingAndCodecArgs() {
        var tp = SelectedId("TransportSelect", "auto");
        var codec = SelectedId("CodecSelect", "auto");
        bool autoSync = Get<CheckBox>("AutoSyncBox").IsChecked == true;
        bool ctrl = Get<CheckBox>("ControlledRoutingBox").IsChecked == true;
        var sb = new System.Text.StringBuilder();
        sb.Append(" --mode ").Append(currentMode)
          .Append(" --op-mode ").Append(currentOpMode)
          .Append(" --codec ").Append(codec)
          .Append(" --delay ").Append((int)Math.Round(Get<Slider>("DelaySlider").Value))
          .Append(" --cal-offset ").Append(currentCalOffsetMs.ToString("F2", CultureInfo.InvariantCulture));
        if (autoSync) sb.Append(" --auto-sync");
        if (ctrl) {
            var cap = Get<ComboBox>("CaptureDeviceSelect").SelectedItem as AudioDeviceItem;
            var front = Get<ComboBox>("FrontDeviceSelect").SelectedItem as AudioDeviceItem;
            if (cap == null || front == null)
                throw new InvalidOperationException("Select both virtual capture and physical front speaker devices first.");
            if (string.Equals(cap.Id, front.Id, StringComparison.OrdinalIgnoreCase))
                throw new InvalidOperationException("Feedback-loop protection: Capture and Front devices cannot match.");
            sb.Append(" --routing controlled --capture-device \"").Append(cap.Id)
              .Append("\" --front-device \"").Append(front.Id).Append("\"");
        } else {
            sb.Append(" --routing loopback");
        }
        return sb.ToString();
    }

    void Start() {
        if (pair != null) {
            pair.Scan();
            SetState("Scanning local network for discoverable speakers…", connectedStream ? "Playing" : "Discovering", "#7BD8BF");
            return;
        }
        var a = Get<ComboBox>("Adapters").SelectedItem as Adapter;
        if (a == null) throw new InvalidOperationException("Connect to Wi-Fi or a hotspot first.");
        activeTransportMode = "wifi";
        try {
            pair = new Pairing(a.Address, a.Mask, a.Gateways);
            var active = pair;
            pair.Found += phone => Later(() => OnPhoneFound(active, phone));
            pair.Approved += (nonce, fingerprint) => Later(() => OnPhoneApproved(active, nonce, fingerprint));
            pair.Declined += name => Later(() => {
                if (active != pair) return;
                Log("Connection declined by " + name);
                SetState(name + " declined the connection request.", "Declined", "#E5A94C");
            });
            pair.Failed += msg => Later(() => {
                if (active != pair) return;
                Log("Discovery socket error: " + msg);
            });

            var tp = SelectedId("TransportSelect", "auto");
            var hostArgs = "-u engine/host.py --desktop --bind " + a.Address + " --transport " + tp + BuildRoutingAndCodecArgs();
            host = Spawn(System.IO.Path.Combine(root, "runtime/python.exe"),
                hostArgs,
                (p, line) => OnHostLine(p, line),
                p => {
                    if (host == p) {
                        var last = Get<TextBlock>("Values").Text;
                        End();
                        SetState("Audio host stopped. " + last, "Idle", "#9DA8B3");
                    }
                });
            Get<ComboBox>("Adapters").IsEnabled = false;
            Get<TextBlock>("DiagHostState").Text = "Audio host: starting (" + tp.ToUpperInvariant() + ")…";
            Get<TextBlock>("DiagBind").Text = "Interface: " + a;
            timer.Start();
            pair.Scan();
            SetState("Opening audio host…", "Preparing", "#E5A94C");
            Log("Audio host started (" + tp + ", op_mode=" + currentOpMode + ")");
            UpdateSyncSummaryBanner();
        } catch {
            End();
            throw;
        }
    }

    void StartBluetooth() {
        if (host != null || pair != null) End();
        var bt = Get<ComboBox>("BtDeviceSelect").SelectedItem as BtDeviceItem;
        if (bt == null) throw new InvalidOperationException("No OS-paired Bluetooth device selected. Pair your phone in Windows Bluetooth settings first.");
        activeTransportMode = "bluetooth";
        var hostArgs = "-u engine/host.py --desktop --transport bluetooth --bt-address " + bt.Address + BuildRoutingAndCodecArgs();
        host = Spawn(System.IO.Path.Combine(root, "runtime/python.exe"),
            hostArgs,
            (p, line) => OnHostLine(p, line),
            p => {
                if (host == p) {
                    var last = Get<TextBlock>("Values").Text;
                    End();
                    SetState("Bluetooth host stopped. " + last, "Idle", "#9DA8B3");
                }
            });
        Get<TextBlock>("DiagHostState").Text = "Audio host: connecting via Bluetooth RFCOMM…";
        Get<TextBlock>("DiagBind").Text = "Bluetooth peer: " + bt.Name + " (" + bt.Address + ")";
        SetState("Connecting over Bluetooth Classic RFCOMM…", "Connecting BT", "#E5A94C");
        Log("Starting Bluetooth RFCOMM host for " + bt.Name);
        UpdateSyncSummaryBanner();
    }

    string CurrentRouteKey() {
        bool ctrl = Get<CheckBox>("ControlledRoutingBox").IsChecked == true;
        string tp = activeTransportMode == "bluetooth" ? "bt" : SelectedId("TransportSelect", "auto");
        return tp + "|" + (ctrl ? "controlled" : "loopback") + "|" + currentOpMode;
    }

    void LoadSavedOffsetForDevice(string fp) {
        activeDeviceFp = fp ?? "";
        if (string.IsNullOrEmpty(activeDeviceFp)) return;
        double saved = trusted.GetCalibrationOffset(activeDeviceFp, CurrentRouteKey());
        currentCalOffsetMs = saved;
        Get<TextBlock>("AutoCalResultText").Text = string.Format(
            CultureInfo.InvariantCulture,
            "Saved calibration offset ({0}): {1:F1} ms",
            CurrentRouteKey(), saved);
        SendHost("CAL_OFFSET " + saved.ToString("F2", CultureInfo.InvariantCulture));
    }

    void OnPhoneFound(Pairing active, Phone phone) {
        if (pair != active) return;
        var td = trusted.Find(phone.Fingerprint);
        phone.Trusted = td != null;
        if (td != null) {
            trusted.Touch(phone.Fingerprint, phone.Name);
            RefreshTrustedList();
        }
        var combo = Get<ComboBox>("Devices");
        var list = Get<ListBox>("NearbyList");
        var old = combo.Items.Cast<Phone>().FirstOrDefault(x => x.Modulus == phone.Modulus);
        if (old != null) {
            old.Seen = phone.Seen;
            old.Endpoint = phone.Endpoint;
            old.Name = phone.Name;
            old.Trusted = phone.Trusted;
            combo.Items.Refresh();
            list.Items.Refresh();
        } else if (combo.Items.Count < 32) {
            combo.Items.Add(phone);
            list.Items.Add(phone);
            if (combo.SelectedIndex < 0) combo.SelectedIndex = 0;
            if (list.SelectedIndex < 0) list.SelectedIndex = 0;
            Log("Discovered speaker: " + phone.Name + " (" + phone.Endpoint.Address + ")");
        }
    }

    void PruneNearby() {
        var combo = Get<ComboBox>("Devices");
        var list = Get<ListBox>("NearbyList");
        foreach (var item in combo.Items.Cast<Phone>().Where(x => (DateTime.UtcNow - x.Seen).TotalSeconds > 15).ToList()) {
            combo.Items.Remove(item);
            list.Items.Remove(item);
        }
    }

    void InviteSelected(Phone p) {
        if (pair == null || host == null) Start();
        if (p == null) p = Get<ComboBox>("Devices").SelectedItem as Phone;
        if (p == null) throw new InvalidOperationException("No nearby speaker found yet. Ensure Discoverable is on.");
        pendingPhone = p;
        code = pair.Invite(p);
        Log("Sent connection invitation to " + p.Name);
        SetState("Compare code " + FormatCode(code) + " on " + p.Name + " and tap Approve.", "Awaiting approval", "#E5A94C");
    }

    static string FormatCode(string c) {
        if (string.IsNullOrEmpty(c) || c.Length < 8) return c ?? "";
        return c.Substring(0, 4) + " · " + c.Substring(4, 4);
    }

    void OnPhoneApproved(Pairing active, string nonce, string fingerprint) {
        if (active != pair || ticket == null) return;
        LoadSavedOffsetForDevice(fingerprint);
        var td = trusted.Find(fingerprint);
        bool autoApprove = td != null && td.AutoConnect && (Get<CheckBox>("AutoApproveBox").IsChecked == true);
        if (autoApprove) {
            try {
                pair.Release(ticket, nonce);
                Log("Auto-approved trusted speaker: " + td.DisplayName);
                SetState("Connecting trusted speaker " + td.DisplayName + "…", "Connecting", "#7BD8BF");
            } catch (Exception ex) {
                SetState(ex.Message, "Error", "#E06C75");
            }
            return;
        }
        var label = pendingPhone != null ? pendingPhone.Name : "your phone";
        var res = MessageBox.Show(window,
            "Does " + FormatCode(code) + " match the approval code shown on " + label + "?",
            "Authorize rear speaker",
            MessageBoxButton.YesNo,
            MessageBoxImage.Question);
        if (res == MessageBoxResult.Yes) {
            try {
                pair.Release(ticket, nonce);
                if (Get<CheckBox>("RememberPhoneBox").IsChecked == true && pendingPhone != null) {
                    trusted.Upsert(pendingPhone.Fingerprint, pendingPhone.Name, true);
                    pendingPhone.Trusted = true;
                    RefreshTrustedList();
                }
                Log("Authorized and released pairing ticket to " + label);
                SetState("Connecting rear speaker…", "Connecting", "#7BD8BF");
            } catch (Exception ex) {
                SetState(ex.Message, "Error", "#E06C75");
            }
        } else {
            pair.Cancel();
            Log("Authorization cancelled on Windows");
            SetState("Authorization cancelled.", "Idle", "#9DA8B3");
        }
    }

    void OnHostLine(Process p, string line) {
        if (p != host) return;
        if (line.StartsWith("Pairing ticket: ")) {
            ticket = line.Substring(16);
            Get<TextBlock>("DiagHostState").Text = activeTransportMode == "bluetooth"
                ? "Audio host: Bluetooth RFCOMM active"
                : "Audio host: listening on TCP 47832 (TLS) / UDP 47833";
            SendLevels();
            SendHost("MODE " + currentMode);
            SendHost("OPMODE " + currentOpMode);
            SendHost("AUTOSYNC " + (Get<CheckBox>("AutoSyncBox").IsChecked == true ? "1" : "0"));
            if (muted) SendHost("MUTE 1");
            if (activeTransportMode != "bluetooth") {
                SetState("Searching for discoverable phones…", "Discovering", "#7BD8BF");
                Log("Host listening (TLS + AES-GCM UDP ready)");
            }
        } else if (line.StartsWith("BT_APPROVAL ")) {
            Log("Bluetooth pairing code: " + line.Substring(12));
            SetState("Verify Bluetooth code on phone: " + line.Substring(12), "Awaiting BT approval", "#E5A94C");
        } else if (line.StartsWith("BT_CONNECTED ")) {
            var info = line.Substring(13).Split('|');
            if (info.Length >= 2) {
                activeDeviceFp = info[1].Trim();
                LoadSavedOffsetForDevice(activeDeviceFp);
            }
            Log("Authenticated Bluetooth peer: " + line.Substring(13));
        } else if (line.StartsWith("LEVEL ")) {
            var parts = line.Split(' ');
            double f, r;
            if (parts.Length == 3 &&
                double.TryParse(parts[1], NumberStyles.Float, CultureInfo.InvariantCulture, out f) &&
                double.TryParse(parts[2], NumberStyles.Float, CultureInfo.InvariantCulture, out r)) {
                int fp = Math.Min(100, (int)Math.Round(f * 180));
                int rp = Math.Min(100, (int)Math.Round(r * 180));
                Get<ProgressBar>("FrontMeter").Value = fp;
                Get<ProgressBar>("RearMeter").Value = rp;
                Get<TextBlock>("FrontLevelText").Text = fp + "%";
                Get<TextBlock>("RearLevelText").Text = rp + "%";
            }
        } else if (line.StartsWith("SYNC_STATUS ")) {
            var summary = line.Substring(12);
            Get<TextBlock>("DiagSyncLine").Text = "Sync: " + summary;
        } else if (line.StartsWith("STREAM ")) {
            connectedStream = true;
            var info = line.Substring(7);
            Get<TextBlock>("Values").Text = info;
            var name = pendingPhone != null ? pendingPhone.Name : "Galaxy / Android";
            UpdateRoomDiagram(true, name);
            SetState("Rear speaker connected · " + currentMode + " (" + currentOpMode + ")", "Playing", "#56BFA2");
        } else if (line.StartsWith("Session ended:")) {
            connectedStream = false;
            UpdateRoomDiagram(false, "");
            Get<ProgressBar>("FrontMeter").Value = 0;
            Get<ProgressBar>("RearMeter").Value = 0;
            Get<TextBlock>("Values").Text = line;
            Get<TextBlock>("DiagSyncLine").Text = "Sync pipeline: waiting";
            Log(line);
            SetState("Listening for a rear speaker", "Discovering", "#7BD8BF");
        }
    }

    void RunAutoCalibration() {
        if (host == null || !connectedStream)
            throw new InvalidOperationException("Connect a speaker first before running Auto Sync Calibration.");
        if (calibrating) return;
        calibrating = true;
        Get<Button>("AutoCalBtn").IsEnabled = false;
        Get<TextBlock>("AutoCalResultText").Text = "Recording isolated front and rear calibration chirps (3.0 s)…";
        SetState("Running Auto Sync Calibration chirp measurement…", "Calibrating", "#E5A94C");

        string capExe = System.IO.Path.Combine(root, "engine/build/Capture.exe");
        string pyExe = System.IO.Path.Combine(root, "runtime/python.exe");
        string tempWav = System.IO.Path.Combine(System.IO.Path.GetTempPath(), "sl_autocal_" + Guid.NewGuid().ToString("N") + ".wav");

        new Thread(() => {
            try {
                var started = new ManualResetEvent(false);
                var mic = new Process {
                    StartInfo = new ProcessStartInfo(capExe, "--mic --seconds 3.0 --out \"" + tempWav + "\"") {
                        WorkingDirectory = root, UseShellExecute = false, RedirectStandardError = true, CreateNoWindow = true
                    }
                };
                mic.ErrorDataReceived += (s, e) => { if (e.Data != null && e.Data.Contains("MIC_START")) started.Set(); };
                mic.Start();
                mic.BeginErrorReadLine();
                started.WaitOne(3000);
                Thread.Sleep(150);
                Later(() => SendHost("CALIBRATE_PAIR 1000"));
                mic.WaitForExit(6000);

                var py = Process.Start(new ProcessStartInfo(pyExe,
                    "-c \"import sys, json; sys.path.insert(0,'engine'); import calibration as cal; r,s=cal.read_wav_mono(r'" + tempWav + "'); t=cal.generate_chirp(r,0.045,650,4200,0.65); print(json.dumps(cal.measure_pair_mismatch(s,t,r,1000.0)))\"") {
                    WorkingDirectory = root, UseShellExecute = false, RedirectStandardOutput = true, CreateNoWindow = true
                });
                string json = py.StandardOutput.ReadToEnd().Trim();
                py.WaitForExit(6000);

                bool valid = JsonBool(json, "valid");
                double delta = JsonNum(json, "delta_ms", 0.0);
                var mNeg = Regex.Match(json, "\"delta_ms\":(-?[0-9]+(?:\\.[0-9]+)?)");
                if (mNeg.Success) double.TryParse(mNeg.Groups[1].Value, NumberStyles.Float, CultureInfo.InvariantCulture, out delta);
                double fSnr = JsonNum(json, "front_snr", 0.0);
                double rSnr = JsonNum(json, "rear_snr", 0.0);
                string reason = JsonStr(json, "reason");

                Later(() => {
                    calibrating = false;
                    Get<Button>("AutoCalBtn").IsEnabled = true;
                    if (!valid) {
                        Get<TextBlock>("AutoCalResultText").Text = string.Format(
                            CultureInfo.InvariantCulture,
                            "Calibration incomplete (front SNR {0:F1}, rear SNR {1:F1}): {2}", fSnr, rSnr, reason);
                        SetState("Calibration needs clearer microphone signal.", "Connected", "#E5A94C");
                        Log("Auto Sync Calibration rejected low SNR (" + fSnr.ToString("F1", CultureInfo.InvariantCulture) + " / " + rSnr.ToString("F1", CultureInfo.InvariantCulture) + ")");
                        return;
                    }
                    currentCalOffsetMs = Math.Max(-400.0, Math.Min(400.0, currentCalOffsetMs + delta));
                    SendHost("CAL_OFFSET " + currentCalOffsetMs.ToString("F2", CultureInfo.InvariantCulture));
                    if (!string.IsNullOrEmpty(activeDeviceFp)) {
                        trusted.SetCalibrationOffset(activeDeviceFp, CurrentRouteKey(), currentCalOffsetMs);
                    }
                    Get<TextBlock>("AutoCalResultText").Text = string.Format(
                        CultureInfo.InvariantCulture,
                        "Measured delta {0:+0.0;-0.0;0.0} ms (SNR {1:F1}/{2:F1}) -> Applied & saved offset: {3:+0.0;-0.0;0.0} ms",
                        delta, fSnr, rSnr, currentCalOffsetMs);
                    SetState("Calibration offset updated (" + currentCalOffsetMs.ToString("+0.0;-0.0;0.0", CultureInfo.InvariantCulture) + " ms)", "Playing", "#56BFA2");
                    Log(Get<TextBlock>("AutoCalResultText").Text);
                });
            } catch (Exception ex) {
                Later(() => {
                    calibrating = false;
                    Get<Button>("AutoCalBtn").IsEnabled = true;
                    Get<TextBlock>("AutoCalResultText").Text = "Calibration failed: " + ex.Message;
                    SetState(ex.Message, "Error", "#E06C75");
                });
            } finally {
                try { if (File.Exists(tempWav)) File.Delete(tempWav); } catch { }
            }
        }) { IsBackground = true }.Start();
    }

    void ClearSavedCalibration() {
        currentCalOffsetMs = 0.0;
        SendHost("CAL_OFFSET 0.00");
        if (!string.IsNullOrEmpty(activeDeviceFp)) trusted.ClearCalibrationOffsets(activeDeviceFp);
        Get<TextBlock>("AutoCalResultText").Text = "Saved calibration offset: 0.0 ms (cleared)";
        Log("Reset calibration offset to 0.0 ms");
    }

    void ShowManualPairing() {
        if (host == null) Start();
        var a = Get<ComboBox>("Adapters").SelectedItem as Adapter;
        if (ticket != null && a != null) {
            MessageBox.Show(window,
                "Laptop IPv4: " + a.Address + "\nPort: 47832\n\nOne-time pairing ticket (keep private):\n" + ticket,
                "Manual pairing · current session");
        }
    }

    void ToggleMute() {
        muted = !muted;
        Get<Button>("MuteBtn").Content = muted ? "Unmute rear" : "Mute rear";
        trayMuteItem.Text = muted ? "Unmute rear speaker" : "Mute rear speaker";
        SendHost("MUTE " + (muted ? "1" : "0"));
        UpdateAudioReadouts();
        Log(muted ? "Rear speaker muted" : "Rear speaker unmuted");
    }

    void SendTestChime() {
        if (host == null || !connectedStream)
            throw new InvalidOperationException("Connect a rear speaker first to play the rear chime.");
        SendHost("TEST");
        Log("Triggered rear speaker test chime");
    }

    void SendLevels() {
        SendHost(string.Format(CultureInfo.InvariantCulture, "{0:F3} {1:F3}",
            Get<Slider>("Gain").Value / 100.0, Get<Slider>("Width").Value / 100.0));
    }

    void SendHost(string cmd) {
        if (host == null || ticket == null || host.HasExited) return;
        try { host.StandardInput.WriteLine(cmd); }
        catch (IOException) { }
    }

    void RefreshTrustedList() {
        var list = Get<ListBox>("TrustedList");
        list.Items.Clear();
        foreach (var d in trusted.All) {
            list.Items.Add(new TrustedListItem(d));
        }
    }

    TrustedDevice SelectedTrusted() {
        var item = Get<ListBox>("TrustedList").SelectedItem as TrustedListItem;
        if (item == null) throw new InvalidOperationException("Select a trusted device first.");
        return item.Device;
    }

    void RenameTrusted() {
        var d = SelectedTrusted();
        var alias = Get<TextBox>("RenameBox").Text;
        trusted.Rename(d.Fingerprint, alias);
        RefreshTrustedList();
        Log("Updated alias for trusted speaker");
    }

    void ToggleTrustedAuto() {
        var d = SelectedTrusted();
        trusted.SetAutoConnect(d.Fingerprint, !d.AutoConnect);
        RefreshTrustedList();
    }

    void ForgetTrusted() {
        var d = SelectedTrusted();
        trusted.Remove(d.Fingerprint);
        RefreshTrustedList();
        Log("Removed trusted device: " + d.DisplayName);
    }

    sealed class TrustedListItem {
        public readonly TrustedDevice Device;
        public TrustedListItem(TrustedDevice d) { Device = d; }
        public override string ToString() {
            var mode = Device.AutoConnect ? "Auto-approve on" : "Ask every time";
            var fp = Device.Fingerprint.Length >= 8 ? Device.Fingerprint.Substring(0, 8) : Device.Fingerprint;
            var cal = Device.CalibrationOffsets.Count > 0 ? " · Cal saved" : "";
            return Device.DisplayName + "  ·  " + mode + cal + "  ·  ID " + fp;
        }
    }

    static void Kill(Process p) {
        if (p != null) {
            try { if (!p.HasExited) p.Kill(); }
            catch (InvalidOperationException) { }
        }
    }

    void End() {
        timer.Stop();
        if (pair != null) pair.Dispose();
        pair = null;
        var old = host;
        host = null;
        if (old != null) {
            try {
                old.StandardInput.WriteLine("STOP");
                if (!old.WaitForExit(1500)) Kill(old);
            } catch (InvalidOperationException) {
            } catch (IOException) {
                Kill(old);
            }
        }
        Kill(hotspot);
        hotspot = null;
        attempts++;
        ticket = null;
        pendingPhone = null;
        connectedStream = false;
        calibrating = false;
        Get<Button>("AutoCalBtn").IsEnabled = true;
        UpdateRoomDiagram(false, "");
        Get<ProgressBar>("FrontMeter").Value = 0;
        Get<ProgressBar>("RearMeter").Value = 0;
        Get<TextBlock>("FrontLevelText").Text = "0%";
        Get<TextBlock>("RearLevelText").Text = "0%";
        Get<TextBlock>("DiagHostState").Text = "Audio host: stopped";
        Get<TextBlock>("DiagSyncLine").Text = "Sync pipeline: idle";
        Get<TextBlock>("Instructions").Text = "";
        Get<ComboBox>("Adapters").IsEnabled = true;
        Get<ComboBox>("Devices").Items.Clear();
        Get<ListBox>("NearbyList").Items.Clear();
        SetState("Ready", "Idle", "#9DA8B3");
    }

    [STAThread]
    static void Main(string[] args) {
        bool first;
        using (var instance = new Mutex(true, "Local\\STC.SurroundLink.Desktop", out first)) {
            if (!first) {
                try {
                    using (var ev = EventWaitHandle.OpenExisting("Local\\STC.SurroundLink.Activate")) {
                        ev.Set();
                    }
                } catch {
                    MessageBox.Show("SurroundLink is already running in the system tray (check the ^ taskbar overflow area).");
                }
                return;
            }
            try {
                string page = null, capture = null;
                if (args.Length == 2 && args[0] == "--capture") {
                    capture = args[1];
                } else if (args.Length == 3 && args[0] == "--capture-page") {
                    page = args[1];
                    capture = args[2];
                }
                new Desktop(page, capture);
            } catch (Exception e) {
                MessageBox.Show(e.ToString(), "SurroundLink startup");
            }
        }
    }
 }
}
