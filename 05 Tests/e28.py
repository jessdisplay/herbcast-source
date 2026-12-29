# opening and gags: never in the way of the remote
import asyncio,subprocess,os,time
from playwright.async_api import async_playwright
D='/home/claude/test/'
btn=lambda c:sum(l==f'BTN p {c} 3' for l in open('/tmp/adbd.log').read().split('\n'))
async def main():
    for f in('/tmp/playing','/tmp/asleep',D+'jc13/off.json'):
        if os.path.exists(f): os.remove(f)
    open('/tmp/allow','w').write('yes'); y=subprocess.Popen(['python3','ytmock.py'],cwd=D); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL)
    j=subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j28.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'20','YT':'http://localhost:8397/'})
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); x=await b.new_context(viewport={'width':390,'height':844},device_scale_factor=2); g=await x.new_page(); g.on('pageerror',lambda e:print('ERR',e)); await asyncio.sleep(3)
        await g.route('**/ws',lambda r:r.continue_()); await g.add_init_script("const W=WebSocket;window.WebSocket=class{constructor(u){const me=this;this.readyState=0;setTimeout(()=>{const w=new W(u);w.binaryType='arraybuffer';me.send=x=>w.send(x);me.close=()=>w.close();w.onopen=()=>{me.readyState=1;me.onopen()};w.onmessage=e=>me.onmessage(e);w.onclose=()=>{me.readyState=3;me.onclose&&me.onclose()}},window.slow||1200)}}")
        await g.goto('http://localhost:8377/'); await g.wait_for_timeout(900); print('connecting: Jesse shows, every button in reach:',await g.evaluate("[!!$('#jess'),['#pad','[data-key=\"4\"]','#power','#mute'].every(q=>{const r=$(q).getBoundingClientRect(),e=document.elementFromPoint(r.x+r.width/2,r.y+r.height/2);return $(q).contains(e)})]")); await g.screenshot(path='/tmp/o1.png'); n=btn(20); await g.evaluate('key(20)'); await g.wait_for_function('()=>st'); await g.wait_for_timeout(700); print('press made while connecting arrived:',btn(20)-n,'| Jesse gone:',await g.evaluate("!$('#jess')"))
        await g.locator('#tabs [data-view=live]').click(); await g.wait_for_timeout(500); print(await g.locator('#guide .rest').first.inner_text()); await g.screenshot(path='/tmp/o2.png')
        await g.locator('#tabs [data-view=watch]').click(); await g.wait_for_timeout(1800); await g.evaluate("$('#watch').scrollTop=9999"); print(await g.locator('.credit').last.inner_text()); await g.screenshot(path='/tmp/o3.png')
        await g.locator('#tabs [data-view=remote]').click(); await g.locator('#extra').click(); await g.wait_for_timeout(700); await g.screenshot(path='/tmp/o4.png')
        for w in(320,430): await g.set_viewport_size({'width':w,'height':740}); print(w,'overflow',await g.evaluate("document.documentElement.scrollWidth>innerWidth"))
      finally: j.kill(); a.kill(); y.kill()
asyncio.run(main())
