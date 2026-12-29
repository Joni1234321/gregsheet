"""What is made of a material: ingots, plates, dusts, gems, rods, gears and crushed ores. The game tints them, so one drawing does for every material.
Items are 80 x 80, the size an item has on the screen at GUI Scale 5: at 32 x 32 the game made some of their pixels wider than others, which spoiled every slanted edge. Dusts and crushed ores are the exception: pixel art, 16 x 16.
A shape is a dict of fine points, 160 x 160, -> how light each is, from -1 to 1, and is drawn once; places and sizes are in units, 32 to a picture. A set (dull, shiny, radioactive...) is a look of it, and layers() makes the three pictures GregTech lays over each other: in the material's first colour, in its second ("_secondary"), and as drawn ("_overlay")."""
import json,os,re
from PIL import ImageEnhance
from basics import *
from files import at,flat as layered
N,K,ALL=80,5,160   # pixels across, fine points to a unit, fine points across
PTS=[(i,(i+.5)/K) for i in range(ALL)]
#       how strong light and shadow are, how uneven the surface is
LOOK=dict(dull=(.72,0),metallic=(1,0),shiny=(1.25,0),bright=(1.4,0),radioactive=(.9,0),magnetic=(1,0),rough=(.85,.2),sand=(.8,.24),fine=(.85,.1),quartz=(1.15,.08),wood=(.8,.05),glass=(1.4,0))
TONES=((.62,.72),(.3,.34),(-.02,.06),(-.32,-.22),(-99,-.52))   # from how light, to the tone it gets
canvas=lambda:Image.new('RGBA',(ALL,ALL)); small=lambda i:i.resize((N,N),Image.BOX)
def mask(s): m=Image.new('L',(ALL,ALL)); p=m.load(); [p.__setitem__(q,255) for q in s]; return m
def over(s,f):
    """A picture of a shape: f(x, y, light) gives the colour of a point."""
    o=canvas(); p=o.load()
    for (i,j),v in s.items():
        if c:=f(i/K,j/K,v): p[i,j]=c
    return small(o)
def layers(s,look='metallic',rough=True,edge=(2.4,150)):   # edge: how wide the outline is, and how dark
    strong,uneven=LOOK.get(look,(1.1,0)); uneven*=rough; r=random.Random(3); a,b,c=canvas(),canvas(),canvas(); A,B,C=a.load(),b.load(),c.load()
    grain=[r.uniform(-uneven,uneven) for _ in range(N*N)]; m=mask(s); near=m.filter(ImageFilter.GaussianBlur(edge[0])).load()
    glow=m.filter(ImageFilter.GaussianBlur(7)).load() if look=='radioactive' else None
    for i in range(ALL):
        for j in range(ALL):
            if (f:=s.get((i,j))) is None:   # the dark edge of an item; what is radioactive glows around it
                if near[i,j]>10: A[i,j]=(44,44,44,255); B[i,j]=(40,40,40,edge[1])
                if glow and glow[i,j]>6: B[i,j]=(255,255,255,min(235,round(glow[i,j]*2.1)))
                continue
            if look=='wood': f+=.2*math.sin((i+j)*.26+math.sin(i*.1)*1.5)-.05
            f=f*strong+grain[(j>>1)*N+(i>>1)]; v=round(255*max(0,min(1,.82+(.18 if f>0 else .55)*f))); A[i,j]=(v,v,v,255)
            if f<.14: B[i,j]=(150,150,150,round(255*min(.62,(.14-f)*.68)))
            if f>.36: C[i,j]=(255,255,255,round(255*min(.9,(f-.36)*.95)))
    return small(a),small(b),small(c)
def tint(l,c1,c2):
    """The layers in the colours of a material, for what is no item of GregTech."""
    o=Image.new('RGBA',(N,N))
    for i,k in zip(l,(c1,c2,WHITE)): *z,al=i.split(); o.alpha_composite(Image.merge('RGBA',[q.point(lambda v,m=m:v*m//255) for q,m in zip(z,k)]+[al]))
    return o
def light(x,y,z):
    """How light a surface is that faces right, up and towards you by this much: the lamp is up on the left, and metal shows a spot of it."""
    n=math.sqrt(x*x+y*y+z*z) or 1; h=(-.257*x+.429*y+.866*z)/n
    return .88*(-.444*x+.741*y+.494*z)/n-.27+(.85*h**26 if h>.6 else 0)
FLAT=light(0,0,1)
def poly(s,p,f):
    m=Image.new('L',(ALL,ALL)); ImageDraw.Draw(m).polygon([((x+.5)*K,(y+.5)*K) for x,y in p],fill=255); x,y,u,v=m.getbbox(); m=m.load()
    s.update({(i,j):f(i/K-.4,j/K-.4) if callable(f) else f for j in range(y,v) for i in range(x,u) if m[i,j]})
def line(s,p,f,w=.7):
    m=Image.new('L',(ALL,ALL)); ImageDraw.Draw(m).line([((x+.5)*K,(y+.5)*K) for x,y in p],fill=255,width=round(w*K),joint='curve'); m=m.load(); s.update({q:f for q in s if m[q]})
def relief(s,r=.8,much=1.0):
    """Rounds the edge of a flat shape, so that it catches the light."""
    m=Image.new('L',(ALL+20,ALL+20)); m.paste(mask(s),(10,10)); b=m.filter(ImageFilter.GaussianBlur(r*K)).load(); top=255/(r*K*2.5)*2
    for (i,j),f in s.items():
        x,y=b[i+11,j+10]-b[i+9,j+10],b[i+10,j+11]-b[i+10,j+9]
        if x or y: k=min(1,math.hypot(x,y)/top*1.25)/math.hypot(x,y); s[i,j]=f+(light(-x*k,y*k,1-.55*k*math.hypot(x,y))-FLAT)*much
def thick(s,x,y,f=-.75):
    """The side of a flat shape, that many units down to the right."""
    n=round(max(abs(x),abs(y))*K); s.update({q:f+.25*k/n for k in range(n,0,-1) for i,j in list(s) if (q:=(i+round(x*K*k/n),j+round(y*K*k/n))) not in s})
def bar(s,x,y,u,v,w,cap=True,f=None,face=None,k=.4):
    """What a lathe makes, from one point to another, w wide, or w(along) where that changes; f(across, along) adds to its light. Its end is seen a little: face(from the middle, angle) gives the light there."""
    x+=.5; y+=.5; u+=.5; v+=.5; L=math.hypot(u-x,v-y); X,Y=(u-x)/L,(v-y)/L; W=w if callable(w) else lambda l:w; e=light(X*.8,-Y*.8,.6)+.12
    for j,b in PTS:
        for i,a in PTS:
            l=(a-x)*X+(b-y)*Y; t=(a-x)*-Y+(b-y)*X; R=W(max(0,min(L,l)))/2
            if abs(t)>=R or not -R*k<l<L+R*k: continue
            q=t/R; z=math.sqrt(1-q*q)
            if cap and ((l-L)/(R*k))**2+q*q<=1: m=math.hypot((l-L)/(R*k),q); s[i,j]=face(m,math.atan2(q,(l-L)/(R*k))/TAU%1) if face else e+(.35 if m>.8 else 0)
            elif -R*k*z<=l<=L+(0 if cap else R*k*z): d=(W(min(L,l+.2))-W(max(0,l-.2)))/.8; s[i,j]=light(-Y*q-X*d,-X*q+Y*d,z)+(f(q,l) if f else 0)
def rod(s,x,y,u,v,w):
    """A round bar with the light of an ingot: a clear glare near its lower end, and darker towards the other."""
    L=math.hypot(u-x,v-y); bar(s,x,y,u,v,w,f=lambda q,l:glare(-.72,-.05,q,.08)*glare(.14,.46,l/L-.05*q)/.6-.35*ease(.3,1,l/L)-.1)
def disc(s,x,y,r,f,hole=0,flat=1.0):
    """f(distance, angle from 0 to 1, way to the light) gives the light, or None for a gap."""
    for j,b in PTS:
        for i,a in PTS:
            u,v=a-x,(b-y)/flat; m=math.hypot(u,v)
            if hole<=m<r and (q:=f(m,math.atan2(v,u)/TAU%1,-(u+v)/(m*1.42+.01))) is not None: s[i,j]=q
def view(turn,up):
    """Where right, up and towards you are, for something seen from this side and this high."""
    c,n,C,S=math.cos(turn),math.sin(turn),math.cos(up),math.sin(up); return (n,-c,0),(-c*S,-n*S,C),(c*C,n*C,S)
LEVEL=((1,0,0),(0,1,0),(0,0,1))
def solid(s,x,y,sides,see,edge=.5,look=None,gem=0.0,dark=0.0,shine=0.0,size=0.0):
    """A body with flat sides, each a direction and how far it is from the middle. Its edges are rounded by edge; look(side, place, light) changes the light; its edges shine; a gem shows its far sides through the near ones. Nothing of it is further than size from its middle."""
    P=[(dot(n,see[0]),dot(n,see[1]),dot(n,see[2]),d) for n,d in ((tuple(q/math.hypot(*n) for q in n),d) for n,d in sides)]; back=[light(-a,b,c*.4+.5) for a,b,c,_ in P]
    across,down=(PTS if not size else [(i,(i+.5)/K) for i in range(math.floor((c-size)*K),math.ceil((c+size)*K))] for c in (x,y))
    for j,b in down:
        for i,a in across:
            u,v=a-x,y-b; near,far,at,behind,E=99,-99,0,0,[]
            for n,(X,Y,Z,d) in enumerate(P):
                e=d-u*X-v*Y; E.append(e)
                if Z>1e-6:
                    if (t:=e/Z)<near: near,at=t,n
                elif Z<-1e-6:
                    if (t:=e/Z)>far: far,behind=t,n
                elif e<0: far=99
                if near<far: break
            if near<far or near==99: continue
            nx=ny=nz=0
            for (X,Y,Z,_),e in zip(P,E):
                if (h:=1-(e-near*Z)/edge)>0: h*=h; nx+=X*h; ny+=Y*h; nz+=Z*h
            f=light(nx,ny,nz)-dark
            if shine and (h:=1-sorted(e-near*Z for (_,_,Z,_),e in zip(P,E) if Z>0)[1]/edge)>0: f+=shine*h   # the edge between two near sides
            if gem: f=f*(1-gem*.3)+gem*(back[behind]*.55+.2*(at*7%5-2)/2+.2)   # every facet has its own glint
            if look: f=look(at,tuple(u*see[0][q]+v*see[1][q]+near*see[2][q] for q in (0,1,2)),f)
            s[i,j]=f
def ease(a,b,t): t=max(0,min(1,(t-a)/(b-a))); return t*t*(3-2*t)
def glare(a,b,t,e=.014): return .6*ease(a-e,a+e,t)*(1-ease(b-e,b+e,t))   # one clear band of light, from a to b
def face(s,p,q,r,f):
    """One side of a body, by a corner and the two beside it: f, one light or f(how far to the second, how far to the third)."""
    a,b,c,d=q[0]-p[0],q[1]-p[1],r[0]-p[0],r[1]-p[1]; k=a*d-b*c; poly(s,[p,q,(q[0]+c,q[1]+d),r],(lambda x,y:f(((x-p[0])*d-(y-p[1])*c)/k,((y-p[1])*a-(x-p[0])*b)/k)) if callable(f) else f)
#  How light falls on a bar of metal, on its top, its left end and its long side: one clear glare slants over the top, near the left end, and the sides have none, only get darker downwards and away from it
SHEEN=(lambda u,v:.26-.4*ease(.3,1.05,u)+glare(.11,.41,u-.13*v),lambda u,v:.3-.6*v,lambda u,v:-.2-.42*ease(0,1,v)-.22*u)
#  The same on a sheet that lies on its corner
SHEET=(lambda u,v:.24-.42*ease(.7,2,u+v)+glare(.16,.42,u-.13*v),lambda u,v:.12-.4*v-.1*u,lambda u,v:-.32-.3*v-.25*u)
def prism(s,at,a,b,h,z=0,tones=SHEEN,corner=.65):
    """A bar, a long, b wide and h high: its top, its left end and its long side have a tone each, or light that falls off, and the edge between them is light. at(along, across, up) is where a point of it lies."""
    a/=2; b/=2; T=[at(x*a,y*b,z+h) for x,y in ((-1,-1),(1,-1),(1,1),(-1,1))]; D=[at(-a,y*b,z) for y in (-1,1)]
    face(s,T[0],T[3],D[0],tones[1]); face(s,T[3],T[2],D[1],tones[2]); face(s,T[0],T[1],T[3],tones[0]); line(s,[T[0],T[3],T[2]],.95,.9); line(s,[T[3],D[1]],corner,.6)
bar_at=lambda x,y,k=1.0:lambda a,b,h:(x+(a*.9+b*.62)*k,y+(b*.5-a*.34-h)*k)   # lies as GregTech's ingots do
flat_at=lambda y:lambda a,b,h:(16+(a+b)*.8,y+(b-a)*.4-h)
def brick(s,a,b,h): prism(s,bar_at(16,16+h*.45,.9),a,b,h)   # straight sides, and small enough for some air around it
BARS=dict(ingot=(24.6,10.6,8.4),ingot_side=(19.6,9.4,11.8))
def ingot(s): brick(s,*BARS['ingot'])
def ingot_side(s): brick(s,*BARS['ingot_side'])   # the same bar on its long side
HEAT=((0,(120,16,16),0),(.12,(150,26,18),150),(.27,(206,66,22),240),(.45,(246,136,40),255),(.63,(255,198,92),255),(.8,(255,238,176),255),(.92,(255,253,240),255))   # how far to the hot end, its colour, how much it covers
def heat(t):
    t=max(0,min(.9199,t)); (a,c,p),(b,d,q)=next(z for z in zip(HEAT,HEAT[1:]) if t<z[1][0]); k=(t-a)/(b-a); return mix(c,d,k)+(round(p+(q-p)*k),)
def hot(s,a,b,h):
    """What glows on a hot ingot, as GregTech has it: its near end has the colour of its metal, then it is red, orange and white at its far end, where its dark outline is gone too and the air around it glows."""
    m=mask(s); near,air=(m.filter(ImageFilter.GaussianBlur(r)).load() for r in (3,9)); o=canvas(); p=o.load()
    for i in range(ALL):
        for j in range(ALL):
            if air[i,j]<5: continue
            x,y=(i/K-16)/.9,(j/K-16-h*.45)/.9; l=(.5*x-.62*(y+h))/.6608; front=x-.9*l>.31*b   # how far along the bar: on its top, or on its front
            t=((x-.31*b)/.9/a if front else l/a)+(.06 if front else .18); t/=.62; f=s.get((i,j))
            if f is not None: p[i,j]=heat((min(t,.74) if front else t)+(.16 if f>.9 and t>.1 else 0))
            elif near[i,j]>3: p[i,j]=heat(min(t-.16,.7))
            elif t>.1: p[i,j]=(255,150,50,round(min(1,t)*air[i,j]*.75))
    return small(o)
def lies(look,name):
    """What to draw for a picture of a set: GregTech's ingots of these sets lie on their side."""
    return name.replace('ingot','ingot_side') if look in ('shiny','rough','meta_null') else name
def ingots(s): at=bar_at(16,23.1); prism(s,at,24.6,11.4,7.6); prism(s,at,24.6,11.4,7.6,7.6); line(s,[at(-12.3,-5.7,7.6),at(-12.3,5.7,7.6),at(12.3,5.7,7.6)],-1.2,1.1)
def plates(s,y,h,*up): [prism(s,flat_at(y),17,17,h,z,SHEET,.35) for z in up]
def plate_dense(s):
    """A block with a rivet in each corner."""
    plates(s,20.4,8.2,0); oval=lambda x,y,r:[(x+r*1.44*math.cos(t),y+r*.88*math.sin(t)) for t in ring(16)]
    for a,b in ((-1,-1),(1,-1),(-1,1),(1,1)): x,y=flat_at(20.4)(a*5.7,b*5.7,8.2); poly(s,oval(x+.35,y+.25,1.15),-.6); poly(s,oval(x,y,1),1)
def side(s,f,high,low):
    """A whole side of a block: a dark joint around it, and an edge that is light above and on the left and dark below and on the right. f(across, down) is the light on the rest."""
    for i,x in PTS:
        for j,y in PTS: a,b=min(x,y),32-max(x,y); s[i,j]=-1.25 if min(a,b)<.9 else high if a<1.8 and a<=b else low if b<1.8 else f(x/32,y/32)
def top(s,icon): side(s,lambda u,v:.26-.38*ease(.3,1.1,(u+v)/2+.1)+(glare(.14,.38,u-.13*v,.008) if icon else 0),.95,-.2)   # the glare is only on the icon: in the world shaders make it
def frame(s,icon):
    """A side of a frame: four beams and a cross, with holes between them; the glare is only on the top of its icon."""
    for i,x in PTS:
        for j,y in PTS:
            e,a,b=min(x,y,32-x,32-y),abs(x-y),abs(x+y-32); f=(-.3 if e<4.6 else -.2)*y/32+(.2 if e<4.6 else .1)+(glare(.52,.86,(x+y)/32,.01) if icon else 0); q=((x-y if a<b else y-32+x)*(1 if a<b else -1))/1.42   # q: how far from the middle of its bar, towards the light
            if e<4.6: s[i,j]=-1.25 if e<.9 else (.95 if min(x,y)<=32-max(x,y) else -.3) if e<1.7 else -.6 if e>3.8 else f
            elif abs(q)<1.9: s[i,j]=-1.1 if abs(q)>1.3 else .95 if q>.55 else f
def gear(s,R,r,hole,x,y):
    """Eight teeth and a hole: a light edge up on the left, a clear glare across it and a dark far side. More is too much for a slot."""
    f={}; poly(f,[(15.2+m*math.cos(t),15+m*math.sin(t)) for k in range(8) for a,m in ((-.32,r),(-.2,R),(.2,R),(.32,r)) for t in (TAU*(k+a)/8-TAU/4,)],lambda x,y:(lambda d:.16-.42*ease(-.1,1.2,d)+glare(-.66,-.32,d))((x+y-30.2)/R/1.42)); f={q:v for q,v in f.items() if math.hypot((q[0]+.5)/K-15.7,(q[1]+.5)/K-15.5)>=hole}
    s.update({(i,j):.95 if (i-2,j-2) not in f else -.12 if (i+2,j+2) not in f else v for (i,j),v in f.items()}); thick(s,x,y,-.62)
def saw(s,n,R,r,hole): disc(s,15.4,15.4,R,lambda m,a,w:.16+.1*w if m<=r else None if (a*n%1)*(R-r)>R-m else .16,hole); relief(s,.55); thick(s,1.3,1.5)
def ball(s,x,y,R,f,much=.42):
    """A round grain; f is how light it is as a whole."""
    n=math.ceil(R*K)
    for a in range(-n,n+1):
        for b in range(-n,n+1):
            if (m:=(a*a+b*b)/(R*K)**2)<1: s[int(x*K)+a,int(y*K)+b]=f+much*light(a/R/K,-b/R/K,math.sqrt(1-m))
def spring(s,n,w,x0,y0,step,r=1.05):
    pts=[(k/70*TAU,k/70) for k in range(n*70)]
    for front in (False,True):
        for a,t in pts:
            if (math.sin(a)>0)!=front: continue
            at=lambda a,t:(x0+t*step+math.cos(a)*w*.71+math.sin(a)*1.7,y0-t*step*.95+math.cos(a)*w*.71-math.sin(a)*1.7); x,y=at(a,t); u,v=at(a+.05,t+.05/TAU); m=math.hypot(u-x,v-y); X,Y=(u-x)/m,(v-y)/m
            for i in range(-6,7):
                for j in range(-6,7):
                    if i*i+j*j<(r*K)**2: q=(-i*Y+j*X)/r/K; s[int(x*K)+i,int(y*K)+j]=light(-Y*q,-X*q,math.sqrt(1-q*q))-(0 if front else .5)
def rotor(s,R=14.4):
    disc(s,15.6,15.6,R,lambda m,a,w:None if m<3 or (q:=(a*5+m*.028)%1)>.68 else .5-q*1.3); relief(s,.45); thick(s,.9,1.1); disc(s,15.6,15.6,4.6,lambda m,a,w:light(-.7*w*(m/4.6)**2,.7*w*(m/4.6)**2,1)+.2 if m>1.8 else -.75)
thread=dict(f=lambda q,l:.55*math.sin(l*TAU/1.9+q*1.1)-.1); worn=lambda w:lambda l:w+.45*math.sin(l*TAU/1.9)
def sheet(s,p,b,x,y,inside,A=(.84,-.48),B=(.6,.62),up=.8):
    """A thin sheet, b wide, bent along a path of points (along, up), drawn from its far strips to its near ones, with a tone for each slope and a light rim. From the point inside on, its upper side is the dark inside of a roll."""
    at=lambda q,c:(x+q[0]*A[0]+c*B[0],y+q[0]*A[1]+c*B[1]-q[1]*up); U,V=-B[0],(A[0]*B[1]-A[1]*B[0])/up; b/=2; l=[]
    for k,(q,r) in enumerate(zip(p,p[1:])):
        X,Y=q[1]-r[1],r[0]-q[0]; f=1 if X*U+Y*V>0 else -1; d=f*(Y*.98-X*.2)/math.dist(q,r)   # f: which face we see; d: how much it faces the lamp
        l.append(((q[0]+r[0])*U+(q[1]+r[1])*V,k,f,q,r,-.9 if f>0 and k>=inside else next(v for low,v in ((.985,.85),(.9,.4),(.76,.1),(.5,-.2),(.1,-.46),(-9,-.75)) if d>=low)))
    face=[i[2] for i in l]
    for _,k,f,q,r,v in sorted(l):
        for n,e in ((k-1,q),(k+1,r)):
            if 0<=n<len(l) and face[n]!=f: line(s,[at(e,-b),at(e,b)],-1.25,2.2)   # what goes on behind it lies in its shadow
        X,Y=(r[0]-q[0])*.06,(r[1]-q[1])*.06; q=q[0]-X,q[1]-Y; r=r[0]+X,r[1]+Y; poly(s,[at(q,-b),at(r,-b),at(r,b),at(q,b)],v); line(s,[at(q,b),at(r,b)],.95,.8)
    line(s,[at(p[0],-b),at(p[0],b)],.95,.8)
def foil(s):
    """A sheet that bulges and rolls up at its far end, as GregTech's does."""
    roll=lambda t:(4-2.5*t,TAU*1.45*t); sheet(s,[(-12+15.2*k/36,3.7*math.sin(math.pi*k/36)) for k in range(36)]+[(3.6+r*math.sin(a),4-r*math.cos(a)) for k in range(91) for r,a in (roll(k/90),)],17,17.4,17.4,42)
def screw(s): bar(s,6,26,19,13,worn(4.4),False,**thread); bar(s,17.5,14.5,20.5,11.5,lambda l:5+l*1.7,face=lambda m,a:-.75 if m<.68 and min(abs((a*4+.5)%1-.5),1)*m<.13 else .5 if m<.85 else .8,k=.62)
def bolt(s):
    bar(s,8.5,23.5,18,14,worn(4.8),False,**thread); A=(.62,.62,.48); B=(-.707,.707,0); C=(-.34,-.34,.877)
    solid(s,21,12,[(A,1.9),(tuple(-q for q in A),1.9)]+[(tuple(B[q]*math.cos(t)+C[q]*math.sin(t) for q in (0,1,2)),5) for t in (TAU*k/6 for k in range(6))],LEVEL,.6)
def blade(s): poly(s,[(8,28),(4,24),(18,5),(26,2),(29,6),(24,15)],lambda x,y:max(-.75,min(.8,.62-.1*((x-6)*.68+(y-24)*.73+2)))); relief(s,.7); poly(s,[(3,24),(8,29),(6,31),(1,26)],-.2); line(s,[(3,24),(8,29)],.5,.5)
def rock(s,x,y,R,seed,n=15,flat=.9,edge=.5,gem=0.0):
    r=random.Random(seed); d=[]
    for k in range(n): z=1-2*(k+.5)/n; a=k*2.4+r.uniform(-.5,.5); q=math.sqrt(1-z*z); d.append(((q*math.cos(a),q*math.sin(a)*flat,z+r.uniform(-.2,.2)),R*r.uniform(.8,1)*(flat+(1-flat)*abs(math.cos(a)))))
    solid(s,x,y,d,LEVEL,edge,gem=gem,size=R*1.5)
def rocks(s,l,seed,**k): [rock(s,x,y,R,seed*31+n,**k) for n,(x,y,R) in enumerate(l)]
ring=lambda n,turn=0.0:[TAU*(k+turn)/n for k in range(n)]
def cut(s,n,R,stretch=1.0,turn=.5,table=.46,twist=.5,x=16,y=16):
    """A cut gem from above: a table, and two rows of facets around it, the outer one turned by twist."""
    side=lambda a,z,d:((math.cos(a)*stretch,math.sin(a),z),d/math.hypot(math.cos(a)*stretch,math.sin(a),z)); deep=R*.42
    solid(s,x,y,[((0,0,1),deep)]+[side(a,.85,R*table+.85*deep) for a in ring(n,turn)]+[side(a,.42,R*.9) for a in ring(n,turn+twist)]+[side(a,0,R) for a in ring(n,turn)]+[side(a,-.9,R*.95) for a in ring(n,turn+twist/2)],LEVEL,.4,gem=1.0,shine=.3)
def step(s,a,b,x=16,y=16):
    """An emerald cut: long steps around a table."""
    A=((1,0,a),(-1,0,a),(0,1,b),(0,-1,b),(.71,.71,(a+b)*.6),(-.71,.71,(a+b)*.6),(.71,-.71,(a+b)*.6),(-.71,-.71,(a+b)*.6)); side=lambda X,Y,z,d:((X,Y,z),d/math.hypot(X,Y,z))
    solid(s,x,y,[((0,0,1),4)]+[side(X,Y,.9,d-3.6+.9*3.4) for X,Y,d in A]+[side(X,Y,.4,d-.6) for X,Y,d in A]+[side(X,Y,0,d) for X,Y,d in A]+[side(X,Y,-.8,d) for X,Y,d in A],LEVEL,.4,gem=1.0,shine=.3)
def brilliant(s,R,y,see=.2):
    """A cut gem from its side: the crown above, and below it facets that run together in the point."""
    side=lambda a,z,d:((math.cos(a),math.sin(a),z),d/math.hypot(1,z))
    solid(s,16,y,[((0,0,1),R*.42)]+[side(a,1.35,R+.05) for a in ring(8,.2)]+[side(a,.95,R*1.03) for a in ring(8,.7)]+[side(a,-.82,R) for a in ring(8,.2)]+[side(a,-.66,R*1.01) for a in ring(8,.7)],view(TAU*.7,see),.3,gem=1.0,dark=-.24,shine=.25)
def crystal(s,x,y,u,v,w):
    """A six-sided crystal that ends in a point."""
    x+=.5; y+=.5; u+=.5; v+=.5; L=math.hypot(u-x,v-y); X,Y=(u-x)/L,(y-v)/L; T=(-Y,X,0)
    turned=lambda a,up:(T[0]*math.cos(a)+X*up,T[1]*math.cos(a)+Y*up,math.sin(a)); far=L/2
    solid(s,(x+u)/2,(y+v)/2,[(turned(a,0),w) for a in ring(6,.2)]+[(turned(a,.62),(w*.12+far*.62)/math.hypot(1,.62)) for a in ring(6,.2)]+[((-X,-Y,0),far)],LEVEL,.4,gem=.7,shine=.35)
def star(s):
    for a in range(4):
        for k,f in ((1,-.25),(-1,.45)):
            b=TAU*a/4; poly(s,[(15.5,15.5),(15.5+14*math.cos(b),15.5+14*math.sin(b)),(15.5+4.8*math.cos(b+k*TAU/8),15.5+4.8*math.sin(b+k*TAU/8))],f+.25*(a in (2,3)))
    relief(s,.5)
GEMS=dict(dull=lambda s:cut(s,6,11.6,.92,twist=0,table=.5),fine=lambda s:cut(s,10,12,table=.6),diamond=lambda s:brilliant(s,13.6,12),ruby=lambda s:cut(s,6,11.8,.95,twist=0),emerald=lambda s:step(s,10,13.4),certus=lambda s:crystal(s,8,28,23,3,5.2),
    gem_vertical=lambda s:(crystal(s,9,28,7,12,3.6),crystal(s,23,28,25,10,3.8),crystal(s,16,29,16,2,5)),gem_horizontal=lambda s:cut(s,6,9.4,.72,twist=0),quartz=lambda s:(crystal(s,9,27,4,12,3.4),crystal(s,22,27,27,11,3.6),crystal(s,19,28,21,7,4),crystal(s,13,29,12,3,4.4)),
    lapis=lambda s:rocks(s,((11,11,7.4),(22,13,6.8),(23,23,4.8),(13,22,7.4)),5),lignite=lambda s:rocks(s,((12,12,8.8),(21.5,18,8),(10,22.5,6)),8,edge=.25),flint=lambda s:(poly(s,[(15,2),(24,9),(26,19),(18,29),(8,25),(6,13)],-.1),poly(s,[(15,2),(6,13),(8,25),(13,17)],.3),poly(s,[(15,2),(24,9),(17,15),(13,17)],.6),poly(s,[(17,15),(26,19),(18,29),(13,17)],-.5),relief(s,.5,.7)),netherstar=star)
def shards(s,l,seed): rocks(s,l,seed,n=14,edge=.3,gem=.8)
def spool(s): bar(s,15.5,23.5,15.5,8.5,20,False,lambda q,l:.5*math.sin(l*TAU/1.55)-.12,k=.24)
def crescent(s): disc(s,20.6,10.8,8.6,lambda m,a,w:None if m>1.2 and abs((a-.875+.5)%1-.5)*TAU*m<3.1 else .16)
SHAPES=dict(ingot=ingot,ingot_hot=ingot,ingot_double=ingots,ingot_side=ingot_side,ingot_side_hot=ingot_side,ingot_side_double=ingots,nugget=lambda s:brick(s,10.5,7.6,5.8),plate=lambda s:plates(s,17.6,2.2,0),plate_double=lambda s:plates(s,19.4,2.6,0,3.5),plate_dense=plate_dense,foil=foil,block=lambda s:side(s,lambda u,v:.2-.5*v,.75,-.55),block_top=lambda s:top(s,False),block_top_icon=lambda s:top(s,True),frame_gt=lambda s:frame(s,False),frame_gt_top_icon=lambda s:frame(s,True),
    rod=lambda s:rod(s,6.5,24.5,24,7,4.8),rod_long=lambda s:rod(s,2.5,28.5,28,3,4),bolt=bolt,screw=screw,ring=lambda s:disc(s,16,16,9.8,lambda m,a,w:light(math.cos(a*TAU)*(q:=(m-7)/2.8),-math.sin(a*TAU)*q,math.sqrt(max(0,1-q*q))),4.2),
    spring=lambda s:spring(s,5,6.4,7.6,24.4,3.7),spring_small=lambda s:spring(s,4,4.4,10.4,21.6,3.2,.9),gear=lambda s:gear(s,13.6,9.8,3.6,1.4,1.8),gear_small=lambda s:gear(s,9.6,6.7,2.4,1.1,1.4),rotor=rotor,round=lambda s:disc(s,16,16,7,lambda m,a,w:light(m/7*math.cos(a*TAU),-m/7*math.sin(a*TAU),math.sqrt(1-m*m/49))),turbine_blade=blade,
    lens=lambda s:(disc(s,16,16,13,lambda m,a,w:.16-.3*w*(m/13)**2+(.4 if .02<((m*math.cos(a*TAU)+m*math.sin(a*TAU)+9)%30/8)<.42 else 0)),relief(s,.8,1.2)),gem_chipped=lambda s:shards(s,((9.4,10.4,4.9),(22,9.6,4.4),(8.8,22.6,3.9),(20.4,21.4,5.6)),14),
    gem_flawed=lambda s:(cut(s,7,11.6),line(s,[(13,5),(16,13),(13,18),(19,26)],-.8,.5),line(s,[(16,13),(22,16)],-.7,.4)),gem_flawless=lambda s:brilliant(s,12,12.4),gem_exquisite=lambda s:brilliant(s,14.8,11.4,.28),wire_fine=spool,
    tool_head_buzz_saw=lambda s:saw(s,16,14.4,11.8,2.6),tool_head_chainsaw=lambda s:(bar(s,8,24,25,7,lambda l:11+1.3*(l%3<1.4),False,lambda q,l:-.5 if abs(q)>.7 else 0),bar(s,10,22,23,9,1.6,False,lambda q,l:-.9)),tool_head_drill=lambda s:(bar(s,6,26,12,20,7,False),bar(s,11,21,29.5,2.5,lambda l:max(.5,15-l*.56),False,lambda q,l:.75*math.sin((l+q*2.4)*TAU/4.6)-.1)),
    tool_head_screwdriver=lambda s:(bar(s,5,27,24,8,3.6,False),poly(s,[(22,7),(27,2),(30,5),(25,10)],.3)),tool_head_wirecutter=lambda s:(poly(s,[(12,18),(19,5),(23,1),(24,6),(18,20)],.35),poly(s,[(14,21),(27,14),(31,10),(26,9),(13,15)],-.05),relief(s,.5),disc(s,14.5,18.5,4.4,lambda m,a,w:-.7 if m<1.4 else .3+.4*w)),
    tool_head_wrench=lambda s:(bar(s,6,26,17,15,5.6,False),(h:={}),crescent(h),relief(h,.7),s.update(h)))
@functools.lru_cache(None)
def shape(name,look):
    s={}; (GEMS.get(look,GEMS['dull']) if name=='gem' else SHAPES[name])(s); return {q:f for q,f in s.items() if 0<=q[0]<ALL and 0<=q[1]<ALL}
def flat(s,look='metallic',tones=True,**k):
    """The layers of a shape with a clean tone for each side, no gradients or glare; without tones, for a shape that is drawn in clean tones already."""
    c=LOOK.get(look,(1.1,0))[0]**-.6; return layers({q:c*(next(v for low,v in TONES if f>=low) if tones else f) for q,f in s.items()},look,False,**k)
@functools.lru_cache(None)
def looks(name,look):
    """The layers of a shape. What is metal or stone is flat, but for the light on ingots, nuggets, plates, gears and rods. Gems, lenses and wire shine as they did."""
    s=shape(name,'ruby' if look=='opal' else look)
    if name in ('lens','wire_fine') or name.startswith('gem') and (name!='gem' or look in GEMS and look!='dull'): return layers(s,look)
    return flat(s,look,not name.startswith(('ingot','nugget','plate','gear','foil','rod','block','frame')),edge=(1.6,215) if name.startswith('frame') else (3,215))   # a heavy outline, as GregTech's have: from far it is what tells them apart
def magnet(o):
    """A horseshoe magnet in the corner under the item, for what is magnetic: the formula stands in the one above it."""
    i=canvas(); d=ImageDraw.Draw(i)
    for g,c,tip in ((4,(16,18,22),(16,18,22)),(0,(222,54,50),(232,236,242))): d.arc((10-g,104-g,52+g,146+g),180,360,fill=c,width=14+2*g); [(d.rectangle((x-g,124,x+13+g,152+g),fill=c),d.rectangle((x-g,142-g,x+13+g,152+g),fill=tip)) for x in (10,39)]
    d.arc((13,107,49,143),200,275,fill=(255,160,150),width=3); o.alpha_composite(small(i))
def reel(o,s):
    """The dark spool of a fine wire: its lower rim behind the wire, its upper one before it."""
    e={}; bar(e,15.5,27,15.5,24.5,27,k=.24,face=lambda m,a:.05); [e.pop(q) for q in s if q in e]; t={}; bar(t,15.5,8.5,15.5,6,27,k=.24,face=lambda m,a:-.8 if m<.3 else .1 if m<.9 else .5)
    for i in (e,t): o.alpha_composite(tint(layers(i),(98,104,118),(40,44,54)))
#  Dust and crushed ore, as pixel art on Minecraft's own grid of 16 x 16, drawn by hand: 5 is the lightest grain and 1 the darkest, o and x are the outline in the light and in the shadow
HEAPS=dict(dust="""
................
................
................
.......oo.......
......o54x......
.....o5443x.....
....o445342x....
...o54344332x...
..o4454342431x..
..o5345434322x..
..x3434423231x..
...x34233212x...
....xx3212xx....
......xxxx......
................
................""",dust_small="""
................
................
................
................
.........oo.....
........o54x....
.......o4543x...
....ooo454232x..
...o54x343212x..
..o4532x2321x...
..x3421xxxxx....
...xxxx.........
................
................
................
................""",dust_tiny="""
................
................
................
................
................
................
.......oo.......
......o54x......
.....o4543x.....
....o435432x....
....o343221x....
.....x2322x.....
......xxxx......
................
................
................""",crushed="""
................
.....oooo.......
....o5544x.ooo..
...o554444x444x.
..o544444234442x
..o334442123421x
..o333221112111x
..o23222114441x.
.o441111444442x.
o444244x334421x.
o3321442232211x.
.x21x321x2211x..
..xx.xxx.xxxx...
................
................
................""")
HEAPS={k:v.split() for k,v in HEAPS.items()}; HEAPS|=dict(dust_impure=HEAPS['dust'],dust_pure=HEAPS['dust'],crushed_purified=HEAPS['crushed'],crushed_refined=HEAPS['crushed'])
#  crushed ore breaks like its raw ore: lumps, but what is fine or sand into sharp pieces, and a gem, whose raw ore is a ball, into split halves
SHARP="""
................
.......o........
......o4x.o.....
.....o542x4x....
....o5442132xo..
...o5442213421x.
..o54422111221x.
..o23221114111x.
..o4121414421x..
.o442144224421x.
o4421442123221x.
o32113211x3211x.
.x21xx21xo321x..
..xx..xx..xxx...
................
................""".split()
STONES=dict(fine=SHARP,sand=SHARP,diamond="""
................
.....oooo.oo....
....o5544x44xo..
...o5544423442x.
..o554442134421x
..o544442134321x
..o444421112111x
.oox3422144441x.
o444x211444442x.
o444244x333211x.
o3321442222111x.
.x211321x2211x..
..xxxxxx.xxxx...
................
................
................""".split(),**{k:v.split() for k,v in dict(cubes="""
................
.......ooooo....
......o55554x...
.....o555542x...
....o4444322x...
....o4443321x...
..oooo43331oooo.
.o5554x333o5554x
o44442xooo44442x
o44431o554x4431x
o4433o4431x4331x
o4333o433x4333x.
.xxxx.xxx.xxxx..
................
................
................""",corners="""
................
.....oooo.......
...oo5555xo.....
..o55555555x....
..o44555522x....
..o44442222x....
..o334422oooo...
.oooo33oo5555xo.
o5555xo55555555x
o4422oooo555522x
o442o5555x42222x
o331o4422x42211x
.xxxxxxxx3311xx.
.........xxxx...
................
................""",flakes="""
................
................
.......ooooo....
.....oo55544x...
....o555544x....
...o55554xx.....
...o33332x......
....xxxxxooo....
....oo5554oooo..
..ooo555oo5544x.
.o554x3o5554xx..
o3332xxo3332x...
.xxxx...xxxx....
................
................
................""",fan="""
................
................
........o.......
.......o5x......
.....oo525xo....
....o5x52524x...
...o5252524ox...
...ooo5252o5xo..
.ooo55x424o524xo
o5552xoooo5x5241
o2225o5555x25241
o5551o111xx42424
o111xxxxx.o4242x
.xxx.......xxxx.
................
................""",bundle="""
................
..........o.....
......o.oo4x....
.....o4x541x....
....o542541x....
...o542541x.....
...o542541x.....
..oo42541x...o..
..o4x2541xooo5x.
.o541x4ooo555x..
o541xxo555222x..
o541x.o222555x..
541x...x5522x...
xxx....o22xx....
........xx......
................""",star="""
................
................
.......ooo......
....o.o552x.....
...o2xo552x.....
..o55255231x....
...x52552313x...
...o2523313o1x..
...oo53311o2x...
..o52xx3xo522x..
..o523xx.o223x..
.o53211xo52231x.
..x31xx..xx2xx..
...xx......x....
................
................""").items()})
#  the raw ore of those six; all others have GregTech's or Minecraft's
RAWS={k:v.split() for k,v in dict(cubes="""
................
.........ooooo..
........o55554x.
.......o555542x.
...oooooo44322x.
..o555554x3321x.
.o5555542x3311x.
o44444322x331x..
o44443321x3oooo.
o44433311xo5554x
o44333311o44442x
o4333331xo44431x
o333333x.o44331x
.xxxxxx..o4333x.
..........xxxx..
................""",corners="""
................
........oooo....
......oo5555xo..
...oooo5555555x.
.oo5555xo55522x.
o55555555x2222x.
o44555522x2211x.
o44442222x1111x.
o44442222oooox..
o3344221o5555x..
o3333111o4422x..
o3333111o4422x..
.xx3311xo3311x..
...xxxx..xxxx...
................
................""",flakes="""
................
................
....ooooooo.....
..oo5555444x....
.o5555544xxoooo.
.o3333322x55444x
..xxxxxxx55444x.
...oo5555544xx..
.oo5o3333322x...
o5555xxxxxxxoo..
o3333322x54444x.
.xxxxxxx5444xx..
...o33333322x...
....xxxxxxxx....
................
................""",fan="""
................
.......oo.......
..oo..o52x..o...
.o52xoo52xoo3x..
.o525525251131x.
.o552525251311x.
o.x5252525131x..
2xo2522525313xo.
225252552131313x
5525255321131311
x55253223311311x
.x252222333313x.
.o552223133311x.
..xxx332311xxx..
.....xx31xx.....
.......xx.......""",bundle="""
................
........o..o....
.......o4xo4x...
......o542542x..
....oo542542x4x.
..oo4x542542541x
.o542542542541x.
.o542542542541x.
o542542542541x..
o542542542541x..
542542542541x...
542542542541x...
42542542541x....
xx542542xxx.....
..xxxxxx........
................""",star="""
........oooo....
...oo.oo5522x...
..o22x52522x....
.o5225525225x.o.
.o55225252522x5x
..x252223522555x
.o2223232225552x
.o5553222322222x
o1111131123555x.
o1333111313222x.
o333113311152x..
.xxx1313131155x.
....x113133115x.
....o11313x11x..
...o1133xx.xx...
....xxxx........""").items()}
#  how the real one breaks: the ores under the set GregTech gives them
BREAKS={n:(look,shape) for shape,l in dict(cubes=dict(metallic='galena',rough='pyrite'),corners=dict(fine='salt rock_salt'),flakes=dict(fine='mica lepidolite talc',dull='graphite gypsum',metallic='molybdenite'),
    fan=dict(metallic='stibnite'),bundle=dict(dull='asbestos'),star=dict(dull='zeolite')).items() for look,k in l.items() for n in k.split()}
#  the rock at the bottom of what is not washed yet: broken as small as the ore on it, so in dust it is dust too
DIRT=dict(dust_impure="""
................
................
................
................
................
................
................
................
.....4....3.....
...4..5.4..3.2..
..o.434.5443.x..
...o44354322x...
....xx4332xx....
......xxxx......
................
................""",crushed="""
................
................
................
................
................
................
................
................
................
......oo........
.oo..o44o...oo..
o54oo4432oo.32o.
o33244332133221x
.xxx3322x2211xx.
....xxxx.xxxx...
................""")
#  the crust the real ore gets, by its colour: the ores under the set GregTech gives them. What does not rust (gold, platinum, gems, salts) has none, so a crust always says something
CRUST={n:(look,c) for c,l in (((79,186,152),dict(bright='copper',dull='chalcopyrite',emerald='chalcocite')),((64,176,116),dict(shiny='azurite')),((58,116,206),dict(dull='tetrahedrite')),   # malachite, azurite
    ((206,96,38),dict(metallic='iron vanadium_magnetite',rough='pyrite')),((150,54,42),dict(metallic='magnetite')),   # rust, hematite
    ((126,200,70),dict(metallic='nickel')),((236,92,150),dict(metallic='cobalt')),((196,36,72),dict(metallic='cobaltite')),((240,238,226),dict(dull='lead')),((238,226,180),dict(metallic='galena')),   # nickel bloom, cobalt bloom twice, cerussite, anglesite
    ((220,198,120),dict(dull='tin')),((66,84,136),dict(shiny='silver')),(((140,80,200),(62,98,196)),dict(rough='bornite')),((240,120,30),dict(metallic='uraninite',dull='pitchblende')),   # varlamoffite, tarnish, peacock ore, gummite
    ((186,74,48),dict(dull='aluminium')),((240,214,50),dict(shiny='molybdenum',metallic='molybdenite')),((214,122,44),dict(shiny='thorium')),   # bauxite, ferrimolybdite, thorite
    ((248,176,40),dict(emerald='realgar')),((190,72,34),dict(ruby='olivine')),((234,206,62),dict(dull='wolframite')),((228,212,150),dict(metallic='stibnite')),((148,200,156),dict(rough='arsenopyrite')),((28,170,86),dict(metallic='chromite')),((232,234,232),dict(dull='sphalerite'))) for look,k in l.items() for n in k.split()}   # pararealgar, iddingsite, tungstite, antimony ochre, scorodite, uvarovite, hydrozincite
#  where it sits on raw ore, by GregTech's picture (copper: by Minecraft's, what is not green there yet), and how light it is there: all over, but for one or two broken faces
RAW=dict(dull="""
................
....ooooo.......
..oo44..3o......
.o344....3o.....
.o45.....2x.....
.o55.....2x.....
.o344...22xxo...
..x3422223444o..
..x332223....4o.
..x22222.....3o.
.x444424.....2o.
.x443324....22x.
..x332x3...222x.
...xxx.xx3222x..
.........xxxx...
................""",metallic="""
................
..ooooo.........
.o34443ooo......
.o45......ooo...
o45........43o..
o434........43o.
x4224......323o.
x32232...oo222o.
x3223222ooooo2x.
x2222oooo...22x.
x2222ooo.....22x
.x2222xx....2oox
..xxxx..x...2oox
.........x22oox.
..........xxxx..
................""",shiny="""
................
................
......1111111...
....1134..5331..
...134.....4331.
..155.......44x.
.155.......433x.
.1555......432x.
.1555....33322x.
.x354544333...4x
.x3354432....43x
..x433322....32x
..x34322x3...22x
...x332x.x3222x.
....xxx...xxxx..
................""",fine="""
................
......11111.....
.....15...4x....
....15.....4x...
...15.....43x...
...o4....432x...
...o4322132ooo..
...o32ooo3o..2x.
..112o...o11..x.
.155o....2x112o.
.o52o....32x1o..
.o33o....33xo...
..o3o122432x....
...xxo1224x.....
......oxxx......
................""",copper="""
................
................
..........oooo..
.........2....o.
........2.....x.
.......22....ox.
o.2....22oo23x..
o...2.22oo222x..
o....232oo2oxxx.
x....32oo25....x
.x....o2o.....x.
..x2o2oox....x..
....xoxxx..2o...
.....x...x3oo...
................
................""")
#  the same for the round raw ore of gems and for our own shapes: what is not covered, in boxes from corner to corner
BARE=dict(diamond=((6,2,9,3),(4,4,8,5),(3,6,6,7),(11,8,14,9),(10,10,13,11)),cubes=((2,5,8,6),(10,9,13,12)),flakes=((3,3,8,4),(8,5,13,7),(9,10,12,11)),fan=((4,3,6,8),(7,1,9,10),(11,4,12,6)))
#  what else is in the real ore, which has no crust then: gold in white quartz, gold specks (pyrite) in lapis, grey bands in red iron ore
VEINS={n:v for n,*v in (('gold','shiny','vein',(226,224,218)),('sodalite','lapis','vein',(222,226,238)),('cinnabar','emerald','vein',(232,224,216)),('asbestos','dull','vein',(70,128,82)),
    ('lapis','lapis','specks',(252,204,66)),('zincite','dull','grains',(40,32,38)),('bauxite','dull','grains',(206,62,36)),('malachite','lapis','bands',(152,244,196)),('hematite','dull','bands',(150,158,170)))}
PATTERN=dict(vein="""
.............33.
............333.
...........233..
..........223...
.........122....
........112..3..
.......112...33.
......112.....33
..33.112......22
...3312......22.
....22......22..
...222.....23...
..22.3....33....
.33...3...3.....
33.....3........
................""",specks="""
................
.......33.......
....2....3......
...1............
...........22...
.3....1.....2...
.33.............
.........1......
....2...11...3..
...22........33.
.........2......
.2..3...........
......3....2....
..3........33...
................
................""",grains="""
................
......33........
.....33....3....
...........33...
...11...2.......
...1....22...3..
.3..........33..
.33...1.........
......11...22...
..2.........2...
.22.....1.......
.....3..11...3..
....33......33..
..........3.....
.........33.....
................""",bands="""
................
.....33333......
...333...333....
..33.......33...
.....11122......
...111..2222....
..11.......22...
.......33.......
....2221122.....
..222.....112...
.22.........12..
.....33333......
...333...333....
..33.......33...
................
................""")
#  on crushed ore and dust: 1 is still there once it is washed, 2 only before
SPOTS=dict(lump="""
................
.....2222.......
....222....222..
...1112.....222.
..1111.......222
..11112......222
..111122...22222
..22222.....222.
.222........222.
222.............
22..............
................
................
................
................
................""",sharp="""
................
.......2........
......2...2.....
.....11...22....
....11.....222..
...111......222.
..1111.....2222.
..11112....2222.
..222......222..
.222........222.
22..............
................
................
................
................
................""",dust="""
................
................
................
.......2........
......22........
.....222........
....11.11.......
...11111.2......
..222.22..2.....
..2.22.2........
................
................
................
................
................
................""")
#  for each of those: the grey of the first layer, the grey and strength of the second, and how white
GRAINS=dict(dull={'5':(240,0,0,.12),'4':(215,0,0,0),'3':(188,195,.35,0),'2':(142,160,.55,0),'1':(110,128,.65,0),'o':(90,106,.6,0),'x':(62,66,.75,0)},metallic={'5':(255,0,0,.45),'4':(232,0,0,0),'3':(196,205,.35,0),'2':(146,165,.55,0),'1':(106,124,.65,0),'o':(92,112,.6,0),'x':(58,62,.75,0)},
    shiny={'5':(255,0,0,.8),'4':(255,0,0,.08),'3':(248,255,.3,0),'2':(215,205,.7,0),'1':(180,170,.8,0),'o':(150,140,.8,0),'x':(110,100,.85,0)})
CRUSTY={'5':.25,'4':.08,'3':-.12,'2':-.3,'1':-.45,'o':-.5,'x':-.65}   # how light a crust is on each
SOIL={'5':(222,194,152),'4':(206,174,132),'3':(172,138,100),'2':(134,102,72),'1':(104,76,52),'o':(112,80,54),'x':(74,50,34)}
DROP=('..o..','.oao.','.oabo','oabbo','obbbo','.ooo.'); WATER=dict(o=(18,52,120,255),a=(214,242,255,255),b=(66,156,246,255))
def stain(i,x,y,c,k):
    """A pixel of crust or vein, k how light. Two colours take turns in bands, as on peacock ore."""
    i.putpixel((x,y),lit(c[(x+y)//3%2] if isinstance(c[0],tuple) else c,k)+(255,))
def powder(name,look,ore=None):
    """The layers of a dust, a crushed ore or a raw one with a shape of our own: with rock at the bottom it is not washed yet, with a drop of water it is, and with neither it is finished. What an ore has as crust or vein is on some of its grains, fewer once washed."""
    a,b,c=(Image.new('RGBA',(16,16)) for _ in range(3)); kind=dict(rough='dull',sand='dull',bright='shiny',quartz='shiny').get(look,look if look in GRAINS else 'metallic'); pure=name in ('dust_impure','dust_pure'); raw=name=='raw_ore'; stones=raw or name.startswith('crushed')
    if stones and look=='fine': kind='dull'
    shape=BREAKS[ore][1] if ore in BREAKS else look; washed=name in ('crushed_purified','dust_pure')
    for y,l in enumerate(RAWS[shape] if raw else STONES.get(shape,HEAPS[name]) if stones else HEAPS[name]):
        for x,k in enumerate(l):
            if k=='.': continue
            v,w,q,g=GRAINS[kind][k]; g=min(g,GRAINS['dull'][k][3]) if stones else g; a.putpixel((x,y),(v,v,v,255)); b.putpixel((x,y),(w,w,w,round(q*255))); c.putpixel((x,y),(255,255,255,round(255*(max(g,GRAINS['metallic'][k][3]) if pure else g))))   # all sets share the third layer of these two
            if name!='crushed_refined': mark(c,x,y,name,shape,ore,CRUSTY[k])
    for y,l in enumerate(DIRT.get(name,'').split()): [c.putpixel((x,y),SOIL[k]+(255,)) for x,k in enumerate(l) if k!='.']
    if washed: [c.putpixel((11+x,y),WATER[k]) for y,l in enumerate(DROP) for x,k in enumerate(l) if k!='.']
    a,b,c=(i.resize((N,N),Image.NEAREST) for i in (a,b,c))
    if look=='radioactive': m=a.getchannel('A'); g=Image.new('RGBA',(N,N),WHITE+(255,)); g.putalpha(m.filter(ImageFilter.GaussianBlur(3.5)).point(lambda v:min(235,round(v*2.1)) if v>6 else 0)); g.paste(b,mask=m); b=g
    if look=='magnetic': magnet(c)
    return a,b,c
def mark(i,x,y,name,shape,ore,k):
    """The crust or vein of this ore, if it has some at x, y at this step."""
    left='123' if name=='raw_ore' else '1' if name in ('crushed_purified','dust_pure') else '12'
    if ore in VEINS and PATTERN[VEINS[ore][1]].split()[y][x] in left: stain(i,x,y,VEINS[ore][2],min(k,.04))   # no light edge: quartz that shines looked like a glint
    if ore not in CRUST: return
    if name=='raw_ore': there=not any(x0<=x<=x1 and y0<=y<=y1 for x0,y0,x1,y1 in BARE[shape])
    else: there=SPOTS['dust' if name.startswith('dust') else 'sharp' if shape=='fine' else 'lump'].split()[y][x] in left
    if there: stain(i,x,y,CRUST[ore][1],k)
def material(look,name):
    """One picture of a set, by its name in GregTech: a shape, or its _secondary or _overlay."""
    name,_,part=name.partition('_secondary'); part='secondary' if _ else ''; upper=name.endswith('_overlay'); name=name.removesuffix('_overlay')
    if name=='magnetic': o=Image.new('RGBA',(N,N)); magnet(o); return o
    if name in HEAPS: return powder(name,look)[2 if upper else 1 if part else 0]
    s=shape(name,'ruby' if look=='opal' else look); a,b,c=(i.copy() for i in looks(name,look))
    if name=='lens': a.putalpha(a.getchannel('A').point(lambda v:v*200//255))
    if look=='radioactive' and name.startswith('block'): e=canvas(); p=e.load(); [p.__setitem__((i,j),(255,255,255,round(235*(1-d/4)**1.5))) for i,x in PTS for j,y in PTS if (d:=min(x,y,32-x,32-y))<4]; b.alpha_composite(small(e))   # a block has nothing around it, so its joint glows
    if not upper: return b if part else a
    if look=='opal': c.alpha_composite(over(s,lambda x,y,f:tuple(round(v*255) for v in colorsys.hsv_to_rgb((x*.7+y+4*math.sin(x*.4))/30%1,.75,1))+(150 if f>0 else 110,)))   # goes round the rainbow
    if name=='wire_fine': reel(c,s)
    if name.endswith('_hot'): c.alpha_composite(hot(s,*BARS[name[:-4]]))
    if look=='magnetic': magnet(c)
    return c
SETS={*LOOK,*GEMS,'opal'}
def has(n): return n.replace('_secondary','').removesuffix('_overlay') in ('gem','magnetic',*SHAPES,*HEAPS)
#  Minecraft's and AE2's own of these, which stand beside GregTech's in every chest: a shape, its look and the two colours GregTech gives the material
OWN={'minecraft':dict(iron_ingot=('ingot','metallic',(232,234,238),(120,126,142)),gold_ingot=('ingot','shiny',(253,228,82),(224,96,34)),copper_ingot=('ingot','shiny',(236,128,88),(206,84,48)),netherite_ingot=('ingot','dull',(94,84,88),(46,38,46)),brick=('ingot','rough',(196,98,76),(120,44,34)),nether_brick=('ingot','rough',(98,48,56),(40,14,22)),
        iron_nugget=('nugget','metallic',(232,234,238),(120,126,142)),gold_nugget=('nugget','shiny',(253,228,82),(224,96,34)),
        redstone=('dust','shiny',(232,22,14),(92,0,4)),glowstone_dust=('dust','shiny',(255,204,96),(206,117,51)),gunpowder=('dust','dull',(126,126,130),(56,56,62)),sugar=('dust','fine',(246,248,252),(170,178,196)),blaze_powder=('dust','shiny',(255,190,40),(226,90,10)),bone_meal=('dust','fine',(240,238,222),(168,160,136)),
        diamond=('gem','diamond',(150,244,236),(30,150,170)),emerald=('gem','emerald',(40,226,106),(0,96,40)),quartz=('gem','quartz',(244,236,228),(196,160,150)),amethyst_shard=('gem','certus',(192,140,244),(104,60,170)),lapis_lazuli=('gem','lapis',(62,104,226),(20,44,140)),coal=('gem','lignite',(76,80,90),(18,18,24)),charcoal=('gem','lignite',(104,92,76),(34,28,20)),flint=('gem','flint',(88,90,96),(30,30,36)),
        blaze_rod=('rod_long','shiny',(255,196,44),(224,92,8))),
    'ae2':dict(certus_quartz_crystal=('gem','certus',(190,224,252),(92,140,204)),certus_quartz_dust=('dust','quartz',(190,222,250),(98,142,200)),fluix_crystal=('gem','certus',(150,104,206),(62,36,110)),fluix_dust=('dust','quartz',(146,102,200),(60,36,108)))}
#  Minecraft's own blocks of these metals: a look and two colours; copper gets greener with age
BLOCKS=dict(iron_block=OWN['minecraft']['iron_ingot'][1:],gold_block=OWN['minecraft']['gold_ingot'][1:],netherite_block=OWN['minecraft']['netherite_ingot'][1:],
    copper_block=OWN['minecraft']['copper_ingot'][1:],exposed_copper=('shiny',(184,142,120),(124,92,80)),weathered_copper=('metallic',(112,166,120),(58,106,88)),oxidized_copper=('dull',(88,176,146),(34,102,94)))
def shimmer(frames,name):
    """A shape in the moving colours of a picture that is no grey to tint, as Monifactory's rarest ingots have: each of its frames, 16 x 16, without its own light and dark edges."""
    a,b,c=looks(name,'metallic'); o=[]
    for f in frames:
        f=f.convert('RGBA'); f.putalpha(Image.eval(f.getchannel('A'),lambda v:255 if v>200 else 0)); x=Image.new('L',(18,18)); x.paste(f.getchannel('A'),(1,1)); f.putalpha(x.filter(ImageFilter.MinFilter(3)).crop((1,1,17,17)))
        near=Image.new('RGB',(16,16),f.convert('RGBa').resize((1,1),Image.BOX).convert('RGBA').getpixel((0,0))[:3])
        for r in (16,4,2,.75): i=f.convert('RGBa').filter(ImageFilter.GaussianBlur(r)); near.paste(i.convert('RGBA').convert('RGB'),mask=i.getchannel('a').point(lambda v:255 if v>40 else 0))   # its colours go on past its edge
        q=near.resize((N,N),Image.BICUBIC).point(lambda v:min(255,round(v*1.2+8))); q=ImageEnhance.Color(q).enhance(1.35); bright=q.convert('L').resize((1,1),Image.BOX).getpixel((0,0))/255; k=ImageChops.multiply(q,a.convert('RGB')).convert('RGBA'); k.putalpha(a.getchannel('A'))
        for g,h in ((q.point(lambda v:v//5),b.getchannel('A')),(q.point(lambda v:(v+510)//3),c.getchannel('A').point(lambda v:round(v*min(1,.3+bright))))): g=g.convert('RGBA'); g.putalpha(h); k.alpha_composite(g)
        o.append(k)
    return o
def own(): return {f'assets/{m}/textures/item/{n}.png':tint([material(look,k) for k in (shape,shape+'_secondary',shape+'_overlay')],c1,c2) for m,l in OWN.items() for n,(shape,look,c1,c2) in l.items()}
def charged():
    """AE2's charged certus: a cluster of crystals, as AE2 has it, that glows, and now and then lightning runs up it."""
    s={}; [crystal(s,*q) for q in ((9.4,26.4,5.6,12.4,3.1),(22.2,27.4,26.4,16.6,2.9),(15.8,28.6,16.6,2.6,4.7))]; base=tint(layers(s,'glass',False),(180,222,255),(56,122,214)); m=mask(s); o=canvas(); o.paste((110,214,255,255),(0,0),m.filter(ImageFilter.GaussianBlur(9)).point(lambda v:min(190,round(v*1.5)))); calm=small(o); calm.alpha_composite(base); r=random.Random(4); l=[]
    def bolt(o,p): e=canvas(); d=ImageDraw.Draw(e); [d.line([(x*K,y*K) for x,y in p],fill=c,width=w,joint='curve') for c,w in (((60,150,255,150),11),((150,230,255,255),6),((255,255,255,255),3))]; o.alpha_composite(small(e))
    for k in range(11):
        i=calm.copy()
        if k: q=(k-1)/9; x,y=13+4*q,27-22*q; [bolt(i,[(x+d*(u-2)*2.6+r.uniform(-1,1),y+(u-2)*1.7*d+r.uniform(-1.6,1.6)) for u in range(5)]) for d in (1,-1)[:1+k%2]]
        l.append(i)
    return l
LAYERS=('','_secondary','_overlay')
swell=lambda i:film([Image.merge('RGBA',[*i.split()[:3],i.getchannel('A').point(lambda v:round(v*(.72+.28*math.cos(TAU*k/6))))]) for k in range(6)])   # the glow of what is radioactive
def items(p):
    """In every set GregTech has; the sets of Monifactory itself have their own pictures."""
    I='gtceu:item/material_sets/'
    for n in p.names:
        m=re.fullmatch(r'assets/gtceu/textures/item/material_sets/(\w+)/(\w+)\.png',n)
        if not m or m[1] not in SETS or not has(m[2]): continue
        i=material(m[1],lies(m[1],m[2])); p.put(n,*(swell(i),moves(5,True)) if m[1]=='radioactive' and '_secondary' in m[2] else (i,))
    # GregTech gives these no third layer, for the lightest grains and the drop of water, and one crushed ore for all sets, which is dull on gold and no lump in STONES
    dusts=[(s,n) for s in ('dull','metallic','fine','rough','quartz') for n in ('dust','dust_small','dust_tiny')]
    ores=[(s,n) for s in ('shiny','fine','sand','diamond') for n in ('crushed','crushed_purified','crushed_refined')]
    for s,n in (*dusts,('dull','crushed_purified'),*ores):
        f=f'{I}{s}/{n}'; p.model(f,{'parent':'item/generated','textures':{f'layer{k}':f+l for k,l in enumerate(LAYERS)}})
        for l in LAYERS:
            if not p.has(f+l): p.put(f+l,material(s,n+l))
    for n,i in own().items(): p.put(n,*(film(i),moves(2,True)) if isinstance(i,list) else (i,))
    p.put('ae2:item/certus_quartz_crystal_charged',film(charged()),
        {'animation':{'interpolate':True,'frames':[{'index':k,'time':3 if k else 50} for k in range(11)]}})
    # Monifactory's own sets: two are greys to tint like GregTech's, the others move in colours of their own
    for s,look in (('magic','metallic'),('crystal','shiny')):
        for n in os.listdir(os.path.join(p.kubejs,'gtceu/textures/item/material_sets',s)):
            if n.endswith('.png') and has(n[:-4]): p.put(f'{I}{s}/{n}',material(look,n[:-4]))
    for s in ('infinity','meta_null','monium','necrosiderite','omnium'):
        for n in ('ingot','ingot_hot','nugget'):
            if b:=p.monifactory(f:=f'{I}{s}/{n}'):
                i=Image.open(io.BytesIO(b)).convert('RGBA'); l=[i.crop((0,y,16,y+16)) for y in range(0,i.height,16)]
                p.put(f,film(shimmer(l,lies(s,n))),json.loads(p.monifactory(f,end='.png.mcmeta')))
    p.model(I+'opal/gem',{'parent':I+'ruby/gem','textures':{'layer2':I+'opal/gem_overlay'}})
def ores(p):
    """What rusts, has a vein or breaks in its own way has models of its own: those of its set with the crust or vein in the layer on top, or all three layers when the shape is ours."""
    I='gtceu:item/material_sets/'; there=p.have|p.zip.NameToInfo.keys(); under=dict(bright='shiny',shiny='metallic',metallic='dull',rough='fine',fine='dull',lapis='quartz',quartz='rough',ruby='emerald',emerald='diamond',diamond='shiny')
    def first(look,name):
        """The set GregTech takes the model from: the ore's own, or the next one under it that has one."""
        while at(f'{I}{look}/{name}','models','.json') not in there: look=under[look]
        return look
    for n,own in {n:v[0] for t in (CRUST,VEINS,BREAKS) for n,v in t.items()}.items():
        for name,item in (('raw_ore','raw_%'),('crushed','crushed_%_ore'),('crushed_purified','purified_%_ore'),('crushed_refined','refined_%_ore'),('dust_impure','impure_%_dust'),('dust_pure','pure_%_dust')):
            ours=n in BREAKS and not name.startswith('dust')
            if name=='crushed_refined' and not ours or name.startswith('dust') and n not in CRUST and n not in VEINS: continue
            look=own if ours else first(own,name); f=f'gtceu:item/crust/{n}_{name}'; vanilla=name=='raw_ore' and n in ('iron','copper','gold'); item='gtceu:item/'+item.replace('%',n)
            if name!='raw_ore' or ours: *l,i=powder(name,look,n)
            elif 'copper'==n or n in CRUST and look in RAW: i=Image.new('RGBA',(16,16)); [stain(i,x,y,CRUST[n][1],CRUSTY[k]) for y,l in enumerate(RAW['copper' if n=='copper' else look].split()) for x,k in enumerate(l) if k!='.']
            else: i=Image.new('RGBA',(16,16)); g=p.picture(p.gregtech,f'{I}{look}/raw_ore').convert('RGBA'); [mark(i,x,y,name,look,n,(q[0]-200)/220) for x in range(16) for y in range(16) if (q:=g.getpixel((x,y)))[3]]   # Minecraft's raw gold has the outline of the shiny one
            p.put(f,i); top=3 if look=='shiny' and name in ('raw_ore','dust_pure') else 2   # these have their light grains in a layer of their own
            if ours:
                base=f'gtceu:item/ore/{BREAKS[n][1]}_{look}_{name}'
                for q,e in zip(l,LAYERS): p.drawn(base+e) or p.put(base+e,q)
                p.model(item,layered(base,base+'_secondary',f))
            elif vanilla: p.model(f'minecraft:item/raw_{n}',layered(f'minecraft:item/raw_{n}',f))
            else: p.model(item,{'parent':f'{I}{look}/{name}','textures':{f'layer{top}':f}})
def blocks(p):
    """Blocks and frames of metal, with a top of their own, which has the glare only in a slot: in the world shaders make it. Gems and stones keep GregTech's."""
    faces={d:{'texture':{'up':'#top','down':'#bottom'}.get(d,'#side'),'cullface':d,'tintindex':0} for d in ('down','up','north','south','west','east')}
    plain='minecraft:block/cube_bottom_top'; sides=lambda f,top,l='':{'top':f+top+l,'bottom':f+l,'side':f+l}
    def apart(f,top,model): p.model(f,{'parent':'block/block','loader':'forge:separate_transforms','textures':{'particle':f},'base':model(top),'perspectives':{'gui':model('_top_icon')}})
    p.model('gtceu:block/cube/tinted/bottom_top_0',{'parent':'block/cube_bottom_top','elements':[{'from':[0,0,0],'to':[16,16,16],'faces':faces}]})
    for s,look in (('dull','metallic'),('shiny','shiny'),('radioactive','radioactive'),('magic','metallic'),('crystal','shiny'),('wood','wood')):
        for n in ('block','frame_gt'):
            if s=='wood' and n=='block': continue
            f=f'gtceu:block/material_sets/{s}/{n}'
            for top in ('',) if s=='wood' else ('','_top_icon') if n=='frame_gt' else ('','_top','_top_icon'):
                for l in LAYERS:
                    i=material('metallic' if (s,n)==('radioactive','frame_gt') else look,n+top+l)
                    p.put(f+top+l,*(swell(i),moves(5,True)) if (s,n,l)==('radioactive','block','_secondary') else (i,))
            below=('base','gtceu:block/cube/tinted/bottom_top_0','solid' if n=='block' else 'cutout',''), \
                ('secondary','gtceu:block/cube/tinted/bottom_top','translucent','_secondary'),('overlay',plain,'translucent','_overlay')
            model=lambda top:{'parent':'block/block','loader':'forge:composite','textures':{'particle':f},'item_render_order':['base','secondary','overlay'],
                'children':{k:{'parent':q,'render_type':r,'textures':sides(f,top,l)} for k,q,r,l in below}}
            if s=='wood': p.model(f,model(''))
            else: apart(f,'_top' if n=='block' else '',model)
    for n,(look,c1,c2) in BLOCKS.items():
        f='minecraft:block/'+n; apart(f,'_top',lambda top:{'parent':plain,'textures':{'particle':f,**sides(f,top)}})
        for t in ('','_top','_top_icon'): p.put(f+t,tint([material(look,'block'+t+l) for l in LAYERS],c1,c2))
def place(p): items(p); ores(p); blocks(p)
