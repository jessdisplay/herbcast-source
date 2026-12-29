import sys,numpy as np,cv2,cairocffi as C,subprocess,os,math
mode=sys.argv[1:]; sys.argv=['x','no']
import logo
from PIL import Image,ImageDraw,ImageFont
S=1080; FPS=30; INK=(.07,.05,.09); CREAM=(251/255,241/255,220/255); PUR=(63/255,33/255,102/255)
sm=lambda a,b,x:(lambda t:t*t*(3-2*t))(min(1,max(0,(x-a)/(b-a))))
back=lambda x:1+2.2*(x-1)**3+1.2*(x-1)**2        # lands with a bounce
def ell(c,x,y,a,b): c.save(); c.translate(x,y); c.scale(a,b); c.new_path(); c.arc(0,0,1,0,2*math.pi); c.restore()
def ink(c,f,w=6): c.set_source_rgb(*f); c.fill_preserve(); c.set_source_rgb(*INK); c.set_line_width(w); c.stroke()
def surf(): s=C.ImageSurface(C.FORMAT_ARGB32,S,S); return s,C.Context(s)
def arr(s): return np.ndarray((S,S,4),np.uint8,s.get_data())[...,[2,1,0,3]].astype(np.float32)
font=lambda n:ImageFont.truetype('lilita.ttf',n)
def words(txt,n,col):
    f=font(n); b=f.getbbox(txt); i=Image.new('L',(b[2]-b[0]+8,b[3]-b[1]+8)); ImageDraw.Draw(i).text((4-b[0],4-b[1]),txt,font=f,fill=255); a=np.array(i,np.float32)[...,None]; return np.dstack([a/255*np.array(col,np.float32)*255,a])
def put(im,lay,x,y,k=1.0,o=1.0):
    h,w=lay.shape[:2]; M=np.float32([[k,0,x-w*k/2],[0,k,y-h*k/2]]); l=cv2.warpAffine(lay,M,(S,S),flags=cv2.INTER_LINEAR)*o; im[...]=l[...,:3]+im*(1-l[...,3:]/255)
def ground(c,pond=False):
    c.set_source_rgb(*PUR); c.paint()
    def hill(): c.new_path(); c.move_to(-20,560); c.curve_to(300,500,760,505,1100,575); c.line_to(1100,1100); c.line_to(-20,1100); c.close_path()
    hill(); c.set_source_rgb(.40,.71,.33); c.fill_preserve(); c.save(); c.clip(); c.set_source_rgb(.36,.66,.30)
    for k in range(-1,6): c.move_to(k*250-200,1100); c.line_to(k*250-75,1100); c.line_to(k*150+190,480); c.line_to(k*150+115,480); c.close_path(); c.fill()
    c.restore(); hill(); c.set_source_rgb(*INK); c.set_line_width(8); c.stroke()
def pole(c,x,y,top):
    c.set_line_cap(1); c.move_to(x,y); c.line_to(x,top); c.set_source_rgb(*INK); c.set_line_width(20); c.stroke_preserve(); c.set_source_rgb(*CREAM); c.set_line_width(9); c.stroke()
NAME=words('RUBES',37,PUR); R=62
def over(im,s): a=arr(s); im[...]=a[...,:3]+im*(1-a[...,3:]/255)
def flag(im,t,T,x0,y0,W=150):
    s,c=surf(); w=lambda x:7*math.sin(2*math.pi*(t*6/T-x/150))*x/150; c.move_to(x0,y0)
    for x in range(0,W+1,10): c.line_to(x0+x,y0+w(x)+x*.12)
    for x in range(W,-1,-10): c.line_to(x0+x,y0+94+w(x)-x*.12)
    c.close_path(); ink(c,(.93,.33,.29),7); over(im,s)
def ball(im,x,y,ang,floor=None,cut=None,shadow=True,k=1.0):
    s,c=surf(); r=R*k
    if shadow:
        g=y if floor is None else floor; h=max(0,g-y); z=max(.45,1-h/500)
        ell(c,x+8,g+r*.92,r*.95*z,r*.26*z); c.set_source_rgba(.05,.12,.05,.35*z); c.fill()
    c.save()
    if cut: c.rectangle(0,0,S,cut); c.clip()
    ell(c,x,y,r,r); ink(c,(1,1,1),7); c.save(); ell(c,x,y,r-3,r-3); c.clip(); c.translate(x,y); c.rotate(ang); c.scale(k,k); c.set_source_rgb(.84,.84,.89)
    for q,n in((26,6),(49,11)):
        for m in range(n):
            a=2*math.pi*m/n+q
            if abs(q*math.sin(a))>21: ell(c,q*math.cos(a),q*math.sin(a),5,5); c.fill()
    c.restore(); c.restore(); a=arr(s)
    h,w=NAME.shape[:2]; co,si=k*math.cos(ang),k*math.sin(ang); n=cv2.warpAffine(NAME,np.float32([[co,-si,x-co*w/2+si*h/2],[si,co,y-si*w/2-co*h/2]]),(S,S),flags=cv2.INTER_LINEAR)
    if cut: n[int(cut):]=0
    a=n+a*(1-n[...,3:]/255); im[...]=a[...,:3]+im*(1-a[...,3:]/255)
def bits(im,d,x,y,col,V,g=1500,size=13,life=.9,floor=None):
    if not 0<d<life: return
    s,c=surf()
    for vx,vy in V:
        q=x+vx*d; w=y+vy*d+g/2*2*d*d
        if w<(floor or y)+5: ell(c,q,w,size*(1-d*.5),size*(1.2-d*.5)); ink(c,col,5)
    over(im,s)
yy,xx=np.mgrid[0:S,0:S].astype(np.float32)
class Hole:
    def __init__(s,x,y,w,h,k): s.x,s.y,s.w,s.h,s.k=x,y,w,h,k; s.m=np.where(yy<y,1,np.clip((1-((xx-x)/(w-4))**2-((yy-y)/(h-4))**2)*40,0,1))[...,None]
    def draw(s,c): ell(c,s.x,s.y,s.w,s.h); ink(c,(.10,.06,.14),8)
    def jesse(s,im,t,up,down):
        """he comes up, looks, winks, goes"""
        if not up<t<down+.45: return
        rise=back(min(1,(t-up)/.42)) if t<down else 1-sm(down,down+.4,t)**1.3
        d=t-up; at=.75; w=sm(at,at+.08,d)*(1-sm(at+.42,at+.55,d)); b=max(sm(.43,.49,d)*(1-sm(.53,.63,d)),sm(2.05,2.11,d)*(1-sm(2.15,2.25,d))); br=sm(at-.15,at,d)*(1-sm(at+.6,at+.9,d))
        lt=.97+(d-at+.05) if d>at-.08 else 0
        p=logo.pose(min(max(lt,0),3.99),w,b,br); y=s.y+40*s.k/.47+(410*s.k/.47)*(1-rise); K=s.k
        a=cv2.warpAffine(p,np.float32([[K,0,s.x-K*(logo.P+508)],[0,K,y-K*(logo.P+868)]]),(S,S),flags=cv2.INTER_AREA)*s.m; im[...]=a[...,:3]+im*(1-a[...,3:]/255)
def base(f):
    s,c=surf(); ground(c); f(c); return arr(s)[...,:3].copy()
def caption(im,t,ls,on,off):
    for k,(l,y) in enumerate(ls):
        a=on+.15*k; e=min(1,max(0,(t-a)/.3)); o=sm(a,a+.1,t)*(1-sm(off,off+.3,t))
        if o>0: put(im,l,S/2,y,.7+.3*back(e),o)
two=lambda a,b,n=124:((words(a,n,CREAM),130),(words(b,n,CREAM),270))

class Putt:                                       # a hole like a paddling pool, and he still misses
    T=7.0; h=Hole(500,800,225,62,.47); cap=two('Rubes always','gives 110%.')
    def bg(s,c):
        c.save(); ell(c,1035,905,235,92); ink(c,(.93,.84,.62),7); ell(c,1050,905,190,66); ink(c,(.30,.62,.88),7); c.set_source_rgba(1,1,1,.55); c.set_line_width(6); c.set_line_cap(1); c.move_to(925,890); c.line_to(985,890); c.move_to(960,915); c.line_to(1000,915); c.stroke(); c.restore(); pole(c,745,770,440); s.h.draw(c)
    def go(s,im,t):
        flag(im,t,s.T,752,446); X0,X1,T0,T1=-90,1000,.15,2.75; u=min(1,max(0,(t-T0)/(T1-T0))); x=X0+(X1-X0)*(1-(1-u)**1.75); y=790+95*math.exp(-((x-500)/235)**2)+70*sm(690,1000,x); g=(x-X0)/R+.35
        s.h.jesse(im,t,3.25,6.25)
        if t<T1-.12: ball(im,x,y,g)
        elif t<T1+.22: ball(im,x,y+150*(t-T1+.12)/.34,g,cut=913,shadow=False)
        d=t-T1+.02
        if 0<d<.9:
            q,c=surf()
            for k in range(2):
                e=d-.12*k
                if e>0: ell(c,985,905,40+230*e,14+70*e); c.set_source_rgba(1,1,1,max(0,.9-1.2*e)); c.set_line_width(7); c.stroke()
            over(im,q)
        bits(im,d,985,905,(.45,.74,.95),((-250,-640),(-110,-820),(40,-760),(-380,-430),(-30,-560)))
        caption(im,t,s.cap,3.45,6.3)
class Bunker:                                     # out. no. out. no.
    T=8.0; h=Hole(800,770,185,48,.39); cap=two('Rubes loves','a day at the beach.',112)
    def bg(s,c):
        pole(c,955,740,440); s.h.draw(c); ell(c,290,880,330,130); ink(c,(.93,.84,.62),8); ell(c,300,905,270,88); c.set_source_rgb(.88,.77,.53); c.fill()
        c.set_source_rgb(.80,.68,.44); c.set_line_width(6); c.set_line_cap(1)
        for x,y in((130,880),(200,945),(420,950),(480,900),(330,970)): c.move_to(x,y); c.line_to(x+38,y); c.stroke()
    def go(s,im,t):
        flag(im,t,s.T,962,446,100)
        s.h.jesse(im,t,4.15,7.25)
        # three swings: each one gets nearer, and each one comes back
        x,y,g,fl=270,868,.0,868; hits=((.55,520,250),(1.55,560,330),(2.55,633,400))
        for k,(a,far,hi) in enumerate(hits):
            d=t-a; up=.42; hold=.75 if k==2 else 0; bk=.5
            if 0<=d<up: u=d/up; x=270+(far-270)*u; fl=868-(868-(820 if k<2 else 770))*u; y=fl-hi*4*u*(1-u); g=u*4
            elif up<=d<up+hold: x=far+5*math.sin(d*30)*(1-(d-up)/hold); fl=y=770; g=4+.12*math.sin(d*30)*(1-(d-up)/hold)
            elif up+hold<=d<up+hold+bk: u=(d-up-hold)/bk; u=u*u; x=far+(270-far)*u; e=820 if k<2 else 770; fl=y=e+(868-e)*u; g=4-(far-270)*u/R*.9
        ball(im,x,y,g,floor=fl)
        for a,_,_ in hits: bits(im,t-a,255,930,(.93,.84,.62),((-300,-620),(-170,-820),(-20,-900),(140,-800),(290,-640),(60,-560),(-90,-520),(380,-420)),size=15,floor=960)
        caption(im,t,s.cap,4.35,7.3)
class Trees:                                      # tock. tock. tock.
    T=7.6; h=Hole(535,905,195,54,.42); cap=two('Rubes is really','getting into nature.',108)
    def tree(s,c,x,shake,lean=0):
        c.save(); c.translate(x,875); c.rotate(shake); c.rectangle(-34,-300,68,310); ink(c,(.55,.36,.24),8)
        c.set_source_rgb(.42,.26,.17); c.set_line_width(6); c.set_line_cap(1); c.move_to(-10,-60); c.line_to(-10,-110); c.move_to(12,-150); c.line_to(12,-190); c.stroke()
        for f in(0,1):
            for a,b,r in((-95,-330,88),(95,-330,88),(0,-405,104),(0,-310,96)):
                ell(c,a,b,r+(8 if not f else 0),r+(8 if not f else 0)); c.set_source_rgb(*(INK if not f else (.24,.55,.29))); c.fill()
        c.set_source_rgb(.33,.66,.36)
        for a,b,r in((-70,-375,26),(20,-440,30),(95,-365,22)): ell(c,a,b,r,r*.7); c.fill()
        c.restore()
    def bg(s,c): s.h.draw(c)
    P=((0.25,-90,620),(.75,226,765),(1.12,844,725),(1.49,226,685),(1.86,844,650),(2.23,226,620),(2.75,850,470))
    def go(s,im,t):
        ks=[p[0] for p in s.P]; sh=lambda ts:sum(.035*math.exp(-6*(t-a))*math.sin(38*(t-a)) for a in ts if t>a)
        q,c=surf(); s.tree(c,130,sh((.75,1.49,2.23))); s.tree(c,940,-sh((1.12,1.86))-1.6*sh((2.75,))); over(im,q)
        s.h.jesse(im,t,3.75,6.85)
        i=max(0,sum(t>=a for a in ks)-1)
        if t<ks[-1]:
            a,x0,y0=s.P[i]; b,x1,y1=s.P[i+1]; u=max(0,(t-a)/(b-a)); ball(im,x0+(x1-x0)*u,y0+(y1-y0)*u-60*4*u*(1-u)*(1 if i else .3),t*9,shadow=False)
        else:                                     # and that's where it lives now
            d=t-ks[-1]; ball(im,862+4*math.exp(-3*d)*math.sin(30*d),477+3*math.exp(-3*d)*math.sin(24*d),.25+.3*math.exp(-3*d)*math.sin(20*d),shadow=False)
            q,c=surf()
            for a,b,r in((872,545,58),(790,515,44),(945,530,50)): ell(c,a,b,r+7,r+7); c.set_source_rgb(*INK); c.fill()
            for a,b,r in((872,545,58),(790,515,44),(945,530,50),(870,595,70),(800,575,60),(940,585,60)): ell(c,a,b,r,r); c.set_source_rgb(.24,.55,.29); c.fill()
            over(im,q)
            q,c=surf()
            for k in range(5):
                e=d-.12*k
                if 0<e<2.6: c.save(); c.translate(800+42*k+46*math.sin(3.2*e+k),575+130*e); c.rotate(math.sin(3.2*e+k)); c.scale(1,.5); c.new_path(); c.arc(0,0,17,0,2*math.pi); c.restore(); ink(c,(.36,.70,.38),5)
            over(im,q)
        caption(im,t,s.cap,3.95,6.9)
class Card:                                       # still on the first
    T=7.8; h=Hole(300,850,205,56,.44); cap=two('Rubes shot a 72.','On to hole two.',116)
    def bg(s,c):
        s.h.draw(c)
        for x in(680,960): c.rectangle(x-13,640,26,190); ink(c,(.55,.36,.24),7)
        c.rectangle(590,395,460,300); ink(c,CREAM,9); c.rectangle(590,395,460,84); ink(c,(.24,.55,.29),9)
    def __init__(s): s.t1=words('HOLE 1',60,CREAM); s.t2=words('STROKES',42,PUR); s.n={}
    def go(s,im,t):
        put(im,s.t1,820,438); u=min(1,max(0,(t-.4)/2.7)); f=1+71*(u**1.7); n=int(f)
        if n not in s.n: s.n[n]=words(str(n),168,(.93,.33,.29))
        pop=1+.10*max(0,1-(f-n)*2.5)*(1 if n<72 else math.exp(-5*(t-3.1))*2.2); put(im,s.t2,820,522); put(im,s.n[n],820,612,pop)
        # round and round the hole, faster and faster
        if t<3.1: a=2*math.pi*(.35+f*.11); x=300+262*math.cos(a); y=835+88*math.sin(a); g=a*3; behind=math.sin(a)<0
        else: x,y,g,behind=590,905,.0,False
        s.h.jesse(im,t,3.75,7.05)
        if not behind or t<3.7: ball(im,x,y,g)
        caption(im,t,s.cap,3.95,7.1)
G=dict(putt=Putt,bunker=Bunker,trees=Trees,card=Card)
def frames(name):
    g=G[name](); b=base(g.bg)
    def f(t): im=b.copy(); g.go(im,t); return im.clip(0,255).astype(np.uint8)
    return g.T,f
if mode[0]=='sheet':
    L=[]
    for a in mode[1:]:
        n,ts=a.split(':'); T,f=frames(n); L+=[cv2.resize(f(float(v)),(460,460),interpolation=cv2.INTER_AREA) for v in ts.split(',')]
    c=5; cv2.imwrite('sheet.jpg',cv2.cvtColor(np.vstack([np.hstack(L[i:i+c]) for i in range(0,len(L),c)]),cv2.COLOR_RGB2BGR),[1,86])
else:
    for n in mode[1:]:
        T,f=frames(n); p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','rgb24','-s',f'{S}x{S}','-r','30','-i','-','-c:v','libx264','-crf','16','-preset','veryfast','-pix_fmt','yuv420p',f'{n}.tmp.mp4'],stdin=subprocess.PIPE)
        for k in range(int(T*FPS)): p.stdin.write(f(k/FPS).tobytes())
        p.stdin.close(); assert p.wait()==0; os.rename(f'{n}.tmp.mp4',f'{n}.mp4')
