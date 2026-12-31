"""Asks every built-in direct channel for its playlist, and prints the ones that do not answer."""
import json, sys, urllib.request, concurrent.futures as cf
d = json.load(open(sys.argv[1], encoding="utf-8")); seen = {}
def walk(x):
    if isinstance(x, dict):
        u = x.get("url") or x.get("u")
        if isinstance(u, str) and u.startswith("http") and "youtu" not in u: seen.setdefault(u, x.get("name") or x.get("n") or u)
        for v in x.values(): walk(v)
    elif isinstance(x, list):
        for v in x: walk(v)
walk(d)
def ask(u):
    try:
        r = urllib.request.urlopen(urllib.request.Request(u, headers={"User-Agent": "Mozilla/5.0 (Linux; Android 11; TV)"}), timeout=20); b = r.read(4000)
        return "ok" if b"#EXTM3U" in b or r.headers.get_content_maintype() in ("video", "audio") else f"odd answer {r.headers.get('content-type')}"
    except Exception as e: return repr(e)[:110]
with cf.ThreadPoolExecutor(12) as p: res = dict(zip(seen, p.map(ask, seen)))
print("UP", sum(v == "ok" for v in res.values()), "of", len(res))
for u, v in res.items():
    if v != "ok": print("DOWN", seen[u], "|", v, "|", u[:110])
