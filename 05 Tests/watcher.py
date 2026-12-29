# The watcher script, run for real, against stand-ins for the TV's "am" and "pm" commands.
import collections, os, re, socket, subprocess, sys, threading, time

D = '/tmp/nurse/'
real = subprocess.run(['java', '-cp', '/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar', 'fish.wonder.tvremote.N'],
                      capture_output=True, text=True).stdout
print(len(real), 'characters')
fast = real.replace('w=10;', 'w=1;').replace('w=5;', 'w=1;').replace('w=15;', 'w=1;').replace('w=120;', 'w=3;')
open(D + 'fast.sh', 'w').write(fast)
open(D + 'bin/am', 'w').write('#!/bin/dash\necho "$*" >> /tmp/nurse/log\n')
open(D + 'bin/pm', 'w').write('#!/bin/dash\n[ "$(cat /tmp/nurse/installed)" = yes ] || exit 1\necho package:x\n')
for f in ('am', 'pm'): os.chmod(D + 'bin/' + f, 0o755)
env = {**os.environ, 'PATH': D + 'bin:' + os.environ['PATH']}


class App:
    s = None

    def up(self):
        self.s = socket.socket(socket.AF_INET)
        self.s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
        self.s.bind(('0.0.0.0', 8377))
        self.s.listen(5)

    def down(self):
        if self.s: self.s.close()
        self.s = None


app = App()
log = lambda: open(D + 'log').read().split('\n')[:-1]
clear = lambda: open(D + 'log', 'w').write('')
start = lambda: subprocess.run(['dash', D + 'fast.sh'], env=env, timeout=10)
count = lambda: int(subprocess.run(['pgrep', '-fc', '^sh -c P=fish'], capture_output=True, text=True).stdout or 0)
open(D + 'installed', 'w').write('yes')

for obeys in ('broadcast', 'start'):
    clear(); app.up(); start(); time.sleep(4)
    print(f'TV obeys "{obeys}": while healthy it did', len(log()), 'things', end=' | ')
    app.down(); t = time.time()
    while time.time() - t < 20 and not any(l.startswith(obeys) for l in log()): time.sleep(.1)
    app.up(); print('brought back after', round(time.time() - t, 1), 's (test speed)', end=' | ')
    n = len(log()); time.sleep(4); print('then quiet:', len(log()) == n, dict(collections.Counter(l.split(' ')[0] for l in log())))
start(); start(); time.sleep(3); print('started 4 times in all, running now:', count())
clear(); app.down(); time.sleep(25); print('TV refuses everything for 25 s:', dict(collections.Counter(l.split(' ')[0] for l in log())), 'still trying:', count())
print('last command:', log()[-1])
open(D + 'installed', 'w').write('no'); time.sleep(6); print('app uninstalled, running now:', count())
