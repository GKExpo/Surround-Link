using System;
using Windows.Devices.WiFiDirect;
using Windows.Security.Credentials;

class PrivateNetwork
{
    static readonly System.Collections.Generic.List<WiFiDirectDevice> peers = new System.Collections.Generic.List<WiFiDirectDevice>();

    static void Accept(WiFiDirectConnectionListener sender, WiFiDirectConnectionRequestedEventArgs args)
    {
        try {
            var request = args.GetConnectionRequest();
            var opening = WiFiDirectDevice.FromIdAsync(request.DeviceInformation.Id);
            opening.Completed = (operation, status) => {
                try {
                    var peer = operation.GetResults();
                    if (peer == null) return;
                    lock (peers) peers.Add(peer);
                    peer.ConnectionStatusChanged += (device, ignored) => {
                        if (device.ConnectionStatus == WiFiDirectConnectionStatus.Disconnected) {
                            lock (peers) peers.Remove(device);
                            device.Dispose();
                        }
                    };
                }
                catch (Exception ex) { Console.Error.WriteLine("Peer connection: " + ex.Message); }
                finally { request.Dispose(); operation.Close(); }
            };
        }
        catch (Exception ex) { Console.Error.WriteLine("Peer join: " + ex.Message); }
    }

    static int Main()
    {
        try
        {
            Console.Error.WriteLine("Opening Windows Wi-Fi Direct publisher...");
            var publisher = new WiFiDirectAdvertisementPublisher();
            var listener = new WiFiDirectConnectionListener();
            listener.ConnectionRequested += Accept;
            publisher.Advertisement.IsAutonomousGroupOwnerEnabled = true;
            var settings = publisher.Advertisement.LegacySettings;
            settings.IsEnabled = true;
            settings.Ssid = "SurroundLink-" + Guid.NewGuid().ToString("N").Substring(0, 6);
            settings.Passphrase = new PasswordCredential { Password = Guid.NewGuid().ToString("N").Substring(0, 16) };
            using (var ready = new System.Threading.ManualResetEvent(false))
            {
                Windows.Foundation.TypedEventHandler<WiFiDirectAdvertisementPublisher, WiFiDirectAdvertisementPublisherStatusChangedEventArgs> handler = (sender, change) => {
                    Console.Error.WriteLine("Private network: {0} ({1})", change.Status, change.Error);
                    ready.Set();
                };
                publisher.StatusChanged += handler;
                Console.Error.WriteLine("Starting legacy group owner...");
                publisher.Start();
                try
                {
                    if (!ready.WaitOne(10000) || publisher.Status != WiFiDirectAdvertisementPublisherStatus.Started)
                        return 2;
                    Console.WriteLine("SSID: {0}\nWi-Fi password: {1}", settings.Ssid, settings.Passphrase.Password);
                    Console.WriteLine("Keep this window open. Press Enter to close the network.");
                    Console.ReadLine();
                    return publisher.Status == WiFiDirectAdvertisementPublisherStatus.Started ? 0 : 2;
                }
                finally { publisher.StatusChanged -= handler; listener.ConnectionRequested -= Accept; publisher.Stop(); }
            }
        }
        catch (Exception ex) { Console.Error.WriteLine(ex.Message); return 1; }
    }
}
