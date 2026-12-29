# A pretend broadcaster: live lists that move on, in every shape the real channels use.
import http.server,time,sys,threading,urllib.parse,gzip,datetime
T0=time.time(); SEG=1.0; KEEP=8; down=threading.Event(); hits=[]
def lst(base,ext,extra='',key='',win=KEEP,dur=SEG):
    n=int((time.time()-T0)/dur)+100; a=max(0,n-win); s='#EXTM3U\n#EXT-X-VERSION:6\n#EXT-X-TARGETDURATION:%d\n#EXT-X-MEDIA-SEQUENCE:%d\n%s'%(max(1,int(dur+.99)),a,key)
    for i in range(a,n):
        if i%25==0: s+='#EXT-X-DISCONTINUITY\n'
        s+=extra+'#EXTINF:%.3f,\n%s%d.%s\n'%(dur,base,i,ext)
    return s
def prog(ch,h,t,d=''):
    a=datetime.datetime.utcnow().replace(minute=0,second=0,microsecond=0)+datetime.timedelta(hours=h); f='%Y%m%d%H%M%S'
    return '<programme start="%s +0000" stop="%s +0000" channel="%s"><title lang="en">%s</title><desc>%s</desc></programme>'%(a.strftime(f),(a+datetime.timedelta(hours=1)).strftime(f),ch,t,d)
def guide(which):
    ids={'HK1':['Al.Jazeera.English.hk','euronews.hk'],'TR1':['TRT.1.tr'],'mine':['one.tv','x99']}.get(which,[])
    s='<?xml version="1.0"?><!DOCTYPE tv SYSTEM "xmltv.dtd"><tv>'+''.join('<channel id="%s"><display-name>%s</display-name></channel>'%(i,{'x99':'Channel Two HD'}.get(i,i)) for i in ids)
    return s+''.join(prog(i,h,'%s hour %d &amp; more'%(i.split('.')[0],h),'About it. '*50) for i in ids for h in range(-3,30))+'</tv>'
class H(http.server.BaseHTTPRequestHandler):
    def log_message(s,*a): pass
    def out(s,b,t='application/vnd.apple.mpegurl',code=200):
        if isinstance(b,str): b=b.encode()
        s.send_response(code); s.send_header('Content-Type',t); s.send_header('Content-Length',str(len(b))); s.end_headers(); s.wfile.write(b)
    def do_GET(s):
        p=urllib.parse.urlparse(s.path).path; hits.append(p)
        if p=='/ctl/down': down.set(); return s.out('ok')
        if p=='/ctl/up': down.clear(); return s.out('ok')
        if p.startswith('/g/'): return s.out(gzip.compress(guide(p[3:].split('.')[0].replace('epg_ripper_','')).encode()),'application/gzip')
        if p=='/list.m3u': return s.out('#EXTM3U url-tvg="http://127.0.0.1:8398/g/mine.xml.gz,http://x.example/get.php?username=a&password=b"\n#EXTINF:-1 tvg-id="one.tv",Channel One\nhttp://127.0.0.1:8398/plain.m3u8\n#EXTINF:-1,Channel Two\nhttp://127.0.0.1:8398/master.m3u8\n#EXTINF:-1,Locked\nhttp://127.0.0.1:8398/locked.m3u8\n#EXTINF:-1,Parts\nhttp://127.0.0.1:8398/parts.m3u8\n#EXTINF:-1,Long window\nhttp://127.0.0.1:8398/long.m3u8\n#EXTINF:-1,Ranges\nhttp://127.0.0.1:8398/range.m3u8\n')
        if down.is_set(): return s.out('no','text/plain',503)
        if p=='/master.m3u8': return s.out('#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=900000,RESOLUTION=640x360\nlow.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=9000000,RESOLUTION=1920x1080\nhigh.m3u8\n#EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=1280x720\nmid.m3u8\n')
        if p=='/parts.m3u8': return s.out('#EXTM3U\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="g",NAME="x",DEFAULT=YES,URI="snd.m3u8"\n#EXT-X-STREAM-INF:BANDWIDTH=2000000,RESOLUTION=960x540,CODECS="avc1.4d401f,mp4a.40.2",AUDIO="g"\nvid.m3u8\n')
        if p=='/plain.m3u8': return s.out(lst('p','ts'))
        if p in('/low.m3u8','/mid.m3u8','/high.m3u8'): return s.out(lst(p[1:-5],'ts'))
        if p=='/vid.m3u8': return s.out(lst('v','m4s','','#EXT-X-MAP:URI="vinit.mp4"\n'))
        if p=='/snd.m3u8': return s.out(lst('a','m4s','','#EXT-X-MAP:URI="ainit.mp4"\n'))
        if p=='/locked.m3u8': return s.out(lst('k','ts','','#EXT-X-KEY:METHOD=AES-128,URI="key"\n'))
        if p=='/long.m3u8': return s.out(lst('l','ts',win=60))
        if p=='/range.m3u8': return s.out(lst('r','ts','#EXT-X-BYTERANGE:1880@3760\n'))
        b=(p.encode()+b'|')*600
        if s.headers.get('Range'):
            a,z=map(int,s.headers['Range'][6:].split('-')); s.send_response(206); s.send_header('Content-Length',str(z-a+1)); s.end_headers(); s.wfile.write((b*9)[a:z+1]); return
        s.out(b,'video/mp2t')
http.server.ThreadingHTTPServer(('127.0.0.1',8398),H).serve_forever()
