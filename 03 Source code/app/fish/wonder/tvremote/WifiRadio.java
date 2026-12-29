package fish.wonder.tvremote;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.DhcpInfo;
import android.net.NetworkInfo;
import android.net.wifi.WifiManager;
import android.util.Log;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;

@SuppressWarnings("deprecation")
final class WifiRadio implements KeepAlive.Radio {
    private final WifiManager wifi;
    private final ConnectivityManager net;

    WifiRadio(Context c) {
        wifi = (WifiManager) c.getSystemService(Context.WIFI_SERVICE);
        net = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    public boolean wired() {
        NetworkInfo n = net.getActiveNetworkInfo();
        return n != null && n.isConnected() && n.getType() == ConnectivityManager.TYPE_ETHERNET;
    }

    public boolean reaches() {
        DhcpInfo d = wifi == null ? null : wifi.getDhcpInfo();
        if (Net.ip().isEmpty() || d == null || d.gateway == 0) return false;
        int g = d.gateway;
        try {
            InetAddress router = InetAddress.getByAddress(new byte[] {(byte) g, (byte) (g >> 8), (byte) (g >> 16), (byte) (g >> 24)});
            if (router.isReachable(1500)) return true;
            for (int port : new int[] {53, 80, 443}) {
                try (Socket s = new Socket()) {
                    s.connect(new InetSocketAddress(router, port), 1200);
                    return true;
                } catch (ConnectException e) {
                    if (String.valueOf(e.getMessage()).contains("refused")) return true; // it said no, so it is there
                } catch (IOException e) {
                    // no answer on this port
                }
            }
        } catch (IOException e) {
            Log.i("TVRemote", "router check", e);
        }
        return false;
    }

    public void rejoin() {
        if (wifi != null) wifi.reconnect();
    }

    public void power(boolean on) {
        if (wifi != null) wifi.setWifiEnabled(on);
    }
}
