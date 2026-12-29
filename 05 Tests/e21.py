import asyncio,subprocess,os,shutil
from playwright.async_api import async_playwright
D='/home/claude/test/'
def log(): return [l for l in open('/tmp/adbd.log').read().split('\n') if l]
async def main():
    if os.path.exists(D+'jc13/playlists.json'): os.remove(D+'jc13/playlists.json')
    open('/tmp/allow','w').write('yes'); y=subprocess.Popen(['python3','plsrv.py'],cwd=D); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL); J=lambda:subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j21.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'17'}); j=J()
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':844},device_scale_factor=2)).new_page(); g.on('pageerror',lambda e:print('ERR',e)); g.on('dialog',lambda d:print('DIALOG')); await asyncio.sleep(3); await g.goto('http://localhost:8377/'); await g.wait_for_function("()=>st&&st.phase==='ready'&&guide.length"); await g.evaluate("go('live')")
        async def add(u):
            await g.fill('#link',u); await g.locator('#own button').click(); await g.wait_for_timeout(1800); print(u[-46:].ljust(46),'->',await g.locator('#toast').inner_text(),'| lists',await g.evaluate("guide.filter(x=>x.link).map(x=>x.name+':'+x.items.length)"))
            await g.evaluate("tx({do:'clear'})")
        B='http://localhost:8396/'
        await add(B+'nature_tv.m3u'); print(await g.evaluate("JSON.stringify(guide.find(x=>x.link).items)"))
        for u in('get.php?username=x&password=y&type=m3u','paid.m3u','page.html','missing.m3u','hop','ok','big.m3u'): await add(B+u)
        await add('ftp://nope'); await add('http://u:p@h.test/a.m3u')
        await g.screenshot(path='/tmp/pl1.png')
        await g.locator('#kinds button',has_text='Big').click(); print('big shows',await g.locator('.chan').count(),await g.locator('.rest').first.inner_text()); await g.fill('#cq','channel 1999'); print('search',await g.locator('.chan').count())
        await g.fill('#cq','outback'); n=len(log()); await g.locator('.chan').first.click(); await g.wait_for_timeout(2500); print([l for l in log()[n:] if 'am start' in l],await g.evaluate("document.querySelector('#title').textContent"))
        j.kill(); j.wait(); j=J(); await g.wait_for_timeout(5000); print('after restart',await g.evaluate("guide.filter(x=>x.link).length"))
        await g.evaluate("go('live')"); await g.fill('#cq',''); await g.locator('#kinds button',has_text='Big').click(); await g.locator('#guide button.alt').click(); await g.wait_for_timeout(1200); print('removed',await g.evaluate("guide.filter(x=>x.link).map(x=>x.name)"))
      finally: j.kill(); a.kill(); y.kill()
asyncio.run(main())
