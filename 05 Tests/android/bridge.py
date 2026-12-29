"""The Android 11 emulator never opens its debugging port on the network, as a TV does. This stands in for that port:
it speaks the same protocol to Herbcast and runs every command on the real Android underneath, through adb."""
import socket, struct, subprocess, sys, threading
C = {n: int.from_bytes(n.encode(), "little") for n in ("CNXN", "OPEN", "OKAY", "WRTE", "CLSE")}; N = {v: k for k, v in C.items()}
def serve(s, log):
    lock, run = threading.Lock(), {}
    def send(c, a, b, d=b""):
        with lock: s.sendall(struct.pack("<6I", C[c], a, b, len(d), sum(d) & 0xffffffff, C[c] ^ 0xffffffff) + d)
    def read(n):
        b = b""
        while len(b) < n:
            x = s.recv(n - len(b))
            if not x: raise EOFError
            b += x
        return b
    def out(p, me, you, ok):
        try:
            while True:
                d = p.stdout.read1(4096)
                if not d: break
                ok.clear(); send("WRTE", me, you, d); ok.wait(20)
            send("CLSE", me, you)
        except OSError: pass
    n = 100
    try:
        while True:
            c, a, b, l, _, _ = struct.unpack("<6I", read(24)); d = read(l); c = N.get(c, "?")
            if c == "CNXN": send("CNXN", 0x01000000, 4096, b"device::\0")
            elif c == "OPEN":
                cmd = d.rstrip(b"\0").decode().split(":", 1)[1]; n += 1; log(cmd[:200])
                p = subprocess.Popen(["adb", "shell", "-e", "none", "-T", cmd], stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
                ok = threading.Event(); run[n] = (p, a, ok); send("OKAY", n, a); threading.Thread(target=out, args=(p, n, a, ok), daemon=True).start()
            elif c == "WRTE" and b in run:
                p = run[b][0]
                try: p.stdin.write(d); p.stdin.flush()
                except OSError: pass
                send("OKAY", b, a)
            elif c == "OKAY" and b in run: run[b][2].set()
            elif c == "CLSE" and b in run: run.pop(b)[0].kill()
    except (EOFError, OSError): pass
    finally:
        for p, _, _ in run.values(): p.kill()
        s.close()
def start(port, log=lambda x: None):
    l = socket.socket(); l.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); l.bind(("127.0.0.1", port)); l.listen()
    def loop():
        while True:
            c, _ = l.accept(); c.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1); threading.Thread(target=serve, args=(c, log), daemon=True).start()
    threading.Thread(target=loop, daemon=True).start()
