using System;
using System.Collections.Generic;
using System.Linq;
using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Threading;

namespace SurroundLink {
 sealed class Phone {
    public string Name, Modulus, Fingerprint;
    public IPEndPoint Endpoint;
    public DateTime Seen;
    public bool Trusted;
    public override string ToString() {
        return Name + " · " + Endpoint.Address + (Trusted ? " (Trusted)" : "");
    }
 }

 sealed class Pairing : IDisposable {
    readonly UdpClient udp;
    readonly List<IPEndPoint> scanTargets = new List<IPEndPoint>();
    readonly RSACryptoServiceProvider identity;
    readonly string modulus;
    public readonly string HostFingerprint;
    public event Action<Phone> Found;
    public event Action<string, string> Approved;
    public event Action<string> Declined;
    public event Action<string> Failed;
    volatile bool closed;
    Phone selected;
    string nonce;
    DateTime expires;

    public static byte[] Bytes(string s) { return Encoding.UTF8.GetBytes(s); }
    static string Hash(string s) {
        using (var h = SHA256.Create())
            return BitConverter.ToString(h.ComputeHash(Bytes(s))).Replace("-", "");
    }
    public static string Fingerprint(string key) { return Hash(key); }

    static RSACryptoServiceProvider Public(string key) {
        var n = Convert.FromBase64String(key);
        if (n.Length != 256) throw new FormatException("Invalid discovery key");
        var rsa = new RSACryptoServiceProvider();
        rsa.PersistKeyInCsp = false;
        rsa.ImportParameters(new RSAParameters { Modulus = n, Exponent = new byte[] { 1, 0, 1 } });
        return rsa;
    }

    public Pairing(IPAddress local, IPAddress mask, IEnumerable<IPAddress> gateways = null) {
        var csp = new CspParameters(24) { KeyContainerName = "STC.SurroundLink.Pairing.v1" };
        identity = new RSACryptoServiceProvider(2048, csp);
        modulus = Convert.ToBase64String(identity.ExportParameters(false).Modulus);
        HostFingerprint = Hash(modulus);

        var broadcast = new IPAddress(local.GetAddressBytes().Zip(mask.GetAddressBytes(), (a, b) => (byte)(a | ~b)).ToArray());
        var seen = new HashSet<IPAddress> { broadcast };
        scanTargets.Add(new IPEndPoint(broadcast, 47834));
        if (gateways != null) {
            foreach (var gw in gateways) {
                if (gw != null && gw.AddressFamily == AddressFamily.InterNetwork && !IPAddress.IsLoopback(gw) && seen.Add(gw))
                    scanTargets.Add(new IPEndPoint(gw, 47834));
            }
        }

        udp = new UdpClient(new IPEndPoint(local, 0));
        udp.EnableBroadcast = true;
        new Thread(Receive) { IsBackground = true }.Start();
    }

    public void Scan() {
        foreach (var target in scanTargets) {
            try { Send("SLD1", target); }
            catch (SocketException) { }
        }
    }

    void Send(string msg, IPEndPoint dest) {
        var b = Bytes(msg);
        udp.Send(b, b.Length, dest);
    }

    string Sign(string body) {
        return body + "|" + Convert.ToBase64String(identity.SignData(Bytes(body), "SHA256"));
    }

    public string Invite(Phone phone) {
        selected = phone;
        nonce = Guid.NewGuid().ToString("N");
        expires = DateTime.UtcNow.AddSeconds(60);
        var name = Convert.ToBase64String(Bytes(Environment.MachineName));
        Send(Sign("OFFER|" + name + "|" + modulus + "|" + phone.Modulus + "|" + nonce), phone.Endpoint);
        return Hash(modulus + "|" + phone.Modulus + "|" + nonce).Substring(0, 8);
    }

    public void Cancel() {
        selected = null;
        nonce = null;
    }

    public void Release(string ticket, string expectedNonce) {
        if (selected == null || expectedNonce != nonce || DateTime.UtcNow > expires)
            throw new InvalidOperationException("Invitation expired. Select the phone again.");
        using (var rsa = Public(selected.Modulus)) {
            var encrypted = Convert.ToBase64String(rsa.Encrypt(Bytes(ticket), true));
            Send(Sign("KEY|" + nonce + "|" + encrypted), selected.Endpoint);
        }
        nonce = null;
    }

    void Receive() {
        while (!closed) {
            try {
                IPEndPoint from = new IPEndPoint(IPAddress.Any, 0);
                var data = udp.Receive(ref from);
                if (data.Length > 3500) continue;
                var parts = Encoding.UTF8.GetString(data).Split('|');
                if (parts.Length == 3 && parts[0] == "PHONE" && parts[2].Length == 344) {
                    using (Public(parts[2])) { }
                    var name = Encoding.UTF8.GetString(Convert.FromBase64String(parts[1]));
                    if (name.Length < 1 || name.Length > 80 || name.Any(char.IsControl)) continue;
                    var fp = Hash(parts[2]);
                    if (Found != null)
                        Found(new Phone { Name = name, Modulus = parts[2], Fingerprint = fp, Endpoint = from, Seen = DateTime.UtcNow });
                } else if (parts.Length == 3 && parts[0] == "ACCEPT" && selected != null && from.Equals(selected.Endpoint) && parts[1] == nonce && DateTime.UtcNow < expires) {
                    using (var rsa = Public(selected.Modulus)) {
                        if (rsa.VerifyData(Bytes("ACCEPT|" + nonce), "SHA256", Convert.FromBase64String(parts[2])) && Approved != null)
                            Approved(parts[1], selected.Fingerprint);
                    }
                } else if (parts.Length == 3 && parts[0] == "REJECT" && selected != null && from.Equals(selected.Endpoint) && parts[1] == nonce && DateTime.UtcNow < expires) {
                    using (var rsa = Public(selected.Modulus)) {
                        if (rsa.VerifyData(Bytes("REJECT|" + nonce), "SHA256", Convert.FromBase64String(parts[2]))) {
                            var phoneName = selected.Name;
                            nonce = null;
                            selected = null;
                            if (Declined != null) Declined(phoneName);
                        }
                    }
                }
            } catch (SocketException e) {
                if (!closed && Failed != null) Failed(e.Message);
                return;
            } catch (ObjectDisposedException) {
                return;
            } catch (FormatException) {
            } catch (CryptographicException) {
            }
        }
    }

    public void Dispose() {
        closed = true;
        udp.Close();
        identity.Dispose();
    }
 }
}
