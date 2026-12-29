import asyncio, os, subprocess, time
from playwright.async_api import async_playwright
D='/home/claude/test/'; S=D+'shots2/'
log=lambda: open(D+'tv/log.txt').read()
NOW='document.querySelector("#now").textContent'
async def pair(g):
    await g.get_by_text('Show the code').click(); await g.locator('#code').wait_for(timeout=10000); return open(D+'tv/code.txt').read()
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch()
        c=await b.new_context(viewport={'width':390,'height':763},device_scale_factor=2,has_touch=True,is_mobile=True)
        g=await c.new_page(); errs=[]; g.on('pageerror',lambda e:errs.append(str(e))); g.on('console',lambda m:errs.append(m.text) if m.type=='error' else None)
        await g.goto('http://localhost:8377/'); await g.wait_for_timeout(700); await g.screenshot(path=S+'1.png')
        code=await pair(g)
        await g.fill('#code',('00' if code[:2]!='00' else '11')+code[2:]); await g.locator('#setup .go').click(); await g.locator('.err').wait_for(); print(await g.locator('.err').inner_text())
        await g.fill('#code',code.lower()); await g.locator('#setup .go').click(); await g.locator('#setup').wait_for(state='hidden',timeout=10000)
        await g.wait_for_function(NOW+'==="Home"',timeout=8000); await g.wait_for_timeout(500); await g.screenshot(path=S+'2.png')
        for n in ('Netflix','Kayo Sports','7plus'):
            t=time.time(); await g.get_by_role('button',name=n,exact=True).click(); await g.wait_for_function('n=>'+NOW+'===n',arg=n,timeout=20000); print('opened',n,round(time.time()-t,1),'s')
        open(D+'tv/nolink','w'); await g.get_by_role('button',name='Netflix',exact=True).click(); await g.wait_for_function(NOW+'==="Netflix"',timeout=20000); print('opened Netflix by its own link'); os.remove(D+'tv/nolink')
        await g.get_by_role('button',name='Stan',exact=True).click(); await g.locator('#toast').wait_for(timeout=20000); print(await g.inner_text('#toast')); 
        n0=len(log()); q=await g.locator('#pad').bounding_box(); cx,cy=q['x']+q['width']/2,q['y']+q['height']/2; m=g.mouse
        await m.click(cx,cy); await m.click(cx,q['y']+20); await m.move(cx-60,cy); await m.down(); await m.move(cx+60,cy+4,steps=12); await m.up()
        await m.move(cx,cy); await m.down(); await g.wait_for_timeout(700); await m.up()
        await g.locator('[data-hold="24"]').click(); await g.get_by_role('button',name='Mute').click(); await g.wait_for_timeout(300); print('mute lit:',await g.locator('#mute.muted').count()); await g.get_by_role('button',name='Mute').click()
        await g.get_by_role('button',name='Keyboard').click(); await g.fill('#words','Bluey 🐶'); await g.locator('#send').click(); await g.locator('#type [data-close]').click()
        await g.get_by_role('button',name='More').click(); await g.wait_for_timeout(200); await g.screenshot(path=S+'3.png'); await g.get_by_role('button',name='HDMI 2').click(); await g.get_by_role('button',name='Add a phone').click(); await g.wait_for_timeout(200); await g.screenshot(path=S+'4.png'); await g.locator('#share [data-close]').click(); await g.wait_for_timeout(300); print(log()[n0:])
        await g.wait_for_timeout(9000); print('pongs',log().count('pong'))
        await g.get_by_role('button',name='Power').click(); await g.wait_for_function(NOW+'==="Off"'); await g.wait_for_timeout(600); await g.get_by_role('button',name='YouTube').click(); await g.wait_for_function(NOW+'==="YouTube"',timeout=20000); print('opened YouTube from standby')
        async def tv(kill=True,*a):
            if kill: subprocess.run(['kill',open(D+'tv.pid').read().strip()])
        await tv(); await g.wait_for_function(NOW+'==="Not answering"',timeout=30000); subprocess.run(['bash',D+'run.sh','tv','tls12']); await g.wait_for_function(NOW+'==="Home"',timeout=30000); print('service restart ok, TLS1.2')
        c2=await b.new_context(viewport={'width':375,'height':647},device_scale_factor=2); h=await c2.new_page(); await h.goto('http://localhost:8377/'); await h.wait_for_timeout(600); await h.screenshot(path=S+'5.png')
        os.remove(D+'tv/paired.pem'); await tv(); await g.wait_for_timeout(700); subprocess.run(['bash',D+'run.sh','tv']); await g.get_by_text('forgot').wait_for(timeout=40000); await g.screenshot(path=S+'6.png'); await g.fill('#code',await pair(g)); await g.locator('#setup .go').click(); await g.locator('#setup').wait_for(state='hidden',timeout=15000); print('re-paired')
        subprocess.run(['kill',open(D+'app.pid').read().strip()]); await g.get_by_text('reach the TV').wait_for(timeout=8000); await g.screenshot(path=S+'7.png')
        subprocess.Popen(['java','-cp','/home/claude/tvapp/out/test:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jcfg'],stdout=open(D+'japp2.out','w'),stderr=subprocess.STDOUT,cwd=D); await g.wait_for_function(NOW+'==="Home"',timeout=20000); print('TV reboot ok, still paired')
        print('page errors:',[e for e in errs if 'WebSocket' not in e and 'ERR_' not in e])
asyncio.run(main())
