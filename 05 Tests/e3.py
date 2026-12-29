import asyncio, os, subprocess, time
from playwright.async_api import async_playwright
D='/home/claude/test/'; S=D+'s3/'; log=lambda: open(D+'tv/log.txt').read()
T='document.querySelector("#title").textContent'
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch(); c=await b.new_context(viewport={'width':390,'height':780},device_scale_factor=2,has_touch=True,is_mobile=True)
        g=await c.new_page(); er=[]; g.on('pageerror',lambda e:er.append(str(e))); g.on('console',lambda m:er.append(m.text) if m.type=='error' else None)
        await g.goto('http://localhost:8377/'); await g.get_by_text('Show the code').wait_for(); await g.wait_for_timeout(500); await g.screenshot(path=S+'0-setup.png')
        await g.get_by_text('Show the code').click(); await g.locator('#code').wait_for(timeout=9000); code=open(D+'tv/code.txt').read()
        await g.type('#code',('00' if code[:2]!='00' else '11')+code[2:]); await g.locator('.err').wait_for(); await g.type('#code',code.lower())
        await g.locator('#setup').wait_for(state='hidden',timeout=9000); await g.wait_for_function(T+'==="Home"'); await g.wait_for_timeout(500); await g.screenshot(path=S+'1-remote-home.png')
        await g.locator('[data-view=watch]').click(); await g.wait_for_timeout(1500); await g.screenshot(path=S+'2-watch.png')
        await g.evaluate('document.querySelector("#watch").scrollTop=560'); await g.wait_for_timeout(1000); await g.screenshot(path=S+'3-rows.png')
        await g.evaluate('document.querySelector("#watch").scrollTop=1500'); await g.wait_for_timeout(1000); await g.screenshot(path=S+'4-rows.png')
        print('rows:',await g.locator('.row h3').all_inner_texts())
        await g.locator('.poster[aria-label="The Glasshouse"]').first.click(); await g.wait_for_timeout(900); await g.screenshot(path=S+'5-detail.png'); print('buttons:',await g.locator('#about button').all_inner_texts())
        await g.get_by_text('Watch on Netflix').last.click(); await g.wait_for_function(T+'==="The Glasshouse"',timeout=9000); await g.wait_for_timeout(1200); await g.screenshot(path=S+'6-playing.png')
        q=await g.locator('#pad').bounding_box(); cx,cy=q['x']+q['width']/2,q['y']+q['height']/2; n0=len(log())
        await g.mouse.click(cx,cy); await g.wait_for_timeout(4200); await g.mouse.click(cx,q['y']+18); await g.mouse.move(cx-60,cy); await g.mouse.down(); await g.mouse.move(cx+60,cy,steps=10); await g.screenshot(path=S+'7-swipe.png'); await g.mouse.up()
        await g.locator('[data-hold="24"]').click(); await g.locator('#mute').click(); await g.wait_for_timeout(300); await g.locator('#mute').click(); print(log()[n0:])
        n0=len(log()); await g.locator('#show').click(); await g.wait_for_function('document.querySelector("#stage").classList.contains("live")',timeout=9000); await g.wait_for_timeout(1500); await g.screenshot(path=S+'8-live.png'); print('live:',log()[n0:].strip())
        await g.locator('[data-view=search]').click(); await g.wait_for_timeout(700); await g.screenshot(path=S+'9-search.png'); await g.fill('#q','harbour'); await g.wait_for_timeout(1200); await g.screenshot(path=S+'10-found.png')
        await g.fill('#q','overs'); await g.wait_for_timeout(900); await g.locator('#found .poster').first.click(); await g.wait_for_timeout(500); print('no app:',await g.locator('#about button').all_inner_texts()); await g.locator('#detail [data-close]').click(); await g.wait_for_timeout(500)
        await g.locator('[data-view=remote]').click(); await g.wait_for_timeout(500)
        await g.locator('[data-sheet=more]').click(); await g.wait_for_timeout(700); await g.screenshot(path=S+'11-more.png'); await g.locator('#more [data-sheet=share]').click(); await g.wait_for_timeout(700); await g.screenshot(path=S+'12-share.png'); await g.locator('#share [data-close]').click(); await g.wait_for_timeout(500)
        await g.locator('[data-sheet=type]').click(); await g.fill('#words','Bluey'); await g.wait_for_timeout(500); await g.screenshot(path=S+'13-type.png'); await g.locator('#send').click(); await g.locator('#type [data-close]').click(); await g.wait_for_timeout(500)
        n0=len(log()); await g.locator('#power').click(); await g.locator('#asleep').wait_for(timeout=5000); await g.wait_for_timeout(300); await g.screenshot(path=S+'14-off.png'); await g.locator('#wake').click(); await g.locator('#asleep').wait_for(state='hidden',timeout=9000); print('power:',log()[n0:].split())
        await g.locator('#power').click(); await g.locator('#asleep').wait_for(timeout=5000); await g.locator('[data-view=watch]').click(); await g.locator('.card[data-app="com.disney.disneyplus"]').click(); await g.wait_for_function(T+'==="Disney+"',timeout=12000); print('opened from off')
        for i,(w,h) in enumerate([(375,647),(320,560),(430,840)]):
            k=await (await b.new_context(viewport={'width':w,'height':h},device_scale_factor=2)).new_page(); await k.goto('http://localhost:8377/'); await k.wait_for_timeout(1200); await k.screenshot(path=S+f'2{i}-r.png'); await k.locator('[data-view=watch]').click(); await k.wait_for_timeout(900); await k.screenshot(path=S+f'3{i}-w.png')
            print(w,'overflow',await k.evaluate('[...document.querySelectorAll("#remote>*")].map(e=>[e.id||e.className,Math.round(e.getBoundingClientRect().top),Math.round(e.getBoundingClientRect().bottom)]).join(" | ")'))
        print('errors',[e for e in er if '404' not in e])
asyncio.run(main())
