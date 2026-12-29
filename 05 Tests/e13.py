import asyncio,subprocess,time,os,shutil
from playwright.async_api import async_playwright
D='/home/claude/test/'
for f in('/tmp/allow','/tmp/adbkeys','/tmp/asleep','/tmp/adbd.log'):
    if os.path.exists(f): os.remove(f)
shutil.rmtree(D+'jc13',ignore_errors=True)
def adbd(): return subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D)
def log(): return [l for l in open('/tmp/adbd.log').read().split('\n') if l]
def java(): return subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j13.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599'})
async def main():
    j=java(); a=None
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); er=[]; g=await (await b.new_context(viewport={'width':390,'height':800})).new_page(); g.on('pageerror',lambda e:er.append(str(e)))
        await asyncio.sleep(5); await g.goto('http://localhost:8377/'); await g.wait_for_function("()=>st&&st.phase==='switch'",timeout=15000); print('1 debugging off:',(await g.inner_text('#setup')).replace('\n',' ')); await g.screenshot(path=D+'s3/a1.png')
        a=adbd(); await g.wait_for_function("()=>st.phase==='setup'",timeout=12000); print('2 on, unknown:',(await g.inner_text('#setup')).replace('\n',' ')); await g.screenshot(path=D+'s3/a2.png')
        await g.get_by_text('Ask the TV').click(); await g.wait_for_function("()=>st.phase==='pairing'"); print('3 asking:',(await g.inner_text('#setup')).replace('\n',' '))
        open('/tmp/allow','w').write('no'); await g.wait_for_function("()=>st.phase==='setup'"); print('4 said no:',await g.evaluate('st.error')); os.remove('/tmp/allow')
        await g.get_by_text('Ask the TV').click(); await g.wait_for_timeout(700); open('/tmp/allow','w').write('yes'); await g.wait_for_function("()=>st.phase==='ready'"); print('5 allowed'); await g.evaluate("go('remote')"); n=len(log())
        await g.locator('#pad').click(position={'x':170,'y':150}); await g.locator('[data-key="4"]').click(); await g.locator('[data-hold="24"]').first.click(); await g.evaluate("tx({do:'text',text:'bluey é 😀'})"); bx=await g.locator('#pad').bounding_box()
        await g.mouse.move(bx['x']+170,bx['y']+120); await g.mouse.down(); await g.wait_for_timeout(700); await g.mouse.up(); await g.wait_for_timeout(400); print('6',log()[n:]); n=len(log())
        await g.evaluate("tx({do:'open',text:'com.netflix.ninja',url:'https://www.netflix.com/title/80100172'})"); await g.wait_for_timeout(2500); print('7',log()[n:],await g.evaluate('[st.pkg,st.error]')); n=len(log()); await g.locator('#pad').click(position={'x':170,'y':150}); await g.wait_for_timeout(4200); print('  after profile:',log()[n:]); n=len(log())
        await g.evaluate("tx({do:'open',text:'au.com.stan.and',url:'https://play.stan.com.au/x'})"); await g.wait_for_timeout(2500); print('8 link refused:',log()[n:],await g.evaluate('[st.pkg,st.error]')); n=len(log())
        await g.evaluate("tx({do:'open',text:'com.netflix.ninja',url:\"https://a.b/';reboot;'\"})"); await g.wait_for_timeout(2500); print('9 nasty link:',log()[n:]); n=len(log())
        await g.evaluate("tx({do:'find',text:\"it's; reboot $(x) `y`\"})"); await g.wait_for_timeout(700); print('10 nasty search:',log()[n:]); n=len(log())
        await g.locator('#power').click(); await g.wait_for_function('()=>!st.on'); print('11 off',log()[n:]); await g.locator('#wake').click(); await g.wait_for_function('()=>st.on'); print('   on',log()[n:]); n=len(log())
        a.kill(); a.wait(); await g.wait_for_timeout(1200); await g.locator('#pad').click(position={'x':170,'y':150}); t=time.time(); a=adbd(); await g.wait_for_function("()=>st.phase==='ready'",timeout=15000); await g.wait_for_timeout(500); print('12 bridge restarted, back after %.1fs'%(time.time()-t),log()[n:]); n=len(log())
        j.kill(); j.wait(); j=java(); await g.wait_for_timeout(1000); await g.wait_for_function("()=>st&&st.phase==='ready'&&!gone",timeout=15000); print('13 app restarted, still allowed:',log()[n:])
        for _ in range(150): await g.evaluate("key(20)")
        await g.wait_for_timeout(2500); print('14 150 quick presses arrived:',sum(l=='BTN p 20 3' for l in log())); print('errors',er,[l for l in log() if 'ERROR' in l])
      finally:
        j.kill(); a and a.kill()
asyncio.run(main())
