import http.server,json,os
B='http://localhost:8395'
hits={}
M='#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1\nsub/v.m3u8\n'; V='#EXTM3U\n#EXTINF:4,\na.ts\n#EXTINF:4,\nb.ts\n'
json.dump([{'name':'A','items':[{'id':k.replace('/',''),'name':k,'logo':'','url':f'{B}/{k}/m.m3u8'} for k in('good','master403','seg403','html','flaky','gone','direct','redir','good/2','good/3')]},{'name':'B','items':[{'id':'onlyblocked','name':'x','logo':'','url':B+'/master403/m.m3u8'}]}],open('/home/claude/test/chk.json','w'))
class H(http.server.BaseHTTPRequestHandler):
    def do_GET(s):
        if os.path.exists('/tmp/netdown'): s.connection.close(); return
        _,k,*r=s.path.split('/'); f=r[-1]; n=hits[s.path]=hits.get(s.path,0)+1; code=200; b=b''
        if k=='redir': s.send_response(302); s.send_header('Location','/good/m.m3u8'); s.end_headers(); return
        if f=='m.m3u8': b=(V if k=='direct' else M).encode()
        elif f=='v.m3u8': b=V.encode()
        else: b=b'G'*5000
        if k=='master403' and not os.path.exists('/tmp/unblocked') or k=='seg403' and f.endswith('.ts') or k=='flaky' and f=='m.m3u8' and n%4==1: code=403
        if k=='gone' and f=='m.m3u8': code=404
        if k=='html': b=b'<html>not in your country</html>'
        s.send_response(code); s.end_headers(); s.wfile.write(b)
    def log_message(s,*a): pass
http.server.ThreadingHTTPServer(('',8395),H).serve_forever()
