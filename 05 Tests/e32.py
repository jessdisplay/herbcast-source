# guide, recording, favourites, reminders, several at once and the sleep timer, from the phone and from the TV screen
import asyncio,subprocess,os,json,urllib.request,time,shutil
from playwright.async_api import async_playwright
D='/home/claude/test/'; log=lambda:[l for l in open('/tmp/adbd.log').read().split('\n') if 'RUN' in l]
async def main():
    for f in('/tmp/stuck','/tmp/playing','/tmp/asleep'):
        if os.path.exists(f): os.remove(f)
    d=D+'jc32'; os.makedirs(d,exist_ok=True)
    for f in os.listdir(d):
        q=os.path.join(d,f)
        if os.path.isfile(q) and f!='settings.txt': os.remove(q)
    if not os.path.exists(d+'/settings.txt') and os.path.exists(D+'jc13/settings.txt'): shutil.copy(D+'jc13/settings.txt',d)
    open('/tmp/allow','w').write('yes'); h=subprocess.Popen(['python3','hlssrv.py'],cwd=D,stderr=subprocess.DEVNULL); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL)
    j=subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc32'],stdout=open(D+'j32.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'24','GUIDE':'http://127.0.0.1:8398/g/epg_ripper_'})
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); errs=[]
        g=await(await b.new_context(viewport={'width':390,'height':844},has_touch=True,is_mobile=True)).new_page(); g.on('pageerror',lambda e:errs.append('phone '+str(e))); await asyncio.sleep(3)
        await g.goto('http://127.0.0.1:8377/'); await g.wait_for_function("st&&st.phase==='ready'&&guide.length",timeout=20000); await g.evaluate("tx({do:'list',text:'http://127.0.0.1:8398/list.m3u'})"); await g.wait_for_function("Object.keys(epg).length>=3&&guide.some(x=>x.link)",timeout=25000)
        t=await(await b.new_context(viewport={'width':960,'height':540})).new_page(); t.on('pageerror',lambda e:errs.append('tv '+str(e))); await t.goto('http://127.0.0.1:8377/tv.html'); await t.wait_for_function("st&&st.phase==='ready'&&lined.length",timeout=20000)
        J=lambda u:json.load(urllib.request.urlopen('http://127.0.0.1:8377/'+u)); R=lambda:J('recordings.json'); txt=lambda q,s:q.evaluate("s=>{const e=document.querySelector(s);return e?e.innerText.replace(/\\s+/g,' ').slice(0,260):null}",s)
        await g.click('#tabs [data-view=live]'); print('chips',await g.evaluate("[...document.querySelectorAll('#kinds button')].slice(0,4).map(b=>b.textContent)"))
        await g.click("#kinds button:has-text('TV guide')"); await g.wait_for_timeout(300); print('guide',await g.evaluate("document.querySelectorAll('#guide .line').length"),await txt(g,'#guide .line'))
        await g.click('#guide .line'); await g.wait_for_timeout(600); print('channel sheet',await txt(g,'#chan'))
        await g.click("#cbody button:has-text('Favourite')"); await g.wait_for_timeout(900); print('favourite',J('channels.json')[0]['name'],await g.evaluate("[...document.querySelectorAll('#cbody .grid button')].map(b=>b.textContent)"))
        await g.click("#cbody .line .do:has-text('Record')"); await g.wait_for_timeout(700); await g.click("#cbody .line:nth-of-type(4) .do:last-child"); await g.wait_for_timeout(800); print('timers',[(x['kind'],x['title']) for x in R()['timers']],'| buttons',await g.evaluate("[...document.querySelectorAll('#cbody .do.on')].map(b=>b.textContent)")); await g.click('#chan [data-close]')
        await g.click("#kinds button:has-text('List')"); await g.wait_for_timeout(500); q=g.locator("#guide .chan",has_text='Channel One').first; bx=await q.bounding_box(); n=len(log()); await g.mouse.move(bx['x']+30,bx['y']+30); await g.mouse.down(); await g.wait_for_timeout(700); await g.mouse.up(); await g.wait_for_timeout(500); print('hold a channel',await g.evaluate("document.querySelector('#chan').classList.contains('on')"),'started it by mistake:',len(log())-n)
        await g.click("#cbody button:has-text('Record')"); await g.wait_for_timeout(2500); print('recording',await g.evaluate("st.recording.length"),await g.evaluate("[...document.querySelectorAll('#cbody .grid button')][1].textContent"),'| toast',await txt(g,'#toast'))
        await g.click("#cbody button:has-text('Watch several')"); await g.wait_for_timeout(500); await g.evaluate("about(guide.find(x=>x.link).items[1].id)"); await g.wait_for_timeout(500); await g.click("#cbody button:has-text('Watch several')"); await g.wait_for_timeout(500); print('several',await txt(g,'#several')); n=len(log()); await g.click('#several .w'); await g.wait_for_timeout(1200); print('  runs',log()[n:])
        await g.click('#tabs [data-view=live]'); await g.click("#kinds button:has-text('Recordings')"); await g.wait_for_timeout(600); print('recordings',await txt(g,'#guide'))
        await g.click("#guide .line .do:has-text('Stop')"); await g.wait_for_timeout(1500); n=len(log()); await g.click("#guide .line .do:has-text('Play')"); await g.wait_for_timeout(1200); print('play',log()[n:])
        await g.click('#extra'); await g.wait_for_timeout(500); await g.click("#bed button:has-text('60')"); await g.wait_for_timeout(700); print('sleep',await txt(g,'#bed'),round((J_:=await g.evaluate("st.sleepAt"))/60000-time.time()/60)); await g.click('#bed button'); await g.wait_for_timeout(600); print('  cancelled',await txt(g,'#bed')); await g.click('#more [data-close]')
        for w in(320,360,430):
            await g.set_viewport_size({'width':w,'height':780}); o=[]
            for k in('#guide','#recs',''):
                await g.evaluate("k=>{go('live');kind=k;drawGuide()}",k); await g.wait_for_timeout(120); o.append(await g.evaluate("document.querySelector('#guide').scrollWidth>document.querySelector('#guide').clientWidth||document.documentElement.scrollWidth>innerWidth"))
            await g.evaluate("about(Object.keys(epg)[0])"); await g.wait_for_timeout(500); o.append(await g.evaluate("[...document.querySelectorAll('#chan *')].some(e=>e.getBoundingClientRect().right>innerWidth+1)")); await g.evaluate("shut()"); print(w,'overflow',o)
        # ---- the TV screen
        async def k(*ks):
            for x in ks: await t.keyboard.press({'u':'ArrowUp','d':'ArrowDown','l':'ArrowLeft','r':'ArrowRight','o':'Enter','b':'Escape','m':'m'}[x]); await t.wait_for_timeout(60)
        S=lambda:t.evaluate("[view,zone,menu?menu.items.map(x=>x[0]):null]")
        await t.evaluate("zone='tabs';tab=0;view='home';draw()"); await k('r','r'); print('TV',await S(),await txt(t,'#told')); await k('d'); await k('r','r'); await t.wait_for_timeout(200); print('  two programmes on',await txt(t,'#told small'),'| lit',await txt(t,'.pr.f')); await k('o'); print('  OK on a later one',(await S())[2]); await k('d'); n=len(R()['timers']); await k('o'); await t.wait_for_timeout(700); print('  timers',n,'->',len(R()['timers']),await txt(t,'#toast')); await k('b'); await k('m'); print('  hold OK on now',(await S())[2]); await k('d','o'); await t.wait_for_timeout(1500); print('  recording',len(J('recordings.json')['recs']),await t.evaluate("st.recording.length")); n=len(log()); await k('o'); await t.wait_for_timeout(1500); print('  OK plays',log()[n:])
        for _ in range(60): await t.keyboard.press('ArrowRight')
        await t.wait_for_timeout(300); print('  far right: lit one on screen',await t.evaluate("(()=>{const q=document.querySelector('.pr.f').getBoundingClientRect();return [q.left|0,Math.min(q.right,innerWidth)|0,q.left>=250&&q.left<innerWidth-60]})()")); await k('b','b'); print('  back',await S())
        await k('u'); await t.evaluate("tab=3;show('recs');zone='tabs';draw()"); await k('d'); print('Recordings',await S(),await txt(t,'.tape.f')); 
        while await t.evaluate("!taped[m].r"): await k('d')
        await t.wait_for_timeout(200); n=len(log()); await k('m'); print('  options',await S()); await k('b'); await k('o'); await t.wait_for_timeout(1000); print('  OK plays',log()[n:]); await k('d'); await k('m'); x=len(R()['recs']); s=await S(); await k(*('d'*(len(s[2])-1)),'o'); print('  then',await S()); 
        if (await S())[2] and 'Delete it' in (await S())[2]: await k('d','o'); await t.wait_for_timeout(900); print('  deleted',x-len(R()['recs']))
        await t.evaluate("close();tab=1;show('live');zone='kinds';k=0;grid();draw()"); await k('r','m'); print('Live, hold OK',await S()); await k('b')
        print('errors',errs)
      finally:
        for x in(j,a,h): x.kill()
asyncio.run(main())
