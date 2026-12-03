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
[assembly: AssemblyVersion("0.2.1.0")]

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

 class Desktop {
    static readonly Dictionary<string, string> ModeDescriptions = new Dictionary<string, string> {
        { "Cinema", "Cinema: warm stereo ambience extraction (120 Hz–7 kHz) for movies and TV." },
        { "Anime", "Anime: crisp dialogue-safe side presence (90 Hz–10 kHz) for animation." },
        { "Music", "Music: gentle warm rear ambience (5 kHz low-pass) preserving front stereo stage." },
        { "Gaming", "Gaming: raw zero-filter (L - R)/2 side extraction for minimal processing delay." },
        { "Mirror", "Mirror: mono (L + R)/2 test feed (not surround) for verifying path and sync." }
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
    string ticket, code;
    int attempts;
    bool exiting, muted, syncingSliders, connectedStream, shownTrayHint;
    string currentMode = "Cinema";

    T Get<T>(string name) where T : class { return (T)window.FindName(name); }
    void Later(Action a) { if (!exiting) window.Dispatcher.BeginInvoke(a); }
    void Click(string name, Action a) {
        Get<Button>(name).Click += (s, e) => { try { a(); } catch (Exception ex) { SetState(ex.Message, "Error", "#E06C75"); } };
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
        Click("DelayResetBtn", () => { Get<Slider>("DelaySlider").Value = 100; });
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

        HookSliders();
        RefreshTrustedList();
        Adapters();
        Page("Overview", "Listening room", "NavOverview");
        UpdateRoomDiagram(false, "");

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
            Get<TextBlock>("DelayText").Text = ms + " ms";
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

    void Start() {
        if (pair != null) {
            pair.Scan();
            SetState("Scanning local network for discoverable speakers…", connectedStream ? "Playing" : "Discovering", "#7BD8BF");
            return;
        }
        var a = Get<ComboBox>("Adapters").SelectedItem as Adapter;
        if (a == null) throw new InvalidOperationException("Connect to Wi-Fi or a hotspot first.");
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

            var modeArg = currentMode;
            var delayArg = (int)Math.Round(Get<Slider>("DelaySlider").Value);
            host = Spawn(System.IO.Path.Combine(root, "runtime/python.exe"),
                "-u engine/host.py --desktop --bind " + a.Address + " --mode " + modeArg + " --delay " + delayArg,
                (p, line) => OnHostLine(p, line),
                p => {
                    if (host == p) {
                        var last = Get<TextBlock>("Values").Text;
                        End();
                        SetState("Audio host stopped. " + last, "Idle", "#9DA8B3");
                    }
                });
            Get<ComboBox>("Adapters").IsEnabled = false;
            Get<TextBlock>("DiagHostState").Text = "Audio host: starting…";
            Get<TextBlock>("DiagBind").Text = "Interface: " + a;
            timer.Start();
            pair.Scan();
            SetState("Opening audio host…", "Preparing", "#E5A94C");
            Log("Audio host started on " + a.Address);
        } catch {
            End();
            throw;
        }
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
            Get<TextBlock>("DiagHostState").Text = "Audio host: listening on TCP 47832 (TLS)";
            SendLevels();
            SendHost("MODE " + currentMode);
            if (muted) SendHost("MUTE 1");
            SetState("Searching for discoverable phones…", "Discovering", "#7BD8BF");
            Log("Host listening (TLS identity ready)");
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
        } else if (line.StartsWith("STREAM ")) {
            connectedStream = true;
            var info = line.Substring(7);
            Get<TextBlock>("Values").Text = info;
            var name = pendingPhone != null ? pendingPhone.Name : "Galaxy / Android";
            UpdateRoomDiagram(true, name);
            SetState("Rear speaker connected · " + currentMode, "Playing", "#56BFA2");
        } else if (line.StartsWith("Session ended:")) {
            connectedStream = false;
            UpdateRoomDiagram(false, "");
            Get<ProgressBar>("FrontMeter").Value = 0;
            Get<ProgressBar>("RearMeter").Value = 0;
            Get<TextBlock>("Values").Text = line;
            Log(line);
            SetState("Listening for a rear speaker", "Discovering", "#7BD8BF");
        }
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
            return Device.DisplayName + "  ·  " + mode + "  ·  ID " + fp;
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
        UpdateRoomDiagram(false, "");
        Get<ProgressBar>("FrontMeter").Value = 0;
        Get<ProgressBar>("RearMeter").Value = 0;
        Get<TextBlock>("FrontLevelText").Text = "0%";
        Get<TextBlock>("RearLevelText").Text = "0%";
        Get<TextBlock>("DiagHostState").Text = "Audio host: stopped";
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
