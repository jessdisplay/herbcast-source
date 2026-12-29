import asyncio
from playwright.async_api import async_playwright
from PIL import Image,ImageDraw
S='/home/claude/test/s3/'
async def main():
    async with async_playwright() as p:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':800},device_scale_factor=2.5)).new_page()
        await g.goto('file:///home/claude/test/tvm/demo.html'); await g.wait_for_timeout(12000); await g.screenshot(path=S+'90.png')
        await g.evaluate('document.querySelector("#watch").scrollTop=700'); await g.wait_for_timeout(1200); await g.screenshot(path=S+'91.png')
        await g.locator('.pick').first.click(); await g.wait_for_timeout(700); await g.locator('#about .go').click(); await g.wait_for_timeout(1800); await g.screenshot(path=S+'92.png')
    ims=[Image.open(S+f'{n}.png').convert('RGB').resize((780,1600),3) for n in(90,91,92)]; o=Image.new('RGB',(3*780+200,1700),(38,38,42))
    for k,i in enumerate(ims):
        m=Image.new('L',(1560,3200)); ImageDraw.Draw(m).rounded_rectangle((0,0,1559,3199),150,fill=255); o.paste(i,(50+k*830,50),m.resize((780,1600),3))
    o.save('/home/claude/out/TV Remote preview.png')
asyncio.run(main())
