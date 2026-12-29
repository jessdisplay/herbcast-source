package fish.wonder.tvremote;

import java.net.DatagramPacket;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

/** The TV's address, and a small responder that gives it the name tvremote.local. */
final class Net {
    static final String HOST = "tvremote.local";

    private static final class Lan {
        NetworkInterface nic;
        Inet4Address ip;
    }

    private static Lan lan() {
        Lan best = null;
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback() || n.isPointToPoint()) continue;
                for (InterfaceAddress a : n.getInterfaceAddresses()) {
                    if (!(a.getAddress() instanceof Inet4Address) || !a.getAddress().isSiteLocalAddress()) continue;
                    String s = n.getName();
                    boolean real = s.startsWith("wlan") || s.startsWith("eth");
                    if (best == null || real) {
                        Lan l = new Lan();
                        l.nic = n;
                        l.ip = (Inet4Address) a.getAddress();
                        best = l;
                    }
                }
            }
        } catch (Exception ignored) {
            // no network yet
        }
        return best;
    }

    static String ip() {
        Lan l = lan();
        return l == null ? "" : l.ip.getHostAddress();
    }

    static void answerForever(Platform p) {
        while (true) {
            try {
                Lan l = lan();
                if (l != null) {
                    answer(l);
                    continue;
                }
            } catch (Exception e) {
                p.log("name service", e);
            }
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                return;
            }
        }
    }

    private static void answer(Lan l) throws Exception {
        InetAddress group = InetAddress.getByName("224.0.0.251");
        try (MulticastSocket s = new MulticastSocket(5353)) {
            s.setNetworkInterface(l.nic);
            s.setTimeToLive(255);
            s.joinGroup(new InetSocketAddress(group, 5353), l.nic);
            s.setSoTimeout(15000);
            long joined = System.nanoTime();
            byte[] hello = reply(l.ip, 0, null);
            s.send(new DatagramPacket(hello, hello.length, group, 5353));
            byte[] buf = new byte[9000];
            while (true) {
                if (System.nanoTime() - joined > 60_000_000_000L) return; // join afresh: a Wi-Fi drop forgets us without a word
                DatagramPacket d = new DatagramPacket(buf, buf.length);
                try {
                    s.receive(d);
                } catch (SocketTimeoutException e) {
                    d = null;
                }
                if (d == null) {
                    Lan now = lan();
                    if (now == null || !now.ip.equals(l.ip)) return; // the router gave the TV a new address
                    continue;
                }
                int ask = asked(buf, d.getLength());
                if (ask == 0) continue;
                boolean plain = d.getPort() != 5353;
                byte[] r = reply(l.ip, plain ? (buf[0] & 255) << 8 | buf[1] & 255 : 0, plain ? HOST : null);
                if (plain || ask == 2) s.send(new DatagramPacket(r, r.length, d.getAddress(), d.getPort()));
                if (!plain) s.send(new DatagramPacket(r, r.length, group, 5353));
            }
        }
    }

    /** 0: not for us, 1: asked for our name, 2: asked for a direct answer. */
    static int asked(byte[] b, int len) {
        if (len < 12 || (b[2] & 0x80) != 0) return 0;
        int n = (b[4] & 255) << 8 | b[5] & 255, at = 12, found = 0;
        for (int q = 0; q < n; q++) {
            StringBuilder name = new StringBuilder();
            int p = at, end = -1;
            for (int hops = 0; ; ) {
                if (p >= len) return found;
                int c = b[p] & 255;
                if (c == 0) {
                    p++;
                    break;
                }
                if (c >= 192) {
                    if (p + 1 >= len || ++hops > 20) return found;
                    if (end < 0) end = p + 2;
                    p = (c & 63) << 8 | b[p + 1] & 255;
                    continue;
                }
                if (p + 1 + c > len) return found;
                if (name.length() > 0) name.append('.');
                name.append(new String(b, p + 1, c, StandardCharsets.UTF_8));
                p += c + 1;
            }
            at = end < 0 ? p : end;
            if (at + 4 > len) return found;
            int type = (b[at] & 255) << 8 | b[at + 1] & 255;
            boolean direct = (b[at + 2] & 0x80) != 0;
            at += 4;
            if (name.toString().equalsIgnoreCase(HOST) && (type == 1 || type == 28 || type == 255)) found = Math.max(found, direct ? 2 : 1);
        }
        return found;
    }

    static byte[] reply(Inet4Address ip, int id, String question) {
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        byte[] name = {8, 't', 'v', 'r', 'e', 'm', 'o', 't', 'e', 5, 'l', 'o', 'c', 'a', 'l', 0};
        put(o, id >> 8, id, 0x84, 0, 0, question == null ? 0 : 1, 0, 1, 0, 0, 0, 1);
        if (question != null) {
            o.write(name, 0, name.length);
            put(o, 0, 1, 0, 1);
            put(o, 0xC0, 12);
        } else {
            o.write(name, 0, name.length);
        }
        int flush = question == null ? 0x80 : 0;
        put(o, 0, 1, flush, 1, 0, 0, 0, 120, 0, 4);
        o.write(ip.getAddress(), 0, 4);
        put(o, 0xC0, 12, 0, 47, flush, 1, 0, 0, 0, 120, 0, 5, 0xC0, 12, 0, 1, 0x40); // there is only an IPv4 address
        return o.toByteArray();
    }

    private static void put(java.io.ByteArrayOutputStream o, int... v) { for (int x : v) o.write(x); }
}
