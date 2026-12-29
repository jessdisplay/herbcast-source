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
        for m in('freeze','cut'):
            for what,js,want in(('channel',"tune(chan('comet'))",'channel comet'),('app',"open(apps[0])",'com.netflix'),('find',"tx({do:'find',text:'bluey'})",'q=bluey'),('text',"tx({do:'text',text:'hello'})",'BTN t'),('power off',"$('#power').onclick()",'BTN k 223'),('power on',"$('#wake').onclick()",'BTN k 224')):
                await g.wait_for_function(R,timeout=20000); await g.wait_for_timeout(300); n=len(log()); link(m); await asyncio.sleep(.15); await g.evaluate(js); await asyncio.sleep(1.9 if m=='freeze' else .6); link('ok'); await asyncio.sleep(3.2); print(m.ljust(7),what.ljust(10),'happened',sum(want in l for l in log()[n:]),'time')
        n=len(log()); await asyncio.sleep(3); print('late repeats:',[l for l in log()[n:] if 'BTN' in l or 'am start' in l])
      finally: j.kill(); a.kill(); px.kill(); os.path.exists('/tmp/link') and os.remove('/tmp/link')
asyncio.run(main())
