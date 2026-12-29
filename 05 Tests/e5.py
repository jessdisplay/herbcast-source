import asyncio
from playwright.async_api import async_playwright
S='/home/claude/test/s3/'
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':780},device_scale_factor=2)).new_page(); er=[]; g.on('pageerror',lambda e:er.append(str(e)))
        await g.goto('http://localhost:8377/'); await g.wait_for_timeout(1500); 
        await g.locator('#power').click(); await g.locator('#asleep').wait_for(timeout=5000); await g.wait_for_timeout(300); await g.screenshot(path=S+'14-off.png')
        await g.locator('[data-view=watch]').click(); await g.locator('.card[data-app="com.disney.disneyplus"]').click(); await g.wait_for_function('document.querySelector("#art").dataset.for==="/banner/com.disney.disneyplus"&&!document.querySelector(".card.wait")',timeout=12000); print('opened from off')
        for i,(w,h) in enumerate([(375,647),(320,560),(430,840)]):
            k=await (await b.new_context(viewport={'width':w,'height':h},device_scale_factor=2)).new_page(); await k.goto('http://localhost:8377/'); await k.wait_for_timeout(1200); await k.screenshot(path=S+f'2{i}-r.png'); await k.locator('[data-view=watch]').click(); await k.wait_for_timeout(900); await k.screenshot(path=S+f'3{i}-w.png')
        print('errors',er)
asyncio.run(main())
