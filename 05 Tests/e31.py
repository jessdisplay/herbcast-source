# the TV screen: every place the remote can go, what OK does, Back, and what happens when things fail
import asyncio,subprocess,os,json,urllib.request
from playwright.async_api import async_playwright
D='/home/claude/test/'; log=lambda:[l for l in open('/tmp/adbd.log').read().split('\n') if l]
async def main():
    for f in('/tmp/stuck','/tmp/playing','/tmp/asleep',D+'jc13/feed.json'):
        if os.path.exists(f): os.remove(f)
    ids=[c for c in json.load(open('/home/claude/tvapp/assets/channels.json'))]
    apps=['com.netflix.ninja','com.disney.disneyplus','au.com.streamotion.ares.tv']
    S=[dict(id=i,name=f'Show number {i}',year='2024',rating=8.1,genres=['Drama'],about='About it. '*30,service=apps[i%3],link='https://www.netflix.com/title/8011' if i%3==0 else '',weight=50,kind='Scripted',lang='English',img='http://x/y.jpg',url='http://x',bg='http://x/z.jpg',**({'anime':True} if i<6 else {})) for i in range(1,40)]
    now=int(__import__('time').time()*1000)
    json.dump(dict(built=now,app=21,hero=[1,2,3],new=list(range(10,30)),best=list(range(1,12)),shows=S),open(D+'jc13/feed.json','w'))
    open('/tmp/allow','w').write('yes'); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL)
    def desk(): return subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j31.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'21'})
    j=desk()
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':960,'height':540},device_scale_factor=2)).new_page(); errs=[]; g.on('pageerror',lambda e:errs.append(str(e)))
        await asyncio.sleep(3); await g.goto('http://127.0.0.1:8377/tv.html'); await g.wait_for_function("rows.length>4&&guide.length&&st&&st.phase==='ready'",timeout=20000); await g.wait_for_timeout(600)
        S=lambda:g.evaluate("[view,zone,zone==='rows'?rows[r].name+' '+rows[r].i:zone==='kinds'?guide[k].name:zone==='grid'?g+' '+guide[k].items[g].name:tab]")
        async def k(*ks):
            for x in ks: await g.keyboard.press({'u':'ArrowUp','d':'ArrowDown','l':'ArrowLeft','r':'ArrowRight','o':'Enter','b':'Escape'}[x]); await g.wait_for_timeout(35)
        print('rows',await g.evaluate("rows.map(x=>x.name+':'+x.cards.length)")); print('start',await S())
        await k('r','r','l'); print('right right left',await S()); await k('d'); print('down',await S()); await k(*'rrrrrrrrrrrrrrrrrrrr'); print('far right',await S())
        # focused card fully on screen for every card of every row
        bad=await g.evaluate("""async()=>{const bad=[];for(let R=0;R<rows.length;R++){r=R;zone='rows';for(const i of[0,1,Math.floor(rows[R].cards.length/2),rows[R].cards.length-1]){if(i>=rows[R].cards.length)continue;rows[R].i=i;draw();await new Promise(x=>setTimeout(x,380));const q=rows[R].cards[i].e.getBoundingClientRect();if(q.left<0||q.right>innerWidth+1||q.top<250||q.bottom>innerHeight+(rows[R].kind==='poster'?20:1))bad.push([rows[R].name,i,q.left|0,q.right|0,q.top|0,q.bottom|0])}}return bad}"""); print('cards off screen',bad)
        await k('b'); print('back from last row',await S(),end=' '); print('| back at start leaves:',await g.evaluate("(rows[0].i=0,key('back',false))"))
        await k('u'); print('up',await S()); await k('r'); print('right',await S()); await k('d','d'); print('down down',await S()); await k('r'); print('right',await S()); await k('d','d','r','r'); print('grid',await S())
        n=len(log()); await k('o'); await g.wait_for_timeout(1800); print('OK plays',log()[n:],'| toast',await g.evaluate("$('#toast').textContent")); 
        await k('b'); print('back',await S()); await k('b'); print('back',await S())
        async def pick(name,i): await g.evaluate("([n,i])=>{r=rows.findIndex(x=>x.name===n);rows[r].i=i;zone='rows';last=0;draw()}",[name,i])
        await g.wait_for_timeout(500)
        ch=await g.evaluate("(()=>{for(let a=0;a<guide.length;a++){const i=guide[a].items.findIndex(c=>c.url);if(i>=0)return guide[a].items[i].id}})()")
        n=len(log()); await g.evaluate("id=>{last=0;choose({kind:'chan',of:chan(id)})}",ch); await g.wait_for_timeout(1500); print('direct channel',log()[n:]); print('last watched row',await g.evaluate("(build(),rows.find(x=>x.name==='Last watched').cards.length)")); os.path.exists('/tmp/playing') and os.remove('/tmp/playing')
        await pick('Your apps',0); n=len(log()); await k('o','o','o'); await g.wait_for_timeout(1500); print('app, OK three times fast',[l for l in log()[n:] if 'RUN' in l])
        await pick('Tonight',2); n=len(log()); await k('o'); await g.wait_for_timeout(1800); print('show',await g.evaluate("$('#said h1').textContent+' / '+$('#press').textContent"),[l for l in log()[n:] if 'RUN' in l])
        # Herbcast itself isn't among the apps on its own screen, but is on the phone
        print('self listed',await g.evaluate("apps.some(a=>a.id===ME)"))
        # app restarts under the page
        await pick('New this week',5); j.kill(); await g.wait_for_timeout(1500); await k('r'); print('TV app gone, still moves',await S()); await k('o'); print('OK says',await g.evaluate("$('#toast').textContent")); j=desk(); await g.wait_for_function("ws&&ws.readyState===1&&st.phase==='ready'",timeout=20000); await g.wait_for_timeout(500); print('back again, same place',await S())
        # comes back where you were
        await g.reload(); await g.wait_for_function("rows.length>4&&guide.length",timeout=20000); await g.wait_for_timeout(500); print('reopened',await S())
        # no web pictures at all, big playlist
        big=[dict(id=f'p{i}',name=f'Channel {i}',url='http://x/',logo='') for i in range(2000)]
        await g.evaluate("b=>{guide.push({name:'Big list with quite a long name here',items:b,link:'x'});kinds();show('live');zone='kinds';k=guide.length-1;grid();draw()}",big); await k('r'); t=await g.evaluate("(()=>{const t=performance.now();for(let i=0;i<300;i++)key('down',true);return(performance.now()-t)/300})()"); print('2000 channels:',await S(),'ms per press',round(t,2),'tiles drawn',await g.evaluate("tiles.size"))
        t=await g.evaluate("(()=>{show('home');zone='rows';r=0;const t=performance.now();for(let i=0;i<200;i++)key(i%40<20?'right':'left',true);return(performance.now()-t)/200})()"); print('home ms per press',round(t,2))
        print('errors',errs)
      finally: j.kill(); a.kill()
asyncio.run(main())
