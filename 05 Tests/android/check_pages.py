"""Stops a build whose pages cannot run. One bad character in tv.html leaves the TV with a black screen, and nothing else in the build notices."""
import pathlib, re, subprocess, sys, tempfile
root = pathlib.Path(sys.argv[1]); bad = 0
for name in ("tv.html", "index.html"):
    scripts = re.findall(r"<script(?:\s[^>]*)?>(.*?)</script>", (root / name).read_text(encoding="utf-8"), re.I | re.S)
    if not scripts: sys.exit(name + " has no script")
    for n, body in enumerate(scripts):
        with tempfile.NamedTemporaryFile("w", suffix=".js", encoding="utf-8") as f:
            f.write(body); f.flush()
            r = subprocess.run(["node", "--check", f.name], capture_output=True, text=True)
        print(name, "script", n, "ok" if r.returncode == 0 else "BROKEN\n" + r.stderr[:600]); bad += r.returncode != 0
sys.exit(1 if bad else 0)
