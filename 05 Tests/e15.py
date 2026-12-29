import asyncio,subprocess,os
from playwright.async_api import async_playwright
D='/home/claude/test/'
def java(v): return subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j15.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':str(v)})
async def main():
    open('/tmp/allow','w').write('yes'); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL); j=java(10)
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await b.new_page(); g.on('pageerror',lambda e:print('ERR',e)); await asyncio.sleep(3); await g.goto('http://localhost:8377/'); await g.wait_for_timeout(1500); print('built',await g.evaluate('built'),await g.evaluate("document.querySelector('#about-app').textContent"))
        await g.evaluate("window.zz=1"); j.kill(); j.wait(); j=java(15)
        for i in range(5):
            await g.wait_for_timeout(1000); print(i,await g.evaluate("[window.zz,built,!!st,gone?1:0,ws&&ws.readyState]"))
      finally: j.kill(); a.kill()
asyncio.run(main())
