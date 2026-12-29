import asyncio, os, subprocess, time
from playwright.async_api import async_playwright
D='/home/claude/test/'
log=lambda: open(D+'tv/log.txt').read()
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch(); 
        c=await b.new_context(viewport={'width':390,'height':763},device_scale_factor=2,has_touch=True,is_mobile=True)
        g=await c.new_page(); errs=[]; g.on('pageerror',lambda e:errs.append(str(e))); g.on('console',lambda m:errs.append(m.text) if m.type=='error' else None)
        await g.goto('http://localhost:8377/'); await g.wait_for_timeout(300); await g.screenshot(path=D+'shots/1-look.png')
        if await g.get_by_text('Look again').count()==0: await g.get_by_text('Look again').wait_for(timeout=15000)
        await g.get_by_text('Look again').click(); await g.wait_for_timeout(500); await g.get_by_text('Look again').wait_for(timeout=15000)
        await g.screenshot(path=D+'shots/2-found.png'); print('found:',await g.locator('#setup .wide').all_inner_texts())
        await g.locator('#setup .wide').first.click(); await g.locator('#code').wait_for(timeout=8000)
        code=open(D+'tv/code.txt').read()
        await g.fill('#code','00'+code[2:] if code[:2]!='00' else '11'+code[2:]); await g.locator('#setup .go').click(); await g.locator('.err').wait_for(); print('wrong code:',await g.locator('.err').inner_text()); await g.screenshot(path=D+'shots/3-code.png')
        await g.fill('#code',code.lower()); await g.locator('#setup .go').click()
        await g.locator('#setup').wait_for(state='hidden',timeout=10000); await g.wait_for_timeout(800); await g.screenshot(path=D+'shots/4-home.png'); print('now:',await g.inner_text('#now'),'|',await g.inner_text('#who'))
        for n in ('Netflix','Disney+','Kayo'):
            t=time.time(); await g.get_by_role('button',name=n,exact=True).click(); await g.wait_for_timeout(100); print(' ',await g.inner_text('#now'))
            await g.wait_for_function('n=>document.querySelector("#now").textContent===n',arg=n,timeout=15000); print('  opened',n,round(time.time()-t,1),'s')
        await g.screenshot(path=D+'shots/5-kayo.png')
        await g.get_by_role('button',name='Stan').click(); await g.locator('#toast').wait_for(timeout=15000); print('missing app:',await g.inner_text('#toast')); await g.screenshot(path=D+'shots/6-toast.png')
        n0=len(log()); q=await g.locator('#pad').bounding_box(); cx,cy=q['x']+q['width']/2,q['y']+q['height']/2; m=g.mouse
        await m.click(cx,cy); await m.click(cx,q['y']+20); await m.click(q['x']+15,cy)
        await m.move(cx-60,cy); await m.down(); await m.move(cx+60,cy+4,steps=12); await m.up()
        await m.move(cx,q['y']+q['height']-15); await m.down(); await g.wait_for_timeout(900); await m.up()
        await m.move(cx,cy); await m.down(); await g.wait_for_timeout(700); await m.up()
        v=await g.locator('[data-hold="24"]').bounding_box(); await m.move(v['x']+20,v['y']+20); await m.down(); await g.wait_for_timeout(800); await m.up(); await g.wait_for_timeout(200)
        await g.get_by_role('button',name='Mute').click(); await g.get_by_role('button',name='Back').click()
        await g.get_by_role('button',name='Keyboard').click(); await g.fill('#words','Bluey 🐶'); await g.screenshot(path=D+'shots/7-type.png'); await g.locator('#send').click(); await g.get_by_role('button',name='Delete').click(); await g.locator('#type [data-close]').click()
        await g.get_by_role('button',name='More').click(); await g.wait_for_timeout(200); await g.screenshot(path=D+'shots/8-more.png'); await g.get_by_role('button',name='HDMI 2').click(); await g.get_by_role('button',name='7',exact=True).click(); await g.get_by_role('button',name='Add a phone').click(); await g.wait_for_timeout(200); await g.screenshot(path=D+'shots/9-share.png'); await g.locator('#share [data-close]').click(); await g.wait_for_timeout(300)
        print(log()[n0:])
        n0=len(log()); await g.get_by_role('button',name='Power').click(); await g.wait_for_function('document.querySelector("#now").textContent==="Off"'); await g.wait_for_timeout(600); await g.screenshot(path=D+'shots/10-off.png')
        await g.get_by_role('button',name='YouTube').click(); await g.wait_for_function('document.querySelector("#now").textContent==="YouTube"',timeout=15000); print('from standby:',log()[n0:])
        # TV drops off and comes back
        pid=open(D+'tv.pid').read().strip(); subprocess.run(['kill',pid]); await g.wait_for_function('document.querySelector("#now").textContent==="Not answering"',timeout=30000); print('tv gone: shown')
        subprocess.run(['bash',D+'run.sh','tv','tls12']); t=time.time(); await g.wait_for_function('!["Not answering","Connecting"].includes(document.querySelector("#now").textContent)',timeout=40000); print('back after',round(time.time()-t,1),'s on TLS1.2')
        # second phone, small screen
        c2=await b.new_context(viewport={'width':375,'height':647},device_scale_factor=2); h=await c2.new_page(); await h.goto('http://localhost:8377/'); await h.wait_for_timeout(600); await h.screenshot(path=D+'shots/11-small.png')
        d=await (await b.new_context(viewport={'width':1280,'height':860})).new_page(); await d.goto('http://localhost:8377/'); await d.wait_for_timeout(600); await d.screenshot(path=D+'shots/12-mac.png')
        # TV forgets us
        os.remove(D+'tv/paired.pem'); subprocess.run(['kill',open(D+'tv.pid').read().strip()]); await g.wait_for_timeout(800); subprocess.run(['bash',D+'run.sh','tv'])
        await g.get_by_text('The TV forgot us.').wait_for(timeout=60000); await g.screenshot(path=D+'shots/13-repair.png'); await g.get_by_text('Pair again',exact=True).click(); await g.locator('#code').wait_for(timeout=8000); await g.fill('#code',open(D+'tv/code.txt').read()); await g.locator('#setup .go').click(); await g.locator('#setup').wait_for(state='hidden',timeout=15000); print('re-paired')
        # helper dies and restarts
        subprocess.run(['kill',open(D+'app.pid').read().strip()]); await g.get_by_text('reach the computer').wait_for(timeout=8000); print('helper gone: shown'); await g.screenshot(path=D+'shots/14-lost.png'); subprocess.run(['bash',D+'run.sh','app']); await g.locator('#setup').wait_for(state='hidden',timeout=15000); await g.wait_for_function('document.querySelector("#now").textContent==="Home"',timeout=15000); print('helper back, no pairing needed')
        print('page errors:',[e for e in errs if 'WebSocket' not in e and 'ERR_CONNECTION' not in e])
asyncio.run(main())
