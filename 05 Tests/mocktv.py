"""Fake Android TV using the published protobuf definitions, strict about both TLS certs."""
import asyncio, ssl, sys, hashlib, json, os, time, socket
sys.path.insert(0,'/home/claude/ref/x')
import importlib.util
def load(n):
    s=importlib.util.spec_from_file_location(n,f'/home/claude/ref/x/androidtvremote2/{n}.py');m=importlib.util.module_from_spec(s);s.loader.exec_module(m);return m
polo,rm=load('polo_pb2'),load('remotemessage_pb2')
from cryptography import x509
from cryptography.x509.oid import NameOID
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
import datetime
D='/home/claude/test/tv'; os.makedirs(D,exist_ok=True)
def ident():
    if os.path.exists(D+'/c.pem'): return
    k=rsa.generate_private_key(65537,2048); n=x509.Name([x509.NameAttribute(NameOID.COMMON_NAME,'atvremote/G10/G10_4K/Smart TV Pro/5C:36:B8:01:02:03')]); now=datetime.datetime.now(datetime.timezone.utc)
    c=x509.CertificateBuilder().subject_name(n).issuer_name(n).public_key(k.public_key()).serial_number(77).not_valid_before(now).not_valid_after(now+datetime.timedelta(days=3650)).sign(k,hashes.SHA256())
    open(D+'/c.pem','wb').write(c.public_bytes(serialization.Encoding.PEM)); open(D+'/k.pem','wb').write(k.private_bytes(serialization.Encoding.PEM,serialization.PrivateFormat.PKCS8,serialization.NoEncryption()))
ident()
paired=D+'/paired.pem'; LOG=open(D+'/log.txt','a',buffering=1)
def log(*a): print(*a,file=LOG)
S=dict(on=True,app='com.google.android.apps.tv.launcherx',vol=20,muted=False)
INSTALLED={'netflix://':'com.netflix.ninja','https://www.disneyplus.com':'com.disney.disneyplus','https://kayosports.com.au':'au.com.kayosports.tv','https://www.youtube.com':'com.google.android.youtube.tv'}
clients=set()
def ib(v): return v.to_bytes((v.bit_length()+7)//8,'big')
async def rd(r,cls):
    n=s=0
    while True:
        b=(await r.readexactly(1))[0]; n|=(b&127)<<s; s+=7
        if not b&128: break
    m=cls(); m.ParseFromString(await r.readexactly(n)); return m
def wr(w,m,split=False):
    b=m.SerializeToString(); n=len(b); h=b''
    while True:
        c=n&127; n>>=7; h+=bytes([c|(128 if n else 0)])
        if not n: break
    w.write(h+b)
def om(): m=polo.OuterMessage(); m.protocol_version=2; m.status=200; return m
async def pair(r,w):
    try:
        cl=x509.load_der_x509_certificate(w.get_extra_info('ssl_object').getpeercert(True))
        m=await rd(r,polo.OuterMessage); assert m.pairing_request.service_name=='atvremote',m; log('pair request',m.pairing_request.client_name)
        a=om(); a.pairing_request_ack.server_name='tv'; wr(w,a)
        m=await rd(r,polo.OuterMessage); assert m.options.input_encodings[0].type==3 and m.options.input_encodings[0].symbol_length==6 and m.options.preferred_role==1,m
        a=om(); e=a.options.input_encodings.add(); e.type=3; e.symbol_length=6; a.options.preferred_role=2; wr(w,a)
        m=await rd(r,polo.OuterMessage); assert m.configuration.encoding.symbol_length==6 and m.configuration.client_role==1,m
        sv=x509.load_pem_x509_certificate(open(D+'/c.pem','rb').read()); c,s=cl.public_key().public_numbers(),sv.public_key().public_numbers()
        nonce=os.urandom(2); h=hashlib.sha256(ib(c.n)+ib(c.e)+ib(s.n)+ib(s.e)+nonce).digest(); code=(bytes([h[0]])+nonce).hex().upper()
        open(D+'/code.txt','w').write(code); a=om(); a.configuration_ack.SetInParent(); wr(w,a)
        m=await rd(r,polo.OuterMessage)
        if m.secret.secret!=h: a=om(); a.status=402; wr(w,a); log('bad secret')
        else:
            open(paired,'ab').write(cl.public_bytes(serialization.Encoding.PEM)); a=om(); a.secret_ack.secret=h; wr(w,a); log('paired')
        await w.drain()
    except (asyncio.IncompleteReadError,ConnectionError) as e: log('pair end',type(e).__name__)
    except AssertionError as e: log('PAIR ASSERT',e)
    w.close()
def push_app():
    m=rm.RemoteMessage(); m.remote_ime_key_inject.app_info.app_package=S['app']; m.remote_ime_key_inject.app_info.counter=5; m.remote_ime_key_inject.text_field_status.counter_field=9; return m
def push_on(): m=rm.RemoteMessage(); m.remote_start.started=S['on']; return m
def push_vol(): m=rm.RemoteMessage(); v=m.remote_set_volume_level; v.volume_max=100; v.volume_level=S['vol']; v.volume_muted=S['muted']; return m
def cast(m): [wr(w,m) for w in list(clients)]
async def remote(r,w):
    ip=w.get_extra_info('peername')[0]; X=os.environ.get('STRICT','0'); log('knock from',ip)
    if (X>='1' and ip.startswith('127.')) or (X=='2' and ip=='192.168.77.5'): w.transport.abort(); return
    try:
        cl=w.get_extra_info('ssl_object').getpeercert(True)
        ok=os.path.exists(paired) and any(c.public_bytes(serialization.Encoding.DER)==cl for c in x509.load_pem_x509_certificates(open(paired,'rb').read()))
        if not ok: log('unknown client, hanging up'); w.close(); return
        m=rm.RemoteMessage(); m.remote_configure.code1=1|2|4|8|32|64|512|1<<10; m.remote_configure.device_info.model='Smart TV Pro'; m.remote_configure.device_info.vendor='TCL'; wr(w,m)
        m=await rd(r,rm.RemoteMessage); assert m.remote_configure.code1==615 and m.remote_configure.device_info.package_name=='atvremote',m
        m=rm.RemoteMessage(); m.remote_set_active.SetInParent(); wr(w,m)
        m=await rd(r,rm.RemoteMessage); assert m.remote_set_active.active==615,m
        clients.add(w); [wr(w,x) for x in (push_on(),push_vol(),push_app())]; log('connected')
        async def ping():
            i=0
            while True: await asyncio.sleep(5); i+=1; m=rm.RemoteMessage(); m.remote_ping_request.val1=i; wr(w,m)
        p=asyncio.create_task(ping())
        try:
            while True:
                m=await rd(r,rm.RemoteMessage); f=m.WhichOneof('') if False else [d.name for d,_ in m.ListFields()][0]
                if f=='remote_ping_response': log('pong',m.remote_ping_response.val1); continue
                if f=='remote_key_inject':
                    k=m.remote_key_inject; n=rm.RemoteKeyCode.Name(k.key_code); log('key',n,rm.RemoteDirection.Name(k.direction))
                    if n in('KEYCODE_POWER','KEYCODE_WAKEUP'):
                        S['on']=True if n=='KEYCODE_WAKEUP' else not S['on']; cast(push_on())
                    if not S['on']: continue
                    if n=='KEYCODE_HOME': S['app']='com.google.android.apps.tv.launcherx'; cast(push_app())
                    if n=='KEYCODE_VOLUME_UP': S['vol']+=1; cast(push_vol())
                    if n=='KEYCODE_VOLUME_MUTE': S['muted']=not S['muted']; cast(push_vol())
                elif f=='remote_app_link_launch_request':
                    l=m.remote_app_link_launch_request.app_link; log('link',l)
                    if l.startswith('tvremote://open/') and not os.path.exists(D+'/nolink'):
                        async def tramp(a): await asyncio.sleep(.5); S['app']=a; cast(push_app())
                        if not l.endswith('/au.com.stan.and'): asyncio.create_task(tramp(l.split('?')[0].rsplit('/',1)[1]))
                    if l=='tvremote://mirror': open(D+'/mirror','w')
                    if l in INSTALLED:
                        async def later(a): await asyncio.sleep(.6); S['app']=a; cast(push_app())
                        asyncio.create_task(later(INSTALLED[l]))
                elif f=='remote_ime_batch_edit': b=m.remote_ime_batch_edit; log('text',b.ime_counter,b.field_counter,b.edit_info[0].insert,b.edit_info[0].text_field_status.start,repr(b.edit_info[0].text_field_status.value))
                else: log('??',m)
        finally: p.cancel(); clients.discard(w)
    except (asyncio.IncompleteReadError,ConnectionError,ssl.SSLError) as e: log('remote end',type(e).__name__)
    except AssertionError as e: log('REMOTE ASSERT',e)
    w.close()
async def main():
    c=ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER); c.load_cert_chain(D+'/c.pem',D+'/k.pem')
    if len(sys.argv)>1: c.maximum_version=ssl.TLSVersion.TLSv1_2
    c.verify_mode=ssl.CERT_REQUIRED
    c.load_verify_locations(cadata=None,cafile=D+'/trust.pem')
    a=await asyncio.start_server(pair,'0.0.0.0',6467,ssl=c); b=await asyncio.start_server(remote,'0.0.0.0',6466,ssl=c)
    log('tv up',sys.argv[1:]); await asyncio.gather(a.serve_forever(),b.serve_forever())
asyncio.run(main())
