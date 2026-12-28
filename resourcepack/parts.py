"""The parts machines are made of, motor to field generator, and the fluid regulator: solid bodies seen from the same side as GregTech's, which fill their slot. The user found flat drawings from the front, small and thin, a downgrade from GregTech.
A part is put together from cylinders, boxes, balls and cables in space, right, up and towards you, in units of which 32 make a picture. Every fine point keeps what lies nearest; then light falls on it in clear steps, bodies throw a shadow on what is behind them, and a dark line runs where one ends in front of another.
Motor, piston, pump, conveyor, field generator and regulator are simple: one big surface in the colour of the tier, the rest grey, and hardly a detail, as the user wants space that makes the tiers easy to spot. On top of that they get better one by one, so far all but the pump: the metal of its tier's machine, and more copper. The last three have less of the metal's pattern (calm), as a strong one hides its colour. The arm, emitter and sensor get more rods and rings with every tier, which the user likes as they are. From ZPM on what was copper glows in the colour of the tier's label."""
from basics import *
from tiers import LABEL,TIERS,shine
N,K,ALL=80,5,160   # pixels across, fine points to a unit, fine points across
COPPER,GOLD,STEEL,IRON,RUBBER,ITEM,FLUID,NIGHT,GREY=(232,120,58),(246,200,80),(176,183,196),(84,90,104),(50,53,62),(255,150,50),(56,150,255),(10,11,20),(150,156,170)
LAMP,HALF=(-.46,.70,.546),(-.262,.398,.879)
add=lambda a,b,k=1:(a[0]+b[0]*k,a[1]+b[1]*k,a[2]+b[2]*k)
def unit(a): m=math.sqrt(dot(a,a)) or 1; return a[0]/m,a[1]/m,a[2]/m
def beside(d):
    """Two directions across this one, the first as far up as it can be."""
    u=unit(add((0,1,0) if abs(d[1])<.95 else (0,0,-1),d,-(d[1] if abs(d[1])<.95 else -d[2]))); return u,cross(d,u)
class Glow(tuple):
    """A colour that is light itself: no shadow falls on it, and it is only a little brighter towards the lamp."""
class Scene:
    """What has been put in the picture so far: how near each fine point is, its colour, its light and which body it belongs to."""
    def __init__(self,yaw=0,pitch=0,roll=0,x=0,y=0,size=1,step=.15):   # step: how far apart its tones are, so the larger, the fewer
        self.at_=[-99.0]*(ALL*ALL); self.what=[None]*(ALL*ALL); self.n=0; self.x,self.y,self.size,self.step=x,y,size,step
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
            f=math.floor(f/self.step+.5)*self.step; dark=light=False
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
# ---- the parts. n is the tier, 0 for ULV and 1 for LV; c its casing's colour, h what is copper and then glows, m its second metal
pick=lambda n,l:l[min(max(n,1),len(l))-1]
RUST=[(3,5,3.1),(11.5,16,3.4),(8,7.5,1.9),(3.6,18,2.6),(13,6,2)]
_r=random.Random(19); CELLS=[(x+_r.uniform(-1.5,1.5),y+_r.uniform(-1.5,1.5)) for x in range(-2,22,5) for y in range(-2,30,5)]; STARS=[(3,6,.9),(8.6,12,1),(5,17.5,.8),(11.6,7.4,.8),(2.2,12.4,.5),(7,4,.5),(10.4,17,.55),(13.4,12.6,.5)]
def metal(n,c,h,R,l0=0,a0=0):
    """What the machine of this tier is made of (surface() in tiers.py), on a round body: rust, plates, polished steel, slats, studs, porcelain, carbon fibre, hexagons, scales, circuits, crystal, lava, a night sky and a force field. l runs along the body and a around it, moved on by l0 and a0. h is what glows in it."""
    d=lambda f:lit(c,f); hexes=[(i*4.35,(j+(i%2)/2)*5.02) for i in range(-1,6) for j in range(-1,12)]
    line=lambda l,a,q,w:any(min(x,u)-w<=l<=max(x,u)+w and min(y,v)-w<=a<=max(y,v)+w for x,y,u,v in q)
    def skin(l,t):
        a=t*TAU*R+a0; l+=l0
        if n==0: e=min(math.hypot(l-x,(a-y)*.85)/q for x,y,q in RUST); return mix(c,(158,82,40),.8) if e<.62 else mix(c,(126,78,52),.55) if e<1 else None
        if n==2: return d(-.3) if abs(l%7.6-3.8)<.32 else d(.5) if abs(l%7.6-2.5)<.5 and abs(a%3.6-1.8)<.5 else None
        if n==3: k=(l+a*.8)%11; return d(.42) if k<2.4 else d(.26) if 3.4<k<4.4 else None
        if n==4: k=a%3.9; return d(-.36) if k<.7 else d(.26) if k<1.5 else None
        if n==5: k,j=l%4.4,a%4.4; return d(-.42) if k<.6 or j<.6 else d(.36) if k<1.4 or j>3.7 else None
        if n==6: k,j=(l+a)%5.4,(l-a)%5.4; return d(-.22) if k<.6 or j<.6 else d(.5) if k<1.2 or j<1.2 else None
        if n==7: return d(.2) if (int(l//1.9)+int(a//1.9))%2 else d(-.25)
        if n==8: e=sorted(math.hypot(l-x,a-y) for x,y in hexes)[:2]; return d(-.42) if e[1]-e[0]<.75 else None
        if n==9: i=int(l//2.6); u=(a+(i%2)*2)%4-2; e=math.hypot(u,(l-i*2.6)*.9); return d(-.4) if abs(e-2)<.38 else d(.3) if 1.2<e<1.65 else None
        if n==10: return h if line(l,a,((3,4,3,9.6),(3,9.6,8,9.6),(8,9.6,8,14),(4,14.4,4,18.6),(4,18.6,10,18.6)),.32) or line(l,a,((3,4,3,4),(8,14,8,14),(4,14.4,4,14.4),(10,18.6,10,18.6)),.85) else d(-.3)
        if n==11:
            i=int(a//4.6); v=(a%4.6)/4.6; u=(l+(i%2)*2.7)%5.4/2.7-1; up=abs(u)<v; k=int((l+(i%2)*2.7)//5.4); return d((.5,-.2,.16,-.36,.3,-.08,.62,-.26,.04,.38)[(k*3+i*5+(0 if up else 1 if u>0 else 2))%10])
        if n==12: e=sorted(math.hypot(l-x,a-y) for x,y in CELLS)[:2]; e=e[1]-e[0]; return h if e<.7 else mix(c,h,.3) if e<1.5 else d(-.25)
        if n==13:
            for x,y,q in STARS:
                if abs(l-x)+abs(a-y)<q*1.3: return Glow(mix(h,WHITE,.75))
            return mix((26,10,46),(168,44,160),max(0,.75-abs(l*.7+a-17+1.6*math.sin(l*.6))/9))
        if n==14: k=(math.hypot(l-6,a-12)-1)%4.2; return h if k<.8 else mix(c,h,.28) if k<1.7 else d(-.3)
    return skin
WIDE=(1,1.2,1.4,1.6,1.8,2,2.2,2.4,2.6,2.7,2.8,2.9,3,3.1)   # how much copper a tier has
RED,WATER=(214,58,50),mix(FLUID,WHITE,.12)
def calm(M,c,k=.5):
    """The same metal with less of its pattern: k from 0, none, to 1."""
    return lambda l,t:None if (q:=M(l,t)) is None else mix(c,tuple(q),k)
def flat(n,c,h,l0=6,a0=11.5):
    """The metal, calm, on a flat side, by how far up and across; l0 and a0 are what lies in its middle, where the circuits, stars and rings are."""
    M=calm(metal(n,c,h,1/TAU),c); return lambda up,across:M(up+l0,across+a0)
def line(d): d=unit(d); return lambda l:(d[0]*l,d[1]*l,d[2]*l)
def wheel(s,m,d,R,c,r):
    """A wheel with four spokes that one turns by hand, which faces d."""
    e,f=beside(d); s.ring(m,d,R,r,c,n=40)
    for q in range(4): a=TAU*(q+.5)/4; s.rod(m,add(add(m,e,R*math.cos(a)),f,R*math.sin(a)),r*.8,c)
    s.rod(add(m,d,-r),add(m,d,r+.5),r*1.9,IRON)
def motor(n,c,h,m):
    """GregTech's own motor from the same side, with a body of the metal of its tier's machine and a band of copper that gets wider with every tier, and nearly all else grey. The user found windings, bolts and ribs too busy, a motor that grows worse and another build for every tier too weird."""
    s=Scene(yaw=17,pitch=10,x=.3,y=.2,size=.97,step=.3); R=pick(n,(6.9,7,7.1,7.2,7.3,7.4,7.5,7.6,7.7)); w=9.8-pick(n,(1.9,2.2,2.5,2.8,3.1,3.5,3.8,4.1,4.4,4.6,4.8,5,5.2,5.4))
    s.box((2.8,-R-.9,0),(9.6,1.2,R*.7),IRON); s.rod((-5.4,0,0),(w,0,0),R,c,skin=metal(n,c,h,R)); s.rod((w,0,0),(9.8,0,0),R-.45,h); s.rod((9.8,0,0),(12.6,0,0),R+.35,IRON); s.rod((-7,0,0),(-5.4,0,0),R+.3,IRON); s.rod((-14.8,0,0),(-7,0,0),3.7,STEEL); return s
def piston(n,c,h,m):
    """As it is in an engine: a head of the metal of its tier's machine, with a steel edge at both ends as on the motor, and copper that runs down its rod and around the eye, wider with every tier. The user picked an engine's over a bar with a plate, which looked like a dumbbell, and over Minecraft's own piston."""
    s=Scene(yaw=-14,pitch=27,roll=-33,x=-.4,y=-1,size=.95,step=.3); R=pick(n,(7,7.1,7.2,7.3,7.4,7.5,7.6,7.7,7.8)); w=pick(n,(1,1.2,1.4,1.6,1.8,2,2.2,2.4,2.6,2.7,2.8,2.9,3,3.1))/2
    s.rod((0,2.4,0),(0,12.6,0),R,c,skin=metal(n,c,h,R,0,(4 if n in (10,14) else 1)-.25*TAU*R)); s.rod((0,10.9,0),(0,12.8,0),R+.35,IRON,end=lambda r,t:c if r<R-1.1 else None); s.rod((0,1.4,0),(0,3.1,0),R+.3,IRON)
    s.box((0,-4,0),(max(2.1,w+1.1),6,1.6),GREY); s.box((0,-3.4,1.5),(w,4.6,.35),h); s.ring((0,-11.2,0),(0,0,1),3.7,1.9,GREY,n=40); s.ring((0,-11.2,.9),(0,0,1),2.35,pick(n,(.8,.85,.9,.95,1,1.05,1.1,1.15,1.2)),h,n=40); return s
def pump(n,c,h,m):
    """A plain barrel with a grey pipe at both ends and one small window."""
    s=Scene(size=.98,step=.3); at=line((-.74,-.54,.36)); R=pick(n,(7.2,7.3,7.4,7.5,7.6,7.7,7.8))
    for g in (-1,1): s.rod(at(14.2*g),at(6*g),4,GREY,hole=2.8,inside=WATER)
    s.rod(at(-8.4),at(8.4),R,c); z=unit((.10,.16,1)); u=lambda k:(z[0]*(R+k)+.4,z[1]*(R+k)+.3,z[2]*(R+k))
    s.rod(u(-3),u(1.6),3.7,IRON if n<7 else h,hole=2.7,inside=lambda q,t:mix(FLUID,WHITE,.75) if abs(q-1.6)<.5 and .06<t<.24 else WATER); return s
def conveyor(n,c,h,m):
    """A belt of the metal of its tier's machine over two copper rollers, with a copper arrow that gets wider with every tier. The user picked it over one with sides of the metal, one that climbs and one with a big crate."""
    s=Scene(yaw=-30,pitch=40,y=.6,size=.95,step=.3); L,H,w=8.8,3.7,7.8; M=flat(n,c,h); v=1+pick(n,WIDE)*.62
    s.box((0,H-.45,0),(L,.5,w),c,skin=lambda f,x,z:IRON if f!=1 else h if abs(z)<w-2 and abs(x+abs(z)*.95-3.4)<v else M(-z,x)); top=s.n*8+1
    s.what=[(q[0],q[1]*.35,top) if q and q[2]==top else q for q in s.what]   # less light on it, or its colour goes pale
    s.box((0,-H+.5,0),(L,.5,w),IRON); s.box((0,0,0),(L-1,H-1,w-1.2),NIGHT)
    for x in (-L,L): s.rod((x,0,-w),(x,0,w),H,c,end=lambda r,t:IRON if r>H-1 else h); s.rod((x,0,w-.2),(x,0,w+1.5),1.7+pick(n,WIDE)*.28,h)
    return s
def arm(n,c,h,m):
    n=n or 1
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
    """GregTech's ball with one eye and two knobs, of the metal of its tier's machine; the copper knobs get thicker with every tier. The metal lies on it as seen from the front, so its pattern is not squeezed at the poles."""
    ray=h if n>6 else Glow((90,214,240)); s=Scene(yaw=-10,pitch=8,y=-2.4,step=.3); R=11.2; M=flat(n,c,h,*{10:(1,8),13:(5,8)}.get(n,(6,12))); f=lambda v:math.asin(max(-1,min(1,v)))*R*.8; w=2.2+pick(n,WIDE)*.55
    s.ball((0,0,0),R,c,skin=lambda d:M(f(d[1]),f(d[0]))); s.rod((0,0,R*.6),(0,0,R+.9),4.8,IRON,hole=3.3,inside=lambda a,t:Glow(mix(ray,WHITE,.85)) if a<1.485 else ray)
    for x in (-1,1): at=line((x*.66,.76,.1)); s.rod(at(R-1.2),at(R+1.2),w*.9,IRON); s.rod(at(R+1.2),at(R+4),w,h)
    return s
def regulator(n,c,h,m):
    """A valve, upright so it is not taken for the pump: a body of the metal of its tier's machine, a copper pipe through it that gets wider with every tier, and a wheel on top. The user picked it over pumps with a dial or a wheel; it has no needle that climbs any more."""
    s=Scene(yaw=-16,pitch=20,y=-.9,size=.91,step=.3); R=9.1; v=3.5+pick(n,WIDE)*.38; M=calm(metal(n,c,h,R,-2.5 if n in (10,14) else -1,12-math.pi*R),c)
    e,f=beside(s.turn((0,1,0))); front=math.atan2(dot((0,.1,1),f),dot((0,.1,1),e))/TAU   # which way round it the side is that one sees, where the middle of the metal goes
    for g in (-1,1): s.rod((15*g,-4.4,0),(5*g,-4.4,0),v,h,hole=v-1.3,inside=WATER)
    s.rod((0,-11,0),(0,3.4,0),R,c,skin=lambda l,t:M(l,(t-front+.5)%1)); s.rod((0,-11.8,0),(0,-10.4,0),R+.3,IRON); s.rod((0,2.2,0),(0,3.6,0),R+.3,IRON,end=lambda q,t:c if q<R-1 else None)
    s.rod((0,3,0),(0,8.4,0),1.6,GREY); wheel(s,(0,9.6,0),(0,1,0),6.8,RED if n<7 else h,1.25); return s
DRAW=dict(electric_motor=motor,electric_piston=piston,electric_pump=pump,conveyor_module=conveyor,robot_arm=arm,emitter=emitter,sensor=sensor,field_generator=field,fluid_regulator=regulator)
def part(k,c,t,q):
    """This part in the colour c of its tier's casing; q is the colour of the tier's label."""
    n=TIERS.index(t); return DRAW[k](n,c,Glow(shine(q)) if n>6 else GOLD if n==6 else COPPER,IRON if sum(c)>230 else (132,138,152)).picture()
def place(p):
    for t in TIERS[1:]:   # MoniLabs makes the MAX parts
        for k in DRAW: p.put(f"{'monilabs' if t=='MAX' else 'gtceu'}:item/{t.lower()}_{k}",part(k,p.hull(t),t,LABEL[t]))
    for k in DRAW:
        if k not in ('emitter','sensor','field_generator'): p.put(f'ulvcovm:item/ulv_{k}',part(k,p.hull('ULV'),'ULV',LABEL['ULV']))
