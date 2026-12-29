import cv2,numpy as np,sys,subprocess
N=1024; FPS=30; T=4.0; F=int(FPS*T); BG=np.array((63,33,102),np.float32)   # rgb
src=cv2.cvtColor(cv2.imread('/home/claude/face/jesse-drawn-original.png',-1),cv2.COLOR_BGRA2RGBA)
icon=cv2.cvtColor(cv2.imread('/home/claude/face/icon-1024.png'),cv2.COLOR_BGR2RGB)
# find where the icon placed the drawing
o=cv2.ORB_create(4000); g=lambda a:cv2.cvtColor(a,cv2.COLOR_RGB2GRAY); k1,d1=o.detectAndCompute(g(src[...,:3]),src[...,3]); k2,d2=o.detectAndCompute(g(icon),None)
m=sorted(cv2.BFMatcher(cv2.NORM_HAMMING,True).match(d1,d2),key=lambda x:x.distance)[:400]
A,_=cv2.estimateAffinePartial2D(np.float32([k1[x.queryIdx].pt for x in m]),np.float32([k2[x.trainIdx].pt for x in m])); print('placed',A.round(3).tolist())
P=90; H=N+2*P; A[:,2]+=P+np.array((-1.2,-1.29));                              # work with a margin, so nothing is cut when he moves
rgba=src.astype(np.float32); rgba[...,:3]*=rgba[...,3:]/255  # premultiplied, clean edges
art=cv2.warpAffine(rgba,A,(H,H+120),flags=cv2.INTER_CUBIC,borderMode=cv2.BORDER_CONSTANT).clip(0,255).astype(np.uint8)
X,Y=np.meshgrid(np.arange(H,dtype=np.float32),np.arange(H,dtype=np.float32))
sm=lambda a,b,x:(lambda t:t*t*(3-2*t))(np.clip((x-a)/(b-a),0,1))
z=lambda v:P+330+np.array(v,np.float32)/3
EYES=[dict(u=[(140,447),(180,425),(215,398),(255,377),(300,366),(345,366),(385,380),(437,406)],l=[(140,449),(180,432),(215,424),(255,433),(300,437),(345,430),(385,415),(437,408)],b=300),
      dict(u=[(703,388),(735,362),(765,342),(800,329),(840,326),(880,334),(915,350),(960,372)],l=[(703,390),(735,384),(765,380),(800,383),(840,385),(880,377),(915,362),(960,374)],b=262)]
for e in EYES:
    xs=np.arange(H,dtype=np.float32)
    for k in 'ul': p=np.array(e[k],np.float32); v=np.interp(xs,z(p[:,0]),z(p[:,1])); e[k]=cv2.GaussianBlur(v.reshape(1,-1).astype(np.float32),(0,0),2.0).ravel()
    e['d']=np.maximum(e['l']-e['u'],0); e['b']=float(z(e['b'])); x0,x1=float(z(e['u'][0:1] if 0 else p[0,0])),float(z(p[-1,0])); e['x']=(x0,x1)
    v=np.clip((xs-x0)/(x1-x0),0,1); y0,y1=float(z((p[0,1]))),float(z(p[-1,1])); ch=y0+(y1-y0)*v; bow=np.max((ch-e['u'])*((v>0)&(v<1))); e['m']=(ch-.42*bow*np.abs(np.sin(np.pi*v))**.9).astype(np.float32)
def lids(sy,sx,c):
    """where each pixel of a partly closed eye comes from in the open one, and how much lash line lies over it"""
    lash=np.zeros_like(sy)
    for e,k in zip(EYES,c):
        if k<=0: continue
        xi=np.clip(sx,0,H-2); i=xi.astype(np.int32); f=xi-i; at=lambda a:a[i]*(1-f)+a[i+1]*f
        u,l,d,m=at(e['u']),at(e['l']),at(e['d']),at(e['m']); b=e['b']; r=5.0; q=18.0; U,L=u+(m-u)*k,l+(m-l)*k; out=sy.copy()
        s=(sy>b)&(sy<U-r); out[s]=(b+(sy-b)*(u-r-b)/(U-r-b))[s]
        s=(sy>=U-r)&(sy<U); out[s]=(sy-U+u)[s]
        s=(sy>=U)&(sy<=L); out[s]=(u+(sy-U)*(l-u)/np.maximum(L-U,.01))[s]
        s=(sy>L)&(sy<l+q); out[s]=(l+3*np.minimum(k,1)+(sy-L)*(q-3*k)/(l+q-L))[s]
        near=np.abs(sy-(U+L)/2)
        sy=np.where((d>.5)&(sx>e['x'][0])&(sx<e['x'][1]),out,sy)
        v=(sx-e['x'][0])/(e['x'][1]-e['x'][0]); w=np.where((v>0)&(v<1),.7+1.7*np.abs(np.sin(np.pi*np.clip(v,0,1)))**.7,0)
        lash=np.maximum(lash,np.clip(w+.6-near,0,1)*(w>0)*np.clip((k-.55)/.35,0,1))
    return sy,lash
# ---- the performance
t0=.95; wrap=lambda t:np.mod(t,T)
def ease(t,a,b): return sm(a,b,t)
def lift(t):                                             # crouch, then spring. plus is down
    t=wrap(t); d=np.maximum(t-t0,0); dip=16*ease(t,.55,t0)
    return np.where(t<t0,dip,16*np.exp(-3.6*d)*np.cos(2*np.pi*1.7*d))+2.2*np.sin(2*np.pi*t/T)
def tilt(t):                                             # degrees, starting and stopping softly
    t=wrap(t); a=np.maximum(t-1.0,0); b=np.maximum(t-1.75,0)
    go=lambda x,k,w:1-np.exp(-k*x)*(np.cos(w*x)+k/w*np.sin(w*x))
    return 4.2*(go(a,5.5,8.2)-go(b,4.6,6.8))
def wink(t): return float(ease(t,1.04,1.13)*(1-ease(t,1.36,1.52)))
def brow(t): return float(ease(t,.95,1.1)*(1-ease(t,1.5,1.95)))
def blink(t): return float(max(ease(t,.62,.69)*(1-ease(t,.73,.84)),ease(t,2.75,2.82)*(1-ease(t,2.86,2.97))))
cx,cy=P+540,P+480; px,py=P+535,P+800
q=4; x4,y4=X[::q,::q],Y[::q,::q]
head=1-sm(P+745,P+905,y4)                                # how much each part follows the head
side=np.abs(x4-cx); head=np.maximum(head,(1-sm(P+800,P+905,y4))*sm(150,215,side))
face=np.sqrt(((x4-P-525)/205)**2+((y4-P-520)/305)**2); hair=sm(1.0,1.75,face)*head
lag=.03+.085*sm(1.0,2.6,face); ang=np.arctan2(y4-cy,x4-cx)
up4=lambda a:cv2.resize(a.astype(np.float32),(H,H),interpolation=cv2.INTER_LINEAR)
def pose(t,w,b,r):
    h,a=float(lift(t)),float(tilt(t))
    th=-np.deg2rad(a)*head; dx,dy=x4-px,y4-py                # turn about the neck (undone, as we look up where pixels come from)
    ux=px+dx*np.cos(th)-dy*np.sin(th); uy=py+dx*np.sin(th)+dy*np.cos(th)-h*(.35+.65*head)
    amp=.7*np.sin(np.pi*t/T)**2
    late=lift(t-lag)-h; swing=np.deg2rad(tilt(t-lag)-a)     # curls arrive after the head does
    ux-=hair*(-dy*swing*.9+amp*np.sin(5*ang+2*np.pi*(2*t/T))); uy-=hair*(dx*swing*.9+late*1.25+amp*np.cos(4*ang+2*np.pi*(2*t/T)))
    mx,my=up4(ux),up4(uy); 
    if w>0: my=my+w*6*np.exp(-((mx-P-612)**2/(2*46**2)+(my-P-610)**2/(2*52**2)))   # the cheek and the smile go up with the wink
    if r>0:                                                 # brows and cheeks join in, so the whole face does it
        my=my+r*7*np.exp(-((mx-P-420)**2/(2*62**2)+(my-P-425)**2/(2*20**2)))-w*4*np.exp(-((mx-P-622)**2/(2*55**2)+(my-P-405)**2/(2*18**2)))
        my=my+r*4*np.exp(-((mx-P-460)**2/(2*40**2)+(my-P-632)**2/(2*40**2)))
    my,lash=lids(my,mx,(max(b,.12*w),max(b,w)))
    im=cv2.remap(art,mx,my,cv2.INTER_CUBIC,borderMode=cv2.BORDER_CONSTANT).astype(np.float32)
    im[...,:3]+=(np.array((38,20,16),np.float32)-im[...,:3])*lash[...,None]
    return im
def frame(n):
    t=n/FPS; im=pose(t,wink(t),blink(t),brow(t))
    al=im[...,3:]/255; bg=np.empty((H,H,3),np.float32); bg[:]=BG
    d=cv2.distanceTransform((al[...,0]<.5).astype(np.uint8),cv2.DIST_L2,cv2.DIST_MASK_PRECISE); d=cv2.GaussianBlur(d,(0,0),4)
    for k in range(3):                                      # his outline goes out like a signal
        s=(t-t0-.02-.26*k)/1.7
        if 0<s<1:
            R=14+430*(1-(1-s)**1.9); W=17*(1-s)**.6+2; o=(1-s)**1.15*min(1,s*9)*(1-.16*k)
            m=np.clip(W/2+.5-np.abs(d-R),0,1)[...,None]*o; bg+=(np.array((178,132,255),np.float32)-bg)*m
    out=im[...,:3]+bg*(1-al)
    return out[P:P+N,P:P+N].clip(0,255).astype(np.uint8)
if __name__=='__main__':
    if sys.argv[1]=='sheet':
        L=[frame(int(float(x)*FPS)) for x in sys.argv[2].split(',')]; s=int(sys.argv[3]); L=[cv2.resize(i,(s,s),interpolation=cv2.INTER_AREA) for i in L]; c=int(sys.argv[4])
        while len(L)%c: L.append(L[-1]*0)
        cv2.imwrite('sheet.jpg',cv2.cvtColor(np.vstack([np.hstack(L[i:i+c]) for i in range(0,len(L),c)]),cv2.COLOR_RGB2BGR),[1,88])
    else:
        p=subprocess.Popen(['ffmpeg','-y','-v','error','-f','rawvideo','-pix_fmt','rgb24','-s','1024x1024','-r','30','-i','-','-c:v','libx264','-crf','14','-preset','fast','-pix_fmt','yuv420p','one.tmp.mp4'],stdin=subprocess.PIPE)
        for n in range(F): p.stdin.write(frame(n).tobytes())
        p.stdin.close(); assert p.wait()==0; import os; os.rename('one.tmp.mp4','one.mp4')
