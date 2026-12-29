package fish.wonder.tvremote;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** A small client for Android's own debug bridge, used on this same TV once its owner has allowed it. */
final class Adb implements Closeable {
    static int port = 5555;

    /** The TV hasn't allowed this app yet. */
    static final class NotAllowed extends IOException {
        NotAllowed(String s) { super(s); }
    }

    static final int MAX = 4096;
    private static final int CNXN = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f, OKAY = 0x59414b4f, CLSE = 0x45534c43, WRTE = 0x45545257,
        STLS = 0x534c5453, VERSION = 0x01000000;

    private final Socket s = new Socket();
    private DataInputStream in;
    private OutputStream out;
    private final Map<Integer, Stream> streams = new HashMap<>();
    private int next = 1;
    private boolean dead;

    /** Connects. When the TV doesn't know this key and ask is given, it shows its question on screen and this waits for the answer. */
    static Adb connect(Identity me, Runnable ask, long patience) throws Exception {
        Adb a = new Adb();
        try {
            a.s.connect(new InetSocketAddress("127.0.0.1", port), 3000);
            a.s.setTcpNoDelay(true);
            a.s.setSoTimeout(8000);
            a.in = new DataInputStream(a.s.getInputStream());
            a.out = a.s.getOutputStream();
            a.send(CNXN, VERSION, MAX, "host::\0".getBytes(StandardCharsets.UTF_8));
            for (int tries = 0; ; ) {
                Msg m;
                try {
                    m = a.read();
                } catch (SocketTimeoutException | EOFException e) {
                    if (tries < 2) throw e;
                    throw new NotAllowed("The TV didn’t get a yes.");
                }
                if (m.cmd == CNXN) break;
                if (m.cmd == STLS) throw new IOException("this TV wants a newer kind of debugging");
                if (m.cmd != AUTH || m.a != 1) continue;
                if (tries == 0) {
                    a.send(AUTH, 2, 0, me.sign(m.data));
                } else if (tries == 1) {
                    if (ask == null) throw new NotAllowed("");
                    a.send(AUTH, 3, 0, (me.adbKey() + " TV-Remote\0").getBytes(StandardCharsets.UTF_8));
                    a.s.setSoTimeout((int) patience);
                    ask.run();
                } else {
                    throw new NotAllowed("The TV said no.");
                }
                tries++;
            }
            a.s.setSoTimeout(0);
            Thread t = new Thread("debug bridge") { @Override public void run() { a.pump(); } };
            t.setDaemon(true);
            t.start();
            return a;
        } catch (Exception e) {
            a.close();
            throw e;
        }
    }

    private static final class Msg {
        int cmd, a, b;
        byte[] data;
    }

    private Msg read() throws IOException {
        byte[] h = new byte[24];
        in.readFully(h);
        ByteBuffer b = ByteBuffer.wrap(h).order(ByteOrder.LITTLE_ENDIAN);
        Msg m = new Msg();
        m.cmd = b.getInt();
        m.a = b.getInt();
        m.b = b.getInt();
        int n = b.getInt();
        b.getInt();
        if (b.getInt() != ~m.cmd || n < 0 || n > 1 << 20) throw new IOException("not a debug bridge");
        m.data = new byte[n];
        in.readFully(m.data);
        return m;
    }

    private void send(int cmd, int a, int b, byte[] d) throws IOException {
        int sum = 0;
        for (byte x : d) sum += x & 255;
        ByteBuffer m = ByteBuffer.allocate(24 + d.length).order(ByteOrder.LITTLE_ENDIAN);
        m.putInt(cmd).putInt(a).putInt(b).putInt(d.length).putInt(sum).putInt(~cmd).put(d);
        synchronized (out) {
            out.write(m.array());
            out.flush();
        }
    }

    private void pump() {
        try {
            while (true) {
                Msg m = read();
                Stream t;
                synchronized (streams) { t = streams.get(m.b); }
                if (t == null) {
                    if (m.cmd == WRTE || m.cmd == OKAY) send(CLSE, 0, m.a, new byte[0]);
                    continue;
                }
                synchronized (t) {
                    if (m.cmd == OKAY) {
                        t.remote = m.a;
                        t.clear = true;
                    } else if (m.cmd == WRTE) {
                        t.got.write(m.data, 0, m.data.length);
                    } else if (m.cmd == CLSE) {
                        t.closed = true;
                    }
                    t.notifyAll();
                }
                if (m.cmd == WRTE) send(OKAY, m.b, m.a, new byte[0]);
                if (m.cmd == CLSE) synchronized (streams) { streams.remove(m.b); }
            }
        } catch (IOException e) {
            close();
        }
    }

    boolean alive() { synchronized (streams) { return !dead; } }

    public void close() {
        try {
            s.close();
        } catch (IOException ignored) {
            // already gone
        }
        Stream[] all;
        synchronized (streams) {
            dead = true;
            all = streams.values().toArray(new Stream[0]);
            streams.clear();
        }
        for (Stream t : all) synchronized (t) {
            t.closed = true;
            t.notifyAll();
        }
    }

    /** One running command. */
    final class Stream implements Closeable {
        private final int id;
        private int remote;
        private boolean clear, closed;
        private final ByteArrayOutputStream got = new ByteArrayOutputStream();

        private Stream(int id) { this.id = id; }

        /** Waits until the TV has taken what was written before. */
        synchronized boolean taken(long ms) throws InterruptedException {
            for (long end = System.nanoTime() + ms * 1_000_000L; !clear && !closed; wait(100)) if (System.nanoTime() > end) return false;
            return !closed;
        }

        synchronized void write(byte[] d) throws IOException, InterruptedException {
            if (!taken(4000) && !closed) throw new IOException("the TV is stuck");
            if (closed) throw new IOException("the TV ended the command");
            clear = false;
            send(WRTE, id, remote, d);
        }

        /** Everything printed so far, once it holds this text or the command ends. */
        synchronized String await(String text, long ms) throws InterruptedException {
            for (long end = System.nanoTime() + ms * 1_000_000L; !closed && (text == null || !got.toString().contains(text)); ) {
                long left = (end - System.nanoTime()) / 1_000_000L;
                if (left <= 0) break;
                wait(left);
            }
            return new String(got.toByteArray(), StandardCharsets.UTF_8);
        }

        synchronized boolean open() { return !closed; }

        public void close() {
            synchronized (this) {
                if (closed) return;
                closed = true;
            }
            synchronized (streams) { streams.remove(id); }
            try {
                send(CLSE, id, remote, new byte[0]);
            } catch (IOException ignored) {
                // the connection went first
            }
        }
    }

    Stream open(String command) throws IOException {
        Stream t;
        synchronized (streams) {
            if (dead) throw new IOException("the debug bridge closed");
            t = new Stream(next++);
            streams.put(t.id, t);
        }
        send(OPEN, t.id, 0, ("exec:" + command + "\0").getBytes(StandardCharsets.UTF_8));
        return t;
    }

    /** Whether the TV still answers at all. */
    boolean answers(long ms) throws InterruptedException {
        try (Stream t = open("echo ok")) {
            return t.await("ok", ms).contains("ok");
        } catch (IOException e) {
            return false;
        }
    }

    /** Runs a command and returns what it printed. */
    String run(String command, long ms) throws IOException, InterruptedException {
        try (Stream t = open(command)) {
            return t.await(null, ms);
        }
    }
}
