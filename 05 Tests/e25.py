# tries to break the remote. Every press is numbered by order; counts what reaches the TV and how fast.
import asyncio,subprocess,os,time,signal,json,statistics as S
from playwright.async_api import async_playwright
import websockets
D='/home/claude/test/'
def log(): return [l for l in open('/tmp/adbd.log').read().split('\n') if l]
def btn(c): return sum(l==f'BTN p {c} 3' for l in log())
link=lambda m:open('/tmp/link','w').write(m)
async def main():
    for f in('/tmp/stuck','/tmp/link','/tmp/playing','/tmp/asleep'):
        if os.path.exists(f): os.remove(f)
    open('/tmp/allow','w').write('yes')
    adb=lambda:subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL); a=adb(); px=subprocess.Popen(['python3','proxy.py'],cwd=D)
    J=lambda:subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j25.out','a'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'20'}); j=J()
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':844})).new_page(); g.on('pageerror',lambda e:print('ERR',e)); await asyncio.sleep(3); await g.goto('http://localhost:8378/'); R="()=>st&&st.phase==='ready'&&!gone&&ws&&ws.readyState===1"
        await g.wait_for_function(R); await asyncio.sleep(1)
        async def tap(n,every=.25,c=20):
            for _ in range(n): await g.evaluate(f'key({c})'); await asyncio.sleep(every)
        async def wait_all(n0,n,c=20,t=20):
            t0=time.time()
            while btn(c)-n0<n and time.time()-t0<t: await asyncio.sleep(.05)
            return f'{btn(c)-n0}/{n} arrived, last one {time.time()-t0:.1f}s after the final press'
        L=[]
        for _ in range(40):
            n=btn(20); t=time.time(); await g.evaluate('key(20)')
            while btn(20)==n: await asyncio.sleep(.002)
            L.append((time.time()-t)*1000); await asyncio.sleep(.03)
        print(f'1 press to TV: median {S.median(L):.0f} ms, worst {max(L):.0f} ms')
        n=btn(20); await tap(3); link('freeze'); await tap(6); link('ok'); print('2 Wi-Fi freezes 1.5 s   ',await wait_all(n,9))
        await g.wait_for_function(R); n=btn(20); await tap(2); link('cut'); await tap(3); link('ok'); await tap(2); print('3 Wi-Fi drops, back     ',await wait_all(n,7))
        await g.wait_for_function(R); n=btn(20); link('freeze'); t=time.time(); await tap(2); await asyncio.sleep(.1)
        # the old connection never comes back, a new one would work
        os.kill(px.pid,signal.SIGSTOP); px2=None; os.kill(px.pid,signal.SIGCONT); link('ok'); print('4 short stall           ',await wait_all(n,2))
        await g.wait_for_function(R); n=btn(20); open('/tmp/stuck','w'); await tap(4); print('5 TV bridge hangs       ',await wait_all(n,4,t=30)); await tap(3); print('  then                  ',await wait_all(n,7,t=9)); os.remove('/tmp/stuck'); await asyncio.sleep(1)
        await g.wait_for_function(R,timeout=60000); n=btn(20); a.send_signal(signal.SIGSTOP); await tap(3); await asyncio.sleep(3); a.send_signal(signal.SIGCONT); print('6 TV freezes 4 s        ',await wait_all(n,3))
        await g.wait_for_function(R,timeout=60000); n=btn(20); j.kill(); j.wait(); await tap(2); j=J(); print('7 app killed, restarted ',await wait_all(n,2))
        await g.wait_for_function(R,timeout=60000); n=btn(21); 
        async def phone(k):
            async with websockets.connect('ws://localhost:8377/ws',origin='http://localhost:8377') as w:
                async def drain():
                    try:
                        async for _ in w: pass
                    except Exception: pass
                d=asyncio.create_task(drain())
                for i in range(60): await w.send(json.dumps({'do':'key','key':21,'dir':3})); await asyncio.sleep(.02)
                await asyncio.sleep(1.5); d.cancel()
        await asyncio.gather(*[phone(k) for k in range(6)]); print('8 six phones at once    ',await wait_all(n,360,21))
        async def nasty(m):
            try:
                async with websockets.connect('ws://localhost:8377/ws',origin='http://localhost:8377') as w: await w.send(m); await asyncio.sleep(.2)
            except Exception: pass
        for m in('{','[]','x'*70000,'{"do":"key","key":"abc"}','{"do":"key","key":99999}','{"do":"tune"}','{"do":"list","text":"'+'a'*5000+'"}',b'\x00\xff'): await nasty(m)
        n=btn(20); await tap(2); print('9 after rubbish messages',await wait_all(n,2))
        print('phase',await g.evaluate('st.phase'),[l for l in log() if 'ERROR' in l][-2:])
      finally: j.kill(); a.send_signal(signal.SIGCONT); a.kill(); px.kill(); [os.remove(f) for f in('/tmp/link','/tmp/stuck') if os.path.exists(f)]
asyncio.run(main())
