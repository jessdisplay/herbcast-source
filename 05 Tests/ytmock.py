import http.server
live='<link rel="canonical" href="https://www.youtube.com/watch?v=LIVE_VIDEO1">"isLiveNow":true'
class H(http.server.BaseHTTPRequestHandler):
    def do_GET(s):
        _,c,k=s.path.split('/')
        b='x'*300000
        if c=='w' or k=='live': b+='<meta name="title" content="Bob &amp; the &quot;big&quot; one %s">'%k
        if c=='w': b+='"playabilityStatus":{"status":"%s"'%('UNPLAYABLE' if k.startswith('BARRED') else 'OK')
        if c=='UCUxxDEAD': s.send_error(500); return
        if c=='UCXEA-bmkdoOnx-YnzjNLDSQ': s.send_error(429); return
        if c=='w': pass
        elif k=='live': b+=live if c=='UCV6HJBZD_hZcIX9JVJ3dCXQ' else '<link rel="canonical" href="https://www.youtube.com/channel/%s">'%c
        else: b+='"videoId":"WRONG_VID01" "richItemRenderer":{"content":{"videoRenderer":{%s"videoId":"NEWEST_VID1"'%('"videoId":"BARRED_VID1" ' if c=='UC81vD6HrSWa7ayFXh8uO_Rw' else '') if c!='UC9X6gGKDv2yhMoofoeS7-Gg' else 'nothing'
        if c=='UCejtUitnpnf8Be-v5NuDSLw' and k=='videos': b='richItemRenderer x /vi/NOTITLE_VID/hq.jpg "videoId":"NOTITLE_VID" "title":{"content":"Char\\u0027s \\"red\\" suit"}'
        if k=='NOTITLE_VID': b='"playabilityStatus":{"status":"LOGIN_REQUIRED"'
        s.send_response(200); s.end_headers(); s.wfile.write(b.encode())
    def log_message(s,*a): pass
http.server.ThreadingHTTPServer(('',8397),H).serve_forever()
