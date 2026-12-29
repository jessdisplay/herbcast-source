# taps other than buttons, made while the line is dead or down: each must happen once
import asyncio,subprocess,os,time
from playwright.async_api import async_playwright
D='/home/claude/test/'; link=lambda m:open('/tmp/link','w').write(m)
log=lambda:[l for l in open('/tmp/adbd.log').read().split('\n') if l]
async def main():
    for f in('/tmp/stuck','/tmp/link','/tmp/playing','/tmp/asleep'):
        if os.path.exists(f): os.remove(f)
    open('/tmp/allow','w').write('yes'); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL); px=subprocess.Popen(['python3','proxy.py'],cwd=D)
    j=subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j29.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'20'})
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':844})).new_page(); g.on('pageerror',lambda e:print('ERR',e)); await asyncio.sleep(3); await g.goto('http://localhost:8378/'); R="()=>st&&st.phase==='ready'&&!gone&&ws&&ws.readyState===1&&guide.length"; await g.wait_for_function(R); await asyncio.sleep(1)
        await g.wait_for_function("st&&apps.length&&ws&&ws.readyState===1",timeout=20000); await g.evaluate("go('watch')"); await g.wait_for_timeout(800)
        await g.evaluate("window.D=0;const o=drawWatch;drawWatch=()=>{D++;o()};document.querySelector('#rows').firstChild.id='keepme';document.querySelector('#watch').scrollTop=60")
        for m in('cut','freeze','cut'):
            link(m); await asyncio.sleep(2); link('ok'); await g.wait_for_function("ws&&ws.readyState===1&&!gone",timeout=20000); await asyncio.sleep(1.2)
            print(m,await g.evaluate("[D,!!document.querySelector('#keepme'),document.querySelector('#watch').scrollTop,feedRev===st.feed]"))
        await g.evaluate("appsWas='x';reconnect()"); await asyncio.sleep(2); print('changed apps redraw:',await g.evaluate("[D,!!document.querySelector('#keepme')]"))
      finally: j.kill(); a.kill(); px.kill(); os.path.exists('/tmp/link') and os.remove('/tmp/link')
asyncio.run(main())
