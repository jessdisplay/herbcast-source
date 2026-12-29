import asyncio,subprocess,os,sys
from playwright.async_api import async_playwright
D='/home/claude/test/'
async def go(p,cls,strict):
    t=subprocess.Popen(['python3','mocktv.py'],stdout=open(D+'tv.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'STRICT':strict}); await asyncio.sleep(1); a=len(open(D+'tv/log.txt').read())
    j=subprocess.Popen(['java','-cp',f'/home/claude/tvapp/out/{cls}:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jcfg6'],stdout=open(D+'j12.out','w'),stderr=subprocess.STDOUT,cwd=D)
    try:
        await asyncio.sleep(12); b=await p.chromium.launch(); g=await b.new_page(); await g.goto('http://localhost:8377/'); await g.wait_for_timeout(1500)
        if await g.evaluate("st&&st.phase")=='ready': await g.evaluate("go('remote')"); await g.locator('#pad').click(position={'x':170,'y':150}); await g.wait_for_timeout(500)
        print(cls,'strict',strict,'->',await g.evaluate("[st.phase,st.error,st.why]")); print('   TV:',open(D+'tv/log.txt').read()[a:].strip().split('\n')[-5:]); await b.close()
    finally: t.kill(); j.kill(); t.wait(); j.wait()
async def main():
    async with async_playwright() as p:
        for c,s in(('t7','0'),('t7','1'),('t7','2')):
            if s!='0': subprocess.run('cp -r jcfg6.bak/. jcfg6/',shell=True)
            await go(p,c,s)
subprocess.run('rm -f /tmp/none; cp -rn jcfg6 jcfg6.bak',shell=True); asyncio.run(main()); subprocess.run('cp -r jcfg6.bak/. jcfg6/',shell=True)
