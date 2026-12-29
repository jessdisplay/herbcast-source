import asyncio,os,subprocess,shutil,glob,cv2,numpy as np
from playwright.async_api import async_playwright
D='/home/claude/test/'; F='/home/claude/tvapp/test/frames/'
async def main():
    keep={f:open(f,'rb').read() for f in glob.glob(F+'*.jpg')}
    async with async_playwright() as p:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':780},device_scale_factor=2)).new_page(); await g.goto('http://localhost:8377/'); await g.wait_for_timeout(900)
        for f in keep: cv2.imwrite(f,np.zeros((360,640,3),np.uint8))
        await g.locator('#show').click(); await g.locator('#hush').wait_for(timeout=9000); print('protected app:',await g.inner_text('#hush')); await g.screenshot(path=D+'s3/40-hush.png')
        for f,v in keep.items(): open(f,'wb').write(v)
        await g.locator('#hush').wait_for(state='hidden',timeout=9000); print('picture back')
        os.rename(D+'tv/paired.pem',D+'tv/paired-old.pem'); subprocess.run(['kill',open(D+'tv.pid').read().strip()]); await g.wait_for_timeout(700); subprocess.run(['bash',D+'run.sh','tv']); await g.get_by_text('forgot').wait_for(timeout=40000); await g.get_by_text('Show the code').click(); await g.locator('#code').wait_for(timeout=9000); await g.type('#code',open(D+'tv/code.txt').read()); await g.locator('#setup').wait_for(state='hidden',timeout=9000); print('re-paired')
        subprocess.run(['pkill','-f','tvremote.Desk']); await g.get_by_text('reach the TV').wait_for(timeout=8000); print('lost screen ok')
asyncio.run(main())
