using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Security.Cryptography;
using System.Text;

namespace SurroundLink {
 sealed class TrustedDevice {
    public string Fingerprint;
    public string Name;
    public string Alias;
    public DateTime LastSeenUtc;
    public bool AutoConnect;
    public string BluetoothAddress = "";
    public Dictionary<string, double> CalibrationOffsets = new Dictionary<string, double>(StringComparer.OrdinalIgnoreCase);
    public string DisplayName { get { return string.IsNullOrWhiteSpace(Alias) ? Name : Alias; } }
 }

 sealed class TrustedStore {
    static readonly byte[] Entropy = Encoding.UTF8.GetBytes("STC.SurroundLink.TrustedStore.v1");
    readonly string filePath;
    readonly List<TrustedDevice> devices = new List<TrustedDevice>();

    public TrustedStore() {
        var dir = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
            "STC", "SurroundLink");
        Directory.CreateDirectory(dir);
        filePath = Path.Combine(dir, "trusted.dat");
        Load();
    }

    public IReadOnlyList<TrustedDevice> All { get { return devices.AsReadOnly(); } }

    public TrustedDevice Find(string fingerprint) {
        if (string.IsNullOrEmpty(fingerprint)) return null;
        return devices.FirstOrDefault(d => string.Equals(d.Fingerprint, fingerprint, StringComparison.OrdinalIgnoreCase));
    }

    public void Upsert(string fingerprint, string name, bool autoConnect) {
        if (string.IsNullOrEmpty(fingerprint)) return;
        var existing = Find(fingerprint);
        if (existing != null) {
            existing.Name = name ?? existing.Name;
            existing.LastSeenUtc = DateTime.UtcNow;
            existing.AutoConnect = autoConnect;
        } else {
            devices.Add(new TrustedDevice {
                Fingerprint = fingerprint,
                Name = string.IsNullOrWhiteSpace(name) ? "Android Speaker" : name,
                Alias = "",
                LastSeenUtc = DateTime.UtcNow,
                AutoConnect = autoConnect
            });
        }
        Save();
    }

    public void Touch(string fingerprint, string name) {
        var existing = Find(fingerprint);
        if (existing == null) return;
        if (!string.IsNullOrWhiteSpace(name)) existing.Name = name;
        existing.LastSeenUtc = DateTime.UtcNow;
        Save();
    }

    public void Rename(string fingerprint, string alias) {
        var existing = Find(fingerprint);
        if (existing == null) return;
        existing.Alias = (alias ?? "").Trim();
        Save();
    }

    public void SetAutoConnect(string fingerprint, bool autoConnect) {
        var existing = Find(fingerprint);
        if (existing == null) return;
        existing.AutoConnect = autoConnect;
        Save();
    }

    public void SetBluetoothAddress(string fingerprint, string btAddress) {
        var existing = Find(fingerprint);
        if (existing == null) return;
        existing.BluetoothAddress = (btAddress ?? "").Trim();
        Save();
    }

    public void SetCalibrationOffset(string fingerprint, string routeKey, double offsetMs) {
        var existing = Find(fingerprint);
        if (existing == null || string.IsNullOrWhiteSpace(routeKey)) return;
        existing.CalibrationOffsets[routeKey.Trim()] = offsetMs;
        Save();
    }

    public double GetCalibrationOffset(string fingerprint, string routeKey) {
        var existing = Find(fingerprint);
        if (existing == null || string.IsNullOrWhiteSpace(routeKey)) return 0.0;
        double val;
        return existing.CalibrationOffsets.TryGetValue(routeKey.Trim(), out val) ? val : 0.0;
    }

    public void ClearCalibrationOffsets(string fingerprint) {
        var existing = Find(fingerprint);
        if (existing == null) return;
        existing.CalibrationOffsets.Clear();
        Save();
    }

    public void Remove(string fingerprint) {
        if (devices.RemoveAll(d => string.Equals(d.Fingerprint, fingerprint, StringComparison.OrdinalIgnoreCase)) > 0)
            Save();
    }

    static string EncodeOffsets(Dictionary<string, double> map) {
        if (map == null || map.Count == 0) return "";
        var parts = new List<string>();
        foreach (var kv in map) {
            parts.Add(Convert.ToBase64String(Encoding.UTF8.GetBytes(kv.Key)) + "=" + kv.Value.ToString("F2", CultureInfo.InvariantCulture));
        }
        return Convert.ToBase64String(Encoding.UTF8.GetBytes(string.Join(";", parts)));
    }

    static Dictionary<string, double> DecodeOffsets(string b64) {
        var map = new Dictionary<string, double>(StringComparer.OrdinalIgnoreCase);
        if (string.IsNullOrWhiteSpace(b64)) return map;
        try {
            var raw = Encoding.UTF8.GetString(Convert.FromBase64String(b64));
            foreach (var item in raw.Split(new[] { ';' }, StringSplitOptions.RemoveEmptyEntries)) {
                var idx = item.IndexOf('=');
                if (idx <= 0) continue;
                var key = Encoding.UTF8.GetString(Convert.FromBase64String(item.Substring(0, idx)));
                double val;
                if (double.TryParse(item.Substring(idx + 1), NumberStyles.Float, CultureInfo.InvariantCulture, out val))
                    map[key] = val;
            }
        } catch { }
        return map;
    }

    void Load() {
        devices.Clear();
        if (!File.Exists(filePath)) return;
        try {
            var cipher = File.ReadAllBytes(filePath);
            var plain = ProtectedData.Unprotect(cipher, Entropy, DataProtectionScope.CurrentUser);
            var text = Encoding.UTF8.GetString(plain);
            foreach (var raw in text.Split(new[] { '\n', '\r' }, StringSplitOptions.RemoveEmptyEntries)) {
                var p = raw.Split('|');
                if (p.Length < 5) continue;
                long ticks;
                if (!long.TryParse(p[3], out ticks)) continue;
                var td = new TrustedDevice {
                    Fingerprint = p[0],
                    Name = Encoding.UTF8.GetString(Convert.FromBase64String(p[1])),
                    Alias = Encoding.UTF8.GetString(Convert.FromBase64String(p[2])),
                    LastSeenUtc = new DateTime(ticks, DateTimeKind.Utc),
                    AutoConnect = p[4] == "1",
                    BluetoothAddress = p.Length >= 6 ? Encoding.UTF8.GetString(Convert.FromBase64String(p[5])) : "",
                    CalibrationOffsets = p.Length >= 7 ? DecodeOffsets(p[6]) : new Dictionary<string, double>(StringComparer.OrdinalIgnoreCase)
                };
                devices.Add(td);
            }
        } catch (CryptographicException) {
        } catch (FormatException) {
        } catch (IOException) {
        }
    }

    void Save() {
        var sb = new StringBuilder();
        foreach (var d in devices) {
            sb.Append(d.Fingerprint).Append('|')
              .Append(Convert.ToBase64String(Encoding.UTF8.GetBytes(d.Name ?? ""))).Append('|')
              .Append(Convert.ToBase64String(Encoding.UTF8.GetBytes(d.Alias ?? ""))).Append('|')
              .Append(d.LastSeenUtc.Ticks).Append('|')
              .Append(d.AutoConnect ? "1" : "0").Append('|')
              .Append(Convert.ToBase64String(Encoding.UTF8.GetBytes(d.BluetoothAddress ?? ""))).Append('|')
              .Append(EncodeOffsets(d.CalibrationOffsets)).Append('\n');
        }
        var plain = Encoding.UTF8.GetBytes(sb.ToString());
        var cipher = ProtectedData.Protect(plain, Entropy, DataProtectionScope.CurrentUser);
        File.WriteAllBytes(filePath, cipher);
    }
 }
}
