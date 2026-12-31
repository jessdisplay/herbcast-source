"""The household's own path: an older Herbcast on the TV, someone opens the remote on a phone, and the published update installs itself.
Usage: autoupdate.py results-folder old1.apk[:open|:home] ...   open = Herbcast is on the TV screen, home = it is not."""
import pathlib, sys
here = pathlib.Path(__file__).parent; out = sys.argv[1]; cases = sys.argv[2:]
src = (here / "smoke.py").read_text(encoding="utf-8"); sys.argv = ["smoke.py", "", "", out]; __file__ = str(here / "smoke.py")
exec(compile(src[:src.index("# ---- the version that broke")], "smoke.py", "exec"))
def version():
    m = re.search(r"versionCode=(\d+)", sh(f"dumpsys package {APP}")); return int(m[1]) if m else 0
def play_protect():
    sh("uiautomator dump /sdcard/u.xml", 30); x = sh("cat /sdcard/u.xml", 20)
    for want in ("INSTALL ANYWAY", "More details"):
        m = re.search(r'text="' + want + r'"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', x, re.I)
        if m:
            print("    Play Protect asked:", want); a, b, c, d = map(int, m.groups()); sh(f"input tap {(a + c) // 2} {(b + d) // 2}"); return
for case in cases:
    apk, where = case.rsplit(":", 1); name = pathlib.Path(apk).stem
    print("=====", name, "Herbcast open on the TV" if where == "open" else "TV on its home screen", flush=True)
    sh(f"pm uninstall {APP}"); print("    install", install(apk, name).strip()[-60:]); old = version(); adb("logcat", "-c"); to_screen(name); time.sleep(12); shot(name + "-1-before")
    if where == "home": key(3, 6)
    end = time.time() + 240; said = []
    while time.time() < end and version() != 40:
        s = phone(wait=12)                      # the phone opens the remote and stays on it
        if s.get("said") and s["said"] not in said: said.append(s["said"]); print("    phone shows:", s["said"], flush=True)
        play_protect()
    check(f"{name} ({old}) updated itself to 5.10", version() == 40, [version(), said, [l for l in adb("logcat", "-d").splitlines() if "TVRemote" in l or "update" in l.lower() and APP in l][-4:]])
    back = until(lambda: phone(wait=2).get("phase") == "ready", 90); check(f"{name}: the phone remote came back by itself", back, phone(wait=3))
    to_screen("after " + name); time.sleep(12); im = shot(name + "-2-after-home"); check(f"{name}: Home is on the TV after the update", top() == "ScreenActivity" and lit(im) > .01, lit(im))
    for _ in range(8): key(UP, .4)
    key(RIGHT, 3); im = shot(name + "-3-after-live"); check(f"{name}: Live shows its channels after the update", top() == "ScreenActivity" and lit(im) > .02, lit(im))
b = get("/channels.json"); g = json.loads(b) if b[:1] == b"[" else []; played = []
for want in ("Al Jazeera", "DW", "France 24", "NHK World", "ABC News"):
    c = next((c for x in g for c in x["items"] if want.lower() in c["name"].lower() and c.get("url")), None)
    if not c or len(played) == 2: continue
    phone({"do": "tune", "text": c["id"]}, wait=3); until(lambda: top() == "PlayerActivity", 15); time.sleep(14); l, m = moving("live-" + re.sub(r"\W+", "-", c["name"]))
    if top() == "PlayerActivity" and l > .2 and m > .01: played.append(c["name"])
check("live channels play today", played, "none"); print("    played:", played)
bad = [r for r in results if not r[0]]; (OUT / "results.txt").write_text("\n".join(("PASS " if o else "FAIL ") + w + ("" if o else "  " + n) for o, w, n in results) + "\n")
print(f"{len(results) - len(bad)} passed, {len(bad)} failed"); sys.exit(1 if bad else 0)
