import asyncio,subprocess,time,os
from playwright.async_api import async_playwright
D='/home/claude/test/'; H='/tmp/hands'
def tv(): return subprocess.Popen(['python3','mocktv.py'],stdout=open(D+'tv.out','w'),stderr=subprocess.STDOUT,cwd=D)
def out(): return [l for l in open(D+'j10.out').read().split('\n') if l.startswith(('HANDS','direct','wake'))]
async def main():
    open(H,'w'); t=tv(); await asyncio.sleep(1)
    j=subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t7:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jcfg6'],stdout=open(D+'j10.out','w'),stderr=subprocess.STDOUT,cwd=D); await asyncio.sleep(3)
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); er=[]; g=await (await b.new_context(viewport={'width':390,'height':800})).new_page(); g.on('pageerror',lambda e:er.append(str(e)))
        await g.goto('http://localhost:8377/'); await g.wait_for_function("()=>st&&st.phase==='ready'&&!st.backup",timeout=20000); await g.evaluate("go('remote')")
        a=len(out()); await g.locator('#pad').click(position={'x':170,'y':150}); await g.wait_for_timeout(500); print('service up, backup presses:',out()[a:])
        t.kill(); t.wait(); await g.wait_for_function("()=>st&&st.backup",timeout=9000); print('service killed | title:',await g.inner_text('#title'))
        a=len(out()); await g.locator('#pad').click(position={'x':170,'y':150}); await g.locator('[data-key="4"]').click(); await g.locator('[data-hold="24"]').first.click(); await g.evaluate("tx({do:'text',text:'bluey'})"); await g.wait_for_timeout(500); print(out()[a:]); a=len(out())
        await g.evaluate("open(apps.find(a=>a.name==='Netflix'))"); await g.wait_for_timeout(1500); print(out()[a:],'| title',await g.inner_text('#title')); a=len(out())
        await g.locator('#power').click(); await g.wait_for_timeout(1800); print(out()[a:],'| on:',await g.evaluate('st.on')); a=len(out()); await g.locator('#wake').click(); await g.wait_for_timeout(1800); print(out()[a:],'| on:',await g.evaluate('st.on'))
        t=tv(); await g.wait_for_function("()=>st&&st.phase==='ready'&&!st.backup",timeout=20000); a=len(out()); await g.locator('#pad').click(position={'x':170,'y':150}); await g.wait_for_timeout(500); print('service back, backup presses:',out()[a:],'| TV log:',open(D+'tv/log.txt').read().strip().split('\n')[-1]); print('errors',er)
      finally: t.kill(); j.kill(); os.remove(H)
asyncio.run(main())
