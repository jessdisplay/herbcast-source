# Sport + Wildlife, from a made-up playlist: picked, ordered, played, changed by hand, kept after a restart, and shown on the TV screen
import asyncio,subprocess,os,json
from playwright.async_api import async_playwright
D='/home/claude/test/'; bad=[]
def log(): return [l for l in open('/tmp/adbd.log').read().split('\n') if l]
def check(what,ok,got=''):
    print('PASS' if ok else 'FAIL',what,'' if ok else got); bad.extend([] if ok else [what])
async def main():
    for f in('sport-wildlife.json','favourites.json','playlists.json'):
        if os.path.exists(D+'jc13/'+f): os.remove(D+'jc13/'+f)
    open('/tmp/allow','w').write('yes'); y=subprocess.Popen(['python3','plsrv.py'],cwd=D); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL)
    J=lambda:subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j33.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'28'}); j=J()
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); errs=[]
        g=await (await b.new_context(viewport={'width':390,'height':844},device_scale_factor=2)).new_page(); g.on('pageerror',lambda e:errs.append(str(e)))
        R="()=>st&&st.phase==='ready'&&guide.length"; S="guide.find(g=>g.smart)"
        await asyncio.sleep(3); await g.goto('http://localhost:8377/'); await g.wait_for_function(R); await g.evaluate("go('live')")
        check('no list before a playlist is added',not await g.evaluate("!!"+S))
        await g.fill('#link','http://localhost:8396/sport.m3u'); await g.locator('#own button').click(); await g.wait_for_function("()=>!!"+S,timeout=15000)
        items=await g.evaluate(S+".items.map(c=>[c.name,c.sportCategory,!!c.backup])"); names=[i[0] for i in items]; print('  ',[(n,c) for n,c,_ in items])
        teams=['Cardinals.TV HD','New England Patriots FHD','Pittsburgh Penguins FHD','Seattle Kraken FHD','San Jose Sharks FHD']
        check('all five teams are in it',all(t in names for t in teams),names)
        wrong=['Arizona Cardinals HD','Cronulla Sharks HD','Hong Kong News HD','Minnesota Wild FHD','ESPN Radio','ABC Kids','Crab Cakes Kitchen','Food Network HD']
        check('look-alikes stay out',not any(w in names for w in wrong),names)
        check('4K golf first, HD as its backup',items[0][0].endswith('4K') and items[1][2] and items[1][0].endswith('HD'),items[:2])
        check('PGA Tour counts as golf',['PGA Tour Live 1','Golf',False] in items,names)
        check('no stream links reach the phone',await g.evaluate("!/localhost:8396\\/s\\//.test(JSON.stringify(guide))"))
        await g.evaluate("kind='Sport + Wildlife';drawGuide()"); await g.screenshot(path='/home/claude/work/shots/s1.png')
        i=await g.evaluate(S+".items.find(c=>c.name.includes('Penguins')).id"); n=len(log()); await g.locator(f'.chan[data-id="{i}"]').first.click(); await g.wait_for_timeout(1500)
        ran=[l for l in log()[n:] if 'PlayerActivity' in l]; check('tapping a team channel plays it on the TV',len(ran)==1 and i in ran[0],log()[n:])
        await g.evaluate(f"go('live');about('{i}')"); await g.wait_for_timeout(500); await g.screenshot(path='/home/claude/work/shots/s2.png')
        t=await g.locator('#cbody button').all_inner_texts(); check('sheet has Watch, Record and Remove',t[:2]==['Watch','Record'] and 'Remove from Sport + Wildlife' in t,t)
        n=len(log()); await g.locator('#cbody button',has_text='Record').first.click(); await g.wait_for_timeout(900)
        await g.locator('#cbody button',has_text='Remove from Sport').click(); await g.wait_for_timeout(1200); check('taken off by hand',not await g.evaluate(f"smartLiked('{i}')"))
        f=await g.evaluate("guide.find(x=>x.link).items.find(c=>c.name==='Food Network HD').id"); await g.evaluate(f"about('{f}')"); await g.locator('#cbody button',has_text='Add to Sport').click(); await g.wait_for_timeout(1200); check('added by hand',await g.evaluate(f"smartLiked('{f}')"))
        j.kill(); j.wait(); j=J(); await g.wait_for_timeout(6000); await g.wait_for_function(R); await g.evaluate("loadGuide()"); await g.wait_for_timeout(900)
        check('both choices kept after a restart',await g.evaluate(f"smartLiked('{f}')&&!smartLiked('{i}')"))
        v=await (await b.new_context(viewport={'width':1920,'height':1080})).new_page(); v.on('pageerror',lambda e:errs.append('tv '+str(e))); await v.goto('http://127.0.0.1:8377/tv.html'); await v.wait_for_function("()=>guide.length&&st&&st.phase==='ready'"); await v.wait_for_timeout(800)
        await v.evaluate("view='live';zone='grid';k=guide.findIndex(x=>x.smart);kinds();draw()"); await v.wait_for_timeout(500); await v.screenshot(path='/home/claude/work/shots/s3.png')
        check('the TV screen has the same list',await v.evaluate("guide[k].items.length")==await g.evaluate(S+".items.length"))
        await v.evaluate("options(guide[k].items[0])"); m=await v.locator('#menu p').all_inner_texts(); check('hold OK on the TV can remove it',m[-1]=='Remove from Sport + Wildlife' and 'Record' in m,m)
        for w in (320,430): 
            await g.set_viewport_size({'width':w,'height':844}); await g.wait_for_timeout(250); check(f'fits a {w} px phone',await g.evaluate("document.documentElement.scrollWidth<=innerWidth"))
        body=await g.evaluate("document.body.innerHTML.toLowerCase()"); check('no login boxes on the page',not any(w in body for w in('xtream','stalker','type="password"','iptv provider')))
        for app in ('DAZN','MLB'):
            await g.evaluate("go('watch')"); n=len(log()); await g.locator('.card.get',has_text=app).first.click(); await g.wait_for_timeout(1500); check('Add '+app+' opens the app store',any('market://search?q='+app in l for l in log()[n:]),log()[n:])
        check('no page errors',not errs,errs)
      finally: j.kill(); a.kill(); y.kill()
    print('FAILED: '+', '.join(bad) if bad else 'ALL PASSED')
asyncio.run(main())
