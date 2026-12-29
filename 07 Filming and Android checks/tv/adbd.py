import asyncio,struct,os,re,time
C={n:int.from_bytes(n.encode(),'little') for n in('CNXN','AUTH','OPEN','OKAY','CLSE','WRTE')};N={v:k for k,v in C.items()}
LOG=open('/tmp/adbd.log','a',buffering=1);S={'front':'com.google.android.apps.tv.launcherx'}
async def conn(r,w):
    def wr(c,a,b,d=b''): w.write(struct.pack('<6I',C[c],a,b,len(d),sum(d),C[c]^0xffffffff)+d)
    async def rd():
        c,a,b,n,s,m=struct.unpack('<6I',await r.readexactly(24)); return N[c],a,b,await r.readexactly(n)
    try:
        await rd(); wr('CNXN',0x01000001,1048576,b'device::ro.product.name=tcl;'); rid=100
        while True:
            c,a,b,d=await rd()
            if c=='OPEN':
                rid+=1; cmd=d[:-1].decode()[5:]; wr('OKAY',rid,a)
                if 'app_process' in cmd: wr('WRTE',rid,a,b'ready\n'); continue
                if cmd=='echo ok': out='ok\n'
                elif cmd.startswith('dumpsys'): out='  mCurrentFocus=Window{1a2b u0 %s/x.Main}\n'%S['front']
                else:
                    LOG.write('RUN '+cmd+'\n'); m=re.search(r"-p ([\w.]+)",cmd) or re.search(r"-n '([\w.]+)/",cmd); out='Starting: Intent'
                    if '.PlayerActivity --es channel ' in cmd: open('/tmp/playing','w').write(cmd.split('channel ')[1].split()[0]); S['front']='fish.wonder.tvremote'
                    elif m:
                        S['front']=m[1]
                        if os.path.exists('/tmp/playing'): os.remove('/tmp/playing')
                wr('WRTE',rid,a,out.encode()); wr('CLSE',rid,a)
            elif c=='WRTE':
                wr('OKAY',b,a)
                for l in d.decode().split('\n'):
                    if l: LOG.write('BTN %s\n'%l)
                    if l=='k 223 3': open('/tmp/asleep','w')
                    if l=='k 224 3' and os.path.exists('/tmp/asleep'): os.remove('/tmp/asleep')
                    if l=='p 3 3': S['front']='com.google.android.apps.tv.launcherx'
                    if l=='p 4 3':
                        S['front']='fish.wonder.tvremote'
                        if os.path.exists('/tmp/playing'): os.remove('/tmp/playing')
    except (asyncio.IncompleteReadError,ConnectionError): pass
    w.close()
async def main():
    s=await asyncio.start_server(conn,'127.0.0.1',5599); await s.serve_forever()
asyncio.run(main())
