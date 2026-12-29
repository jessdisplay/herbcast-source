import asyncio,subprocess,os,json,hashlib,shutil
from playwright.async_api import async_playwright
D='/home/claude/test/'; W='/tmp/repo'; shutil.rmtree(W,ignore_errors=True); os.makedirs(W)
apk=open('/home/claude/tvapp/out/Herbcast.apk','rb').read(); sha=hashlib.sha256(apk).hexdigest(); print('file',len(apk),sha[:12])
def pub(code,s=sha): open(W+'/a.apk','wb').write(apk); json.dump({'code':code,'name':'x','file':'a.apk','sha256':s},open(W+'/latest.json','w'))
def java(v): return subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'j14.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':str(v)})
def inst(): return [l for l in open('/tmp/adbd.log').read().split('\n') if 'INSTALLED' in l or 'ERROR' in l]
async def main():
    open('/tmp/allow','w').write('yes'); h=subprocess.Popen(['python3','-m','http.server','8398','-d',W],stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D); j=java(10)
    async with async_playwright() as p:
      try:
        b=await p.chromium.launch(); g=await b.new_page()
        async def visit(): 
            n=len(inst()); await g.goto('http://localhost:8377/'); await g.wait_for_timeout(2500); return inst()[n:],await g.evaluate("st&&[st.phase,st.error]")
        await asyncio.sleep(3); print('no folder yet  ',await visit())
        pub(10); print('same version   ',await visit()); pub(9); print('older version  ',await visit()); pub(11,'0'*64); print('damaged file   ',await visit())
        open('/tmp/refuse','w'); pub(11); print('wrong signature',await visit()); print('  not retried  ',await visit()); os.remove('/tmp/refuse')
        j.kill(); j.wait(); j=java(10); await asyncio.sleep(3); print('new version    ',await visit())
        j.kill(); j.wait(); await g.evaluate("window.zz=1"); j=java(11); await g.wait_for_timeout(5000); print('page reloaded itself after update:',await g.evaluate("window.zz===undefined"),'| still installs again?',inst()[-1:] and len(inst()))
      finally: j.kill(); a.kill(); h.kill()
asyncio.run(main())
