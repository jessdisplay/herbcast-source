# a stand-in for the TV's debug bridge: strict about headers, checksums, keys and flow control
import asyncio,struct,os,base64,re,sys
from cryptography.hazmat.primitives.asymmetric import rsa,padding,utils
from cryptography.hazmat.primitives import hashes
C={n:int.from_bytes(n.encode(),'little') for n in('CNXN','AUTH','OPEN','OKAY','CLSE','WRTE')};N={v:k for k,v in C.items()}
KNOWN='/tmp/adbkeys';LOG=open('/tmp/adbd.log','a',buffering=1);S={'front':'com.google.android.apps.tv.launcherx'}
def log(*a): print(*a,file=LOG)
def known(): return open(KNOWN).read().split('\n') if os.path.exists(KNOWN) else []
def pub(b64):
    d=base64.b64decode(b64); assert len(d)==524; w,n0=struct.unpack('<II',d[:8]); n=int.from_bytes(d[8:264],'little'); rr=int.from_bytes(d[264:520],'little'); e=struct.unpack('<I',d[520:])[0]
    assert w==64 and (n*n0)%2**32==2**32-1 and rr==pow(2,4096,n); return rsa.RSAPublicNumbers(e,n).public_key()
import time
async def conn(r,w):
    born=time.time()
    async def rd():
        h=await r.readexactly(24); c,a,b,n,s,m=struct.unpack('<6I',h); assert m==c^0xffffffff; d=await r.readexactly(n); assert s==sum(d)&0xffffffff; return N[c],a,b,d
    def wr(c,a,b,d=b''): w.write(struct.pack('<6I',C[c],a,b,len(d),sum(d),C[c]^0xffffffff)+d)
    try:
        c,v,mx,d=await rd(); assert c=='CNXN' and d.startswith(b'host::'),(c,d); ok=False
        tok=os.urandom(20); wr('AUTH',1,0,tok)
        c,a,_,d=await rd(); assert c=='AUTH' and a==2
        for k in known():
            if k:
                try: pub(k).verify(d,tok,padding.PKCS1v15(),utils.Prehashed(hashes.SHA1())); ok=True
                except Exception as e: pass
        if not ok:
            wr('AUTH',1,0,os.urandom(20)); c,a,_,d=await rd(); assert c=='AUTH' and a==3 and d[-1]==0; k=d[:-1].decode().split(' ')[0]; pub(k); log('ASKED ON TV',d[:-1].decode().split(' ')[1])
            while not os.path.exists('/tmp/allow'): await asyncio.sleep(.1)
            if open('/tmp/allow').read().strip()=='no': w.close(); return
            open(KNOWN,'a').write(k+'\n')
        wr('CNXN',0x01000001,1048576,b'device::ro.product.name=tcl;'); log('IN'); rid=100; st={}; up={}
        while True:
            c,a,b,d=await rd()
            if os.path.exists('/tmp/stuck') and os.path.getmtime('/tmp/stuck')>born: await asyncio.sleep(999)
            if c=='OPEN':
                rid+=1; cmd=d[:-1].decode(); assert cmd.startswith('exec:') and d[-1]==0; cmd=cmd[5:]; st[rid]=a; wr('OKAY',rid,a)
                async def go(rid,a,cmd):
                    if 'app_process' in cmd: assert cmd=="CLASSPATH='/data/app/x/base.apk' app_process / fish.wonder.tvremote.Shell 2>&1",cmd; await asyncio.sleep(.4); wr('WRTE',rid,a,b'WARNING: linker\n'); wr('WRTE',rid,a,b'ready\n'); return
                    out=''
                    if cmd=='echo ok': wr('WRTE',rid,a,b'ok\n'); wr('CLSE',rid,a); return
                    if cmd.startswith('cmd package install'):
                        up[rid]=[int(re.search(r'-S (\d+)',cmd)[1]),b'',a]; return
                    if '.PlayerActivity --es channel ' in cmd and not os.path.exists('/tmp/noplay'):
                        open('/tmp/playing','w').write(cmd.split('channel ')[1].split()[0]); S['front']='fish.wonder.tvremote'
                    if cmd.startswith('dumpsys'): out='  mCurrentFocus=null\n  mCurrentFocus=Window{1a2b u0 %s/x.Main}\n'%S['front']
                    else:
                        log('RUN',cmd); m=re.search(r"-p ([\w.]+)",cmd) or re.search(r"-n '([\w.]+)/",cmd)
                        if 'stan' in cmd and '-d' in cmd: out='Error: Activity not started, unable to resolve Intent'
                        else:
                            out='Starting: Intent'
                            if m and 'tvremote' not in m[1]:
                                async def later(x=m[1]): await asyncio.sleep(.6); S['front']=x
                                asyncio.create_task(later())
                    if out: wr('WRTE',rid,a,out.encode())
                    wr('CLSE',rid,a)
                asyncio.create_task(go(rid,a,cmd))
            elif c=='WRTE':
                assert b in st; wr('OKAY',b,a)
                if b in up:
                    assert len(d)<=4096; up[b][1]+=d
                    if len(up[b][1])>=up[b][0]:
                        import hashlib; log('INSTALLED',len(up[b][1]),hashlib.sha256(up[b][1]).hexdigest()[:12]); msg=b'Success\n' if not os.path.exists('/tmp/refuse') else b'Failure [INSTALL_FAILED_UPDATE_INCOMPATIBLE]\n'; wr('WRTE',b,a,msg); wr('CLSE',b,a)
                    continue
                for l in d.decode().split('\n'):
                    if not l: continue
                    log('BTN',l)
                    if l in('k 223 3','p 223 3'): open('/tmp/asleep','w')
                    if l in('k 224 3','p 224 3') and os.path.exists('/tmp/asleep'): os.remove('/tmp/asleep')
                    if l in('k 3 3','p 3 3'): S['front']='com.google.android.apps.tv.launcherx'
            elif c=='CLSE': st.pop(b,None)
    except asyncio.IncompleteReadError: pass
    except AssertionError as e: log('PROTOCOL ERROR',repr(e))
    w.close()
async def main():
    s=await asyncio.start_server(conn,'127.0.0.1',int(sys.argv[1])); await s.serve_forever()
asyncio.run(main())
