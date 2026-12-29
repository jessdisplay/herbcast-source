import asyncio
from playwright.async_api import async_playwright
S='/home/claude/test/s3/'
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch(); er=[]
        g=await (await b.new_context(viewport={'width':390,'height':780},device_scale_factor=2)).new_page(); g.on('pageerror',lambda e:er.append(str(e)))
        await g.goto('http://localhost:8377/'); await g.wait_for_timeout(1500); print('phase',await g.evaluate('st.phase')); await g.locator('[data-view=watch]').click(); await g.wait_for_timeout(1200); await g.screenshot(path=S+'80-w.png')
        d=await (await b.new_context(viewport={'width':1100,'height':800},device_scale_factor=1)).new_page(); d.on('pageerror',lambda e:er.append('demo '+str(e))); d.on('console',lambda m:er.append('demo '+m.text) if m.type=='error' else None)
        await d.goto('file:///home/claude/test/tvm/demo.html'); await d.wait_for_timeout(9000); await d.screenshot(path=S+'81-demo.png'); print('demo rows',await d.locator('.row h3').all_inner_texts())
        await d.evaluate('document.querySelector("#watch").scrollTop=620'); await d.wait_for_timeout(700); await d.locator('.pick').first.click(); await d.wait_for_timeout(800); await d.screenshot(path=S+'82-demo.png'); await d.locator('#about .go').click(); await d.wait_for_timeout(1600); await d.screenshot(path=S+'83-demo.png')
        await d.locator('#show').click(); await d.wait_for_timeout(200); print(await d.inner_text('#toast')); await d.locator('[data-view=search]').click(); await d.fill('#q','harbour'); await d.wait_for_timeout(1000); print('found',await d.locator('#found .poster').count()); await d.locator('#power').click(); await d.locator('[data-view=remote]').click(); await d.locator('#wake').click(); print('on',await d.evaluate('st.on'))
        print('errors',er)
asyncio.run(main())
