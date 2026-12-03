package online.shardul.surroundlink;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.net.*;
import android.net.wifi.WifiNetworkSpecifier;
import android.os.*;
import android.text.InputType;
import android.view.WindowManager;
import android.widget.*;

public class MainActivity extends Activity {
    private EditText ssid, password, host, ticket, trim;
    private TextView status;
    private LinearLayout layout;
    private ConnectivityManager cm;
    private ConnectivityManager.NetworkCallback callback;
    private Receiver receiver;
    private long generation;

    public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON | WindowManager.LayoutParams.FLAG_SECURE);
        cm = getSystemService(ConnectivityManager.class);
        ScrollView scroll = new ScrollView(this);
        layout = new LinearLayout(this);
        layout.setPadding(32, 32, 32, 32);
        layout.setOrientation(1);
        scroll.addView(layout);
        setContentView(scroll);
        TextView title = new TextView(this);
        title.setText("SurroundLink by STC");
        title.setTextSize(26);
        layout.addView(title);
        ssid = field("Private network name", false);
        password = field("Wi-Fi password", true);
        host = field("Laptop IPv4 address", false);
        ticket = field("Pairing ticket from laptop", true);
        trim = field("Rear delay adjustment (−200 to 500 ms)", false);
        trim.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        trim.setText("0");
        button("Join laptop private network", () -> start(true));
        button("Use current network / phone hotspot", () -> start(false));
        button("Stop", () -> { stop(); status.setText("Stopped"); });
        status = new TextView(this);
        layout.addView(status);
    }

    private EditText field(String hint, boolean secret) {
        EditText field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(hint);
        field.setSaveEnabled(false);
        if (secret) field.setInputType(129);
        layout.addView(field);
        return field;
    }

    private void button(String label, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setOnClickListener(v -> action.run());
        layout.addView(button);
    }

    private void stop() {
        generation++;
        if (receiver != null) receiver.close();
        receiver = null;
        if (callback != null) cm.unregisterNetworkCallback(callback);
        callback = null;
    }

    private void start(boolean join) {
        stop();
        final long id = generation;
        try {
            final String address = host.getText().toString().trim();
            if (!android.util.Patterns.IP_ADDRESS.matcher(address).matches() || address.contains(":"))
                throw new IllegalArgumentException("Enter the laptop IPv4 address");
            final String code = ticket.getText().toString().trim();
            final int delay = Integer.parseInt(trim.getText().toString());
            if (delay < -200 || delay > 500) throw new IllegalArgumentException("Check rear delay");
            if (!join) { connect(null, id, address, code, delay); return; }
            String permission = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.NEARBY_WIFI_DEVICES :
                    Manifest.permission.ACCESS_FINE_LOCATION;
            if (checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(new String[]{permission}, 1);
                return;
            }
            WifiNetworkSpecifier spec = new WifiNetworkSpecifier.Builder().setSsid(ssid.getText().toString())
                    .setWpa2Passphrase(password.getText().toString()).build();
            NetworkRequest req = new NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET).setNetworkSpecifier(spec).build();
            ConnectivityManager.NetworkCallback cb = new ConnectivityManager.NetworkCallback() {
                public void onAvailable(Network n) { runOnUiThread(() -> connect(n, id, address, code, delay)); }
                public void onUnavailable() { runOnUiThread(() -> end(id, "Private network unavailable or join declined")); }
                public void onLost(Network n) { runOnUiThread(() -> end(id, "Private network disconnected")); }
            };
            cm.requestNetwork(req, cb, 30000);
            callback = cb;
            status.setText("Waiting for Android network approval…");
        } catch (Exception e) { end(id, e.getMessage()); }
    }

    public void onRequestPermissionsResult(int req, String[] names, int[] results) {
        super.onRequestPermissionsResult(req, names, results);
        if (req == 1 && results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED) start(true);
        else status.setText("Wi-Fi permission required to join from the app");
    }

    private void end(long id, String msg) {
        if (generation == id) { stop(); status.setText(msg); }
    }

    private void connect(Network n, long id, String address, String code, int delay) {
        if (generation != id || receiver != null) return;
        status.setText("Connecting to " + address);
        try {
            Receiver active = new Receiver(n, msg -> runOnUiThread(() -> { if (id == generation) status.setText(msg); }));
            receiver = active;
            new Thread(() -> {
                try { active.run(address, code, delay); runOnUiThread(() -> end(id, "Stream finished")); }
                catch (Exception e) { runOnUiThread(() -> end(id, "Connection ended: " + e.getMessage())); }
                finally { active.close(); }
            }, "surround-receiver").start();
        } catch (Exception e) { end(id, e.getMessage()); }
    }

    protected void onStop() {
        if (receiver != null) { stop(); status.setText("Stopped"); }
        super.onStop();
    }

    protected void onDestroy() { stop(); super.onDestroy(); }
}
