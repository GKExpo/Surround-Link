using System;
using System.Collections.Generic;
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

    public void Remove(string fingerprint) {
        if (devices.RemoveAll(d => string.Equals(d.Fingerprint, fingerprint, StringComparison.OrdinalIgnoreCase)) > 0)
            Save();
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
                if (p.Length != 5) continue;
                long ticks;
                if (!long.TryParse(p[3], out ticks)) continue;
                devices.Add(new TrustedDevice {
                    Fingerprint = p[0],
                    Name = Encoding.UTF8.GetString(Convert.FromBase64String(p[1])),
                    Alias = Encoding.UTF8.GetString(Convert.FromBase64String(p[2])),
                    LastSeenUtc = new DateTime(ticks, DateTimeKind.Utc),
                    AutoConnect = p[4] == "1"
                });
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
              .Append(d.AutoConnect ? "1" : "0").Append('\n');
        }
        var plain = Encoding.UTF8.GetBytes(sb.ToString());
        var cipher = ProtectedData.Protect(plain, Entropy, DataProtectionScope.CurrentUser);
        File.WriteAllBytes(filePath, cipher);
    }
 }
}
