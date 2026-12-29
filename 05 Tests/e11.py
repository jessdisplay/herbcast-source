import asyncio,subprocess
from playwright.async_api import async_playwright
D='/home/claude/test/'
async def main():
    async def slam(r,w): await r.read(10); w.close()
    s=await asyncio.start_server(slam,'0.0.0.0',6466)
    j=subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t7:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jcfg6'],stdout=open(D+'j11.out','w'),stderr=subprocess.STDOUT,cwd=D)
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':760})).new_page(); await asyncio.sleep(9); await g.goto('http://localhost:8377/'); await g.wait_for_timeout(2500)
        for _ in range(3): print(await g.inner_text('#hush')); print('--'); await g.wait_for_timeout(5200)
        await g.screenshot(path=D+'s3/why.png'); s.close(); await asyncio.sleep(1)
        t=subprocess.Popen(['python3','mocktv.py','12'],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL,cwd=D); await g.wait_for_function("()=>st&&st.phase==='ready'",timeout=20000); print('recovered on a TLS 1.2 TV:',await g.inner_text('#title')); t.kill()
      finally: j.kill()
asyncio.run(main())
