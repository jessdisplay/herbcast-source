# soak: random presses through random link faults. The TV must get exactly what was pressed, in order.
import asyncio,subprocess,os,time,random
from playwright.async_api import async_playwright
D='/home/claude/test/'; random.seed(7)
def got(): return [int(l.split()[2]) for l in open('/tmp/adbd.log').read().split('\n') if l.startswith('BTN p ')]
link=lambda m:open('/tmp/link','w').write(m)
async def main():
    for f in('/tmp/stuck','/tmp/link','/tmp/playing','/tmp/asleep'):
        if os.path.exists(f): os.remove(f)
    open('/tmp/allow','w').write('yes'); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL); px=subprocess.Popen(['python3','proxy.py'],cwd=D)
    j=subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j27.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'20'})
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':844})).new_page(); g.on('pageerror',lambda e:print('ERR',e)); await asyncio.sleep(3); await g.goto('http://localhost:8378/'); await g.wait_for_function("()=>st&&st.phase==='ready'"); await asyncio.sleep(1)
        n0=len(got()); sent=[]; stop=time.time()+90; faults=[]
        async def press():
            while time.time()<stop: c=random.choice([19,20,21,22,23]); sent.append(c); await g.evaluate(f'key({c})'); await asyncio.sleep(random.uniform(.08,.6))
        async def hurt():
            while time.time()<stop-4:
                await asyncio.sleep(random.uniform(1.5,5)); m=random.choice(['cut','freeze','freeze']); t=random.uniform(.2,3.2); faults.append((m,round(t,1))); link(m); await asyncio.sleep(t); link('ok')
        await asyncio.gather(press(),hurt()); await asyncio.sleep(6); r=got()[n0:]
        print(len(sent),'pressed,',len(r),'arrived,',len(faults),'faults, exactly the same order:',r==sent)
        if r!=sent:
            import difflib; [print(o) for o in difflib.SequenceMatcher(None,sent,r,autojunk=False).get_opcodes() if o[0]!='equal']
      finally: j.kill(); a.kill(); px.kill(); os.path.exists('/tmp/link') and os.remove('/tmp/link')
asyncio.run(main())
