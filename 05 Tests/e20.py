import asyncio,subprocess,os
from playwright.async_api import async_playwright
D='/home/claude/test/'
def log(): return [l for l in open('/tmp/adbd.log').read().split('\n') if l]
async def main():
    for f in('/tmp/playing','/tmp/noplay','/tmp/asleep'):
        if os.path.exists(f): os.remove(f)
    open('/tmp/allow','w').write('yes'); y=subprocess.Popen(['python3','ytmock.py'],cwd=D); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL); j=subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j20.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'17','YT':'http://localhost:8397/'})
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':844},device_scale_factor=2)).new_page(); g.on('pageerror',lambda e:print('ERR',e)); await asyncio.sleep(3); await g.goto('http://localhost:8377/'); await g.wait_for_function("()=>st&&st.phase==='ready'&&apps.length&&guide.length")
        await g.locator('#tabs [data-view=live]').click(); await g.wait_for_timeout(600); print('tiles',await g.locator('.chan').count(),await g.locator('#kinds button').all_inner_texts()); await g.screenshot(path='/tmp/live1.png')
        async def tap(i,w=2600):
            n=len(log()); await g.evaluate("go('live')"); await g.locator(f'.chan[data-id={i}]').first.click(); await g.wait_for_timeout(w); print(i,[l for l in log()[n:] if 'am start' in l],'| now',await g.evaluate("[st.channel,st.tuning,st.error,document.querySelector('#title').textContent]"))
        await tap('aje'); await g.screenshot(path='/tmp/live2.png'); await tap('comet'); await tap('wildearth',4000); os.remove('/tmp/playing') if os.path.exists('/tmp/playing') else 0
        await tap('scsc',4000); await tap('rattlecam',4000); await tap('reptilepark',4000); await tap('namibia',3000)
        open('/tmp/asleep','w').close(); await tap('dw',6000)
        open('/tmp/noplay','w').close(); await tap('euronews',9500); os.remove('/tmp/noplay')
        n=len(log()); await g.evaluate("tx({do:'tune',text:\"x; reboot\"})"); await g.wait_for_timeout(700); print('nasty',log()[n:])
        await g.evaluate("go('live')"); await g.fill('#cq','snake'); await g.wait_for_timeout(200); print('search snake:',await g.locator('.chan span').all_inner_texts()); await g.fill('#cq','german'); print('german:',await g.locator('.chan span').all_inner_texts()); await g.fill('#cq','zzz'); print(await g.locator('#guide p').last.inner_text())
        await g.locator('#kinds button',has_text='Wildlife').click(); print('wildlife:',await g.locator('.chan span').all_inner_texts()); await g.locator('#kinds button').first.click(); print('last watched:',(await g.locator('.chans').first.locator('span').all_inner_texts()))
        for w in(320,360,430): await g.set_viewport_size({'width':w,'height':740}); await g.wait_for_timeout(150); print(w,'overflow',await g.evaluate("[document.documentElement.scrollWidth>innerWidth,[...document.querySelectorAll('#tabs button')].some(b=>b.scrollWidth>b.clientWidth)]"))
      finally: j.kill(); a.kill(); y.kill()
asyncio.run(main())
