"""Herbcast on a real Android system: the broken 5.9.4 first, then this build installed over it.
Usage: smoke.py new.apk old.apk results-folder. Needs one emulator with adb, pillow and websockets, ffmpeg."""
import asyncio, http.server, json, os, pathlib, re, subprocess, sys, threading, time
import websockets
from PIL import Image
NEW, OLD, OUT = sys.argv[1], sys.argv[2], pathlib.Path(sys.argv[3]); OUT.mkdir(parents=True, exist_ok=True)
APP = "fish.wonder.tvremote"; results = []
def adb(*a, t=90, raw=False):
    try: r = subprocess.run(["adb", *a], capture_output=True, timeout=t)
    except subprocess.TimeoutExpired: return b"" if raw else "TIMEOUT"
    return r.stdout if raw else (r.stdout + r.stderr).decode("utf-8", "replace")
sh = lambda c, t=90: adb("shell", c, t=t)
def check(what, ok, note=""):
    results.append((bool(ok), what, str(note)[:300])); print("PASS" if ok else "FAIL", what, "" if ok else str(note)[:300], flush=True); return ok
def top():
    m = re.search(r"(?:mResumedActivity|topResumedActivity|ResumedActivity)[^\n]*?" + re.escape(APP) + r"/\.?(\w+)", sh("dumpsys activity activities"))
    return m[1] if m else ""
def until(f, t, gap=1.5):
    end = time.time() + t
    while time.time() < end:
        x = f()
        if x: return x
        time.sleep(gap)
    return f()
def shot(name):
    p = OUT / (name + ".png")
    for _ in range(3):
        b = adb("exec-out", "screencap", "-p", raw=True)
        if b[:4] == b"\x89PNG":
            p.write_bytes(b); return Image.open(p).convert("RGB")
        time.sleep(2)
    raise SystemExit("no picture from the TV")
def lit(im):
    """The share of the screen, without its top edge, that is not near black."""
    w, h = im.size; s = im.crop((0, h // 20, w, h)).resize((320, 180)).convert("L"); return sum(p > 40 for p in s.getdata()) / (320 * 180)
key = lambda k, wait=1.0: (sh("input keyevent " + str(k)), time.sleep(wait))
UP, DOWN, LEFT, RIGHT, OK, BACK = 19, 20, 21, 22, 23, 4
def install(apk):
    if "TIMEOUT" in adb("push", apk, "/data/local/tmp/h.apk", t=120): return "TIMEOUT push"
    return sh("pm install -r -g /data/local/tmp/h.apk", 200)
def launch(): sh(f"am force-stop {APP}"); sh(f"am start -n {APP}/.MainActivity")
def page_errors(): return [l for l in adb("logcat", "-d", "-s", "chromium:*").splitlines() if "CONSOLE" in l and re.search(r"Uncaught|SyntaxError|TypeError|ReferenceError", l)]

async def ask(*msgs, wait=2.0):
    """Talks to the app the way the phone page does."""
    got = {}
    async with websockets.connect("ws://127.0.0.1:8377/ws", max_size=None, proxy=None) as w:
        for m in msgs: await w.send(json.dumps(m))
        end = time.time() + wait
        while time.time() < end:
            try: x = json.loads(await asyncio.wait_for(w.recv(), max(.1, end - time.time())))
            except asyncio.TimeoutError: break
            if "state" in x: got.update(x["state"])
            if "say" in x: got["said"] = x["say"]
    return got
def phone(*m, wait=2.0):
    try: return asyncio.run(ask(*m, wait=wait))
    except Exception as e: return {"error": repr(e)}
def get(path):
    import urllib.request
    try: return urllib.request.build_opener(urllib.request.ProxyHandler({})).open("http://127.0.0.1:8377" + path, timeout=20).read()
    except Exception as e: return ("ERROR " + repr(e)).encode()
def moving(name):
    """Two pictures two seconds apart: a playing channel is on screen, and it changes."""
    a = shot(name); time.sleep(2.5); b = shot(name + "-later"); d = [abs(x - y) for x, y in zip(a.resize((160, 90)).convert("L").getdata(), b.resize((160, 90)).convert("L").getdata())]
    return lit(b), sum(x > 12 for x in d) / len(d)

print(sh("getprop ro.build.version.release").strip(), sh("getprop ro.product.model").strip(), sh("wm size").strip(), "| web view:", (re.search(r"Current WebView package[^\n]*", sh("dumpsys webviewupdate")) or [""])[0], flush=True)
adb("root", t=30); time.sleep(3); adb("wait-for-device", t=60); sh("settings put global stay_on_while_plugged_in 3; svc power stayon true; input keyevent 82")
# the household's TV has USB debugging allowed over its own network port; an emulator starts with that port closed
sh("settings put global verifier_verify_adb_installs 0; settings put global package_verifier_enable 0; settings put global adb_enabled 1; settings put global development_settings_enabled 1")
print("before", sh("getprop ro.adb.secure; getprop service.adb.tcp.port; (ss -ltn || netstat -ltn) 2>/dev/null | grep 5555").split(), adb("devices").split("\n")[1:3])
print("tcpip", adb("tcpip", "5555", t=30).strip()); time.sleep(5); print("wait", adb("wait-for-device", t=60).strip(), adb("devices").split("\n")[1:3])
print("after", sh("getprop service.adb.tcp.port; (ss -ltn || netstat -ltn) 2>/dev/null | grep 5555").split(), flush=True)
adb("forward", "tcp:8377", "tcp:8377")
def allow():
    """Says yes when the TV asks about USB debugging, the way a person with the remote does."""
    for _ in range(3):
        phone({"do": "pair"}, wait=4); sh("uiautomator dump /sdcard/u.xml", 30); x = sh("cat /sdcard/u.xml")
        for want in ("Always allow", "Allow", "ALLOW", "OK"):
            m = re.search(r'text="' + want + r'[^"]*"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x)
            if m: a, b, c, d = map(int, m.groups()); sh(f"input tap {(a + c) // 2} {(b + d) // 2}"); time.sleep(1)
        if phone(wait=3).get("phase") == "ready": return True

def to_screen(label):
    launch(); a = until(lambda: top() == "ScreenActivity" and "ScreenActivity", 60)
    if not a and label == "new" and phone(wait=3).get("phase") in ("setup", "pairing"): shot("0-allow-question"); allow(); launch(); a = until(lambda: top() == "ScreenActivity" and "ScreenActivity", 40)
    if not a:
        print(label, "stopped at", top(), get("/hello")[:200], phone(wait=3)); shot(label + "-setup")
        sh(f"am start -n {APP}/.ScreenActivity"); a = until(lambda: top() == "ScreenActivity" and "ScreenActivity", 20)
    return a
# ---- the version that broke
print("old:", install(OLD).strip()[-120:]); adb("logcat", "-c"); to_screen("old"); time.sleep(20); im = shot("1-old-version"); e = page_errors()
check("the old version shows the fault: its page has a script error", e, "no error found"); print("   ", (e or [""])[-1][-220:], "| lit", round(lit(im), 4))
# ---- this build, over it
r = install(NEW); check("installs over the old version, keeping its data", "Success" in r, r[-250:])
v = re.search(r"versionCode=(\d+).*?\n?.*?versionName=(\S+)", sh(f"dumpsys package {APP}"), re.S); print("   now", v and v.groups())
adb("logcat", "-c"); check("starts and opens the TV screen", to_screen("new"), top())
ready = until(lambda: phone(wait=2).get("phase") == "ready", 40); check("the phone side reaches the TV (remote is ready)", ready, phone(wait=3))
g = until(lambda: (lambda b: b[:1] == b"[" and json.loads(b))(get("/channels.json")), 30) or []
check("the app hands out its channel list", len(g) > 5 and sum(len(x["items"]) for x in g) > 100, [x.get("name") for x in g][:4]); print("    groups", len(g), "channels", sum(len(x["items"]) for x in g))
time.sleep(12); home = shot("2-home"); check("Home is not black", top() == "ScreenActivity" and lit(home) > .01, lit(home))
for _ in range(8):
    key(UP, .4)
key(RIGHT, 2.5); live = shot("3-live"); check("Live shows its channels", top() == "ScreenActivity" and lit(live) > .02, lit(live))
key(DOWN); key(DOWN); key(DOWN, 1.5); shot("4-live-another-group"); a = Image.open(OUT / "3-live.png").convert("L").resize((160, 90)); b = Image.open(OUT / "4-live-another-group.png").convert("L").resize((160, 90))
check("the remote moves around Live", top() == "ScreenActivity" and sum(abs(x - y) > 12 for x, y in zip(a.getdata(), b.getdata())) > 60)
key(RIGHT); key(RIGHT, 1.5); shot("5-live-channel-chosen")
# ---- a test stream made here, added as a playlist the way a household would
www = OUT / "www"; www.mkdir(exist_ok=True)
subprocess.run(["ffmpeg", "-y", "-v", "error", "-f", "lavfi", "-i", "testsrc2=s=640x360:r=25:d=90", "-f", "lavfi", "-i", "sine=440:d=90", "-c:v", "libx264", "-profile:v", "baseline", "-pix_fmt", "yuv420p", "-g", "50", "-c:a", "aac", "-hls_time", "2", "-hls_list_size", "0", "-f", "hls", str(www / "t.m3u8")], check=True)
(www / "list.m3u").write_text("#EXTM3U\n" + "".join(f'#EXTINF:-1 group-title="Test",{n}\nhttp://10.0.2.2:8399/t.m3u8?{i}\n' for i, n in enumerate(["Herbcast test picture", "Pittsburgh Penguins test", "Snake test"])))
class Quiet(http.server.SimpleHTTPRequestHandler):
    def __init__(s, *a): super().__init__(*a, directory=str(www))
    def log_message(s, *a): pass
threading.Thread(target=http.server.ThreadingHTTPServer(("0.0.0.0", 8399), Quiet).serve_forever, daemon=True).start()
said = phone({"do": "list", "text": "http://10.0.2.2:8399/list.m3u"}, wait=8); b = get("/channels.json"); g = json.loads(b) if b[:1] == b"[" else []; mine = [c for x in g if x.get("link") for c in x["items"]]
check("a playlist can be added from the phone", len(mine) == 3, said); check("Sport + Wildlife fills from it", any(x.get("smart") for x in g), [x["name"] for x in g][:4])
if mine:
    phone({"do": "tune", "text": mine[0]["id"]}, wait=3); check("choosing a channel opens the player", until(lambda: top() == "PlayerActivity", 25), top()); time.sleep(8)
    l, m = moving("6-test-stream"); check("the test stream really plays: a picture, and it moves", top() == "PlayerActivity" and l > .2 and m > .01, (l, m))
    key(BACK, 3); check("Back returns to the TV screen", until(lambda: top() == "ScreenActivity", 15), top()); time.sleep(2); im = shot("7-back-from-channel"); check("the TV screen is still there after a channel", lit(im) > .02, lit(im))
# ---- the free channels that ship with the app, over the internet
played = []
for want in ("Al Jazeera", "DW", "France 24", "NHK World", "CGTN Documentary", "ABC News"):
    c = next((c for x in g for c in x["items"] if want.lower() in c["name"].lower() and c.get("url")), None)
    if not c or len(played) == 2: continue
    phone({"do": "tune", "text": c["id"]}, wait=3); until(lambda: top() == "PlayerActivity", 15); time.sleep(14); l, m = moving("8-free-" + re.sub(r"\W+", "-", c["name"])); print("   ", c["name"], "lit", round(l, 3), "moving", round(m, 3))
    if top() == "PlayerActivity" and l > .2 and m > .01: played.append(c["name"])
check("a built-in free channel plays over the internet", played, "none of the ones tried"); print("    played:", played)
key(BACK, 2)
e = page_errors(); check("no script errors on the TV page", not e, e[:2])
crash = [l for l in adb("logcat", "-d").splitlines() if re.search(r"FATAL EXCEPTION|ANR in " + APP, l)]; check("no crashes", not crash, crash[:3])
(OUT / "logcat.txt").write_text("\n".join(l for l in adb("logcat", "-d").splitlines() if re.search(r"TVRemote|chromium|AndroidRuntime|" + APP, l))[-200000:])
import shutil; shutil.rmtree(www, ignore_errors=True)
bad = [r for r in results if not r[0]]; (OUT / "results.txt").write_text("\n".join(("PASS " if o else "FAIL ") + w + ("" if o else "  " + n) for o, w, n in results) + "\n")
print(f"{len(results) - len(bad)} passed, {len(bad)} failed"); sys.exit(1 if bad else 0)
