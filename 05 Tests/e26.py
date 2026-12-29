# featured: pictures and titles arrive, are kept, survive YouTube going away; tapping one plays it
import asyncio,subprocess,os,json
from playwright.async_api import async_playwright
D='/home/claude/test/'
def log(): return [l for l in open('/tmp/adbd.log').read().split('\n') if l]
async def main():
    for f in('/tmp/playing','/tmp/asleep',D+'jc13/fresh.json',D+'jc13/off.json',D+'jc13/youtube.txt'):
        if os.path.exists(f): os.remove(f)
    open('/tmp/allow','w').write('yes'); y=subprocess.Popen(['python3','ytmock.py'],cwd=D); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL)
    J=lambda yt:subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j26.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'20','YT':yt,'CALM':'40'}); j=J('http://localhost:8397/')
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':844},device_scale_factor=2)).new_page(); g.on('pageerror',lambda e:print('ERR',e)); await asyncio.sleep(3); await g.goto('http://localhost:8377/'); await g.wait_for_function("()=>st&&st.phase==='ready'&&guide.length"); await g.evaluate("go('live')"); await g.wait_for_function("()=>guide.flatMap(x=>x.items).some(c=>c.shot)",timeout=20000)
        F="[...document.querySelectorAll('.feat')].map(e=>[e.dataset.id,e.querySelector('strong').textContent,e.querySelector('small').textContent,e.className.includes('plate')])"
        for r in await g.evaluate(F): print(r)
        print('imgs',await g.evaluate("[...document.querySelectorAll('.feat img')].slice(0,2).map(i=>i.src)"))
        await g.evaluate("document.querySelector('#best').scrollLeft=500;loadGuide()"); await g.wait_for_timeout(500); print('rail stays put',await g.evaluate("document.querySelector('#best').scrollLeft"))
        n=len(log()); await g.locator('.feat[data-id=gundam]').click(); await g.wait_for_timeout(2500); print([l for l in log()[n:] if 'am start' in l],await g.evaluate("[st.channel,st.tuning,$('#title').textContent,document.querySelector('.feat.on').dataset.id]"))
        j.kill(); j.wait(); os.utime(D+'jc13/fresh.json',(1,1)); j=J('http://localhost:1/'); await g.wait_for_timeout(6000); print('YouTube gone, pictures kept:',sum(1 for r in await g.evaluate("guide.flatMap(x=>x.items).filter(c=>c.shot)")))
        for w in(320,360,430): await g.set_viewport_size({'width':w,'height':740}); await g.evaluate("go('live')"); await g.wait_for_timeout(200); print(w,'overflow',await g.evaluate("[document.documentElement.scrollWidth>innerWidth,document.querySelector('#guide').scrollWidth>document.querySelector('#guide').clientWidth]"))
        await g.fill('#cq','disney'); print(await g.locator('.chan span').all_inner_texts())
      finally: j.kill(); a.kill(); y.kill()
asyncio.run(main())
