"""The parts machines are made of, motor to field generator, and the fluid regulator: solid bodies seen from the same side as GregTech's, which fill their slot. The user found flat drawings from the front, small and thin, a downgrade from GregTech.
A part is put together from cylinders, boxes, balls and cables in space, right, up and towards you, in units of which 32 make a picture. Every fine point keeps what lies nearest; then light falls on it in clear steps, bodies throw a shadow on what is behind them, and a dark line runs where one ends in front of another.
With every tier a part gets more windings, rods, rollers and rings; from ZPM on what was copper glows in the colour of the tier's label."""
from PIL import Image,ImageDraw,ImageFilter
import math
from insides import mix,lit,WHITE,BLACK,TAU
from tiers import TIERS,shine
N,K,ALL=80,5,160   # pixels across, fine points to a unit, fine points across
COPPER,GOLD,STEEL,IRON,RUBBER,ITEM,FLUID,NIGHT=(232,120,58),(246,200,80),(176,183,196),(84,90,104),(50,53,62),(255,150,50),(56,150,255),(10,11,20)
LAMP,HALF=(-.46,.70,.546),(-.262,.398,.879)
add=lambda a,b,k=1:(a[0]+b[0]*k,a[1]+b[1]*k,a[2]+b[2]*k)
dot=lambda a,b:a[0]*b[0]+a[1]*b[1]+a[2]*b[2]
cross=lambda a,b:(a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0])
def unit(a): m=math.sqrt(dot(a,a)) or 1; return a[0]/m,a[1]/m,a[2]/m
def beside(d):
    """Two directions across this one, the first as far up as it can be."""
    u=unit(add((0,1,0) if abs(d[1])<.95 else (0,0,-1),d,-(d[1] if abs(d[1])<.95 else -d[2]))); return u,cross(d,u)
class Glow(tuple):
    """A colour that is light itself: no shadow falls on it, and it is only a little brighter towards the lamp."""
class Scene:
    """What has been put in the picture so far: how near each fine point is, its colour, its light and which body it belongs to."""
    def __init__(self,yaw=0,pitch=0,roll=0,x=0,y=0,size=1):
        self.at_=[-99.0]*(ALL*ALL); self.what=[None]*(ALL*ALL); self.n=0; self.x,self.y,self.size=x,y,size
        a,b,c=(math.radians(v) for v in (yaw,pitch,roll)); C,S=math.cos,math.sin
        def turn(p):
            x,y,z=p; x,z=x*C(a)+z*S(a),z*C(a)-x*S(a); y,z=y*C(b)-z*S(b),z*C(b)+y*S(b); return x*C(c)-y*S(c),y*C(c)+x*S(c),z
        self.turn=turn
    def p(self,q): x,y,z=self.turn(q); return x*self.size+self.x,y*self.size+self.y,z*self.size
    def points(self,x,y,u,v):
        for j in range(max(0,int((16-v)*K)),min(ALL,int((16-y)*K)+2)):
            for i in range(max(0,int((x+16)*K)),min(ALL,int((u+16)*K)+2)): yield j*ALL+i,(i+.5)/K-16,16-(j+.5)/K
    def body(self): self.n+=1; return self.n
    def put(self,k,z,n,c,me):
        self.at_[k]=z
        self.what[k]=(c,.86*dot(n,LAMP)-.24+.62*max(0,dot(n,HALF))**22+.2*max(0,n[0]*.62-n[1]*.72),me)
    def rod(self,a,b,r,c,r2=None,skin=None,end=None,hole=0,inside=NIGHT):
        """A round bar from a to b, r thick from its middle, or r at a and r2 at b. skin(along, around from 0 to 1) and end(from the middle, around) may give another colour; hole is how wide its near end is open."""
        a,b=self.p(a),self.p(b); r*=self.size; r2=r if r2 is None else r2*self.size; hole*=self.size; me=self.body(); d=add(b,a,-1); L=math.sqrt(dot(d,d)); d=unit(d); k=(r2-r)/L; e,f=beside(d); R=max(r,r2); A=1-d[2]**2*(1+k*k); s=1/self.size
        near,N_,Re=(b,d,r2) if d[2]>0 else (a,(-d[0],-d[1],-d[2]),r)
        for q,x,y in self.points(min(a[0],b[0])-R,min(a[1],b[1])-R,max(a[0],b[0])+R,max(a[1],b[1])+R):
            if N_[2]>.02:   # its end
                u,v=x-near[0],y-near[1]; z=-(u*N_[0]+v*N_[1])/N_[2]; m=u*u+v*v+z*z
                if m<=Re*Re:
                    if z+near[2]>self.at_[q]:
                        m=math.sqrt(m); w=(u,v,z)
                        if m<hole: self.put(q,z+near[2]-.6,(0,0,1),inside(m*s,math.atan2(dot(w,f),dot(w,e))/TAU%1) if callable(inside) else inside,-me)
                        else: self.put(q,z+near[2],N_,end(m*s,math.atan2(dot(w,f),dot(w,e))/TAU%1) or c if end else c,me)
                    continue
            u,v=x-a[0],y-a[1]; o=u*d[0]+v*d[1]; g=r+k*o; B=-(d[2]*o)-k*d[2]*g; D=B*B-A*(u*u+v*v-o*o-g*g)
            if D<0 or A<1e-6: continue
            t=(-B+math.sqrt(D))/A; l=o+t*d[2]
            if 0<=l<=L and t+a[2]>self.at_[q]:
                w=(u-d[0]*l,v-d[1]*l,t-d[2]*l); n=unit(add(unit(w),d,-k)); self.put(q,t+a[2],n,skin(l*s,math.atan2(dot(w,f),dot(w,e))/TAU%1) or c if skin else c,me)
    def box(self,m,h,c,skin=None,axes=((1,0,0),(0,1,0),(0,0,1))):
        """A box around m, h half as large; skin(side, across, up) may give another colour, where side is 0 to 2 for its right, top and front, and 3 to 5 for the ones opposite."""
        me=self.body(); m=self.p(m); X=[self.turn(a) for a in axes]; h=[v*self.size for v in h]; w,v=(sum(abs(a[q])*b for a,b in zip(X,h)) for q in (0,1)); s=1/self.size
        for q,x,y in self.points(m[0]-w,m[1]-v,m[0]+w,m[1]+v):
            lo,hi,side=-99,99,0; u,v_=x-m[0],y-m[1]
            for n,(a,b) in enumerate(zip(X,h)):
                e=u*a[0]+v_*a[1]; z=a[2]
                if abs(z)<1e-6:
                    if abs(e)>b: lo=99
                    continue
                t0,t1=(-b-e)/z,(b-e)/z; g=n if z>0 else n+3
                if z<0: t0,t1=t1,t0
                if t1<hi: hi,side=t1,g
                lo=max(lo,t0)
            if lo<=hi and hi+m[2]>self.at_[q]:
                a=X[side%3]; n=a if side<3 else (-a[0],-a[1],-a[2]); w_=(u,v_,hi); i,j=((2,1),(0,2),(0,1))[side%3]; self.put(q,hi+m[2],n,skin(side,dot(w_,X[i])*s,dot(w_,X[j])*s) or c if skin else c,me*8+side)
    def ball(self,m,r,c,skin=None):
        """skin(direction from the middle, as the part stands) may give another colour."""
        me=self.body(); m=self.p(m); r*=self.size; X=[self.turn(a) for a in ((1,0,0),(0,1,0),(0,0,1))]
        for q,x,y in self.points(m[0]-r,m[1]-r,m[0]+r,m[1]+r):
            u,v=x-m[0],y-m[1]; g=r*r-u*u-v*v
            if g>=0 and (z:=math.sqrt(g))+m[2]>self.at_[q]: n=(u/r,v/r,z/r); self.put(q,z+m[2],n,skin(tuple(dot(n,a) for a in X)) or c if skin else c,me)
    def dish(self,m,d,R,deep,c,back,skin=None):
        """A bowl cut from a ball of radius R that opens towards d, its bottom at m and its rim deep above that; skin(from the middle, around) for its inside."""
        me=self.body(); m=self.p(m); d=unit(self.turn(d)); R*=self.size; deep*=self.size; o=add(m,d,R); e,f=beside(d); wide=math.sqrt(R*R-(R-deep)**2); mid=add(m,d,deep)
        for q,x,y in self.points(min(m[0],mid[0]-wide),min(m[1],mid[1]-wide),max(m[0],mid[0]+wide),max(m[1],mid[1]+wide)):
            u,v=x-o[0],y-o[1]; g=R*R-u*u-v*v
            if g<0: continue
            for z in (math.sqrt(g),-math.sqrt(g)):
                w=(u,v,z)
                if R+dot(w,d)>deep or z+o[2]<=self.at_[q]: continue
                if z>0: self.put(q,z+o[2],unit(w),back,me)
                else: a=math.sqrt(max(0,dot(w,w)-dot(w,d)**2)); self.put(q,z+o[2],unit((-u,-v,-z)),skin(a/wide,math.atan2(dot(w,f),dot(w,e))/TAU%1) or c if skin else c,me*8+1)
                break
    def cable(self,l,r,c,loose=True):
        """A cable along these points, which it bends through smoothly."""
        me=self.body(); l=[self.p(q) for q in l]; r*=self.size; o=[]; R=math.ceil(r*K); spot=[(i,j,(z:=math.sqrt(1-(i*i+j*j)/(r*K)**2)),(i/r/K,-j/r/K,z)) for i in range(-R,R+1) for j in range(-R,R+1) if i*i+j*j<(r*K)**2]
        for k in range(len(l)-1):
            a,b,e,f=l[max(0,k-1)] if loose else l[(k-1)%(len(l)-1)],l[k],l[k+1],l[min(len(l)-1,k+2)] if loose else l[(k+2)%(len(l)-1)]; n=max(2,math.ceil(math.dist(b,e)*K/1.6))
            o+=[tuple(.5*(2*b[i]+(e[i]-a[i])*t+(2*a[i]-5*b[i]+4*e[i]-f[i])*t*t+(3*b[i]-a[i]-3*e[i]+f[i])*t**3) for i in (0,1,2)) for t in (q/n for q in range(n))]
        for x,y,z in o+[l[-1]]:
            X,Y=int((x+16)*K),int((16-y)*K)
            for i,j,h,n in spot:
                if 0<=X+i<ALL and 0<=Y+j<ALL and z+h*r>self.at_[q:=(Y+j)*ALL+X+i]: self.put(q,z+h*r,n,c,me)
    def ring(self,m,d,R,r,c,a=0,b=1,n=28):
        """A ring around m that faces d, or the piece of it from a to b."""
        e,f=beside(unit(d)); q=[add(add(m,e,R*math.cos(TAU*t)),f,R*math.sin(TAU*t)) for t in (a+(b-a)*k/n for k in range(n+1))]; self.cable(q,r,c,loose=b-a<1)
    def picture(self):
        """The finished picture, with its light, shadows and lines."""
        Z,W=self.at_,self.what; o=Image.new('RGBA',(ALL,ALL)); p=o.load(); g=Image.new('RGBA',(ALL,ALL)); G=g.load(); glow=False; tones={}
        ways=[(k,round(k*1.4),k+round(k*1.4)*ALL,.5+k*.17) for k in (2,4,6,8)]; near=((2,0,2),(-2,0,-2),(0,2,2*ALL),(0,-2,-2*ALL))
        for q,w in enumerate(W):
            if not w: continue
            c,f,me=w; j,i=divmod(q,ALL); z=Z[q]
            if isinstance(c,Glow): p[i,j]=(mix(c,WHITE,min(.75,f*.62)) if f>0 else mix(c,NIGHT,min(.3,-f*.6)))+(255,); G[i,j]=c+(255,); glow=True; continue
            for a,b,at,h in ways:
                if i>=a and j>=b and h<Z[q-at]-z<12: f=min(f,.1)-.34; break   # something stands between it and the lamp
            f=math.floor(f/.15+.5)*.15; dark=light=False
            for a,b,at in near:
                if 0<=i+a<ALL and 0<=j+b<ALL and (v:=W[q+at]) and v[2]!=me:
                    if Z[q+at]>z+.35: dark=True
                    elif a+b<0: light=True
            f=min(f,0)-.5 if dark else f+.3 if light else f
            if (t:=tones.get((c,f))) is None: t=tones[c,f]=(mix(c,WHITE,min(.92,f*.8)) if f>0 else mix(c,NIGHT,min(.86,-f*1.05)))+(255,)
            p[i,j]=t
        a=o.getchannel('A'); e=Image.new('RGBA',(ALL,ALL)); e.paste((16,18,24,255),(0,0),a.filter(ImageFilter.MaxFilter(9)))
        e.alpha_composite(o)
        if glow: h=g.filter(ImageFilter.GaussianBlur(6)); m=h.getchannel('A').point(lambda v:round(v*.55)); h=Image.merge('RGBA',[Image.eval(q,lambda v:v) for q in un(h)]+[m]); h.putalpha(Image.composite(m,Image.new('L',m.size),e.getchannel('A'))); e.alpha_composite(h); e.paste(o,(0,0),g.getchannel('A'))
        return e.resize((N,N),Image.BOX)
def un(h):
    """The colours of a blurred picture, without the black that was around it."""
    r,g,b,a=h.split(); p=[bytes(min(255,v*255//w) if w else 0 for v,w in zip(q.tobytes(),a.tobytes())) for q in (r,g,b)]; return [Image.frombytes('L',h.size,q) for q in p]
# ---- the parts. n is the tier, 1 for LV; c its casing's colour, h what is copper and then glows, m its second metal
def motor(n,c,h,m):
    s=Scene(yaw=34,pitch=20,x=.2,y=.2,size=.96); R=(6.6,6.9,7.2,7.5,7.8)[min(n,5)-1]; a,b=-4.6,9.4; k=(1,2,3,3,4,4,4,5,5,5,6,6,6,6)[n-1]; w=(b-a)/k; fins=n>4
    s.box((3.4,-R-1.1,0),(7.4,1.1,R*.86),m); [s.box((x,-R+.6,0),(1.1,1.4,R*.72),m) for x in (-1.6,8.2)]
    def coil(l,t):
        q=(l%w)/w
        if .2<q<.8 and not .44<t<.56: return h if isinstance(h,Glow) else lit(h,.22 if (l*1.15)%1<.5 else -.28)
    s.rod((a,0,0),(b,0,0),R,c,skin=coil)
    if fins: [s.rod((a+w*q-.35,0,0),(a+w*q+.35,0,0),R+.8,c) for q in range(1,k)]
    s.rod((b,0,0),(b+2.2,0,0),R+.5,m,r2=R-1); s.rod((a-2,0,0),(a,0,0),R+.7,c,end=lambda r,t:mix(m,NIGHT,.25) if r<R-1.2 else None)
    s.rod((a-3.4,0,0),(a-2,0,0),3.6,STEEL); s.rod((-14.6,0,0),(a-3.4,0,0),(1.9,2,2.1,2.3,2.4,2.5,2.6)[min(n,7)-1],STEEL)
    for q in range(6): t=TAU*q/6; s.ball((a-2,(R-.6)*math.cos(t),(R-.6)*math.sin(t)),.75,STEEL)
    if n>3: g=3.5+.12*n; s.rod((-13.4,0,0),(-11.2,0,0),g,m if n<7 else c,skin=lambda l,t:lit(m,-.55) if (t*10)%1<.42 else None,end=lambda r,t:lit(m,-.55) if r>g-1.1 and (t*10)%1<.42 else None)
    if n>1: s.box((3,R+1.2,0),(3.2,1.5,2.6),m,skin=(lambda f,u,v:h if n>6 and f==2 and abs(v)<.6 and abs(u)<2.2 else None))
    if n<7: s.cable([(4 if n>1 else 8.6,R+(1.6 if n>1 else -1.4),2 if n>1 else 2.6),(9,R+1.6,4.6),(11.6,R*.4,6.6),(11,-R*.5,7.6),(8,-R-.4,8)],.85,h)
    return s
def piston(n,c,h,m):
    s=Scene(x=.7,y=.5,size=.9); d=unit((.62,.60,.50)); at=lambda l,u=0,v=0:add(add((d[0]*l,d[1]*l,d[2]*l),e,u),f,v); e,f=beside(d); R=(5.6,5.8,6,6.2,6.4,6.6)[min(n,6)-1]; bands=(1,1,2,2,2,3,2,3,3,4,4,4,4,4)[n-1]
    s.rod(at(-15.5),at(-1),R,c,skin=lambda l,t:(h if isinstance(h,Glow) else None) if any(abs(l-3-q*2.6)<.5 for q in range(bands)) else None)
    s.rod(at(-16),at(-13.6),R+.8,m); s.rod(at(-2.4),at(-.2),R+.8,m,end=lambda r,t:None)
    if n>2: [s.ball(at(-.1,(R-.7)*math.cos(TAU*q/6),(R-.7)*math.sin(TAU*q/6)),.7,STEEL) for q in range(6)]
    k=0 if n<4 else 2 if n<7 else 3 if n<10 else 4
    if n<4: s.rod(at(-1),at(11),2.2,STEEL)
    else: s.rod(at(-1),at(11),2.2 if n<7 else 2.6,STEEL if n<7 else h); [s.rod(at(-1,(R-2.2)*math.cos(TAU*(q/k+.12)),(R-2.2)*math.sin(TAU*(q/k+.12))),at(11,(R-2.2)*math.cos(TAU*(q/k+.12)),(R-2.2)*math.sin(TAU*(q/k+.12))),1.1,STEEL) for q in range(k)]
    H=R+.4; s.rod(at(10.4),at(13.4),H,lit(c,.12),end=lambda r,t:mix(c,NIGHT,.4) if H-2.1<r<H-1.5 else (h if n>6 and r<1.8 else lit(STEEL,-.2) if r<1.8 else None))
    if n<7: s.cable([at(-14,-R*.3,R*.9),at(-12,-R*1.15,R*.6),at(-7,-R*1.25,R*.2),at(-3,-R*.9,R*.8)],.85,h); 
    if 1<n<7: s.cable([at(-14,R*.6,R*.9),at(-10,R*.4,R*1.3),at(-5,R*.5,R*1.15),at(-2.6,R*.4,R*.95)],.85,h)
    return s
def pump(n,c,h,m,dial=False):
    s=Scene(size=.97); d=unit((-.74,-.54,.36)); e,f=beside(d); at=lambda l,u=0,v=0:add(add((d[0]*l,d[1]*l,d[2]*l),e,u),f,v); R=(5.8,6,6.2,6.5,6.7,6.9)[min(n,6)-1]
    water=lambda r,t:mix(FLUID,WHITE,.35) if (t*3+r*.12)%1<.22 else mix(FLUID,NIGHT,.12)
    for g in (-1,1):
        s.rod(at(13.6*g),at(6.4*g),3.7,STEEL,hole=2.7,inside=water); s.rod(at(15*g),at(12.6*g),5.2,c,hole=2.9,inside=water)
        for q in range((0,0,1,1,1,1,1,2,2,2,3,3,3,3)[n-1]): s.rod(at((9+q*1.3)*g),at((9.6+q*1.3)*g),4.4,m if n<7 else h)
    s.rod(at(-6.8),at(6.8),R,c); ribs=(0,1,2,2,2,2,2,3,3,3,4,4,4,4)[n-1]
    for g in (-1,1): s.rod(at(7.8*g),at(6.2*g),R+.7,m); [s.rod(at((5.2-q*1.5)*g),at((4.6-q*1.5)*g),R+.35,lit(c,.12)) for q in range(ribs)]
    if n>2: [s.ball(at(7.6,(R-.5)*math.cos(TAU*q/8+.3),(R-.5)*math.sin(TAU*q/8+.3)),.65,STEEL) for q in range(8)]
    if not dial:
        z=unit((.10,.16,1)); r=(3.2,3.4,3.6,3.8,4,4.2,4.4)[min(n,7)-1]; u=lambda k:(z[0]*(R+k)+.4,z[1]*(R+k)+.3,z[2]*(R+k)); b=2 if n<4 else 3 if n<7 else 4
        s.rod(u(-3),u(3.4),r+1.2,m if n<7 else c,hole=r,inside=lambda q,t:STEEL if q<1 else mix(FLUID,WHITE,.62) if (t*b+q*.09)%1<.36 else mix(FLUID,NIGHT,.22))
        if n>6: s.ring(u(3.4),z,r+.5,.5,h)
    if n<7: s.cable([at(-7,R*.95,-2),at(-4.4,R*1.4,-1),at(2,R*1.45,0),at(6.6,R*1.12,0)],.8,h)
    return s
def conveyor(n,c,h,m):
    s=Scene(yaw=-24,pitch=27,x=.3,y=-.4,size=.92); W=(5.4,5.6,5.8,6,6.2,6.4)[min(n,6)-1]; r=3.5; L=10.2; k=2 if n<4 else 3 if n<9 else 4
    tread=lambda x:lit(RUBBER,.16) if x%2.6<1.1 else None
    s.box((0,0,0),(L,r,W),RUBBER,skin=lambda f,u,v:tread(u+40) if f==1 else None)
    for g in (-1,1): s.rod((g*L,0,-W),(g*L,0,W),r,RUBBER,skin=lambda l,t:lit(RUBBER,.16) if (t*8)%1<.4 else None)
    s.box((0,-.2,W+.9),(L,1.5,.9),c,skin=lambda f,u,v:h if n>6 and f==2 and abs(v)<.35 else None); s.box((0,-.2,-W-.9),(L,1.5,.9),c)
    for q in range(k): x=-L+2*L*q/(k-1); s.rod((x,0,W+.6),(x,0,W+2.3),r+.2 if q in (0,k-1) else r-.4,c,end=lambda a,t:(h if n>3 else m) if a<1.3 else mix(c,NIGHT,.45) if a<1.9 else None)
    [s.box((x,-r-2.6,z),(1.2,3,1),m) for x in (-6,6) for z in (W+.6,-W-.6)]
    if n>1: s.box((0,-r-.9,W+.3),(5.2,1,.9),m)
    if n<7: s.cable([(-L,-1,W+2),(-L*.72,-r-1.6,W+3),(-L*.1,-r-2.6,W+3),(L*.66,-r-1.8,W+3),(L,-1,W+2)],.75,h)
    l=((0,3.1),) if n<4 else ((-5,2.7),(4,2.7)) if n<9 else ((-7,2.3),(0,2.3),(7,2.3))
    for x,g in l: s.box((x,r+g,0),(g,g,g),ITEM,skin=lambda f,u,v:lit(ITEM,.45) if f==1 and abs(v)<.5 else mix(ITEM,NIGHT,.35) if f!=1 and abs(v-g*.35)<.35 else None)
    return s
def arm(n,c,h,m):
    s=Scene(yaw=18,pitch=16,x=.9,y=.6,size=.92); r=(1.7,1.8,1.9,2.1,2.2,2.3,2.4)[min(n,7)-1]; J=(3,3.1,3.2,3.4,3.5,3.6,3.7)[min(n,7)-1]; A,B,C=(1,-9,0),(9,5.6,0),(-4,9,0)
    s.rod((1,-15,0),(1,-12,0),7 if n>3 else 6.2,m); s.rod((1,-12,0),(1,-10,0),4.6,c)
    l=lambda a,b,r,k:s.rod(a,b,r,k)
    for z in ((0,) if n<4 else (-1.5,1.5)): l(add(A,(0,0,z)),add(B,(0,0,z)),r if n<4 else r*.72,m)
    l(B,C,r,m); u=unit(add(C,B,-1))
    if n>4: s.rod(add(A,(3.4,2.4,0)),add(B,(.2,-4.6,0)),.9,STEEL if n<7 else h)
    lamp=lambda d:h if n>6 and abs(d[2]-.75)<.13 else None
    for q in (A,B): s.ball(q,J,c); s.rod(add(q,(0,0,J-.9)),add(q,(0,0,J+.7)),J*.62,STEEL if n<7 else m,end=lambda a,t:h if n>3 and a<1.25 else mix(STEEL,NIGHT,.6) if a<.9 else None)
    s.ball(C,J*.8,c); w=(-1,-.06,0); s.rod(add(C,w,.5),add(C,w,3.4),2.6,m)
    P=add(C,w,3.2); g=1+.03*n
    for y in (-1,1):   # two fingers, whose tips are steel and later glow
        s.cable([P,add(P,(-.4,y*3.4*g,0)),add(P,(-3.8,y*4.4*g,0)),add(P,(-6,y*3.1*g,0))],1.5,c); s.cable([add(P,(-6,y*3.1*g,0)),add(P,(-7.2,y*1.9*g,0))],1.25,STEEL if n<7 else h)
        if n>4: s.ball(add(P,(-.6,y*3.5*g,0)),1.9,m)
    if n<7: s.cable([(4,-9,2.6),(8.6,-9.6,4),(11,-4,4),(8,0,3.4),(9.6,3.4,3.4)],.85,h)
    if 1<n<7: s.cable([(7,7,3),(3,10.4,3),(-.6,9.8,2.8)],.7,h)
    return s
def emitter(n,c,h,m):
    ray=h if n>6 else Glow((255,190,58)); s=Scene(pitch=24,y=.6,size=.96); R=(5,5.2,5.4,5.7,5.9,6.1,6.2)[min(n,7)-1]; k=2 if n<5 else 3 if n<9 else 4
    for q in range(k): t=math.pi*(q+.5)/k if k>2 else (0,math.pi)[q]; x,z=(R-1.8)*math.cos(t),(R-1.8)*math.sin(t)*.8; s.rod((x,-15,z),(x,-4,z),1.05,STEEL if n<7 else m); s.rod((x,-8,z),(x,-5,z),1.7,h if n<7 else c)
    s.rod((0,-5.4,0),(0,-3,0),R+2.4,m); s.rod((0,-3,0),(0,-.6,0),R+2.4,c,r2=R+1.2)
    if n>2: [s.ball(((R+1.9)*math.cos(TAU*q/8+.2),-3,(R+1.9)*math.sin(TAU*q/8+.2)),.75,STEEL) for q in range(8)]
    shine_=lambda x:Glow(mix(ray,WHITE,.8)) if -.62<x<-.34 else Glow(mix(ray,NIGHT,.2)) if x>.66 else None
    top=6.2; s.rod((0,-.6,0),(0,top,0),R,ray,skin=lambda l,t:shine_(-math.sin(t*TAU))); s.ball((0,top,0),R,ray,skin=lambda d:shine_(d[0]/max(.3,math.sqrt(1-d[1]**2))) if d[1]<.72 else None)
    rings=(0,0,1,1,2,2,2,3,3,3,4,4,4,4)[n-1]
    for q in range(rings): y=1+q*(6/max(1,rings)); s.ring((0,y,0),(0,1,0),R+.5,.55,m if n<7 else c)
    if n>3:
        for t in ((-.12,.12,.38,.62) if n<7 else (-.06,.06,.18,.32,.44,.56)): a=TAU*t; s.cable([((R+1.6)*math.cos(a),-1.4,(R+1.6)*math.sin(a)),((R+1.5)*math.cos(a),4,(R+1.5)*math.sin(a)),((R+.4)*math.cos(a),8+.12*n,(R+.4)*math.sin(a))],.75,c)
    return s
def sensor(n,c,h,m):
    s=Scene(x=2,y=2.4,size=1.08); d=unit((.56,.50,.66)); e,f=beside(d); wide=(8.6,8.9,9.2,9.6,10,10.3,10.6)[min(n,7)-1]; deep=4.6; R=(wide**2+deep**2)/2/deep; b=(d[0]*-6+-1.4,d[1]*-6-1,d[2]*-6); o=lambda l,u=0,v=0:add(add(add(b,d,l),e,u),f,v); spokes=0 if n<3 else 6 if n<6 else 8 if n<10 else 12
    s.rod((-1,-14.6,-3),(-1,-12.4,-3),5.4,m); s.rod((-1,-12.4,-3),o(-1.5),1.7,m); s.rod(o(-3),o(.6),3,m)
    lines=(0,0,1,1,1,2,2,2,3,3,3,4,4,4)[n-1]
    def skin(a,t):
        if n>6 and any(abs(a-(q+1)/(lines+1)*.9)<.035 for q in range(lines)): return h
        if a>.9: return lit(c,.3)
        if any(abs(a-(q+1)/(lines+1)*.9)<.03 for q in range(lines)) or spokes and a>.2 and min((t*spokes)%1,1-(t*spokes)%1)*TAU*a*wide/spokes<.32: return mix(c,NIGHT,.42)
    s.dish(b,d,R,deep,c,mix(c,NIGHT,.2),skin); s.ring(o(deep),d,wide,.7,c)
    t=o(13.2); s.rod(b,o(2),2.2,m); s.rod(o(1),t,.95,GOLD if n<7 else STEEL)
    for q in range(0 if n<4 else 3): a=TAU*(q/3+.25); s.rod(o(deep,wide*math.cos(a),wide*math.sin(a)),o(12),.45,STEEL if n<7 else c)
    g=(1.5,1.55,1.6,1.7,1.8,1.9,2.1)[min(n,7)-1]; j=h if n>6 else Glow((255,84,72)); s.rod(o(10.6),o(12),g*.9,m); s.box(t,(g,g,g),j,skin=lambda f,u,v:Glow(mix(j,WHITE,.45)) if f==1 else Glow(mix(j,NIGHT,.3)) if f in (0,3) else None,axes=((.84,0,-.54),(.2,.93,.31),(.5,-.37,.78)))
    if n<7: s.cable([(-4,-13,-1),(-8.4,-13.6,0),(-11.4,-9.6,0),(-9.6,-5,-1),(-6.4,-3.6,-5)],.85,h)
    if 1<n<7: s.cable([(1.6,-13,0),(5.6,-13.4,1),(7.4,-9,1),(4,-6.6,0)],.85,h)
    return s
def field(n,c,h,m):
    s=Scene(yaw=-13,pitch=11,x=0,y=-.6 if n<4 else 0); R=8.9 if n<5 else 8.4; ray=h if n>6 else Glow((90,214,240)); r=(2.9,3.1,3.3,3.5,3.7,3.9,4.1,4.3,4.5,4.7,4.9,5.1,5.3,5.5)[n-1]; seams=n>2
    def skin(d):
        x,y,z=d
        if abs(y)<.13: return mix(m,NIGHT,.25) if n<7 or abs(y)>.06 else h
        if abs(x)<.045 or seams and abs(abs(x)-.62)<.035: return mix(c,NIGHT,.5)
    s.ball((0,0,0),R,c,skin)
    s.rod((0,0,R*.6),(0,0,R+1),r+1.9,m,hole=r+.5,end=lambda a,t:mix(m,NIGHT,.4) if n>4 and (t*8)%1<.2 else None,inside=lambda a,t:Glow(mix(ray,WHITE,max(0,.95-a/r*.9))) if a<r else NIGHT)
    k=((-1,1),(1,1)) if n<4 else ((-1,1),(1,1),(-1,-1),(1,-1))
    for x,y in k: a=(x*.62,y*.68,.2); s.rod(tuple(v*(R-1) for v in a),tuple(v*(R+3) for v in a),2.5,m,r2=2.1); s.rod(tuple(v*(R+3) for v in a),tuple(v*(R+5.4) for v in a),2.9,h if n<7 else c,skin=(lambda l,t:mix(h,NIGHT,.35) if n<7 and l%1.2<.5 else None),end=lambda q,t:h if n>6 and q<1.6 else None)
    g=0 if n<5 else 1 if n<8 else 2 if n<11 else 3
    for q in range(g): s.ring((0,0,0),((.1,1,.42),(1,.1,.5),(-.6,.7,.62))[q],R+3.8,.65,STEEL if n<7 else h,n=40)
    return s
def regulator(n,c,h,m):
    s=pump(n,c,h,m,dial=True); red=(214,58,50) if n<7 else h; z=unit((.05,.1,1)); R=6.4; r=(4.4,4.5,4.6,4.8,5,5.2,5.4)[min(n,7)-1]; u=lambda k:(z[0]*k,z[1]*k,z[2]*k)
    def face_(q,t):
        t=(.25-t)%1   # 0 on the left, .25 on top, .5 on the right
        if q<.9: return NIGHT if n<7 else WHITE
        if abs((t-min(.95,.08+n*.068)*.5+.5)%1-.5)*TAU*q<.5 and q<r-.7: return NIGHT if n<7 else Glow(WHITE)
        if q>r-1.7 and t<.5: return Glow((92,206,110) if t<.25 else (250,184,54) if t<.39 else (240,74,62))
        return Glow((238,240,234) if n<7 else (30,33,42))
    s.rod(u(3),u(R+3.4),r+1.2,m if n<7 else c,hole=r,inside=face_); s.rod((-1,5,-1),(-1,10.4,-1),1.1,STEEL); s.ring((-1,11,-1),(0,.9,.45),4.6,1,red); [s.rod((-1-4.6*x,11-2.1*y,-1+3.9*y),(-1+4.6*x,11+2.1*y,-1-3.9*y),.6,red) for x,y in ((1,0),(0,1))]; s.ball((-1,11.2,-1),1.3,STEEL)
    return s
DRAW=dict(electric_motor=motor,electric_piston=piston,electric_pump=pump,conveyor_module=conveyor,robot_arm=arm,emitter=emitter,sensor=sensor,field_generator=field,fluid_regulator=regulator)
def part(k,c,t,q):
    """This part in the colour c of its tier's casing; q is the colour of the tier's label."""
    n=max(1,TIERS.index(t)); return DRAW[k](n,c,Glow(shine(q)) if n>6 else GOLD if n==6 else COPPER,IRON if sum(c)>230 else (132,138,152)).picture()
