# the real app in WebKit, the engine every iPhone browser uses, at iPhone size with an iPhone's name
import gi,sys,json,subprocess,os,time
import functools; print=functools.partial(print,flush=True)
gi.require_version('Gtk','3.0'); gi.require_version('WebKit2','4.1')
from gi.repository import Gtk,WebKit2,GLib
D='/home/claude/test/'
for f in('/tmp/playing','/tmp/asleep','/tmp/link','/tmp/stuck'):
    if os.path.exists(f): os.remove(f)
open('/tmp/allow','w').write('yes'); y=subprocess.Popen(['python3','ytmock.py'],cwd=D); a=subprocess.Popen(['python3','mockadbd.py','5599'],cwd=D,stderr=subprocess.DEVNULL)
j=subprocess.Popen(['java','-cp','/home/claude/tvapp/out/t8:/usr/share/java/com.android.json.jar','fish.wonder.tvremote.Desk','jc13'],stdout=open(D+'jwk.out','w'),stderr=subprocess.STDOUT,cwd=D,env={**os.environ,'ADBPORT':'5599','APPV':'20','YT':'http://localhost:8397/','CALM':'40'}); time.sleep(4)
log=lambda:[l for l in open('/tmp/adbd.log').read().split('\n') if l]
w=Gtk.Window(); w.set_default_size(390,844); s=WebKit2.Settings(); s.set_enable_write_console_messages_to_stdout(True); s.set_user_agent('Mozilla/5.0 (iPhone; CPU iPhone OS 26_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) CriOS/140.0 Mobile/15E148 Safari/604.1'); s.set_hardware_acceleration_policy(WebKit2.HardwareAccelerationPolicy.NEVER)
v=WebKit2.WebView.new_with_settings(s); w.set_decorated(False); w.add(v); w.show_all(); w.move(0,0); m=GLib.MainLoop()
def wait(ms): GLib.timeout_add(ms,m.quit); m.run()
def ev(x):
    r=[]
    def done(v,res):
        try: r.append(json.loads(v.evaluate_javascript_finish(res).to_string()))
        except Exception as e: r.append('ERR '+str(e))
        m.quit()
    v.evaluate_javascript('JSON.stringify((()=>{return '+x+'})()??null)',-1,None,None,None,done); m.run(); return r[0]
def shot(f): wait(250); subprocess.run(['import','-window','root','-crop','390x844+0+0','+repage',f])
try:
    v.connect('load-changed',lambda v,e:print('load',e)); v.connect('load-failed',lambda *a:print('failed',a[2:])); v.connect('web-process-terminated',lambda v,r:print('died',r))
    print('open'); v.load_uri('http://localhost:8377/'); wait(3500); print('waited')
    ev("(window.errs=[],window.onerror=(m,s,l)=>{errs.push(m+' '+l)},1)"); print('engine',ev("navigator.userAgent.includes('AppleWebKit')&&!window.chrome"),'| ready',ev("[st&&st.phase,guide.length,!!$('#jess')]"),'| webp',ev("$('#about-jess').naturalWidth")); shot('/tmp/w1.png')
    n=len(log()); ev("(()=>{const p=$('#pad'),r=p.getBoundingClientRect(),f=(t,x,y)=>p.dispatchEvent(new PointerEvent(t,{pointerId:1,bubbles:true,clientX:x,clientY:y,button:0}));p.setPointerCapture=()=>{};f('pointerdown',r.x+r.width/2,r.y+r.height/2);f('pointerup',r.x+r.width/2,r.y+r.height/2);f('pointerdown',200,350);f('pointermove',260,350);f('pointerup',260,350);$('[data-key=\"4\"]').click();return 1})()"); wait(500); print('tap, swipe, back:',log()[n:])
    ev("(go('live'),1)"); wait(900); print('live',ev("[$$('.chan').length,$$('.feat').length,$('#guide').scrollWidth<=$('#guide').clientWidth,document.documentElement.scrollWidth<=innerWidth]")); shot('/tmp/w2.png')
    n=len(log()); ev("($('.chan[data-id=comet]').click(),1)"); wait(2000); print('channel',[l for l in log()[n:] if 'am start' in l][:1],ev("[view,st.channel]"))
    ev("(sheet('more'),1)"); wait(800); shot('/tmp/w3.png'); ev("(shut(),go('live'),$('#cq').value='golf',$('#cq').oninput(),1)"); wait(400); shot('/tmp/w4.png'); print('golf',ev("[...$$('.chan span')].map(e=>e.textContent)"))
    n=len(log()); ev("(()=>{for(let i=0;i<60;i++)key(20);return 1})()"); wait(1500); print('60 fast presses:',sum(l=='BTN p 20 3' for l in log()[n:])); print('errors',ev('errs'))
finally: j.kill(); a.kill(); y.kill()
