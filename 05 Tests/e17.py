import asyncio,subprocess,os
from playwright.async_api import async_playwright
D='/home/claude/test/'
def log(): return [l for l in open('/tmp/adbd.log').read().split('\n') if l]
async def main():
    open('/tmp/allow','w').write('yes'); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL); j=subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j17.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'15'})
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':844},device_scale_factor=2)).new_page(); g.on('pageerror',lambda e:print('ERR',e)); await asyncio.sleep(3); await g.goto('http://localhost:8377/'); await g.wait_for_function("()=>st&&st.phase==='ready'&&apps.length"); await g.evaluate("go('watch')"); await g.wait_for_timeout(2500)
        r=g.locator('.row',has_text='Free TV').first; print([t.replace('\n',' / ') for t in await r.locator('.card').all_inner_texts()], await r.locator('.card').evaluate_all("l=>l.map(e=>e.getAttribute('aria-label'))"))
        await r.scroll_into_view_if_needed(); await g.wait_for_timeout(700); await g.screenshot(path='/tmp/free.png')
        for nm in ('Tubi','10','Plex'):
            n=len(log()); await g.evaluate("go('watch')"); await g.evaluate("n=>[...document.querySelectorAll('.card.get')].find(b=>b.getAttribute('aria-label')==='Add '+n+' to the TV')?.click()",nm); await g.wait_for_timeout(2500); print(nm,[l for l in log()[n:] if 'am start' in l],await g.evaluate("st.error"))
        n=len(log()); await g.evaluate("tx({do:'add',text:\"x'; reboot '\"})"); await g.wait_for_timeout(800); print('nasty:',log()[n:])
        await g.screenshot(path='/tmp/free2.png')
      finally: j.kill(); a.kill()
asyncio.run(main())
