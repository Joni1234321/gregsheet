"""Pictures that Gregsheet lays over assembled multiblocks (CompatGregtechScenes): python pack.py puts them in the pack."""
import math,random
from PIL import Image
from basics import *
clamp=lambda v,a=0.,b=1.:max(a,min(b,v)); near=lambda v,at,wide:clamp(1-abs(v-at)/wide)
def noise(size,seed,step):
    """Soft noise from 0 to 1."""
    q=random.Random(seed); g=[[q.random() for _ in range(size//step+2)] for _ in range(size//step+2)]; soft=lambda t:t*t*(3-2*t)
    def at(x,y): i,j,u,v=x//step,y//step,soft(x%step/step),soft(y%step/step); return (g[j][i]*(1-u)+g[j][i+1]*u)*(1-v)+(g[j+1][i]*(1-u)+g[j+1][i+1]*u)*v
    return [[at(x,y) for x in range(size)] for y in range(size)]
def frost():
    """Frost that grows over a side of the vacuum freezer (three by three blocks, 192 x 192) while it runs: 32 moments, eight beside each other. It comes in from the edges with ferns of ice and stays thin in the middle.
    Gregsheet draws it over the machine (CompatGregtechScenes.Freezer). The user picked it over snow with icicles and glowing seams."""
    r=random.Random(12); o=Image.new('RGBA',(1536,768)); ice=(214,240,255); ferns=[]
    big,small=noise(192,4,22),noise(192,9,7)
    for n in range(28):
        p,size=r.uniform(6,186),r.randint(22,58); x,y,a=((p,0,math.pi/2),(p,191,-math.pi/2),(0,p,0),(191,p,math.pi))[r.choice((0,1,1,2,3))]; a+=r.uniform(-.7,.7); f=[]
        for m in range(size):
            x+=math.cos(a); y+=math.sin(a); a+=r.uniform(-.06,.06); f.append((round(x),round(y),.85*(1-.5*m/size)))
            if m%5==3: f+=[(round(x+math.cos(a+s)*j),round(y+math.sin(a+s)*j),.62*(1-m/size)+.12) for s in (-.95,.95) for j in range(1,round((size-m)*.26)+2)]
        ferns.append(f)
    for k in range(32):
        g=(k+1)/32; i=Image.new('RGBA',(192,192),ice+(0,)); p=i.load()
        for y in range(192):
            for x in range(192):
                v=g*1.32-min(x,191-x,y*1.1,191-y)/96*1.02-.42*big[y][x]-.10*small[y][x]
                if v>0: p[x,y]=lit(ice,.75*small[y][x]+.25*big[y][x])+(round(255*min(.72,.08+v)),)
        for f in ferns:
            for x,y,s in f[:round(len(f)*min(1,g*1.15))]:
                if 0<=x<192 and 0<=y<192: c=p[x,y]; p[x,y]=mix(c[:3],(255,255,255),s)+(max(c[3],round(255*s)),)
        o.paste(i,(k%8*192,k//8*192))
    return o
def cells(size,wide,high,layers):
    """Pictures of one size beside each other, each a function of the place around its middle: x, y, r (how far out) and a (which way, 0 to 1). It gives a colour with alpha, or None."""
    o=Image.new('RGBA',(size*wide,size*high))
    for n,f in enumerate(layers):
        i=Image.new('RGBA',(size,size)); p=i.load(); c=(size-1)/2
        for y in range(size):
            for x in range(size):
                r=math.hypot(x-c,y-c)
                if r<98 and (q:=f(x,y,r,math.atan2(y-c,x-c)/TAU)): p[x,y]=tuple(round(clamp(v,0,255)) for v in q)
        o.paste(i,(n%wide*size,n//wide*size))
    return o
def mixer():
    """The round window of a Large Chemical Reactor, three by three blocks around its middle one: the first input, the second one in arms through it, what they make where the two meet, bubbles, and the steel around it.
    The first three are greys that Gregsheet colours and turns together. The window is cut at the edges of a block with a hatch, so each picture has room around it for the corners of turned blocks."""
    S=288; wide,fine,wave=noise(S,5,32),noise(S,7,24),noise(S,8,48); grey=lambda x,y:255*(.72+.20*fine[y][x]+.18*wave[y][x]); inside=lambda r:38<r<90
    arms=lambda x,y,r,a:clamp(.5+1.2*math.sin(TAU*(2*a+r*.011+.16*wide[y][x]))+.4*(wide[y][x]-.5)); q=random.Random(3)
    drops=[(144+d*math.cos(t),144+d*math.sin(t),s) for d,t,s in ((44+q.random()*39,TAU*q.random(),q.choice((1.2,1.2,1.8))) for _ in range(44))]
    bolts=[(143.5+90*math.cos(TAU*k/12),143.5+90*math.sin(TAU*k/12)) for k in range(12)]
    def liquid(alpha): return lambda x,y,r,a:(grey(x,y),)*3+(255*alpha(x,y,r,a),) if inside(r) else None
    def bubbles(x,y,r,a):
        near_=min(math.hypot(x-u,y-v)/s for u,v,s in drops); return (255,255,255,170*clamp(1.5-near_)) if inside(r) and near_<1.5 else None
    def rim(x,y,r,a):
        side=-((x-143.5)+(y-143.5))/(r+1)
        if 86<r<94 or 34<r<41:
            b=min(math.hypot(x-u,y-v) for u,v in bolts); k=(1+.30*side*(1 if r>60 else -1))*(.72 if min(abs(r-e) for e in (86,94,34,41))<1.2 else 1)
            return ((84,90,102,255) if 1.4<b else (226,231,239,255)) if b<2.6 else tuple(v*k for v in (146,154,166))+(255,)
        if not inside(r): return None
        dark=max(near(r,86,9)*.55,near(r,41,8)*.5); shine=near(math.hypot(x-112,y-92),10,16)*.22
        return (255,255,255,255*shine) if shine>dark else (12,16,24,255*dark)
    return cells(S,5,1,[liquid(lambda *_:1),liquid(arms),liquid(lambda *w:clamp(1.25-abs(arms(*w)-.5)*3)),bubbles,rim])
def rotor():
    """The rotor of a large turbine over three by three blocks: the ring it turns in, with the sockets of 24 lamps, its hub, and four times its blades, ever more worn, in greys that Gregsheet colours like the metal;
    below each what is not the metal's: a light edge while it is new, and rust."""
    S=192; q=random.Random(6); bite=[(q.random(),q.random(),q.random()) for _ in range(8)]; rough=noise(S,3,9); sockets=[(95.5+89.5*math.sin(TAU*(k+.5)/24),95.5-89.5*math.cos(TAU*(k+.5)/24)) for k in range(24)]
    def ring(x,y,r,a):
        side=-((x-95.5)+(y-95.5))/(r+1)
        if r>=94: return None
        if r<83: return (20,22,27) + (255,) if r<79 else (13,14,18,255)
        if min(math.hypot(x-u,y-v) for u,v in sockets)<3.7: return (15,17,21,255)
        return tuple(v*(1+.26*side)*(.7 if r>92.6 or r<84.2 else 1) for v in (112,119,132))+(255,)
    def hub(x,y,r,a):
        if r>=26: return None
        side=-((x-95.5)+(y-95.5))/(r+1); b=min(math.hypot(x-95.5-14.5*math.cos(TAU*k/4),y-95.5-14.5*math.sin(TAU*k/4)) for k in range(4))
        c=(84,88,98) if r<9 else (96,100,110) if b<2.4 else tuple(v*(1-.12*side) for v in (214,218,228)) if r<20 else tuple(v*(.95+.35*side) for v in (146,144,160)); return c+(255,)
    def blade(worn):
        """Where in its blade a point is, from its front edge (0) to its back (1), or None beside them."""
        def at(x,y,r,a):
            u=(a-r*.0011)*8%8; n=int(u); one,two,three=bite[n]; long=83-14*one*(two>.35)*worn; dent=clamp(near(r,44+30*two,5+4*three)+.7*near(r,34+20*three,4)); wide=.60-.26*dent*worn
            return (u-n)/.60 if 18<r<long and u-n<wide else None
        return at
    def metal(worn):
        def at(x,y,r,a): v=blade(worn)(x,y,r,a); return None if v is None else (255*clamp((.93+.52*(.34-v+.10*math.sin(r*.12)))*(1-worn*(.40-.2*rough[y][x])),0,1),)*3+(255,)
        return at
    def marks(worn):
        def at(x,y,r,a):
            v=blade(worn)(x,y,r,a)
            if v is None: return None
            return (255,255,255,180*(1-worn*1.6)) if v<.15 and worn<.6 else (120,66,40,255*clamp((rough[y][x]-.45)*3)*.62*worn)
        return at
    worn=(0,.4,.7,1); return cells(S,6,2,[ring,*map(metal,worn),hub,lambda *_:None,*map(marks,worn)])
def place(p):
    for f in (frost,mixer,rotor): p.put('gregsheet:scene/'+f.__name__,f())
