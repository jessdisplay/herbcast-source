import http.server,os
os.chdir('/home/claude/test/pl')
class H(http.server.SimpleHTTPRequestHandler):
    def do_GET(s):
        if s.path=='/hop': s.send_response(302); s.send_header('Location','/get.php?username=a&password=b'); s.end_headers(); return
        if s.path=='/ok': s.send_response(302); s.send_header('Location','/nl.m3u'); s.end_headers(); return
        super().do_GET()
    def log_message(s,*a): pass
http.server.ThreadingHTTPServer(('',8396),H).serve_forever()
