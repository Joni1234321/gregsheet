"""Things that get better with their tier and are no single machines: Micro Miners and their parts, electronic parts, Fluid Cells, crystals, data, gear, money, and what is on projectors, Super and Quantum Chests and Item Collectors.
Like tiers.py every drawing is a function; pack.py puts them where the game looks for them. Items are 32 x 32, windows 64 x 64."""
from PIL import Image,ImageDraw
import math,random
from insides import mix,lit,WHITE,STEEL,TAU
from tiers import edged,rbox,shine,charge_colour,GOLD,TIERS
new=lambda n=32:Image.new('RGBA',(n,n))
rainbow=lambda x:tuple(round(127+127*math.cos(TAU*(x+z))) for z in (0,-.333,-.667))
PIT=(74,78,90)
UNIVERSES=dict(basic=(120,210,255),advanced=(255,150,90),elite=(206,130,255),hyperbolic=(255,214,120))
def universe(name,k=0,on=True):
    """The window of a Microverse Projector, in 24 pictures: rocks, a planet with a ring, a galaxy, a black hole. One lamp more in its corners for each."""
    n=list(UNIVERSES).index(name); q=UNIVERSES[name]; i=new(64); d=ImageDraw.Draw(i); r=random.Random(n+4); p=i.load(); t=k/24; sky=(9,9,18)
    d.rounded_rectangle((8,8,55,55),5,fill=(26,28,35)); rbox(d,10,10,53,53,(104,110,124),.4); d.rectangle((14,14,49,49),fill=sky)
    for y in range(14,50):
        for x in range(14,50):
            u,v=x-31.5,y-31.5; m=math.hypot(u,v); a=math.atan2(v,u); c=mix(sky,q,max(0,.16-.006*m))
            if n==1:
                X,Y=u*.92+v*.38,v*.92-u*.38
                if m<9.5: s=math.asin(max(-1,min(1,X/9.5)))/TAU; c=lit(q,-(u+v)/19-.05+(.16 if int(Y+20)%5==0 else 0)+(.22 if abs(Y-2.5)<1.6 and abs((s+t)%1-.5)<.09 else 0))   # a storm shows how it turns
                e=math.hypot(X,Y*3.1)
                if 12.5<e<17 and not (m<9.5 and Y<0) and not 14.4<e<15.2: c=mix((250,226,180),q,(e-12.5)/6)
            elif n==2: e=math.hypot(u,v*1.35); s=(math.cos(2*(a-math.log(e+1)*2.1)-TAU*t)+1)/2; f=max(0,1-e/20); c=mix(c,mix(q,(255,240,255),f*f),min(1,f*1.5*s*s+max(0,1-e/5)))
            elif n==3:
                e=math.hypot(u,v*3.4); ring=max(0,1-abs(m-9.5)/2.6); disc=0 if m<8.4 and v<0 else max(0,1-abs(e-15)/6.5); f=max(ring,disc); w=.8+.2*math.cos(3*math.atan2(v*3.4,u)-TAU*t)
                c=(2,2,4) if m<8 and not disc else mix(c,mix((255,120,40),(255,246,214),f*w),f*w)
            p[x,y]=c+(255,)
    for s in range((26,22,18,14)[n]):
        x,y,f=r.randint(15,48),r.randint(15,48),r.random()*.6
        if n==0 or math.hypot(x-31.5,y-31.5)>16: p[x,y]=mix(mix((200,210,240),q,f),sky,.5*max(0,math.sin(TAU*(t+s*.37))))+(255,)
    if n==0:
        for s,(x,y,z) in enumerate(((24,27,5),(39,36,4),(37,21,2.6),(24,41,2.2))):
            x+=2*math.sin(TAU*(t+s*.3)); y+=1.5*math.cos(TAU*(t+s*.3))
            for Y in range(14,50):
                for X in range(14,50):
                    u,v=X-x,Y-y
                    if math.hypot(u,v)*(1+.13*math.sin(3*math.atan2(v,u)+s*2+TAU*t*(1 if s%2 else -1)))<z: p[X,Y]=lit((140,122,112),-(u+v)/(2.2*z)*.7-(.25 if (X*7+Y*5)%11==0 else 0))+(255,)
    for s,(x,y) in enumerate(((10,10),(53,53),(53,10),(10,53))):
        lamp=on and s<=n; d.ellipse((x-4,y-4,x+4,y+4),fill=(30,32,39)); d.ellipse((x-3,y-3,x+3,y+3),fill=q if lamp else PIT); lamp and d.rectangle((x-1,y-1,x,y),fill=WHITE)
    return i
def lit_part(i):
    """What glows of such a window: all but its frame."""
    o=new(64); o.paste(i.crop((14,14,50,50)),(14,14)); p,q=i.load(),o.load()
    for x,y in ((10,10),(53,53),(53,10),(10,53)):
        for u in range(-3,4):
            for v in range(-3,4):
                if u*u+v*v<11 and p[x+u,y+v][:3]!=PIT: q[x+u,y+v]=p[x+u,y+v]
    return o
# Micro Miners: tier, the colour of their plating, that of their lights, and what else they carry
MINERS={'1':(1,(158,164,176),(90,190,240),''),'2':(2,(206,162,226),(90,190,240),''),'2half':(2,(78,82,96),(255,90,80),'blades'),'3':(3,(112,98,146),(255,190,80),''),'3half':(4,(120,78,190),(120,240,255),'hammer'),'4':(4,(240,112,52),(255,226,110),''),'4half':(4,(248,222,120),(255,90,80),'blades'),
    '5':(5,(176,226,214),(255,160,60),''),'6':(6,(34,140,130),(120,250,230),''),'7':(7,(56,108,160),(150,226,255),''),'8':(8,(150,236,250),(255,120,200),''),'9':(9,(214,70,70),(255,226,120),''),'10':(10,(228,230,240),(200,110,255),''),'11':(11,(150,24,48),(70,230,250),''),'12':(12,(230,230,235),WHITE,'rainbow')}
WINGS=[(2,[(2,14),(8,21),(8,24),(4,23),(2,24)],[],[(2,25)]),   # up to this tier: wings, plates on them, where the engines are; all for one side, from the middle outwards
    (4,[(2,12),(11,19),(12,24),(9,23),(7,25),(2,23)],[[(4,15),(5,13),(7,13),(8,15),(8,25),(4,25)]],[(6,26)]),
    (7,[(2,15),(13,22),(13,26),(9,24),(2,25)],[[(9,20),(11,6),(12,5),(13,8),(13,22)],[(4,15),(5,13),(7,13),(8,15),(8,25),(4,25)]],[(6,26),(2,27)]),
    (9,[(2,10),(7,11),(12,3),(14,7),(13,17),(10,24),(6,26),(2,24)],[[(3,18),(5,16),(8,17),(8,25),(3,26)]],[(4,27),(7,26)]),
    (12,[(2,8),(6,10),(10,8),(12,1),(14,6),(14,18),(11,25),(6,24),(2,26)],[[(3,17),(5,15),(8,16),(9,24),(3,26)],[(10,12),(12,10),(13,16),(11,21)]],[(4,27),(7,26),(11,25)])]
def miner(n,c,a,what,k=0,broken=False):
    """A Micro Miner: every tier brings longer wings, guns, more engines, claws, lights or a ring around it. A broken one hangs askew, burnt and without fire; k, of 8, moves the rainbow of the last."""
    i=new(); d=ImageDraw.Draw(i); most,wing,plates,engines=next(z for z in WINGS if n<=z[0]); fire=(255,170,60) if n<5 else (110,210,255) if n<9 else a; top={2:9,4:6,7:4,9:4,12:3}[most]-(n==1)
    def both(points,q,f=0): [d.polygon([(15.5+s*(x+.5),y) for x,y in points],fill=lit(q,f+(.14 if s<0 else -.2))) for s in (-1,1)]
    def two(x,y,u,v,q): [d.rectangle((min(15.5+s*(x+.5),15.5+s*(u+.5)),y,max(15.5+s*(x+.5),15.5+s*(u+.5)),v),fill=q) for s in (-1,1)]
    for x,y in engines: two(x-1,y-1,x,y,PIT); broken or (two(x-1,y,x,min(31,y+2+(n>4)),fire),two(x-1,y,x-1,y+1,lit(fire,.65)))
    both(wing,lit(c,-.12)); [two(min(x,14),y,min(x,14),y+1,lit(a,.2) if n>1 else (255,90,80)) for x,y in wing[1:3]]
    both(plates[0] if plates else [(4,17),(6,19),(6,22),(4,22)],lit(c,-.42)); plates and both([(x*.82+1.1,y*.86+2.6) for x,y in plates[0]],lit(c,.12))
    for z in plates[1:]: both(z,lit(c,.05)); both([(x*.8+.2*sum(p[0] for p in z)/len(z),y*.7+.3*sum(p[1] for p in z)/len(z)) for x,y in z],lit(c,-.35))
    if n>2: g=max(x for x,_ in wing)-(n>7); y=10 if n<5 else 6; two(g,y+1,g,20 if n<8 else 13,(214,220,230)); two(g,y,g,y,a)
    if n>5: two(5,18,6,23,a); two(5,18,5,18,WHITE)
    both([(0,top),(1,top+3),(2,top+9),(3,19),(2,25),(0,26)],c,.2); two(2,19,2,24,lit(c,-.45)); d.rectangle((15,19,16,24),fill=lit(c,-.3) if n<7 else a)
    d.rectangle((14,top+5,17,top+9),fill=lit(a,-.45)); d.rectangle((15,top+5,16,top+8),fill=a); d.rectangle((15,top+5,15,top+6),fill=lit(a,.7))
    if what=='blades': [d.line((15.5+s*9,20,15.5+s*6,5),fill=(236,240,246),width=2) for s in (-1,1)]
    if what=='hammer': rbox(d,5,1,26,8,lit(c,.15),.45); two(8,1,10,8,(214,220,230)); two(8,8,10,8,(130,138,152)); d.rectangle((10,4,21,5),fill=a)
    p=i.load()
    if what=='rainbow': [p.__setitem__((x,y),mix(rainbow((abs(x-15.5)+y*1.3)/36-k/8),p[x,y][:3],.42)+(255,)) for x in range(32) for y in range(27) if p[x,y][3]]
    if broken:
        r=random.Random(n)
        for x,y in [(r.randint(6,25),r.randint(8,24)) for _ in range(5)]:
            for u in range(-3,4):
                for v in range(-3,4):
                    m=math.hypot(u,v)+r.random()
                    if 0<=x+u<32 and 0<=y+v<32 and p[x+u,y+v][3] and m<3: p[x+u,y+v]=(0,0,0,0) if m<1.2 else ((255,140,50) if m<1.9 else lit(c,-.75))+(255,)
        return edged(i.rotate(-24,Image.NEAREST,center=(15.5,16)))
    o=edged(i)
    if n>9:   # behind the ship and in front of it
        ring=new(); q=ring.load(); b=o.load()
        for z in range(300):
            t=z*TAU/300; x,y=round(15.5+15*math.cos(t)),round(17+4.4*math.sin(t))
            if math.sin(t)>0 or not b[x,y][3]: q[x,y]=(rainbow(z/300-k/8) if what=='rainbow' else lit(a,.25 if z%25>5 else .8))+(255,)
        o.alpha_composite(ring)
    return o
def mining_laser(n):
    """One, two or three barrels."""
    i=new(); d=ImageDraw.Draw(i); q=((255,80,70),(90,240,110),(255,90,240))[n]
    rbox(d,5-n,24,27+n,28,(118,124,138),.4); rbox(d,8,21,24,24,(92,98,112),.4)
    for x in ((16,),(11,21),(8,16,24))[n]: rbox(d,x-2,11,x+1,22,lit((150,156,170),-.05*n),.4); [d.line((x-2,y,x+1,y),fill=q) for y in range(13,21,(4,3,2)[n])]; d.rectangle((x-1,8,x,11),fill=(206,212,222)); d.rectangle((x-1,3,x,7),fill=q); d.point((x-1,3),fill=WHITE)
    return edged(i)
def drilling_kit(n):
    """A drill with one ring more, and its tip of gold at the end."""
    i=new(); d=ImageDraw.Draw(i); c=((150,156,168),(204,196,226),(84,80,110))[n]; q=((214,70,60),(70,200,200),(186,90,250))[n]; s=(5,6,7)[n]
    for k in range(17):
        w=max(0,(17-k)*s/17); x,y=17+k*.75,14-k*.75
        for z in range(-int(w),int(w)+1):
            X,Y=round(x+z*.7),round(y+z*.7); [i.putpixel((X+a,Y),lit((214,220,230) if n<2 else GOLD,(.3 if k%4<2 else -.25)-.04*z)+(255,)) for a in (0,1) if 0<=X+a<32 and 0<=Y<32]
    d.polygon(((14,8),(23,17),(15,25),(6,16)),fill=c); d.line((14,8,6,16),fill=lit(c,.45)); d.line((23,17,15,25),fill=lit(c,-.4)); [d.line((12-k*2.4,10+k*2.4,21-k*2.4,19+k*2.4),fill=q) for k in range(n+1)]
    d.polygon(((8,19),(12,23),(6,28),(3,25)),fill=(70,74,86)); d.line((8,19,3,25),fill=(120,126,140)); return edged(i)
def navigator(n,k=0):
    """A compass, larger and with more rings every time; the needle of the two best swings, in 8 pictures."""
    i=new(); p=i.load(); q=((120,200,255),(120,200,255),(90,160,255),(255,90,110))[n]; R=(10,12,13,14)[n]; night=(12,16,30)
    for y in range(32):
        for x in range(32):
            u,v=x-15.5,y-15.5; m=math.hypot(u,v)
            if m<R: p[x,y]=(lit(((150,156,168),(150,156,168),GOLD,(70,72,84))[n],-(u+v)/(m*1.42+.1)*.5) if m>R-2.2 else mix(night,q,.45*max(0,1-m/R)))+(255,)
    d=ImageDraw.Draw(i); [d.ellipse((15.5-r,15.5-r,15.5+r,15.5+r),outline=mix(q,night,.45)) for r in [(R-3)*(z+1)/(n+1) for z in range(n+1)]]
    if n>1: r=random.Random(2); [p.__setitem__((round(15.5+(a:=r.uniform(4,R-3.5))*math.cos(b:=r.random()*TAU)),round(15.5+a*math.sin(b))),WHITE+(255,)) for _ in range(9)]
    t=.5*math.sin(TAU*k/8); at=lambda r,w:(15.5+r*math.sin(t)+w*math.cos(t),15.5-r*math.cos(t)+w*math.sin(t)); d.polygon((at(R-4,0),at(0,2.6),at(0,-2.6)),fill=(255,96,80)); d.polygon((at(4-R,0),at(0,2.6),at(0,-2.6)),fill=(226,232,240)); d.ellipse((14.3,14.3,16.7,16.7),fill=GOLD); return edged(i)
def warp_engine(n,k=0):
    """Rings around a light that is drawn in, in 8 pictures; the hadal one is of darker metal."""
    i=new(); d=ImageDraw.Draw(i); c=((168,174,188),(70,76,90))[n]; q=((110,232,255),(40,190,190))[n]
    for s,(x,y) in enumerate(((5,4),(3,12),(6,20))): rbox(d,x,y,31-x,y+6,lit(c,-.1*s),.45); d.rectangle((x+3,y+2,28-x,y+4),fill=(24,28,36)); [d.rectangle((z,y+2,z+1,y+4),fill=lit(q,.45*math.cos(TAU*((z-x)/12-k/8+s/3)))) for z in range(x+3,28-x,3)]
    d.polygon(((9,27),(22,27),(20,30),(11,30)),fill=q); d.line((12,27,19,27),fill=WHITE); d.rectangle((13,1,18,3),fill=lit(c,.2)); return edged(i)
KINDS=dict(resistor=(222,190,140),capacitor=(80,150,230),diode=(214,70,62),inductor=(216,122,60),transistor=(64,68,80))
def electronic(kind,grade):
    """The kind keeps its colour and shape; the grade shows in its ends: wire, silver, gold, and light on a board of its own."""
    i=new(); d=ImageDraw.Draw(i); q=KINDS[kind]; end=((186,192,202),(214,220,230),GOLD,(110,190,255))[grade]; bands=((190,60,50),(70,170,80),(60,60,70))
    if grade==0:
        [d.rectangle((x,21,x+1,30),fill=end) for x in ((9,15,21) if kind=='transistor' else (9,21))]
        if kind=='resistor': d.rounded_rectangle((4,11,27,21),4,fill=q); d.line((7,12,24,12),fill=lit(q,.5)); d.line((7,20,24,20),fill=lit(q,-.35)); [d.rectangle((x,11,x+2,21),fill=c) for x,c in zip((8,13,18,23),(*bands,GOLD))]
        elif kind=='capacitor': [d.line((x,4,x,22),fill=lit(q,.55*math.cos((x-8)/5-.7)-.12)) for x in range(8,24)]; d.ellipse((8,2,23,7),fill=(206,214,226)); d.line((12,4,19,5),fill=(130,138,152)); d.rectangle((20,8,22,21),fill=(230,236,244))
        elif kind=='diode': d.rounded_rectangle((5,11,26,21),3,fill=q); d.line((7,12,24,12),fill=lit(q,.5)); d.line((7,20,24,20),fill=lit(q,-.4)); d.rectangle((20,11,22,21),fill=(232,236,242))
        elif kind=='inductor': d.rectangle((4,14,27,18),fill=(90,94,106)); [d.line((x+z,9,x+z,22),fill=lit(q,(.4,.1,-.25)[z])) for x in range(6,25,4) for z in range(3)]
        else: d.rounded_rectangle((7,6,24,22),5,fill=q); d.rectangle((7,14,24,22),fill=q); d.line((10,6,21,6),fill=lit(q,.4)); d.rectangle((10,12,21,17),fill=lit(q,.14)); d.line((12,14,19,14),fill=(220,226,234))
        return edged(i)
    a,b=(9,23) if grade<3 else (8,24); legs=kind=='transistor'; body=((48,52,62) if grade<3 else (34,44,92)) if kind in ('diode','transistor') else q
    if grade==3: d.rounded_rectangle((2,4,29,27),3,fill=(28,34,74)); [d.point((x,y),fill=end) for x in (4,27) for y in (6,25)]
    for x,u in ((3,8),(23,28)): [rbox(d,x,y,u,y+4 if legs else b,end,.45) for y in ((a,b-4) if legs else (a,))]
    if legs and grade>1: rbox(d,3,14,8,18,end,.45)
    rbox(d,8,a,23,b,body)
    if kind=='resistor': [d.rectangle((x,a+1,x+1,b-1),fill=c) for x,c in list(zip((10,14,18,21),(*bands,end)))[:grade+1]]
    elif kind=='capacitor': d.ellipse((10,10,21,21),fill=lit(q,-.4)); d.ellipse((11,11,20,20),fill=(206,214,226)); grade>1 and d.ellipse((13,13,18,18),fill=end); d.line((13,13,15,12),fill=WHITE)
    elif kind=='diode': [d.polygon(((x,11),(x+5,15.5),(x,20)),fill=q) for x in ((12,) if grade<3 else (10,15))]; d.rectangle((18 if grade<3 else 21,11,19 if grade<3 else 21,20),fill=end if grade>1 else (232,236,242))
    elif kind=='inductor': d.rectangle((9,a+1,22,b-1),fill=(48,52,62)); s=(4,3,2)[grade-1]; [(d.line((x,a+2,x,b-2),fill=lit(q,.3)),d.line((x+1,a+2,x+1,b-2),fill=lit(q,-.25))) for x in range(10,22,s+(s==2))]
    else: rbox(d,12,12,19,19,((110,116,130),GOLD,(110,190,255))[grade-1]); grade>1 and d.rectangle((14,14,17,17),fill=(30,33,40))
    return edged(i)
# Fluid Cells: metal, how good it is
CELLS=dict(fluid_cell=((170,176,188),0),universal_fluid_cell=((206,212,222),0),steel_fluid_cell=((134,140,152),1),aluminium_fluid_cell=((120,178,214),2),stainless_steel_fluid_cell=((214,218,232),3),titanium_fluid_cell=((214,150,214),4),tungsten_steel_fluid_cell=((96,112,170),5))
def fluid_cell(name):
    """The better its metal, the wider its glass and the more rings hold it. As the cell, where the fluid goes, and what lies over the fluid."""
    c,n=CELLS[name]; i,fluid,cover=new(),new(),new(); p=i.load(); h=(6,7,7,8,9,10)[n]; g=(3,4,4,5,6,7)[n]; a,b=(11,12,11,10,9,8)[n],(22,23,24,25,25,26)[n]; d=ImageDraw.Draw(i); f=ImageDraw.Draw(fluid); s=ImageDraw.Draw(cover); rings=([5,27],[5,8,27],[5,8,24,27])[n//2]
    for x in range(16-h,16+h):
        w=.5*math.cos(((x-16+h+.5)/(2*h)-.28)*math.pi*1.25)-.15
        for y in range(5,29): p[x,y]=lit(c,w)+(255,)
        for y in rings:
            for z in (0,1): p[x,min(28,y+z)]=lit(lit(c,.35) if n<5 else GOLD,w+(.1,-.25)[z])+(255,)
    d.rectangle((13,2,18,5),fill=(200,206,216)); d.line((18,2,18,5),fill=(120,126,138)); shape=(lambda q,z:q.ellipse((10-z,11-z,21+z,22+z),fill=(255,)*3)) if name[0]=='u' else (lambda q,z:q.rectangle((16-g-z,a-z,15+g+z,b+z),fill=(255,)*3))
    rim,hole=new(),new(); shape(ImageDraw.Draw(rim),1); shape(ImageDraw.Draw(hole),0); shape(f,0); i.paste((26,28,34,255),(0,0),rim); i.paste((18,22,30,255),(0,0),hole)
    x=11 if name[0]=='u' else 16-g; s.line((x,a+2,x,b-2),fill=(255,255,255,120)); s.line((x+1,a+1,x+1,a+3),fill=(255,255,255,90)); [s.point((14+g if name[0]!='u' else 19,y),fill=(255,255,255,170)) for y in range(b-2,a+1,-3)]
    return edged(i),fluid,cover
def boule(c,n):
    i=new(); p=i.load(); h=5+n
    for x in range(16-h,16+h):
        f=.55*math.cos(((x-16+h+.5)/(2*h)-.28)*math.pi*1.25)-.18
        for y in range(3+round(abs((x-15.5)/h)**1.6*(6-n*.4)),30): p[x,y]=lit(c,f+(.12 if (y-x//3)%6==0 else 0)-(.2 if y>27 else 0))+(255,)
    ImageDraw.Draw(i).line((18-h,10,18-h,24),fill=lit(c,.75)); return edged(i)
CRYSTALS=dict(raw_crystal_chip=(0,(110,226,120)),engraved_crystal_chip=(1,(110,226,120)),engraved_lapotron_crystal_chip=(1,(90,150,255)),crystal_cpu=(2,(110,226,120)),crystal_soc=(3,(110,150,255)))
def crystal(n,c):
    """Raw, carved, then mounted as a processor and as a system."""
    i=new(); d=ImageDraw.Draw(i); k=lit(c,-.6); s=9 if n<2 else 7; r=s*.55
    if n>1: [(d.rectangle((x,2,x+1,29),fill=GOLD),d.rectangle((2,x,29,x+1),fill=GOLD)) for x in ((8,13,18,23) if n==2 else (6,10,14,18,22,25))]; rbox(d,5,5,26,26,(40,43,51))
    ring=[(15.5+x*s,15.5+y*s) for x,y in ((-1,-.45),(-.45,-1),(.45,-1),(1,-.45),(1,.45),(.45,1),(-.45,1),(-1,.45))]; [d.polygon((ring[z],ring[(z+1)%8],(15.5,15.5)),fill=lit(c,(.35,.55,.2,-.05,-.3,-.45,-.25,.1)[z])) for z in range(8)]
    d.rectangle((15.5-r,15.5-r,15.5+r,15.5+r),fill=c); d.line((15.5-r,15.5-r,15.5+r,15.5-r),fill=lit(c,.5))
    if n: d.rectangle((13,13,18,18),outline=k); [d.line(z,fill=k) for z in ((10,15,12,15),(19,16,21,16),(15,10,15,12),(16,19,16,21))]
    if n>1: d.rectangle((15,15,16,16),fill=WHITE)
    return edged(i)
def shards(c):
    """What is left of a crystal that broke."""
    i=new(); d=ImageDraw.Draw(i)
    for x,y,s in ((9,12,6),(21,10,5),(15,22,7),(25,22,4),(5,24,3)): d.polygon(((x,y-s),(x+s*.6,y),(x+s*.1,y+s*.8),(x-s*.6,y+s*.2)),fill=c); d.polygon(((x,y-s),(x-s*.6,y+s*.2),(x,y)),fill=lit(c,.5)); d.polygon(((x+s*.6,y),(x+s*.1,y+s*.8),(x,y)),fill=lit(c,-.35))
    return edged(i)
def memory(n):
    """Data Stick, Data Orb and Data Module: 2, 6 and 12 blocks of memory."""
    i=new(); d=ImageDraw.Draw(i); q=(90,232,140)
    if n==0: rbox(d,10,8,21,29,(52,110,74)); rbox(d,12,2,19,8,(206,212,222),.4); [d.rectangle((x,4,x,5),fill=(60,64,74)) for x in (14,17)]; [(rbox(d,12,y,19,y+5,(40,43,51)),d.point((13,y+1),fill=q)) for y in (11,19)]
    elif n==1:
        [i.putpixel((x,y),lit(GOLD if math.hypot(x-15.5,y-15.5)>12 else (52,110,74),-(x+y-31)/34)+(255,)) for x in range(32) for y in range(32) if math.hypot(x-15.5,y-15.5)<14]
        [rbox(d,x,y,x+4,y+4,(40,43,51)) for x,y in ((8,8),(14,6),(20,8),(8,19),(14,21),(20,19))]; d.ellipse((12.5,12.5,18.5,18.5),fill=q); d.ellipse((13.5,13.5,15.5,15.5),fill=WHITE)
    else: rbox(d,2,3,29,28,(92,70,160)); d.rectangle((5,6,26,25),fill=(28,26,46)); [(rbox(d,6+x*5,7+y*6,9+x*5,11+y*6,(120,96,214),.4),d.point((8+x*5,9+y*6),fill=(150,250,255))) for x in range(4) for y in range(3)]; [d.rectangle((x,28,x+1,30),fill=GOLD) for x in range(4,28,4)]
    return edged(i)
def jetpack(n,charge=None):
    """Liquid fuel in glass, electric with its charge of 7 between the tanks, and advanced. The first also as where its fuel goes."""
    i,fuel=new(),new(); d=ImageDraw.Draw(i); c=((150,96,60),(140,146,160),(226,232,242))[n]; q=((255,150,50),(255,206,60),(110,220,255))[n]; h=(4,5,6)[n]
    for x in (8,23):
        for X in range(x-h+1,x+h): d.line((X,5+(abs(X-x)>h-2)*2,X,22),fill=lit(c,.5*math.cos(((X-x+h)/(2*h)-.28)*math.pi*1.25)-.12))
        d.rectangle((x-h+1,8,x+h-1,9),fill=lit(q if n else (90,94,106),.1)); n>1 and d.rectangle((x-h+1,15,x+h-1,16),fill=q); d.polygon(((x-2,23),(x+2,23),(x+3,25),(x-3,25)),fill=PIT); d.polygon(((x-2,26),(x+2,26),(x,30)),fill=q); d.line((x,26,x,28),fill=WHITE)
        if n==0: d.rectangle((x-2,11,x+2,20),fill=(26,28,34)); d.rectangle((x-1,12,x+1,19),fill=(18,22,30)); ImageDraw.Draw(fuel).rectangle((x-1,12,x+1,19),fill=WHITE)
    rbox(d,12,6,19,21,PIT)
    if charge is None: d.rectangle((14,11,17,15),fill=q); d.point((14,11),fill=WHITE)
    else: [d.line((14,19-z*2,17,19-z*2),fill=charge_colour(charge/7) if z<charge else (36,39,46)) for z in range(7)]
    return edged(i),fuel
def prospector(n,c,k=0):
    """What it can find shows on its screen: ores, more of them, then fluids too. The line on it scans, in 8 pictures."""
    i=new(); d=ImageDraw.Draw(i); r=random.Random(3); m=(4,5,6)[n]; rbox(d,4,5,27,29,c,.4); d.rectangle((22,1,24,5),fill=(180,186,196)); d.point((23,1),fill=(255,90,80)); d.rectangle((6,7,25,22),fill=(16,30,26))
    [i.putpixel((x,y),(24,60,48,255)) for x in range(6,26) for y in range(7,23) if (x-6)%m==0 or (y-7)%m==0]
    for z in range((4,9,14)[n]): x,y=r.randint(7,23),r.randint(8,20); d.rectangle((x,y,x+1,y+1),fill=((255,150,50),(120,210,255),(250,226,90),(236,100,100))[z%(2+n)])
    if n==2: d.ellipse((8,15,16,20),fill=(56,150,255)); d.line((10,16,13,16),fill=(170,214,255))
    d.line((6,7+k*2,25,7+k*2),fill=(90,232,140)); [d.rectangle((x,25,x+2,27),fill=q) for x,q in ((8,(214,70,62)),(14,(90,200,100)),(20,(80,150,230)))]; return edged(i)
def magnet(n):
    i=new(); d=ImageDraw.Draw(i); c=(206,64,58)
    for y in range(32):
        for x in range(32):
            u,v=x-15.5,y-19; m=math.hypot(u,v) if v>=0 else abs(u)
            if 5<m<11.5 and y>7: i.putpixel((x,y),(lit((214,220,230),.3 if u<-10 else -.1) if y<12 else lit(GOLD if n and abs(m-8.2)<=1 else c,-(u+v)/22 if v>=0 else (.25 if u<-10 else 0)-.1*(u>0)))+(255,))
    for z in range(2+n*2): x,y=(8,23)[z%2],5-z//2*3; d.line((x-2,y,x,y-1),fill=(110,220,255)); d.line((x,y-1,x+2,y),fill=(110,220,255))
    return edged(i)
COINS=dict(penny=(196,92,206),nickel=(246,140,50),quarter=(60,170,250),dollar=None)
def coin(name):
    """Monifactory's own money: the rim has the colour it always had, and a gem more for every step up."""
    n,c=list(COINS).index(name),COINS[name]; i=new(); p=i.load(); inner=(150,60,164)
    for y in range(32):
        for x in range(32):
            u,v=x-15.5,y-15.5; m=math.hypot(u,v); w=-(u+v)/(m*1.42+.1); a=math.atan2(v,u)/TAU; q=c or rainbow(a)
            if m<14.6: p[x,y]=(lit(q,w*.5-(.25 if m>13.4 and a*28%1<.5 else 0)) if m>11.8 else lit(inner,-.45) if m>11 else lit(inner,.2-.014*(x+y-16)))+(255,)
    d=ImageDraw.Draw(i)
    for s,q in ((1,lit(inner,-.6)),(0,(250,232,252))): d.rectangle((9+s,10+s,10+s,20+s),fill=q); d.rectangle((20+s,10+s,21+s,20+s),fill=q); d.line((11+s,11+s,15+s,16+s),fill=q,width=2); d.line((19+s,11+s,15+s,16+s),fill=q,width=2)
    for z in range(n+1): a=(z-n/2)*.5-math.pi/2; x,y=round(15+12.7*math.cos(a)),round(15+12.7*math.sin(a)); d.rectangle((x,y,x+1,y+1),fill=(255,250,220)); d.point((x+1,y+1),fill=(210,180,120))
    return edged(i)
DRAWERS=dict(copper=(230,124,84),gold=(250,206,80),diamond=(96,220,226),netherite=(92,80,92))
def drawer_upgrade(name):
    """An arrow more for every step up."""
    n,c=list(DRAWERS).index(name),DRAWERS[name]; i=new(); d=ImageDraw.Draw(i); rbox(d,4,3,27,28,c,.4); d.rectangle((6,5,25,26),fill=lit(c,-.55)); rbox(d,8,14,23,24,(150,108,62)); d.line((8,18,23,18),fill=(84,58,36)); d.rectangle((14,17,17,20),fill=(214,220,230))
    for k in range(n+1): x=15.5+(k-n/2)*5; d.polygon(((x-2,11),(x,7.6),(x+2,11)),fill=lit(c,.45))
    [d.rectangle((x,y,x+1,y+1),fill=lit(c,.7)) for x in (5,25) for y in (4,26)]; return edged(i)
# ---- on blocks, 64 x 64, over the casing of the tier
def vault(t,q,fluid):
    """The sides of a Super or Quantum Chest or Tank, for its front is a window: more drawers or a wider glass with every tier; from IV a rift with a ring more, until UHV. As the wall and what glows."""
    n=TIERS.index(t); i,g=new(64),new(64); d=ImageDraw.Draw(i); p=i.load()
    if n<5 and not fluid:
        rows,cols=((2,1),(3,2),(4,2),(5,3))[n-1]; d.rectangle((11,11,52,52),fill=(40,43,51)); d.rectangle((13,13,50,50),fill=(22,24,30))
        for y in range(rows):
            for x in range(cols): a,b,u,v=round(14+x*36/cols),round(14+y*37/rows),round(12+(x+1)*36/cols),round(12+(y+1)*37/rows); m,k=(a+u)//2,(b+v)//2; rbox(d,a,b,u,v,(186,139,87),.4); d.rectangle((m-2,k,m+2,k+1),fill=(60,50,42)); d.line((m-2,k,m+2,k),fill=(236,226,210))
        return i,g
    R=9+n*3; c=(56,150,255); e=g.load()
    if n>4: c=(70,170,255) if fluid else shine(q) if n>6 else GOLD if n==6 else (120,150,255); R=20; rings=min(5,n-4); core=2.5+max(0,n-5)*.8; gap=(R-core)/rings
    for y in range(64):
        for x in range(64):
            u,v=x-31.5,y-31.5; m=math.hypot(u,v)
            if m>=R+3.6: continue
            if m>R: p[x,y]=((26,28,34) if m>R+2.6 else lit(STEEL if n<5 else GOLD if n==6 else (112,118,132),-(u+v)/(m*1.42+.1)*.45))+(255,)
            elif n<5: w=-3-n+1.5*math.sin(x*.45); p[x,y]=mix(lit(c,.55) if abs(v-w)<1 else lit(c,.1-.4*v/R) if v>w else (24,30,42),WHITE,.45 if abs(m-R*.72)<.8 and u<-2 and v<-1 else 0)+(255,)
            else: s=(math.atan2(v,u)/TAU*2+m/R*1.2)%1; z=0 if m<core else max(0,1-abs((m-core)/gap%1-.62)*gap/1.7)*(.45+.55*s); p[x,y]=e[x,y]=mix(mix((10,10,18),c,.12),mix(c,WHITE,.35*(1-m/R)),max(z,min(1,max(0,1.5-m/core))))+(255,)
    if n<5: [d.ellipse((31.5+(R+1)*math.cos(a)-1,31.5+(R+1)*math.sin(a)-1,31.5+(R+1)*math.cos(a)+1,31.5+(R+1)*math.sin(a)+1),fill=lit(STEEL,.6)) for a in [z*TAU/8+.39 for z in range(8)]]
    else:
        for z in range(m:=2*min(6,n-3)): a=z*TAU/m; x,y=round(31+21.4*math.cos(a)),round(31+21.4*math.sin(a)); [w.rectangle((x,y,x+1,y+1),fill=c) for w in (d,ImageDraw.Draw(g))]
    return i,g
def radar(t,k=None):
    """The top of an Item Collector: a ring more with every tier, for it reaches further. Without k at rest, with k, of 16, only what glows in a round of its beam."""
    n=TIERS.index(t); i=new(64); d=ImageDraw.Draw(i); p=i.load(); q=(90,232,140); night=(14,30,26); far=5+n*4
    for y in range(64):
        for x in range(64):
            u,v=x-31.5,y-31.5; m=math.hypot(u,v)
            if m<22: a=(math.atan2(v,u)/TAU-(k or 0)/16)%1; p[x,y]=mix(night,q,0 if k is None or m>far else .55*max(0,a-.6)/.4)+(255,)
            elif m<26 and k is None: p[x,y]=((26,28,34) if m>25 else lit(STEEL,-(u+v)/(m*1.42+.1)*.45))+(255,)
    for z in range(n): r=9+z*4; [p.__setitem__((round(31.5+r*math.cos(a)),round(31.5+r*math.sin(a))),mix(q,night,.12*z+(.55 if k is None else 0))+(255,)) for a in [s*TAU/200 for s in range(200)]]
    s=random.Random(5)
    for _ in range(n*3 if k is not None else 0): a,r=s.random()*TAU,s.uniform(7,4+n*4.2); x,y=31.5+r*math.cos(a),31.5+r*math.sin(a); d.rectangle((x,y,x+1,y+1),fill=mix((255,170,70),night,.6*((k/16-a/TAU)%1)))
    d.ellipse((28,28,35,35),fill=lit(STEEL,.3)); d.ellipse((30,30,33,33),fill=PIT if k is None else q); return i
