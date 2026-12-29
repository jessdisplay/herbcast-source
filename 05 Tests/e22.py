import asyncio,subprocess,os
from playwright.async_api import async_playwright
D='/home/claude/test/'
async def main():
    for f in('/tmp/netdown','/tmp/unblocked',D+'jc13/off.json',D+'jc13/playlists.json'):
        if os.path.exists(f): os.remove(f)
    open('/tmp/netdown','w').close(); open('/tmp/allow','w').write('yes'); y=subprocess.Popen(['python3','chksrv.py'],cwd=D); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL); await asyncio.sleep(1)
    J=lambda:subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j22.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'18','CHK':'1'}); j=J()
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':844})).new_page(); g.on('pageerror',lambda e:print('ERR',e)); await asyncio.sleep(3); await g.goto('http://localhost:8377/'); await g.wait_for_function("()=>st&&guide.length"); await g.evaluate("go('live')")
        S="[guide.map(x=>x.name+':'+x.items.map(c=>c.id)),st.checked,!!document.querySelector('#guide .rest')&&document.querySelector('#guide .rest').textContent.slice(0,30)]"
        print('offline  ',await g.evaluate(S)); os.remove('/tmp/netdown'); await g.wait_for_timeout(9000); print('checked  ',await g.evaluate(S)); print(open(D+'jc13/off.json').read())
        j.kill(); j.wait(); open('/tmp/unblocked','w').close(); j=J(); await g.wait_for_timeout(7000); print('unblocked',await g.evaluate(S))
      finally: j.kill(); a.kill(); y.kill(); os.remove(D+'jc13/off.json')
asyncio.run(main())
