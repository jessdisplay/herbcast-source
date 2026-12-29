import asyncio,subprocess,os
from playwright.async_api import async_playwright
D='/home/claude/test/'
def log(): return [l for l in open('/tmp/adbd.log').read().split('\n') if l]
async def main():
    open('/tmp/allow','w').write('yes'); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL); j=subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j16.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'12'})
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':800})).new_page(); await asyncio.sleep(3); await g.goto('http://localhost:8377/'); await g.wait_for_function("()=>st&&st.phase==='ready'"); await g.evaluate("go('remote')"); n=len(log())
        async def press(): await g.locator('#pad').click(position={'x':170,'y':150}); await g.locator('[data-key="4"]').click(); await g.locator('[data-hold="24"]').first.click(); await g.wait_for_timeout(500)
        await press(); print('home:',log()[n:]); n=len(log()); await g.evaluate("tx({do:'open',text:'au.com.kayosports.tv'})"); await g.wait_for_timeout(2500); await press(); print('Kayo:',log()[n:])
      finally: j.kill(); a.kill()
asyncio.run(main())
