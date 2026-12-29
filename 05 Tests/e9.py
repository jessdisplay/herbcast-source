import asyncio,subprocess,time,os
from playwright.async_api import async_playwright
D='/home/claude/test/'
def link(m): open('/tmp/link','w').write(m)
def log(): return open(D+'tv/log.txt').read()
def tv(): return subprocess.Popen(['python3','mocktv.py'],stdout=open(D+'tv.out','w'),stderr=subprocess.STDOUT,cwd=D)
async def main():
    link('ok'); t=tv(); await asyncio.sleep(1)
    j=subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t7:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jcfg6'],stdout=open(D+'j9.out','w'),stderr=subprocess.STDOUT,cwd=D)
    x=subprocess.Popen(['python3','proxy.py'],cwd=D); await asyncio.sleep(3)
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); er=[]; g=await (await b.new_context(viewport={'width':390,'height':800})).new_page(); g.on('pageerror',lambda e:er.append(str(e)))
        await g.goto('http://localhost:8378/'); await g.wait_for_timeout(1500); ph=await g.evaluate('st&&st.phase'); print('phase',ph)
        if ph=='setup':
            await g.get_by_text('Show the code').click(); await g.locator('#code').wait_for(); await g.wait_for_timeout(400); await g.fill('#code',open(D+'tv/code.txt').read().strip())
        R="()=>st&&st.phase==='ready'&&!gone"; await g.wait_for_function(R,timeout=20000); await g.evaluate("go('remote')")
        lost=lambda:g.evaluate("!document.querySelector('#setup').hidden")
        for mode,secs in(('cut',2),('cut',5),('freeze',3),('freeze',12)):
            n=log().count('key 23') if 'key 23' in log() else len(log()); await asyncio.sleep(1); a=len(log())
            link(mode); await g.wait_for_timeout(secs*1000-500); L=await lost()
            if not L: await g.locator('#pad').click(position={'x':170,'y':150})
            ti=await g.inner_text('#title'); await g.wait_for_timeout(500); link('ok'); t0=time.time(); await g.wait_for_function(R,timeout=20000); back=time.time()-t0; await g.wait_for_timeout(700)
            print(mode,secs,'s | lost screen:',L,'| title:',repr(ti),'| back after %.1fs'%back,'| TV got:',log()[a:].strip().replace('\n',' ; ')[-160:])
        t.kill(); t.wait(); await asyncio.sleep(3); a=len(log()); await g.wait_for_timeout(1500); await g.screenshot(path='/home/claude/test/s3/off.png'); print('down:',await g.inner_text('#title'),'|',await g.inner_text('#hush')); t2=tv(); t0=time.time(); await g.wait_for_function("()=>st&&st.phase==='ready'",timeout=30000); print('TV service restarted, back after %.1fs'%(time.time()-t0)); t2.kill()
        print('errors',er)
      finally:
        for q in(t,j,x): q.kill()
        try: t2.kill()
        except NameError: pass
asyncio.run(main())
