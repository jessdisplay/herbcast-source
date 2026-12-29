import asyncio
from playwright.async_api import async_playwright
D='/home/claude/test/'; S=D+'s3/'
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch(); er=[]
        g=await (await b.new_context(viewport={'width':390,'height':780},device_scale_factor=2,has_touch=True,is_mobile=True)).new_page(); g.on('pageerror',lambda e:er.append(str(e)))
        await g.goto('http://localhost:8377/'); await g.get_by_text('Show the code').click(); await g.locator('#code').wait_for(timeout=9000); await g.type('#code',open(D+'tv/code.txt').read()); await g.locator('#setup').wait_for(state='hidden',timeout=9000)
        await g.locator('[data-view=watch]').click(); await g.wait_for_timeout(1500); await g.screenshot(path=S+'50-w.png')
        await g.evaluate('document.querySelector("#watch").scrollTop=560'); await g.wait_for_timeout(1000)
        q=await g.locator('.big .poster').first.bounding_box(); await g.mouse.move(q['x']+130,q['y']+50); await g.mouse.down(); await g.wait_for_timeout(500); await g.screenshot(path=S+'51-w.png'); await g.mouse.move(5,5); await g.mouse.up()
        await g.evaluate('document.querySelector("#watch").scrollTop=1180'); await g.wait_for_timeout(1000); await g.screenshot(path=S+'52-w.png')
        await g.locator('[data-view=remote]').click(); await g.wait_for_timeout(900); await g.screenshot(path=S+'53-r.png')
        await g.locator('[data-view=watch]').click(); await g.evaluate('document.querySelector("#watch").scrollTop=0'); await g.locator('.slide .go').first.click(); await g.wait_for_timeout(2000); await g.screenshot(path=S+'54-r.png'); await g.locator('#show').click(); await g.wait_for_timeout(2500); await g.screenshot(path=S+'55-r.png')
        for i,(w,h) in enumerate([(375,647),(320,560)]):
            k=await (await b.new_context(viewport={'width':w,'height':h},device_scale_factor=2)).new_page(); await k.goto('http://localhost:8377/'); await k.wait_for_timeout(1300); await k.screenshot(path=S+f'6{i}-r.png'); await k.locator('[data-view=watch]').click(); await k.wait_for_timeout(900); await k.screenshot(path=S+f'7{i}-w.png')
        print('errors',er)
asyncio.run(main())
