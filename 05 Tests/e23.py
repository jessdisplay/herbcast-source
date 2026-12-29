# playlists: tested, dead ones hidden, refreshed daily, limits, focus kept, last tap wins, update waits
import asyncio,subprocess,os,json,http.server,threading,time
from playwright.async_api import async_playwright
D='/home/claude/test/'; B='http://localhost:8394'; state={'v':1,'seen':{},'down':False}
def m3u(ks): return '#EXTM3U\n'+''.join(f'#EXTINF:-1 group-title="G",{k}\n{B}/{k}\n' for k in ks)
LIVE='#EXTM3U\n#EXT-X-TARGETDURATION:4\n#EXTINF:4,\n/seg.ts\n'
class H(http.server.BaseHTTPRequestHandler):
    def do_GET(s):
        p=s.path; n=state['seen'][p]=state['seen'].get(p,0)+1; code=200; b=b''
        if p=='/list.m3u':
            if state['v']==0: code=500
            else: b=m3u(['good.m3u8','dead.m3u8','flaky.m3u8','busy.m3u8','radio.mp3','drm.m3u8','page.m3u8','ua.m3u8']+(['newbie.m3u8'] if state['v']==2 else [])).replace(f'{B}/ua.m3u8','#EXTVLCOPT:http-user-agent=Special\n'+f'{B}/ua.m3u8').encode()
        elif p=='/alldead.m3u': b=m3u(['dead.m3u8?a','dead.m3u8?b']).encode()
        elif p.startswith('/n'+'n'): b=m3u(['good.m3u8?'+p[1:]]).encode()
        elif p.startswith('/good') or p.startswith('/newbie') or p=='/one.m3u8': b=LIVE.encode()
        elif p.startswith('/dead'): code=404
        elif p=='/flaky.m3u8': code=500 if n%2 else 200; b=LIVE.encode()
        elif p=='/busy.m3u8': code=429
        elif p=='/drm.m3u8': b=(LIVE+'#EXT-X-KEY:METHOD=SAMPLE-AES,KEYFORMAT="com.apple.streamingkeydelivery"\n').encode()
        elif p=='/page.m3u8': b=b'<html>'+b'x'*4000
        elif p=='/ua.m3u8': code=200 if s.headers.get('User-Agent')=='Special' else 403; b=LIVE.encode()
        elif p in('/seg.ts',): b=b'G'*4000
        elif p=='/radio.mp3':
            s.send_response(200); s.end_headers()
            try:
                for _ in range(400): s.wfile.write(b'\xff'*4096); time.sleep(.02)
                state['endless']=True
            except OSError: state['endless']=False
            return
        elif p=='/m.m3u8': b=LIVE.encode()
        s.send_response(code); s.send_header('Content-Length',str(len(b))); s.end_headers(); s.wfile.write(b)
    def log_message(s,*a): pass
def log(): return [l for l in open('/tmp/adbd.log').read().split('\n') if l]
async def main():
    for f in(D+'jc13/off.json',D+'jc13/playlists.json','/tmp/playing','/tmp/netdown','/tmp/asleep'):
        if os.path.exists(f): os.remove(f)
    threading.Thread(target=http.server.ThreadingHTTPServer(('',8394),H).serve_forever,daemon=True).start()
    open('/tmp/unblocked','w').close(); open('/tmp/allow','w').write('yes'); y=subprocess.Popen(['python3','chksrv.py'],cwd=D); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL); await asyncio.sleep(1)
    J=lambda day='':subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j23.out','a'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'19','CHK':'1','DAY':day}); open(D+'j23.out','w').close(); j=J()
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await (await b.new_context(viewport={'width':390,'height':844},device_scale_factor=2)).new_page(); g.on('pageerror',lambda e:print('ERR',e)); await asyncio.sleep(3); await g.goto('http://localhost:8377/'); await g.wait_for_function("()=>st&&st.phase==='ready'&&guide.length"); await g.evaluate("go('live')"); print('title',await g.title())
        L="guide.filter(x=>x.link).map(x=>[x.name,x.items.map(c=>c.name.replace('.m3u8','')).join(' '),x.hidden,x.testing])"
        async def add(u):
            await g.fill('#link',u); await g.locator('#own button').click(); await g.wait_for_timeout(900); t=await g.locator('#toast').inner_text(); await g.evaluate("tx({do:'clear'})"); return t
        print('add',await add('localhost:8394/list.m3u'.replace('localhost','http://localhost')),await g.evaluate(L)); await g.locator('#kinds button',has_text='List').click(); print('note 1:',await g.locator('.rest').first.inner_text()); await g.wait_for_timeout(2500); print('tested',await g.evaluate(L)); print('note 2:',await g.locator('.rest').first.inner_text(),'| radio cut short:',state.get('endless') is False); await g.screenshot(path='/tmp/p42.png'); await g.locator('#kinds button').first.click()
        print('one channel link:',await add(B+'/one.m3u8')); print('all dead:',await add(B+'/alldead.m3u')); await g.wait_for_timeout(2500); await g.locator('#kinds button',has_text='Alldead').click(); print('  ',await g.locator('.rest').first.inner_text(),'| can remove',await g.locator('#guide button.alt').count()); await g.locator('#kinds button').first.click()
        for i in range(5): await add(f'{B}/nn{i}.m3u')
        print('8 lists',len(await g.evaluate(L)),'| ninth:',await add(B+'/nn9.m3u'),'| same one again:',await add(B+'/list.m3u'),'| order kept:',(await g.evaluate(L))[0][0]); await g.wait_for_timeout(2500)
        await g.fill('#link','half typed'); await g.focus('#link'); await g.evaluate("loadGuide()"); await g.wait_for_timeout(400); print('typing kept:',await g.evaluate("[document.activeElement.id,$('#link').value]")); await g.evaluate("$('#link').value='';$('#link').blur()"); await g.wait_for_timeout(600)
        n=len(log()); await g.evaluate("tx({do:'tune',text:'good'});tx({do:'tune',text:'flaky'});tx({do:'tune',text:'direct'})"); await g.wait_for_timeout(6500); print('last tap wins:',await g.evaluate('[st.channel,st.tuning]'))
        j.kill(); j.wait(); state['v']=2; j=J('3000'); await g.wait_for_timeout(9000); print('refreshed:',(await g.evaluate(L))[0]); state['v']=0; await g.wait_for_timeout(5000); print('source gone, kept:',(await g.evaluate(L))[0])
        await g.evaluate("go('live')"); await g.locator('#kinds button',has_text='List').click(); await g.locator('#guide button.alt').click(); await g.wait_for_timeout(6000); print('removed stays removed:','List' not in [x[0] for x in await g.evaluate(L)],len(await g.evaluate(L)))
      finally: j.kill(); a.kill(); y.kill(); [os.remove(f) for f in(D+'jc13/off.json',D+'jc13/playlists.json','/tmp/unblocked','/tmp/playing') if os.path.exists(f)]
asyncio.run(main())
