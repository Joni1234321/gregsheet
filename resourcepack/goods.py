"""Things that get better with their tier and are no single machines: Micro Miners and their parts, electronic parts, Fluid Cells, crystals, data, gear, money, crafting tables and their parts, a computer's parts, rocket parts, drawers, packaging machines, sensors, backpacks, hooks, wands, cards, suits, stars, upgrades, and what is on projectors, Super and Quantum Chests and Item Collectors.
Like tiers.py every drawing is a function; pack.py puts them where the game looks for them. Items are 32 x 32, windows 64 x 64."""
import itertools,re
import machines
from basics import *
from files import at,flat
from insides import STEEL
from tiers import edged,rbox,shine,skin,charge_colour,GOLD,LABEL,TIERS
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
# ---- crafting: the tables of Extended Crafting and their parts, a computer's parts, capacitors, plating, cores, rocket parts and upgrades
TABLES=dict(basic=(186,192,204),advanced=(255,214,70),elite=(90,226,236),ultimate=(96,232,120),epic=(150,90,210)); IRON=(62,65,74)
def grid(d,c,g,p,dark=(26,28,34)):
    """g by g slots of p pixels, line included, in the middle of a picture."""
    n=d.im.size[0]//2; a=n-g*p//2; d.rectangle((a-1,a-1,a+g*p-1,a+g*p-1),fill=c)
    for x in range(g):
        for y in range(g):
            X,Y=a+x*p,a+y*p; d.rectangle((X,Y,X+p-2,Y+p-2),fill=dark)
            if p>5: d.line((X,Y,X+p-2,Y),fill=lit(dark,-.5)); d.line((X,Y+p-2,X+p-2,Y+p-2),fill=lit(dark,.12))
def table_top(name,i,f=0):
    """On dark iron: the real grid of the table, 3 by 3 up to 11 by 11; f makes its lines a little darker, for they breathe."""
    n,c=list(TABLES).index(name),TABLES[name]; i=i.copy(); d=ImageDraw.Draw(i); g,p=3+2*n,(16,9,7,5,4)[n]; a=32-g*p//2; [rbox(d,*z,lit(IRON,.1)) for z in ((0,0,63,5),(0,58,63,63),(0,0,5,63),(58,0,63,63))]
    b=(a-3,a-3,a+g*p+1,a+g*p+1); d.rectangle(b,fill=lit(c,-f)); d.line((b[0],b[1],b[2],b[1]),fill=lit(c,.5-f)); d.line((b[0],b[3],b[2],b[3]),fill=lit(c,-.4)); grid(d,lit(c,-.3-f),g,p); [d.rectangle((x,y,x+3,y+3),fill=c) for x in (1,59) for y in (1,59)]; return i
def table_side(name,i):
    """The edge of its top in the upper 24 rows, with a drawer more for each; below, where the model takes it from, the middle of the table that works by itself: a window with a glowing rod for each drawer."""
    n,c=list(TABLES).index(name),TABLES[name]; i=i.copy(); d=ImageDraw.Draw(i); rbox(d,0,0,63,23,lit(IRON,.04)); d.rectangle((6,4,57,19),fill=(34,36,43)); s=50/(n+1)
    for k in range(n+1): a,b=round(8+k*s),round(6+(k+1)*s); rbox(d,a,6,b,17,lit(IRON,.16)); d.rectangle(((a+b)//2-3,11,(a+b)//2+3,12),fill=c)
    [d.rectangle((x,y,x+2,y+2),fill=c) for x in (1,60) for y in (1,20)]; rbox(d,16,28,47,59,lit(IRON,.1)); d.rectangle((19,31,44,56),fill=(16,18,23)); s=26/(n+1)
    for k in range(n+1): x=round(19+(k+.5)*s); w=(3,2,1,1,0)[n]; d.rectangle((x-w-1,32,x+w,55),fill=lit(c,-.45)); d.rectangle((x-w,32,x+w-(w>0),55),fill=c); d.line((x-w,32,x-w,55),fill=lit(c,.5))
    [d.rectangle((17,y,46,y+1),fill=lit(IRON,.3)) for y in (36,50)]; return i
PARTS=dict(basic=(1,3),advanced=(2,5),elite=(3,7),ultimate=(4,9),epic=(5,11),crystaltine=(2,5),redstone=(1,3),the_ultimate=(4,9)); TINT={**TABLES,'crystaltine':(150,222,255),'redstone':(226,52,44),'the_ultimate':(250,250,255)}   # rods each way, and the grid
def gem(d,name):
    """What sets the three without a table apart: a diamond, glowing redstone, all colours."""
    if name=='crystaltine': d.polygon(((15.5,9),(22,15),(15.5,23),(9,15)),fill=(120,230,245)); d.polygon(((15.5,9),(19,15),(15.5,23),(12,15)),fill=(200,250,255)); d.line((9,15,22,15),fill=(70,170,200)); d.line((13,13,15,11),fill=WHITE)
    if name=='redstone': [d.ellipse((15.5-r,15.5-r,15.5+r,15.5+r),fill=c) for r,c in ((6.5,(96,16,18)),(5,(226,52,44)),(2.5,(255,170,140)))]
    if name=='the_ultimate': [d.arc((15.5-r,15.5-r,15.5+r,15.5+r),a,a+31,fill=rainbow(a/360),width=2) for r in (7,) for a in range(0,360,30)]; d.ellipse((12,12,19,19),fill=WHITE)
def component(name):
    """Crossing rods, one more each way for every table."""
    m=PARTS[name][0]; c=TINT[name]; i=new(); d=ImageDraw.Draw(i); w,p,r=((4,0,4),(4,12,3),(3,9,2),(2,7,1),(1,6,1))[m-1]; at=[round(16+(k-(m-1)/2)*p-w/2) for k in range(m)]; o=1-w%2
    for x in at: rbox(d,x,3,x+w-1,28,lit(c,-.12)); rbox(d,3,x,28,x+w-1,lit(c,-.12))
    for x in at:
        for y in at: X,Y=x+w//2,y+w//2; rbox(d,X-r,Y-r,X+r-o,Y+r-o,lit(c,.3),.4)
    gem(d,name); return edged(i)
def catalyst(name):
    """A plate with the grid of its table."""
    g=PARTS[name][1]; c=TINT[name]; i=new(); d=ImageDraw.Draw(i); rbox(d,2,2,29,29,IRON,.4); grid(d,c,g,(7,4,3,2,2)[PARTS[name][0]-1] if g<11 else 2); [d.rectangle((x,y,x+1,y+1),fill=lit(c,.4)) for x in (2,28) for y in (2,28)]; gem(d,name); return edged(i)
BOARDS=dict(computation=(2,(80,190,255),(30,92,64)),advanced_computation=(3,(190,120,255),(36,44,98)))
def rack(kind,k=None,broken=False):
    """A part of a high-performance computer, as its front and what glows: four processors or nine, cooling fins, a fan that turns, data lines, or an empty bay. Without k at rest, with k one of 8 pictures; a broken one is burnt and blinks red."""
    i,g=new(64),new(64); d,e=ImageDraw.Draw(i),ImageDraw.Draw(g); r=random.Random(3); on=k is not None; c=(80,190,255); d.rounded_rectangle((5,5,58,58),3,fill=(26,28,35)); rbox(d,6,6,57,57,(150,156,170),.4); d.rectangle((9,9,54,54),fill=(20,22,28))
    if kind in BOARDS:
        m,c,b=BOARDS[kind]; s=46/m; rbox(d,9,9,54,54,mix(b,(24,22,22),.7) if broken else b,.3)
        for n in range(m*m):
            a,b=round(12+n%m*s),round(12+n//m*s); w=round(s)-7; dead=broken and r.random()<.7; [(d.line((a+z,b-2,a+z,b+w+2),fill=GOLD),d.line((a-2,b+z,a+w+2,b+z),fill=GOLD)) for z in range(2,w,3)]; rbox(d,a,b,a+w,b+w,(24,22,22) if dead else (44,47,56),.4)
            q=round(w*.28); f=.5+.5*math.cos(TAU*((k or 0)/8+r.random())); box=(a+q,b+q,a+w-q,b+w-q); d.rectangle(box,fill=(58,20,18) if dead else mix(c,(30,34,44),.72 if not on else .55*f)); on and not broken and (e.rectangle(box,fill=mix(lit(c,.25),c,f)),e.line((*box[:2],box[2],box[1]),fill=lit(c,.65)))
            if broken and dead: [d.point([max(9,min(54,o+w//2+round(r.gauss(0,w*.35)))) for o in (a,b)],fill=(12,11,12)) for _ in range(w*2)]; (k or 0)%8<4 and [z.rectangle(box,fill=(255,70,50)) for z in (d,e)]
    if kind=='heat_sink': [rbox(d,10+n*6,9,12+n*6,54,(170,178,192),.45) for n in range(8)]; [(d.rectangle((9,y,54,y+3),fill=(226,140,80)),d.line((9,y,54,y),fill=(255,196,140))) for y in (18,42)]
    if kind=='active_cooler':
        p,q=i.load(),g.load()
        for y in range(9,55):
            for x in range(9,55):
                u,v=x-31.5,y-31.5; m=math.hypot(u,v); a=(math.atan2(v,u)/TAU*7+m*.035-(k or 0)/8)%1; b=lit((92,176,226) if on else (112,130,146),.35-a*.9)
                if m<22.6: p[x,y]=((150,156,168) if m>21 else (60,64,76) if 3<m<6 else c if m<=3 and on else (96,102,116) if m<=3 else (12,14,18) if a>.62 else b)+(255,); on and m<21 and q.__setitem__((x,y),p[x,y])
                elif min(abs(abs(u)-18.5),abs(abs(v)-18.5))<2 and abs(abs(u)-abs(v))<2: p[x,y]=(130,136,150,255)
    if kind=='bridge':
        for n,q in enumerate(((80,190,255),(255,200,70),(120,232,120),(255,110,100),(190,120,255))):
            y=13+n*8
            for x in range(9,55): f=max(0,1-((x*(1 if n%2 else -1)/23-(k or 0)/8+n*.37)%1)*2.4) if on else 0; h=mix(lit(q,-.5),lit(q,.5),f) if on else lit(q,-.45); [z.line((x,y,x,y+3),fill=h) for z in ((d,e) if on else (d,))]; d.point((x,y+4),fill=(10,11,14))
        for x in (14,43): rbox(d,x,10,x+6,53,(70,74,86),.4); e.rectangle((x,10,x+6,53),fill=(0,0,0,0))
    if kind=='empty': [rbox(d,x,9,x+3,54,(70,74,86),.4) for x in (11,49)]; [d.line((16,y,47,y),fill=(32,35,43)) for y in range(14,54,8)]; [d.rectangle((x,y,x+1,y+1),fill=(170,176,188)) for x in (12,50) for y in (12,31,50)]
    return i,g
def capacitor(n):
    """Of Ender IO: the better, the wider and the more lights, 1, 2, 8, 12 and 20."""
    i=new(); d=ImageDraw.Draw(i); h=(6,7,8,10,12)[n]; c=((255,150,70),(110,210,255),(90,240,170),(120,255,190),(170,255,220))[n]; w=((104,108,120),(120,126,140),(78,84,96),(66,70,84),(52,56,70))[n]; a,b=((1,1),(1,2),(2,4),(3,4),(4,5))[n]; cap=GOLD if n>3 else STEEL
    [d.rectangle((x,24,x+1,30),fill=(206,212,222)) for x in ((16-h//2-1,16+h//2-1) if n<3 else (8,15,22))]
    for x in range(16-h,16+h): f=.55*math.cos(((x-15.5+h)/(2*h)-.28)*math.pi*1.25)-.16; d.line((x,3,x,24),fill=lit(w,f)); d.line((x,3,x,5),fill=lit(cap,f)); n and d.line((x,22,x,23),fill=lit(cap,f))
    if n>1: d.rectangle((18-h,7,13+h,20),fill=(24,28,34))
    for x in range(a):
        for y in range(b): s=2 if n>1 else 3; X,Y=17-a*2+x*4-(n<2),14-b*3//2+y*3; d.rectangle((X,Y,X+s-1,Y+(1 if n>1 else 2)),fill=c); d.point((X,Y),fill=WHITE)
    return edged(i)
PLATING=dict(eternium=((214,70,70),(255,226,120)),neutronium=((228,230,240),(200,110,255)),omnic_matrix=((150,24,48),(70,230,250)),infinity=(None,WHITE),monium=((60,100,190),(130,220,255)))
def plating(name,k=0):
    """Plates on each other, one more for every step, 2 to 6. In 12 pictures the marks on top breathe, and infinity runs through all colours."""
    c,a=PLATING[name]; m=2+list(PLATING).index(name); i=new(); d=ImageDraw.Draw(i); s=4 if m<5 else 3; a=mix(a,c or WHITE,.3-.3*math.cos(TAU*k/12)); top=16-(m-1)*s*.45
    for n in range(m):
        t=top+(m-1-n)*s*.9
        for y in range(32):
            for x in range(32):
                u,v=x-15.5,(y-t)*2; q=c or rainbow((x+y)/44+k/12)
                if abs(u)+abs(v)<13.5: i.putpixel((x,y),lit(q,.32-.02*(u+v))+(255,))
                elif abs(u)<13.5 and t<y<=t+(13.5-abs(u))/2+2.4: i.putpixel((x,y),lit(q,-.35 if u>0 else -.12)+(255,))
    t=round(top); d.line((11,t,20,t),fill=a); d.rectangle((15,t-2,16,t+2),fill=a); [d.rectangle((x,t,x+1,t),fill=a) for x in (6,24)]; return edged(i)
CORES=dict(bathyal=((40,140,150),(90,240,230),4),abyssal=((50,110,200),(110,190,255),6),hadal=((120,70,210),(200,140,255),8))
def core(name,k=None):
    """An eye in dark metal, with two arms more for every step. Without k empty, with k, of 8, only the light that is in a charged one, which runs outwards."""
    c,q,arms=CORES[name]; i=new(); d=ImageDraw.Draw(i); on=k is not None; dim=(60,72,84); at=[(math.cos(a),math.sin(a)) for a in [n*TAU/arms+TAU/8 for n in range(arms)]]
    for x,y in at:
        if not on: d.line((15.5+8*x,15.5+8*y,15.5+13*x,15.5+13*y),fill=(24,40,48),width=4)
        for r in range(9,15): f=max(0,math.cos(TAU*((r-9)/9-(k or 0)/8))); w=1.6 if r>12 else .6; X,Y=15.5+r*.97*x,15.5+r*.97*y; d.ellipse((X-w,Y-w,X+w,Y+w),fill=mix(q,WHITE,.6*f) if on else dim)
    for y in range(32):
        for x in range(32):
            u,v=x-15.5,y-15.5; m=math.hypot(u,v)
            if m<10 and not on: i.putpixel((x,y),(lit((22,44,54),-(u+v)/(m*1.42+.1)*.4) if m>7.6 else mix((8,14,20),c,.5-m/18))+(255,))
            elif 5<m<7.6 and on: i.putpixel((x,y),c+(round(90*(7.6-m)/2.6),))
    d.ellipse((9.5,12,21.5,19),fill=q if on else dim); r=(2.4,2.8,3.2)[arms//2-2]; d.ellipse((15.5-r,15.5-r,15.5+r,15.5+r),fill=(8,14,20)); d.point((14,14),fill=WHITE if on else (120,132,146)); return i if on else edged(i)
ROCKET=dict(steel=(96,98,110),desh=(236,112,52),ostrum=(164,108,136),calorite=(40,150,176))   # in Monifactory these are black steel, signalum, HSS-S and cryolobus
def engine(name):
    """A wider bell with more rings, more pipes above and a hotter flame for every metal."""
    n,c=list(ROCKET).index(name),ROCKET[name]; i=new(); d=ImageDraw.Draw(i); q=((255,170,60),(255,206,90),(120,200,255),(170,250,255))[n]; w=5+n; rbox(d,16-w,3,15+w,11,(92,97,110),.4); [d.line((x,4,x,10),fill=lit(c,.25)) for z in range(w//2) for x in (14-z*2-z//2,17+z*2+z//2) if 16-w<x<15+w]; rbox(d,13,11,18,14,(120,126,140),.4)
    for y in range(14,25):
        h=3+(y-14)*(.62+.08*n)
        for x in range(max(0,round(15.5-h)),min(31,round(15.5+h))+1): i.putpixel((x,y),lit(c,.5*math.cos(((x-15.5+h)/(2*h)-.28)*math.pi*1.25)-.12+.3*((y-14)%(5,4,3,2)[n]==0))+(255,))
    h=8+n; d.polygon(((15.5-h*.75,25),(15.5+h*.75,25),(15.5,31)),fill=q); d.polygon(((12,25),(19,25),(15.5,29)),fill=WHITE); return edged(i)
def rocket_tank(name):
    """A wider tank with more hoops and more in it for every metal."""
    n,c=list(ROCKET).index(name),ROCKET[name]; i=new(); d=ImageDraw.Draw(i); h=6+n; cap=GOLD if n>2 else STEEL
    for x in range(16-h,16+h):
        u=abs((x-15.5)/h); f=.55*math.cos(((x-15.5+h)/(2*h)-.28)*math.pi*1.25)-.14; t=round(2+4*u*u*u); d.line((x,t,x,31-t),fill=lit(c,f))
        for z in range(n+2): y=round(7+z*16/(n+1)); d.point((x,y),fill=lit(cap,f+.1)); d.point((x,y+1),fill=lit(cap,f-.25))
    d.rectangle((13,11,18,21),fill=(24,26,32)); y=21-round(9*(n+1)/4); d.rectangle((14,y,17,20),fill=(255,170,60)); d.line((14,y,17,y),fill=(255,226,170)); return edged(i)
def pipe_upgrade(n):
    """Of Pipez: an arrow more for every step."""
    c=((214,150,110),(255,214,70),(96,220,226),(96,232,120))[n]; i=new(); d=ImageDraw.Draw(i); rbox(d,3,3,28,28,(78,82,94),.4); d.rectangle((6,6,25,25),fill=(26,28,34)); d.rectangle((3,12,28,19),fill=lit(c,-.35)); d.line((3,12,28,12),fill=lit(c,.2)); d.line((3,19,28,19),fill=lit(c,-.6))
    for k in range(n+1): x=15.5+(k-n/2)*(6 if n<3 else 5.4); d.polygon(((x-2,12.5),(x+1.6,15.5),(x-2,18.5)),fill=lit(c,.55))
    [d.rectangle((x,y,x+1,y+1),fill=c) for x in (4,26) for y in (4,26)]; return edged(i)
STACKS=dict(starter_tier=(0,(206,112,76)),tier_1=(1,(255,216,130)),tier_1_plus=(1,(206,112,76)),tier_2=(2,(236,240,246)),tier_3=(3,(120,140,220)),tier_4=(4,(70,180,190)),tier_5=(5,(70,74,86)),omega_tier=(6,(236,50,56)))   # boxes, and the metal it is made with
def stack_upgrade(name,wood):
    """Of Sophisticated Backpacks, on leather, and Sophisticated Storage, on wood: a box more for every step."""
    m,c=STACKS[name]; i=new(); d=ImageDraw.Draw(i); q=(96,72,42) if wood else (112,48,30); rbox(d,3,3,28,28,c,.4); d.rectangle((5,5,26,26),fill=q); [d.line((5,y,26,y),fill=lit(q,-.25)) for y in ((10,16,22) if wood else ())]
    if not wood: [d.point((x,y),fill=lit(q,.4)) for z in range(6,27,3) for x,y in ((z,6),(z,25),(6,z),(25,z))]
    s,at=((7,[(12,13)]),(11,[(10,11)]),(8,[(7,12),(16,12)]),(8,[(7,16),(16,16),(12,7)]),(8,[(7,16),(16,16),(7,7),(16,7)]),(6,[(6,18),(13,18),(20,18),(9,11),(16,11)]),(6,[(6,18),(13,18),(20,18),(9,11),(16,11),(13,4)]))[m]
    for x,y in at: rbox(d,x,y,x+s,y+s,(186,132,82),.45) if s>6 else rbox(d,x-(m>4),y,x+s-1-(m>4),y+s,(186,132,82),.45); a=x+s//2-(m>4); d.rectangle((a-(s>6),y,a+1,y+s),fill=(238,212,150))
    if name=='tier_1_plus': d.rectangle((23,7,24,12),fill=WHITE); d.rectangle((21,9,26,10),fill=WHITE)
    return edged(i)
AUGMENTS=((206,212,222),(246,214,110),(40,150,140),(240,112,52))
def augment(n,k=None):
    """Integral Components of Thermal: a gear with a lamp more for every step. With k only the lamps that are on: one after another goes bright."""
    c=AUGMENTS[n]; i=new(); d=ImageDraw.Draw(i); r=5 if n else 0
    for y in range(32):
        for x in range(32):
            u,v=x-15.5,y-15.5; m=math.hypot(u,v); a=(math.atan2(v,u)/TAU*8+.25)%1
            if k is None and m<(14 if a<.5 else 11.6): i.putpixel((x,y),(lit(c,-(u+v)/(m*1.42+.1)*.5) if m>9 else lit((52,55,64),-(u+v)/30))+(255,))
    for z in range(n+1): a=z*TAU/(n+1)-math.pi/2; x,y=15.5+r*math.cos(a),15.5+r*math.sin(a); k is None and d.ellipse((x-2.6,y-2.6,x+2.6,y+2.6),fill=(24,26,32)); d.ellipse((x-1.8,y-1.8,x+1.8,y+1.8),fill=(110,34,32) if k is None else mix((255,80,70),(255,210,190),.7*(k==z))); k is not None and d.point((x-.5,y-.5),fill=WHITE)
    return edged(i) if k is None else i
# ---- storage: the metals of Sophisticated Storage over any wood, and what brings a barrel or chest to the next one
METALS=dict(basic=(176,134,82),iron=(214,140,70),gold=(128,134,146),diamond=(120,184,226),netherite=(216,222,236))   # in Monifactory wood, bronze, steel, aluminium and stainless steel
def planks(w,h,c,down=True,seed=4):
    """Boards with their grain, from top to bottom or across."""
    i=new(1).resize((w,h)); d=ImageDraw.Draw(i); r=random.Random(seed); line=lambda a,b,u,v,q:d.line((a,b,u,v) if down else (b,a,v,u),fill=q); W,H=(w,h) if down else (h,w)
    for a in range(0,W,8):
        q=lit(c,r.uniform(-.12,.12)); d.rectangle((a,0,a+7,H-1) if down else (0,a,H-1,a+7),fill=q); line(a,0,a,H-1,lit(q,.22)); line(a+7,0,a+7,H-1,lit(q,-.4))
        for _ in range(H//9): x,y=r.randint(a+1,a+6),r.randint(2,max(3,H-6)); line(x,y,x,min(H-1,y+4),lit(q,-.14))
    return i
def frame(d,w,h,c,s=4): [rbox(d,*z,c,.3) for z in ((0,0,w-1,s-1),(0,h-s,w-1,h-1),(0,0,s-1,h-1),(w-s,0,w-1,h-1))]
def fittings(d,w,h,name,corners,rims,x=0,y=0):
    """The metal on one side: a plate on every corner of the block, from steel along its edges, from aluminium down them as well. corners are pairs of 0 and 1, rims some of TBLR."""
    n,c=list(METALS).index(name),METALS[name]; g=(0,12,15,18,20)[n]; u,v=x+w-1,y+h-1
    for k,z,least in (('T',(x,y,u,y+3),2),('B',(x,v-3,u,v),2),('L',(x,y,x+3,v),3),('R',(u-3,y,u,v),3)): k in rims and n>=least and rbox(d,*z,c,.45)
    for a,b in corners:
        X,Y=(x,u)[a],(y,v)[b]; s,t=1-2*a,1-2*b; m=min(g,h-1); p=((X,Y),(X+s*g,Y),(X+s*g,Y+t*min(5,m)),(X+s*5,Y+t*m),(X,Y+t*m)); d.polygon(p,fill=c); d.line((*p[2],*p[3]),fill=lit(c,-.4)); d.line((*p[0],*p[1]),fill=lit(c,-.35 if b else .4)); d.rectangle((X+s*3-1,Y+t*3-1,X+s*3+1,Y+t*3+1),fill=lit(c,.65))
ALL4=[(a,b) for a in (0,1) for b in (0,1)]
def hoops(d,c,n=0): [(rbox(d,0,y,63,y+7,c,.45),[d.rectangle((x,y+3,x+1,y+4),fill=lit(c,.6)) for x in range(3,63,(16,12,10,8,6)[n])]) for y in (12,44)]
def barrel(face,c):
    """Of plain wood: its side with two iron hoops, its bottom, or the lid, shut or open."""
    i=planks(64,64,c,face=='side'); d=ImageDraw.Draw(i)
    if face=='side': hoops(d,(70,68,72)); return i
    frame(d,64,64,lit(c,.08 if 'top' in face else -.1)); p=i.load()
    for y in range(4,60):
        for x in range(4,60):
            m=math.hypot(x-31.5,y-31.5)
            if face=='top_open' and m<24: p[x,y]=lit(c,-.86+.14*max(0,m-14)/10)+(255,)
            elif 'top' in face and m>=(24 if face=='top_open' else 27): p[x,y]=lit(p[x,y][:3],-.28)+(255,)
            if 'top' in face and abs(m-(24 if face=='top_open' else 27))<.8: p[x,y]=lit(c,-.5)+(255,)
    if face=='top': handle(d)
    return i
def handle(d): d.rectangle((11,31,20,40),fill=(44,46,54)); rbox(d,12,32,19,39,(150,156,168),.5); d.rectangle((14,34,17,37),fill=(60,64,74))
def barrel_metal(name,side):
    """What a metal adds to a barrel: its hoops in that metal, and from steel a lock with a lamp more for every step."""
    n,c=list(METALS).index(name),METALS[name]; i=new(64); d=ImageDraw.Draw(i); side and hoops(d,c,n); side and n>2 and rbox(d,0,29,63,34,c,.45); fittings(d,64,64,name,ALL4,'TBLR')
    if side and n>1:
        k=(0,0,7,9,12)[n]; rbox(d,32-k,32-k,31+k,31+k,c,.45); d.rectangle((34-k,34-k,29+k,29+k),fill=lit(c,-.55))
        for a in range(n-1): x=round(32+(a-(n-2)/2)*6); d.rectangle((x-2,30,x+1,33),fill=GOLD if n>3 else lit(c,.5))
    return i
# A chest unfolded, in pixels of its 64 x 64 picture: x, y, width, height, corners, rims, and straps on the front, the back and the lid. It lies upside down there. Of a double chest only the outer end has metal.
def chest_sides(half):
    x=(0,14,28,42,56) if not half else (0,14,29,43,58); ends={'':'LR','left_':'','right_':'LR'}[half],{'':'LR','left_':'R','right_':'L'}[half],{'':'LR','left_':'LR','right_':''}[half],{'':'LR','left_':'L','right_':'R'}[half]; cap={'':'LR','left_':'R','right_':'L'}[half]
    at=lambda e,rows:[('LR'.index(k),b) for k in e for b in rows]; w=x[2]-x[1]; l=[(x[2],0,w,14,at(cap,(0,1)),'TB'+cap,True),(x[1],19,w,14,at(cap,(0,1)),'TB'+cap,False)]
    for k in range(4): l+=[(x[k],14,x[k+1]-x[k],5,at(ends[k],(1,)),'B'+ends[k],k%2==1),(x[k],33,x[k+1]-x[k],10,at(ends[k],(0,)),'T'+ends[k],k%2==1)]
    return [s for s in l if s[4] or s[6]]
SHULKER=[(16,0,16,16,ALL4,'TBLR',False),(32,28,16,16,ALL4,'TBLR',False),*((x,16,16,12,[(0,0),(1,0)],'TLR',False) for x in range(0,64,16)),*((x,44,16,8,[(0,1),(1,1)],'BLR',False) for x in range(0,64,16))]
def unfolded_metal(name,sides,old):
    """The metal on a chest or shulker box, 256 x 256. old is the picture it had: its latch stays, in the new metal."""
    n,c=list(METALS).index(name),METALS[name]; i=new(256); d=ImageDraw.Draw(i)
    for x,y,w,h,corners,rims,straps in sides:
        o=new(1).resize((w*4,h*4)); e=ImageDraw.Draw(o); s=(0,0,0,6,9)[n]
        if straps and s: [(rbox(e,round(w*4*f-s/2),0,round(w*4*f+s/2),h*4-1,c,.45),[e.rectangle((round(w*4*f)-1,b,round(w*4*f),b+1),fill=lit(c,.6)) for b in range(5,h*4-3,10)]) for f in (.27,.73)]
        fittings(e,w*4,h*4,name,corners,rims); i.alpha_composite(o,(x*4,y*4))
    latch=old.convert('RGBA').resize((256,256),0).crop((0,0,24,20)) if sides is not SHULKER else None
    if latch: q=latch.load(); [q.__setitem__((x,y),lit(c,(q[x,y][0]-190)/170)+(255,)) for x in range(24) for y in range(20) if q[x,y][3]]; i.paste(latch,(0,0)); n>1 and [d.rectangle((x+3,9,x+4,12),fill=GOLD) for x in (4,16) if latch.getpixel((x+7,9))[3]]
    return i
def chest_wood(old,half,c=None):
    """The outside of a chest in finer boards, its inside as it was."""
    i=old.convert('RGBA').resize((256,256),0)
    for x,y,w,h,*_ in ((*s,0) for s in ([(z[0],z[1],z[2],z[3]) for z in chest_sides(half)]+[(0,14,14,5),(0,33,14,10)]*(half!='left_')+[(29,14,14,5),(29,33,14,10)]*(half=='left_'))):
        q=c or old.convert('RGB').crop((x+3,y+1,x+w-3,y+h-1)).resize((1,1),Image.BOX).getpixel((0,0)); o=planks(w*4,h*4,q,False,x+y); frame(ImageDraw.Draw(o),w*4,h*4,lit(q,-.42)); i.paste(o,(x*4,y*4))
    return i
def under(i,old): o=i.copy(); o.putalpha(old.convert('RGBA').getchannel('A').resize(i.size,0)); return o   # only where the old picture had something
def step_up(a,b):
    """From one metal, below, to another, above, with an arrow for every step."""
    l=list(METALS); c,q=METALS[a],METALS[b]; m=l.index(b)-l.index(a); i=new(); d=ImageDraw.Draw(i); rbox(d,3,3,28,15,q,.4); rbox(d,3,16,28,28,c,.4); d.rectangle((7,7,24,24),fill=(58,42,28)); low=16-(5*m+2)/2+5*(m-1)
    for z in range(m):
        y=round(low-z*5); k=lit(mix(c,q,(z+1)/m),.12)
        for w in range(7): [(d.point((x,y+w-1),fill=lit(k,.5)),d.line((x,y+w,x,y+w+1),fill=k),d.point((x,y+w+2),fill=(26,18,12))) for x in (15-w,16+w) if y+w<24]
    [d.rectangle((x,4,x+1,5),fill=GOLD if b=='netherite' else lit(q,.6)) for x in (4,26)]; return edged(i)
def first_step():
    """From a chest of the game itself to one with upgrades."""
    i=new(); d=ImageDraw.Draw(i); c=METALS['basic']; rbox(d,3,3,28,28,c,.4); d.rectangle((7,7,24,24),fill=(58,42,28)); d.polygon(((15.5,8),(23,16),(18,16),(18,23),(13,23),(13,16),(8,16)),fill=(226,60,50)); d.line((15,8,8,15),fill=(255,150,130)); return edged(i)
def crafter_side(name,i):
    """Of a Package Crafter: a parcel, bigger with every tier, and the arms that fill it."""
    n,c=list(TABLES).index(name),TABLES[name]; i=i.copy(); d=ImageDraw.Draw(i); frame(d,64,64,lit(IRON,.1),6); d.rectangle((9,9,54,54),fill=(20,22,28)); [d.rectangle((9,y,54,y+1),fill=c) for y in (9,53)]; s=9+n; q=(186,132,82); rbox(d,32-s,33-s,31+s,32+s,q,.45); d.rectangle((29,33-s,34,32+s),fill=(238,212,150)); d.rectangle((32-s,30,31+s,32),fill=lit(q,-.25))
    for z in range(n+1): y=round(33+(z-n/2)*(30/(n+1))); [rbox(d,a,y-1,b,y+1,(150,156,170),.4) for a,b in ((10,30-s),(33+s,53))]; [d.rectangle((x,y-1,x+1,y+1),fill=c) for x in (30-s,32+s)]
    [d.rectangle((x,y,x+3,y+3),fill=c) for x in (1,59) for y in (1,59)]; return i
def crafter_bottom(name,i): i=i.copy(); d=ImageDraw.Draw(i); frame(d,64,64,lit(IRON,.1),6); [d.rectangle((x,y,x+3,y+3),fill=TABLES[name]) for x in (1,59) for y in (1,59)]; return i
# ---- furnaces, warp cores, credits, legs, fuel, thrusters and what is made of colours
FURNACES=dict(iron=((206,210,218),(255,120,40)),copper=((222,124,88),(255,146,44)),silver=((196,214,222),(255,172,60)),gold=((250,206,80),(255,208,90)),diamond=((96,220,226),(120,200,255)),obsidian=((58,46,84),(190,110,255)),netherite=((78,70,76),(80,250,226)))   # in the order they are made from each other; the metal and its fire
def furnace(name,i,face='front',k=None):
    """On its metal: more ovens, more vents and a bigger, hotter fire for every step; k, of 12, burns."""
    n,(c,q)=list(FURNACES).index(name),FURNACES[name]; i=i.copy(); d=ImageDraw.Draw(i); p=i.load(); frame(d,64,64,lit(c,.05),6); m=(1,1,2,2,3,3,4)[n]; s=44/m; on=k is not None; t=(k or 0)/12
    if face=='side': [(rbox(d,14,y,49,y+2,lit(c,-.35)),d.line((16,y+1,47,y+1),fill=mix(lit(c,-.5),q,.55))) for y in range(12,12+6*(n+1),6)]
    if face=='top':
        for z in range(m): x=round(10+(z+.5)*s); r=min(12,round(s/2)-2); rbox(d,x-r,18,x+r-1,45,lit(c,-.3),.4); d.rectangle((x-r+2,20,x+r-3,43),fill=mix((22,18,20),q,.35)); [d.line((x-r+2,y,x+r-3,y),fill=(24,22,26)) for y in range(22,43,4)]
    if face=='front':
        h=(18,24,24,28,28,32,34)[n]; top=57-h; rbox(d,8,top-2,55,57,lit(c,-.45),.3); d.rectangle((10,top,53,55),fill=mix((18,14,16),q,.16*on))
        for x in range(10,54) if on else ():
            u=(x-10)/44; f=h*(.5+.22*math.sin(TAU*(u*(m+1.5)+t)+n)+.12*math.sin(TAU*(u*(2*m+3)-2*t)+2*n))
            for y in range(top,56):
                if (v:=(55-y)/f)<1: p[x,y]=mix(mix((255,250,226),q,min(1,v*1.9)),lit(q,-.55),max(0,v*1.6-.7))+(255,)
        for z in range(1,m): x=round(10+z*s); rbox(d,x-2,top,x+1,55,lit(c,-.1),.4)
        d.line((10,52,53,52),fill=lit(c,-.5)); w=51 if n<2 else 40
        for y in range(9,9+5*(n//2+1),5):
            if y+2<top-3: d.rectangle((12,y,w,y+2),fill=(26,24,28)); d.line((12,y+2,w,y+2),fill=mix((40,36,40),q,.7 if on else .1))
        if n>1: [d.rectangle((44+a%3*4,9+a//3*4,46+a%3*4,11+a//3*4),fill=q if on else (70,74,84)) for a in range(n)]
    [d.rectangle((x-1,y-1,x+1,y+1),fill=GOLD if n>3 else lit(c,.45)) for x in (2,60) for y in (2,60)]; return i
def warp(big,control,i,k=0):
    """A tunnel that turns, in 8 pictures; the universal one has more arms, all colours and gold around it, a controller a small screen."""
    c,q=((52,55,63),(180,110,255)) if big else ((206,212,222),(90,200,255)); i=i.copy(); d=ImageDraw.Draw(i); p=i.load(); arms=5 if big else 3; frame(d,64,64,lit(c,.05),6)
    for y in range(8,56):
        for x in range(8,56):
            u,v=x-31.5,y-31.5; m=math.hypot(u,v)
            if m<24:
                a=math.atan2(v,u)/TAU; s=(a*arms+math.log(m+1)*1.5-k/8)%1; f=max(0,1-abs(s-.5)*3.2); o=mix(mix((10,10,20),q,.18+.5*(m/24)*f),WHITE,min(1,max(0,1-m/9)*1.5)); o=mix(o,rainbow(a+m/40),.55*f) if big else o
                p[x,y]=(lit(GOLD if big else STEEL,-(u+v)/(m*1.42)*.5) if m>21.5 else o)+(255,)
    for a in [(z+.5)*TAU/(8 if big else 4) for z in range(8 if big else 4)]: x,y=round(31.5+26.5*math.cos(a)),round(31.5+26.5*math.sin(a)); d.rectangle((x-1,y-1,x+1,y+1),fill=q)
    if control: rbox(d,20,46,43,57,lit(c,-.2),.4); d.rectangle((22,48,41,55),fill=(12,16,22)); [d.rectangle((24+z*4,54-h,26+z*4,54),fill=q) for z,h in enumerate((2,4,3,5))]
    return i
CREDITS=dict(copper=(232,122,82),cupronickel=(222,164,140),silver=(206,214,236),gold=(252,210,78),platinum=(240,240,206),osmium=(110,130,220),naquadah=(74,78,90),neutronium=(238,240,250))
def credit(name):
    """GregTech's money: a star with a point more and a finer rim for every metal."""
    n,c=list(CREDITS).index(name),CREDITS[name]; i=new(); p=i.load(); d=ImageDraw.Draw(i); dark=name=='naquadah'
    for y in range(32):
        for x in range(32):
            u,v=x-15.5,y-15.5; m=math.hypot(u,v); a=math.atan2(u,-v)/TAU; s=4.2+5.4*(abs((a*(n+3))%1-.5)*2)**1.3
            if m<14.4: p[x,y]=(lit(c,-(u+v)/(m*1.42+.1)*.5-.3*((a*(16+n*2))%1<.4)) if m>12 else lit(c,-.45) if m>11 else (lit((150,240,160),.2-.03*(u+v)) if dark else lit(c,.55-.03*(u+v))) if m<s else lit(c,-.18-.012*(u+v)))+(255,)
    d.arc((12.5,12.5,18.5,18.5),40,320,fill=(16,40,24) if dark else (40,44,54)); n>5 and [d.point((15.5+9.8*math.cos(a),15.5+9.8*math.sin(a)),fill=WHITE) for a in [z*TAU/6 for z in range(6)]]; return edged(i)
def legs(t,c,q):
    """Exoskeleton Legs: two rods with a lit knee, then a second pair, plates on the thigh, the shin and the side."""
    n=TIERS.index(t); q={1:(120,200,255),4:(232,150,255)}.get(n) or shine(q); i=new(); d=ImageDraw.Draw(i); rbox(d,5,2,26,6,lit(c,-.05),.45); d.rectangle((13,3,18,5),fill=q)
    for s in (0,1):
        X=lambda a:31-a if s else a; at=lambda a,b,u,v:(min(X(a),X(u)),b,max(X(a),X(u)),v); box=lambda a,b,u,v,k:rbox(d,*at(a,b,u,v),k,.45); lamp=lambda *z:d.rectangle(at(*z),fill=q)
        box(7,7,8,27,(92,97,110)); n>1 and box(12,7,12,27,(92,97,110)); n>2 and box(5,8,12,14,c); n>3 and box(5,19,12,25,c); n>4 and (box(3,8,4,23,lit(c,.15)),lamp(3,10,4,12)); d.line((X(10),8,X(10),26),fill=(206,212,222)); n>1 and d.line((X(9),14,X(9),19),fill=lit(q,-.1))
        box(6,15,12,18,lit(c,-.3)); lamp(8,16,10,17); box(4 if n>2 else 5,27,13,30,lit(c,-.05)); lamp(5,30,13,30); n>2 and lamp(8,10,9,12); n>3 and lamp(8,21,9,23)
    return edged(i)
def pellet(c,glow=None):
    """Of naquadah fuel, with a hole; ready for a rod it has glowing lines."""
    i=new(); d=ImageDraw.Draw(i)
    for x in range(8,24): t=round(3*(1-math.sqrt(1-((x-15.5)/8)**2))); d.line((x,8+t,x,24-t),fill=lit(c,.5*math.cos(((x-7.5)/16-.28)*math.pi*1.25)-.1))
    d.ellipse((8,6,23,12),fill=lit(c,.35)); d.ellipse((12,8,19,10),fill=glow or lit(c,-.35)); glow and [d.line((8,y,23,y),fill=mix(c,glow,.7)) for y in (15,19)]; return edged(i)
RODS=dict(empty_fuel_rod=None,naquadah_fuel_rod=(70,150,90),hot_naquadah_fuel_rod=(255,170,60),hot_depleted_naquadah_fuel_rod=(230,90,40),depleted_naquadah_fuel_rod=(98,82,60))
def rod(name,k=0):
    """A glass rod with what is in it: four pellets, green and fresh, glowing hot (k, of 8, breathes) or used up, with holes."""
    c=RODS[name]; hot,spent='hot' in name,'depleted' in name; i=new(); d=ImageDraw.Draw(i)
    for x in range(10,22): f=.55*math.cos(((x-9.5)/12-.28)*math.pi*1.25)-.14; [d.line((x,a,x,b),fill=lit((176,184,198),f)) for a,b in ((2,6),(25,29))]; d.line((x,7,x,24),fill=lit((44,50,62),f*.6))
    for y in range(8,24,4) if c else ():
        z=y//4-2; [d.line((x,y,x,y+2),fill=lit(mix(c,WHITE,.5*(1-abs(x-15.5)/5)*hot),.35*math.cos(((x-11.5)/8-.28)*math.pi*1.25)-.05)) for x in range(12,20)]
        if spent: d.point((13+z*2%6,y+1),fill=lit(c,-.55)); d.point((17-z%3,y+2),fill=lit(c,-.6))
        elif not hot: d.point((13,y+1),fill=(170,255,180))
    [d.line((x,7,x,24),fill=(120,132,150)) for x in (10,21)]; d.rectangle((13,0,18,1),fill=(120,126,140)); c or d.line((12,8,12,23),fill=(230,240,250)); i=edged(i)
    if hot: g=new(); [g.putpixel((x,y),c+(round((105+30*math.cos(TAU*k/8))*max(0,1-math.hypot(max(0,abs(x-15.5)-6),max(0,abs(y-15.5)-8))/7)),)) for x in range(32) for y in range(32)]; g.alpha_composite(i); return g
    return i
THRUSTERS=dict(conductive_iron=((225,150,130),(200,60,50)),electrical_steel=((178,192,193),(110,220,190)),energetic=((255,181,69),(225,90,40)),vibrant=((164,255,112),(60,230,90)),dark_soularium=((124,103,77),(190,90,220)),leadstone=((126,111,130),(255,150,60)),hardened=((214,222,214),(255,170,70)),reinforced=((250,235,120),(255,206,90)),resonant=((50,140,130),(110,240,220)),fluxed=((255,107,15),(255,230,120)))
def thruster(name):
    """Of a jetpack: two ladders of five, Ender IO's and Thermal's, whose have a tank on each side. More rings, more nozzles, a longer flame."""
    o=list(THRUSTERS).index(name); n=o%5; c,q=THRUSTERS[name]; i=new(); d=ImageDraw.Draw(i); w=5+n; m=(1,1,2,2,3)[n]; s=(2*w+4)/m
    for x in range(16-w,16+w): f=.55*math.cos(((x-15.5+w)/(2*w)-.28)*math.pi*1.25)-.14; d.line((x,3+round(2*((x-15.5)/w)**2),x,15),fill=lit(c,f)); [d.point((x,y),fill=lit(STEEL if n<4 else GOLD,f)) for y in range(6,16,(9,5,4,3,2)[n])]
    if o>4: [rbox(d,x,8,x+1,14,lit(c,-.3),.4) for x in (14-w,16+w)]
    for z in range(m):
        at=15.5+(z-(m-1)/2)*s; h=min(6,s/2-.3); tall=5+n
        for y in range(16,32):
            r=h*(.5+.5*(y-15)/6) if y<22 else h*.8*(1-(y-22)/tall)
            for x in range(32):
                if y<22+tall and abs(x-at)<=r: i.putpixel((x,y),(lit((104,110,124),.5*math.cos(((x-at+r)/(2*r+.01)-.28)*math.pi*1.25)-.1) if y<22 else mix(WHITE,q,min(1,(y-22)/tall*1.6+abs(x-at)/(r+.1)*.5)))+(255,))
    d.rectangle((14,9 if n<3 else 8,17,11),fill=q); return edged(i)
HUES=dict(red=(255,50,40),orange=(255,146,40),yellow=(255,230,50),lime=(170,250,50),green=(60,235,70),teal=(40,240,160),cyan=(60,230,250),azure=(50,160,255),blue=(60,90,255),indigo=(140,80,255),magenta=(255,60,230),rose=(255,60,140))
STEPS='red yellow green cyan blue magenta orange lime teal azure indigo rose'.split()   # in which the rays of the core light up
def prism(n,k=0):
    """A Prismatic Core: a colour wheel with n of its 12 rays lit; the full one is a white star, whose rays grow and shrink in 8 pictures."""
    i=new(); d=ImageDraw.Draw(i); lamps=STEPS[:n]
    for z,h in enumerate(HUES):
        a=z*TAU/12-TAU/4; r,R,w=(6.5,14.6,.2) if z%2==0 else (8.5,12.6,.14); c=HUES[h] if h in lamps else (58,62,74); at=lambda r,b:(15.5+r*math.cos(b),15.5+r*math.sin(b)); d.polygon((at(r,a),at((r+R)/2,a-w),at(R,a),at((r+R)/2,a+w)),fill=c); d.line((*at(r+1,a),*at(R-1.5,a)),fill=lit(c,.5 if h in lamps else .12))
    for y in range(9,23):
        for x in range(9,23):
            u,v=x-15.5,y-15.5; m=math.hypot(u,v); q=(70,74,86) if not n else HUES[lamps[-1]] if n<6 else mix(WHITE,rainbow(math.atan2(v,u)/TAU),m/5.6*(.9 if n<12 else .45))
            if m<5.6: i.putpixel((x,y),(lit((110,116,130),-(u+v)/9) if m>4.4 and n<12 else mix(q,WHITE,max(0,.7-m/5)) if n else q)+(255,))
    if n==12: r=11+2.5*math.cos(TAU*k/8); d.line((15.5-r,15.5,15.5+r,15.5),fill=WHITE); d.line((15.5,15.5-r,15.5,15.5+r),fill=WHITE)
    return edged(i)
def chroma(name,k=0):
    """A Chromatic Capacitor: light of one colour behind glass, which streams upwards in 8 pictures."""
    c=HUES.get(name); i=new(); d=ImageDraw.Draw(i)
    for x in range(9,23): f=.55*math.cos(((x-8.5)/14-.28)*math.pi*1.25)-.14; [d.line((x,a,x,b),fill=lit(STEEL,f)) for a,b in ((3,7),(24,28))]; d.line((x,8,x,23),fill=lit((34,38,48),f*.5))
    if c: [i.putpixel((x,y),mix(lit(c,-.35),mix(c,WHITE,.55*f),f*(.55+.45*math.sin(TAU*(y/8+k/8)+x*.6)))+(255,)) for x in range(11,21) for y in range(9,23) for f in (1-abs(x-15.5)/5.5,)]
    [d.line((x,8,x,23),fill=(150,160,176)) for x in (9,22)]; d.line((11,9,11,22),fill=mix(c or (90,96,110),WHITE,.7)); [d.rectangle((x,y,x+1,y+2),fill=GOLD) for x in (12,18) for y in (0,29)]; return edged(i)
# ---- storage you look into: the drawers of Functional Storage
poly=lambda d,c,*l:d.polygon(l,fill=c)
ball=lambda d,x,y,r,c:d.ellipse((x-r,y-r,x+r,y+r),fill=c)
IRON2=(150,156,170); ENDER=(28,66,70); ITEMS,FLUIDS=(255,150,50),(56,150,255)
FACES={1:[(4,4,59,59)],2:[(4,4,59,27),(4,36,59,59)],4:[(4,4,27,27),(36,4,59,27),(4,36,27,59),(36,36,59,59)],3:[(4,4,59,27),(4,36,27,59),(36,36,59,59)]}   # where the models sink the fronts in, by how many there are
def drawer(n,c):
    """The front of a wooden one, or with 0 a side."""
    i=planks(64,64,lit(c,-.12),False); d=ImageDraw.Draw(i); frame(d,64,64,lit(c,.02))
    for a,b,u,v in FACES[n] if n else ():
        w,h=u-a+1,v-b+1; o=planks(w,h,lit(c,.1),False,a+b); e=ImageDraw.Draw(o); frame(e,w,h,lit(c,.14),3); e.rectangle((3,3,w-4,h-4),outline=lit(c,-.4)); m,k=w//2,7 if w>30 else 4; e.rectangle((m-k,h-6,m+k,h-3),fill=lit(c,-.6)); rbox(e,m-k,h-7,m+k-1,h-5,(176,182,196),.5); i.paste(o,(a,b))
    return i
def plate(i,c=IRON2): i=i.copy(); frame(ImageDraw.Draw(i),64,64,lit(c,.05)); return i
def press(n,i):
    """A compacting one: copper trays, the smaller the more is pressed together, whose dark middle the items cover."""
    i=plate(i); d=ImageDraw.Draw(i); c=IRON2
    for k,(a,b,u,v) in enumerate(FACES[n]):
        rbox(d,a,b,u,v,lit(c,.12),.4); m,g=(a+u+1)//2,(b+v)//2; s=(10,7,5)[k] if n==3 else (10,7)[k]; rbox(d,m-s,g-s,m+s-1,g+s,(206,150,80),.45); d.rectangle((m-s+3,g-s+3,m+s-4,g+s-3),fill=(24,26,32)); w=4 if s>5 else 3
        for z in (-1,1): x=m-.5+z*(s+3); poly(d,ITEMS,(x,g),(x+z*w,g-w),(x+z*w,g+w)); u-a>30 and s<11 and poly(d,lit(ITEMS,-.35),(x+z*7,g),(x+z*(7+w),g-w),(x+z*(7+w),g+w))
    [rbox(d,x,28,x+8,35,GOLD,.45) for x in ((12,43) if n==2 else (12,43))]; return i
def tank_front(i,old):
    """The front of a fluid one: a window in every place the game shows the fluid through, with its light."""
    i=plate(i); d=ImageDraw.Draw(i); hole=old.convert('RGBA').getchannel('A').resize((64,64),0).point(lambda v:255*(v<9)); p=hole.load(); q=i.load()
    for x in range(64):
        for y in range(64):
            if p[x,y]: q[x,y]=(0,0,0,0)
            elif any(p[max(0,min(63,x+a)),max(0,min(63,y+b))] for a in (-2,0,2) for b in (-2,0,2)): q[x,y]=lit(FLUIDS,-.1 if any(p[max(0,min(63,x+a)),max(0,min(63,y+b))] for a in (-1,0,1) for b in (-1,0,1)) else -.5)+(255,)
    for x in range(1,60):
        for y in range(1,60):
            if p[x,y] and not p[x-1,y] and not p[x,y-1]: d.line((x+2,y+2,x+2,y+7),fill=(226,240,250)); d.line((x+4,y+2,x+4,y+4),fill=(226,240,250))
    return i
def ender_front(i,k=0):
    """An eye that glows and fades in 2 pictures."""
    i=plate(i,ENDER); d=ImageDraw.Draw(i); d.rectangle((6,6,57,57),fill=lit(ENDER,-.5)); d.rectangle((8,8,55,55),fill=(12,24,28)); q=lit((70,214,180),-.3*k); ball(d,31.5,31.5,21,lit(ENDER,.12)); ball(d,31.5,31.5,18.5,lit(q,-.45)); ball(d,31.5,31.5,15.5,q); d.ellipse((27,17,36,46),fill=(10,30,30)); d.rectangle((22,21,25,24),fill=WHITE); return i
def controller(i,big,k=0):
    """The Drawer Controller shows the drawers it holds, its Access Point one, with arrows for items and fluids; their lamps blink in 4 pictures."""
    i=plate(i); d=ImageDraw.Draw(i); r=random.Random(3); lamp=lambda x,y,z,c:d.rectangle((x,y,x+z,y+1),fill=c)
    if big:
        rbox(d,6,6,57,42,lit(IRON2,-.35)); d.rectangle((8,8,55,40),fill=(16,20,28))
        for z in range(12): x,y=11+z%4*11,11+z//4*10; full=r.random(); rbox(d,x,y,x+8,y+7,METALS['basic'] if full<.85 else (84,70,52),.4); lamp(x+3,y+4,2,(96,104,118) if full>.85 else (255,190,60) if (z*5+k)%12==0 else (110,240,140))
        [rbox(d,8+z*10,48,15+z*10,55,(lit(q,.3) if z<3 and z==k else q),.4) for z,q in enumerate(((90,220,120),ITEMS,FLUIDS,IRON2,IRON2))]
    else:
        rbox(d,15,15,48,48,lit(IRON2,-.35)); d.rectangle((17,17,46,46),fill=(16,20,28)); rbox(d,22,22,41,41,METALS['basic'],.4); lamp(29,31,5,(110,240,140) if k%2==0 else (60,150,84)); [poly(d,ITEMS,(31.5,y),(26,y-s),(37,y-s)) for y,s in ((12,6),(57,6))]; [poly(d,FLUIDS,(x,31.5),(x-s,26),(x-s,37)) for x,s in ((12,6),(57,6))]
    return i
def armory(i):
    """The Armory Cabinet: a sword, a chestplate and a pickaxe behind bars."""
    i=plate(i); d=ImageDraw.Draw(i); rbox(d,6,6,57,57,lit(IRON2,-.35)); d.rectangle((8,8,55,55),fill=(20,24,32)); s=(206,212,222)
    d.rectangle((14,12,17,34),fill=s); d.line((14,12,14,34),fill=WHITE); d.rectangle((10,35,21,37),fill=GOLD); d.rectangle((14,38,17,46),fill=(132,92,54)); poly(d,(120,184,226),(25,16),(29,16),(31,20),(34,20),(36,16),(40,16),(42,26),(38,26),(38,42),(27,42),(27,26),(23,26)); d.line((28,30,37,30),fill=(70,120,160)); d.rectangle((48,18,50,46),fill=(132,92,54)); d.arc((42,13,56,29),200,340,fill=s,width=3)
    [rbox(d,x,8,x+1,55,lit(IRON2,-.1),.4) for x in (22,42)]; rbox(d,29,49,34,55,GOLD,.45); return i
# ---- the machines of Packaged Auto, in the frame of the Package Crafters
PACKERS=dict(packager=(255,170,70),packager_extension=(255,170,70),unpackager=(96,232,120),fluid_package_filler=FLUIDS,crafter=(186,192,204),encoder=(196,130,255),distributor=(255,120,190),crafting_proxy=(80,220,230),packaging_provider=(150,140,255))
GOODS=((230,90,80),(110,200,255),(255,210,80))
def parcel(d,x,y,s,c=(186,132,82),tape=(238,212,150)): rbox(d,x-s,y-s,x+s,y+s,c,.45); m=2 if s>6 else 1; d.rectangle((x-m,y-s,x+m,y+s),fill=tape); s>6 and d.line((x-s,y,x+s,y),fill=lit(c,-.35))
def packer(name,i,face='side'):
    """What goes in and what comes out."""
    c=PACKERS[name]; i=i.copy(); d=ImageDraw.Draw(i); frame(d,64,64,lit(IRON,.1),6); [d.rectangle((x,y,x+3,y+3),fill=c) for x in (1,59) for y in (1,59)]; dark=(20,22,28); arrow=lambda x,y,s=1:(d.rectangle(sorted((x-5*s,x+s))[:1]+[y-1]+sorted((x-5*s,x+s))[1:]+[y+1],fill=c),poly(d,c,(x+s,y-4),(x+6*s,y),(x+s,y+4))); thing=lambda x,y,q,s=3:rbox(d,x-s,y-s,x+s,y+s,q,.5); three=lambda x:[thing(x,y,q) for y,q in zip((20,31,42),GOODS)]
    if face=='top': d.rectangle((12,12,51,51),fill=c); d.rectangle((14,14,49,49),fill=(24,26,33)); parcel(d,31,31,11); return i
    d.rectangle((9,9,54,54),fill=dark); [d.rectangle((9,y,54,y+1),fill=c) for y in (9,53)]
    if name=='packager': three(15); arrow(24,31); parcel(d,43,31,9)
    elif name=='unpackager': parcel(d,20,33,9); poly(d,lit((186,132,82),.2),(11,24),(16,17),(22,20),(20,24)); arrow(35,31); three(48)
    elif name=='packager_extension': parcel(d,24,38,9); d.rectangle((42,18,46,34),fill=c); d.rectangle((36,24,52,28),fill=c); [d.rectangle((13+z*5,16,15+z*5,20),fill=mix(c,dark,z*.25)) for z in range(4)]
    elif name=='fluid_package_filler': ball(d,31.5,24,6.5,c); poly(d,c,(31.5,12),(25.5,22),(37.5,22)); ball(d,29,24,1.6,lit(c,.6)); parcel(d,31,42,8,(90,130,190),(190,220,255))
    elif name=='crafter': [rbox(d,12+x*9,17+y*9,19+x*9,24+y*9,(50,54,64),.2) for x in range(3) for y in range(3)]; [thing(16+x*9,21+y*9,GOODS[(x+y)%3],2) for x,y in ((0,0),(1,0),(2,1),(1,2),(1,1))]; parcel(d,47,30,5)
    elif name=='encoder': rbox(d,12,14,51,40,(16,26,34),.1); [d.rectangle((16+x*7,18+y*7,20+x*7,22+y*7),fill=GOODS[(x*2+y)%3] if (x,y)!=(1,1) else (40,60,70)) for x in range(3) for y in range(3)]; d.line((41,36,47,21),fill=(250,230,120),width=3); d.point((41,37),fill=WHITE); [rbox(d,13+z*8,45,18+z*8,49,(110,116,130),.4) for z in range(5)]
    elif name=='distributor': parcel(d,18,31,6); [(d.line((26,31,40,y),fill=c,width=2),ball(d,46,y,4.4,lit(c,-.45)),ball(d,46,y,2.6,c)) for y in (18,31,45)]
    elif name=='crafting_proxy': parcel(d,17,31,6); [d.arc((x,25,x+13,37),0,360,fill=c,width=3) for x in (25,34)]; rbox(d,49,24,53,38,(110,116,130),.4)
    else: [d.line((31,31,x,y),fill=lit(c,-.2),width=2) for x,y in ((15,17),(48,17),(15,46),(48,46))]; [(ball(d,x,y,3.6,lit(c,-.4)),ball(d,x,y,2,lit(c,.4))) for x,y in ((15,17),(48,17),(15,46),(48,46))]; parcel(d,31,31,8)
    return i
# ---- the sensor hatches of MoniLabs: a round dial, and what it shows
def dial(marks=False):
    i=new(64); d=ImageDraw.Draw(i); ball(d,31.5,31.5,22,(24,26,33)); ball(d,31.5,31.5,20.5,(120,126,140)); d.arc((11,11,52,52),180,280,fill=(196,202,214)); ball(d,31.5,31.5,18,(12,14,20)); marks and [d.rectangle((3,v,8,v+1),fill=(150,156,170)) for v in (46,37,27,16)]; return i
def in_dial(i,f,r=18):
    p=i.load()
    for x in range(64):
        for y in range(64):
            u,v=x-31.5,y-31.5; m=math.hypot(u,v)
            if m<r: c=f(u,v,m); p[x,y]=c+(255,) if c else p[x,y]
def reads(kind,l,k=0):
    """The light on a dial: l is how full the experience is (0 to 3), how stable the microverse is (0 to 3), which kind of microverse it is or which of 12 colours; k, of 8, moves it."""
    i=new(64); d=ImageDraw.Draw(i); t=k/8
    if kind=='xp':
        q=(130,240,60); top=31.5-17.5+(33,24,14,3.5)[l]; in_dial(i,lambda u,v,m:None if v+31.5<top+1.2*math.sin(u*.5+TAU*t) else lit(q,.4-.9*(v+18)/36)); d.rectangle((3,(46,37,27,16)[l],8,(47,38,28,17)[l]),fill=q)
        for s,x in enumerate((26,36,30,38,23)):
            y=48-((t+s*.37)%1)*36
            if y>top+2: ball(d,x,y,1.5,lit(q,.6))
    elif kind=='stability':
        q=((255,60,50),(255,140,50),(255,210,80),(90,232,140))[l]; n=(10,6,3,0)[l]; g=.12*math.sin(TAU*t); ball(d,31.5,31.5,11,lit(q,-.35+g)); ball(d,30.5,30.5,8.5,lit(q,g)); ball(d,28,28,3,lit(q,.6)); r=random.Random(8+(k//4 if l==0 else 0))
        for z in range(n):
            a=z*TAU/n+.4; x,y=31.5,31.5
            for s in range(4): u,v=x+4.2*math.cos(a),y+4.2*math.sin(a); d.line((x,y,u,v),fill=(30,8,12) if s<3 else q,width=2 if s<2 else 1); x,y=u,v; a+=r.uniform(-.7,.7)
        [d.rectangle((18+z*8,54,22+z*8,57),fill=q if z<=l else (44,40,56)) for z in range(4)]
    elif kind=='type':
        q=dict(none=(70,74,90),normal=(120,130,255),hostile=(255,130,60),shattered=(90,220,255),corrupted=(230,70,230))[l]; in_dial(i,lambda u,v,m:mix((8,8,16),q,.28-.01*m)); r=random.Random(l)
        if l=='none': d.rectangle((24,30,39,33),fill=(110,116,130)); return i
        if l=='hostile':
            for z in range(8): a=(z+t)*TAU/8; at=lambda r,b:(31.5+r*math.cos(b),31.5+r*math.sin(b)); poly(d,q,at(8,a-.3),at(14+2*(z%2),a),at(8,a+.3))
        if l=='corrupted': [d.rectangle((x,y,x+3,y+3),fill=q if r.random()<.6 else (8,8,16)) for x in range(18,45,4) for y in range(18,45,4) if math.hypot(x-30,y-30)<14 and (r.random()+(k//2)*.25)%1<.6]; ball(d,31.5,31.5,6,q); return i
        ball(d,31.5,31.5,9,q); ball(d,29.5,29.5,5,lit(q,.4))
        if l=='normal': in_dial(i,lambda u,v,m:lit(q,-.35) if m<9 and abs(v-2)<1.4 and (u/18+t)%1<.55 else None)
        if l=='shattered':
            [d.line(z,fill=(8,8,16),width=2) for z in ((31,20,29,31),(29,31,36,43),(29,31,20,34),(31,25,43,27))]
            for z in range(4): a=z*TAU/4+.6; m=12.5+1.5*math.sin(TAU*(t+z*.25)); x,y=31.5+m*math.cos(a),31.5+m*math.sin(a); poly(d,lit(q,.2),(x-2,y),(x+1,y-2),(x+2,y+2))
    else:
        h=list(HUES.values()); on=l>=0; i.alpha_composite(dial()); d=ImageDraw.Draw(i); in_dial(i,lambda u,v,m:None if m<11 else lit(h[int((math.atan2(u,-v)/TAU*12+.5)%12)],0 if on else -.6))
        if on: a=l*TAU/12-TAU/4; at=lambda r,b:(31.5+r*math.cos(b),31.5+r*math.sin(b)); ball(d,31.5,31.5,7,h[l]); ball(d,29.5,29.5,2.5,lit(h[l],.6)); poly(d,WHITE,at(17,a),at(8,a-.5),at(8,a+.5))
        else: d.rectangle((27,30,36,32),fill=(110,116,130))
    return i
def drain(k=None):
    """The hatch that lets experience out: a funnel, and with k, of 8, the drops that fall from it."""
    if k is None: i=dial(); d=ImageDraw.Draw(i); poly(d,(120,126,140),(20,21),(43,21),(35,32),(35,37),(28,37),(28,32)); d.line((20,21,43,21),fill=(196,202,214)); return i
    i=new(64); d=ImageDraw.Draw(i); q=(130,240,60); d.rectangle((24,19,39,20),fill=q)
    for s in (0,.5): y=39+((k/8+s)%1)*8; ball(d,31.5,y,1.8,q); d.point((31,y-1),fill=WHITE)
    return i
# ---- what you wear and hold
PACKS=dict(leather=(150,92,60),copper=(120,112,136),iron=(206,214,216),gold=(255,210,90),diamond=(255,120,50),netherite=(50,170,160))   # in Monifactory leather, leadstone, hardened, reinforced, signalum and resonant
def fitting(name,shape,w,h):
    """A piece of metal on a backpack, or None while its step has none. Every step has more: buckles, a lock, plates on the lower and the upper corners, a rim along the lid and lights."""
    n,c=list(PACKS).index(name),PACKS[name]
    if n<dict(strap=0,buckle=0,lock=1,low=2,top=3,rim=4,light=5)[shape]: return
    i=new(1).resize((w,h)); d=ImageDraw.Draw(i)
    if shape=='light': d.rectangle((0,0,w-1,h-1),fill=(150,255,240)); d.rectangle((0,0,w-1,0),fill=WHITE); return i
    rbox(d,0,0,w-1,h-1,c if shape!='strap' or n else lit((168,112,74),-.12),.4)
    if shape=='strap' and n==5: d.line((w//2,1,w//2,h-2) if h>=w else (1,h//2,w-2,h//2),fill=(110,240,220))
    if shape=='strap' and 1<n<5: [d.point(z,fill=lit(c,.65)) for z in ([(w//2,y) for y in range(3,h-2,6)] if h>=w else [(x,h//2) for x in range(3,w-2,6)])]
    if shape=='buckle' and h>5: d.rectangle((1,h//2-2,w-2,h//2+1),fill=lit(c,-.55)); n>2 and d.rectangle((1,h//2-1,w-2,h//2),fill=GOLD if n>3 else WHITE)
    if shape=='lock' and min(w,h)>9: d.rectangle((3,3,w-4,h-4),fill=lit(c,-.55)); n>1 and d.rectangle((5,5,w-6,h-6),fill=(0,0,(206,226,236),(255,250,220),(255,230,120),(150,255,240))[n])
    if shape in ('low','top') and min(w,h)>8: d.rectangle((w//2-1,h//2-1,w//2,h//2),fill=lit(c,.6)); d.rectangle((w//2,h//2+1,w//2+1,h//2+1),fill=lit(c,-.5))
    return i
PIECES=[('low',(2.8,0,4.8),(4.6,1.8,6.6)),('low',(11.4,0,4.8),(13.2,1.8,6.6)),('low',(2.8,0,9.4),(4.6,1.8,11.2)),('low',(11.4,0,9.4),(13.2,1.8,11.2)),   # what we add to the model of a backpack
    ('top',(3.1,11.8,4.6),(4.6,13.4,6.2)),('top',(11.4,11.8,4.6),(12.9,13.4,6.2)),('top',(3.1,11.8,9.3),(4.6,13.4,10.9)),('top',(11.4,11.8,9.3),(12.9,13.4,10.9)),
    ('rim',(5.5,8.1,4.6),(10.5,9.4,4.9)),('lock',(6.75,2.5,2.7),(9.25,5.4,3.02)),('light',(7.6,10.2,4.65),(8.4,12.4,4.8))]
def backpack_model(j):
    """Its model with our pieces, whose pictures lie in the empty right half of the clips; and where each picture is drawn: what it is, x, y, width and height of 128."""
    at,l,x,y=[],[],64,24
    for e in j['elements']:   # straps and buckles, where they are
        for f in e['faces'].values():
            a,b,u,v=f['uv']
            if f['texture']=='#clips' and a!=u: at.append(('buckle' if min(b,v)>=7 and max(a,u)<=1 else 'strap',*(round(8*z) for z in (min(a,u),min(b,v),abs(u-a),abs(v-b)))))
    size={}
    for shape,p,q in PIECES:
        faces={}
        for f,(w,h) in dict(north=(0,1),south=(0,1),east=(2,1),west=(2,1),up=(0,2),down=(0,2)).items():
            s=(shape,*(max(2,round(8*(q[z]-p[z]))) for z in (w,h)))
            if s not in size:
                if x+s[1]>128: x,y=64,y+24
                size[s]=(x,y); at.append((shape,x,y,*s[1:])); x+=s[1]
            a,b=size[s]; faces[f]={'uv':[a/8,b/8,(a+s[1])/8,(b+s[2])/8],'texture':'#clips'}
        l.append({'from':p,'to':q,'faces':faces,**({'forge_data':{'block_light':15,'sky_light':15}} if shape=='light' else {})})
    return {**j,'elements':j['elements']+l},at+[('strap',48,0,20,4),('strap',48,4,32,4),('strap',48,12,8,4),('buckle',0,64,4,8),('buckle',4,64,4,8)]
def clips(name,at):
    i=new(128)
    for shape,x,y,w,h in at: o=fitting(name,shape,w,h); o and i.paste(o,(x,y))
    return i
def worn_clips(old):
    """On your back all steps share one picture, with three rows for each: they get the metals they have here."""
    i=old.convert('RGBA'); p=i.load()
    for n,c in enumerate(PACKS.values()):
        for x in range(28):
            for y in range(29+3*n,32+3*n):
                if n and p[x,y][3]: p[x,y]=lit(c,.35-.35*(31+3*n-y)-(.25 if x>13 else 0))+(255,)
    return i
HOOKS=dict(wood=((158,110,64),1),iron=((206,212,222),2),diamond=((96,226,232),4),red=((230,50,50),3),blaze=((255,180,50),2),ender=((150,80,220),1))   # of Rehooked: how many you can really throw
def hook(name):
    """As many hooks as you can throw; the red one, which lets you fly, has wings, and the two fast ones leave sparks."""
    c,m=HOOKS[name]; i=new(); d=ImageDraw.Draw(i); s=(0,0,14,10,7.6)[m]
    for z in range(m):
        x=round(15.5+(z-(m-1)/2)*s); t=6 if m>2 and z in (0,m-1) else 3; w=1 if m>1 else 2; r=(0,8,5,4,3)[m]; d.rectangle((x-w+1,t+3,x+w-(w>1),24),fill=c); d.line((x-w+1,t+3,x-w+1,24),fill=lit(c,.45)); poly(d,lit(c,.25),(x+.5,t-2),(x-w-1,t+4),(x+w+2,t+4))
        for a in range(0,181,6): u=round(x+r*math.cos(math.radians(a))); v=round(t+5+r*.9*(1-math.sin(math.radians(a)))); d.rectangle((u,v,u+(m<3),v+(m<3)),fill=lit(c,.2 if a>90 else -.2))
    a=6 if m>1 else 12; d.rectangle((a,24,31-a,26),fill=lit(c,-.3)); d.line((a,24,31-a,24),fill=lit(c,.2)); d.arc((13,26,18,31),0,360,fill=(170,176,188))
    if name=='red': [poly(d,(250,240,236),(15.5+s*7,20),(15.5+s*15,14),(15.5+s*13,22)) for s in (-1,1)]
    if name in ('blaze','ender'): [d.point(z,fill=(255,230,150) if name=='blaze' else (230,170,255)) for z in ((3,6),(28,9),(4,17),(27,3),(29,18),(2,27),(28,27))]
    return edged(i)
WANDS=dict(stone=(150,152,160),iron=(220,224,232),diamond=(96,226,232),infinity=None)
def wand(name):
    """A Construction Wand: a bigger head and more blocks around it with every step, for it places more."""
    n,c=list(WANDS).index(name),WANDS[name]; i=new(); d=ImageDraw.Draw(i); block=lambda x,y:rbox(d,x,y,x+4,y+4,(176,134,82) if n<3 else rainbow((x+y)/30),.45)
    for k in range(16): d.rectangle((3+k,27-k,5+k,29-k),fill=(GOLD if n>1 else (150,156,168)) if k in (1,6,14) else lit((132,92,54) if n<2 else (70,64,84),.2-.02*k))
    for x in range(32):
        for y in range(32):
            u,v=x-22,y-9
            if abs(u)+abs(v)<=6+n*.7: i.putpixel((x,y),lit(c or rainbow((x-y)/24),.35-.05*(u+v))+(255,))
    [block(*z) for z in ((24,22),(18,25),(26,15),(12,25))[:n+1]]; n>2 and [block(*z) for z in ((3,3),(9,3),(3,9))]; return edged(i)
def wand_core(): i=new(); d=ImageDraw.Draw(i); poly(d,(30,32,40),(22,5),(26,9),(22,13),(18,9)); poly(d,WHITE,(22,6),(25,9),(22,12),(19,9)); return i   # the game gives it the colour of the core in the wand
LASERS=dict(item=ITEMS,fluid=FLUIDS,redstone=(236,54,46))
def laser_card(q,dark=False): i=new(); d=ImageDraw.Draw(i); d.rounded_rectangle((5,2,26,26),3,fill=q if dark else lit(q,-.15)); d.rounded_rectangle((7,4,24,24),2,fill=(46,50,60) if dark else (232,236,244)); dark or (d.line((8,4,23,4),fill=WHITE),d.rectangle((5,24,26,26),fill=lit(q,-.3)),d.rectangle((8,18,23,22),fill=(40,44,54))); [d.rectangle((x,27,x+1,30),fill=GOLD) for x in range(7,26,4)]; return edged(i)
def laser_sign(q,mode):
    """What a card of LaserIO does: put in, take out, keep in stock or watch."""
    i=new(); d=ImageDraw.Draw(i); k=(40,44,54)
    if mode=='insert': poly(d,q,(15.5,16),(10,10),(21,10)); d.rectangle((14,6,17,10),fill=q)
    if mode=='extract': poly(d,q,(15.5,6),(10,12),(21,12)); d.rectangle((14,12,17,16),fill=q)
    if mode=='stock': [rbox(d,9+x*5,12-y*5,13+x*5,16-y*5,q,.4) for x,y in ((0,0),(1,0),(2,0),(0,1),(1,1))]
    if mode=='sensor': poly(d,k,(8,11),(12,7),(19,7),(23,11),(19,15),(12,15)); ball(d,15.5,11,3.4,q); d.point((14,10),fill=WHITE)
    return i
def laser_channel(): i=new(); ImageDraw.Draw(i).rectangle((9,19,22,21),fill=WHITE); return i   # coloured by the game
def overclocker(node):
    q=((255,200,60),(70,214,226))[node]; i=laser_card(q,True); d=ImageDraw.Draw(i); node and d.arc((8,6,23,21),0,360,fill=lit(q,-.3)); [poly(d,q,(x,7),(x+5,13.5),(x,20),(x+2.5,20),(x+7.5,13.5),(x+2.5,7)) for x in ((12,) if node else (8,14))]; return i
SUITS=dict(space=((232,236,244),(255,160,60)),netherite=((84,72,82),(255,120,60)),jet=((196,40,50),(90,220,255)))
def suit(name,piece):
    """The space suits of Ad Astra as items: white, then dark with armour, then red with jets."""
    k,(c,q)=list(SUITS).index(name),SUITS[name]; i=new(); d=ImageDraw.Draw(i); g=(112,118,132)
    if piece=='helmet':
        d.rounded_rectangle((5,4,26,25),7,fill=lit(c,-.1)); d.rounded_rectangle((6,4,24,22),7,fill=lit(c,.15)); d.rounded_rectangle((9,9,22,20),4,fill=(24,30,44)); d.rounded_rectangle((10,10,21,18),4,fill=q); d.line((12,11,15,11),fill=lit(q,.7)); d.line((11,12,11,14),fill=lit(q,.7)); rbox(d,8,25,23,28,g,.4); k and [rbox(d,x,12,x+2,18,g,.4) for x in (4,25)]
        if k>1: [d.rectangle((x,13,x+1,17),fill=q) for x in (4,26)]; d.rectangle((14,1,17,5),fill=lit(c,.2))
    if piece=='suit':
        rbox(d,9,6,22,27,c,.3); [(rbox(d,x,7,x+4,20,lit(c,-.1),.3),rbox(d,x,19,x+4,22,g,.4)) for x in (4,23)]; rbox(d,11,12,20,18,(44,48,58),.2); [d.rectangle((12+z*3,14,13+z*3,16),fill=l) for z,l in enumerate(((255,80,70),(255,210,80),(100,230,120)))]; d.rectangle((9,22,22,24),fill=q if k else g); d.rectangle((12,4,19,6),fill=g)
        k and [rbox(d,x,5,x+6,9,lit(c,.15),.45) for x in (3,22)]; k>1 and [(rbox(d,x,18,x+2,26,g,.4),poly(d,q,(x,27),(x+2,27),(x+1,30))) for x in (1,28)]
    if piece=='pants':
        rbox(d,8,4,23,9,c,.3); [rbox(d,x,9,x+6,27,c,.3) for x in (8,17)]; d.rectangle((8,4,23,5),fill=g); d.rectangle((14,4,17,6),fill=q); [rbox(d,x,15,x+6,19,lit(c,.2) if k<2 else g,.45) if k else d.line((x,17,x+6,17),fill=lit(c,-.25)) for x in (8,17)]; k>1 and [d.rectangle((x,16,x+2,18),fill=q) for x in (10,19)]
    if piece=='boots':
        for s in (0,1): x=6+s*12; rbox(d,x+1,8,x+7,21,c,.3); rbox(d,x-1+s,19,x+8+s,24,c,.3); rbox(d,x-2+s,25,x+9+s,27,g,.4); d.rectangle((x+1,11,x+7,12),fill=q if k else g); k and rbox(d,x+1,17,x+8,19,lit(c,.25),.4); k>1 and poly(d,q,(x+2,28),(x+6,28),(x+4,31))
    return edged(i)
def gas_tank(big):
    i=new(); d=ImageDraw.Draw(i); c,q=(206,212,222),(100,226,160); h,t=(8,4) if big else (5,7)
    for x in range(16-h,16+h): d.line((x,t+1-(17-h<x<14+h),x,28),fill=lit(c,.55*math.cos(((x-15.5+h)/(2*h)-.28)*math.pi*1.25)-.14))
    d.rectangle((14,t-3,17,t),fill=(110,116,130)); d.rectangle((11,t-3,20,t-2),fill=(232,70,60)); [d.rectangle((16-h,y,15+h,y+1),fill=q) for y in ((10,24) if big else (12,))]; y=13+2*(not big); rbox(d,12,y,19,y+8,(24,28,36),.2); d.rectangle((13,y+3,18,y+7),fill=q); big and [rbox(d,x,12,x+1,24,(110,116,130),.4) for x in (5,25)]; return edged(i)
def star(name,k):
    """In 8 pictures: a Quantum Star with 4 rays that twinkle, a Gravi Star with 8, the Heart Of A Universe, whose colours stream outwards, and a neutron star, whose two beams turn."""
    i=new(); d=ImageDraw.Draw(i); t=k/8; m={'quantum':4,'gravi':8}.get(name); c=dict(quantum=(200,206,224),gravi=(70,140,230),heart=(255,110,190),neutron=(150,190,255))[name]; w=1+.1*math.sin(TAU*t)
    for x in range(32):
        for y in range(32):
            u,v=x-15.5,y-15.5; r=math.hypot(u,v); q=None
            if m:
                a=math.atan2(u,-v)/TAU*m; ray=lambda s:(abs(((a+s)%1)-.5)*2)**2.2
                if r<max(4+10.5*w*ray(0),3.5+(6 if m>4 else 0)*(2-w)*ray(.5)): q=mix(WHITE,lit(c,.1-(u+v)/60),min(1,max(0,r-1.5)/6))
            elif name=='neutron':
                e=math.hypot(u*.93+v*.37,(v*.93-u*.37)*3); b=abs((math.atan2(v,u)/math.pi-t+.5)%1-.5)*math.pi*r
                if r<6.2: q=mix(WHITE,c,max(0,r-2)/4.5)
                elif b<1.7*(1-r/18)+.3 and r<15: q=mix(WHITE,(160,110,255),r/15)
                elif 9<e<13.5: q=mix((255,170,90),c,(e-9)/4.5)
            else:
                X,Y=u/11.5,(1.2-v)/11.5; f=(X*X+Y*Y-1)**3-X*X*Y**3
                if f<0: q=mix(rainbow(min(1,(-f)**.33)*.9+.1+t),WHITE,max(0,1-r/6))
            if q: i.putpixel((x,y),q+(255,))
    if name=='heart': r=random.Random(4); [d.point((r.randint(8,23),r.randint(9,20)),fill=WHITE) for _ in range(9)]
    return edged(i)
# ---- the upgrades of Sophisticated Storage and Backpacks: a clear sign on wood or leather. What is Advanced or works by itself has a gold frame and lights
S,CHEST=(206,212,222),(176,120,66)
def flame(d,c,q): poly(d,c,(15.5,6),(21,14),(20,21),(11,21),(10,14)); poly(d,q,(15.5,11),(18.5,16),(17.5,21),(13.5,21),(12.5,16)); d.rectangle((9,22,22,23),fill=S)
def drop(d,c): ball(d,15.5,17.5,5.6,c); poly(d,c,(15.5,6),(10.6,15.5),(20.4,15.5)); d.arc((12,14,19,21),120,200,fill=lit(c,.7))
def flask(d,c): d.rectangle((14,6,17,11),fill=(210,230,244)); d.rectangle((13,5,18,6),fill=(150,104,60)); ball(d,15.5,17,6.4,(210,230,244)); d.chord((10,11.5,21,22.5),0,180,fill=c); d.point((13,14),fill=WHITE)
def arrow(d,c,x,y,up): s=-1 if up else 1; poly(d,c,(x,y+4*s),(x-4.5,y-s),(x+4.5,y-s)); d.rectangle((x-1,min(y-s,y-5*s),x+1,max(y-s,y-5*s)),fill=c)
def chest(d,y=17): rbox(d,8,y,23,24,CHEST,.45); d.line((8,y+3,23,y+3),fill=lit(CHEST,-.5)); d.rectangle((15,y+2,16,y+4),fill=GOLD)
def loops(d,c): [d.arc((x,11,x+9,20),0,360,fill=c,width=2) for x in (6,16)]; d.rectangle((14,14,17,17),fill=c)
def ingot(d,x,y,c): poly(d,c,(x+2,y),(x+10,y),(x+12,y+4),(x,y+4)); d.line((x+2,y,x+10,y),fill=lit(c,.5))
def handle_of(d,*l): d.line(l,fill=(146,100,58),width=2)
SIGNS=dict(
    pickup=lambda d:(arrow(d,(120,232,120),15.5,11,False),d.line((9,15,9,22),fill=S,width=2),d.line((22,15,22,22),fill=S,width=2),d.rectangle((9,21,23,23),fill=S)),
    filter=lambda d:(poly(d,(120,190,255),(8,8),(23,8),(17,16),(17,23),(14,21),(14,16)),d.line((8,8,23,8),fill=(200,228,255))),
    magnet=lambda d:(d.arc((8,6,23,21),180,360,fill=(232,60,52),width=4),[(d.rectangle((x,13,x+3,18),fill=(232,60,52)),d.rectangle((x,18,x+3,22),fill=WHITE)) for x in (8,20)]),
    feeding=lambda d:(ball(d,14.5,13.5,6,(196,104,56)),ball(d,12.5,11.5,2.5,(236,160,100)),d.line((18,18,23,23),fill=(244,236,220),width=2),ball(d,23.5,22,1.4,(244,236,220)),ball(d,22,23.5,1.4,(244,236,220))),
    compacting=lambda d:([rbox(d,*z,S,.4) for z in ((8,7,23,9),(8,22,23,24))],poly(d,(255,170,60),(15.5,14),(12,10),(19,10)),poly(d,(255,170,60),(15.5,17),(12,21),(19,21)),[rbox(d,x,14,x+2,17,(255,210,90)) for x in (9,20)]),
    compression=lambda d:([poly(d,(255,170,60),(15.5-3*a,15.5-3*b),(15.5-8*a,15.5-4*b),(15.5-4*a,15.5-8*b)) for a in (-1,1) for b in (-1,1)],rbox(d,13,13,18,18,(255,210,90),.45)),
    void=lambda d:([ball(d,15.5,15.5,r,z) for r,z in ((8.5,(120,60,190)),(7,(50,20,90)),(5,(20,8,40)),(2,(4,2,10)))],d.arc((9,9,22,22),200,320,fill=(220,170,255))),
    jukebox=lambda d:([ball(d,15.5,15.5,r,z) for r,z in ((8.5,(20,22,28)),(6.5,(44,48,58)),(3.5,(232,70,60)),(1,WHITE))],d.arc((9,9,22,22),200,260,fill=(150,156,168))),
    alchemy=lambda d:flask(d,(230,80,200)),
    pump=lambda d:drop(d,FLUIDS),
    xp_pump=lambda d:(drop(d,(120,226,60)),d.point((15,17),fill=(236,255,170))),
    hopper=lambda d:(poly(d,(104,110,124),(8,8),(23,8),(20,16),(11,16)),d.rectangle((13,16,18,19),fill=(84,90,104)),d.rectangle((14,20,17,23),fill=(104,110,124)),d.line((8,8,23,8),fill=S),d.rectangle((11,9,20,10),fill=(40,44,54))),
    smelting=lambda d:flame(d,(255,130,40),(255,220,100)),
    blasting=lambda d:(flame(d,(70,140,255),(206,236,255)),ingot(d,9,20,(255,170,80))),
    smoking=lambda d:(flame(d,(196,92,40),(255,170,70)),[ball(d,x,y,z,(196,198,204)) for x,y,z in ((9,14,1.6),(10,9,2.2),(22,12,1.6),(21,7,2.2))]),
    crafting=lambda d:[rbox(d,8+x*5,8+y*5,12+x*5,12+y*5,(206,150,80) if (x+y)%2==0 else (120,84,50),.4) for x in range(3) for y in range(3)],
    stonecutter=lambda d:(rbox(d,8,17,23,24,(130,134,142),.4),[poly(d,S,*((15.5+r*math.cos(a+b),13+r*math.sin(a+b)) for r,b in ((4,-.3),(7.5,0),(4,.3)))) for a in (z*TAU/8 for z in range(8))],ball(d,15.5,13,5,S),ball(d,15.5,13,1.5,(70,74,84)),d.rectangle((14,18,17,24),fill=(70,74,84))),
    anvil=lambda d:(poly(d,(96,100,112),(7,9),(24,9),(22,14),(18,15),(18,19),(22,23),(9,23),(13,19),(13,15),(9,14)),d.line((7,9,24,9),fill=(170,176,190)),d.line((9,23,22,23),fill=(60,64,74))),
    smithing=lambda d:(handle_of(d,10,21,19,12),poly(d,S,(15,9),(18,6),(24,12),(21,15)),ingot(d,9,20,(120,220,230))),
    battery=lambda d:(rbox(d,10,8,21,24,(70,76,90),.4),d.rectangle((13,6,18,7),fill=S),poly(d,(255,220,70),(17,10),(12,17),(15,17),(14,22),(19,15),(16,15))),
    tank=lambda d:(rbox(d,9,7,22,24,S,.4),d.rectangle((11,9,20,22),fill=(30,40,54)),d.rectangle((11,14,20,22),fill=FLUIDS),d.line((11,14,20,14),fill=(190,226,255)),d.line((12,10,12,20),fill=(226,240,250))),
    refill=lambda d:(rbox(d,8,15,23,24,(60,64,76),.3),rbox(d,11,17,14,22,(255,210,90),.45),rbox(d,17,17,20,22,(255,210,90),.45),d.rectangle((14,6,17,13),fill=(120,232,120)),d.rectangle((12,8,19,11),fill=(120,232,120))),
    restock=lambda d:(chest(d),arrow(d,(120,232,120),15.5,10,True)),
    deposit=lambda d:(chest(d),arrow(d,ITEMS,15.5,11,False)),
    tool_swapper=lambda d:(handle_of(d,9,22,19,12),d.arc((11,6,25,20),265,365,fill=S,width=3),handle_of(d,22,22,19,19),d.line((9,9,18,18),fill=(120,220,230),width=3),d.line((15,20,20,15),fill=GOLD,width=2)),
    everlasting=lambda d:(poly(d,GOLD,(15.5,6),(23,9),(22,17),(15.5,24),(9,17),(8,9)),poly(d,(60,110,200),(15.5,9),(20.5,11),(20,16),(15.5,21),(11,16),(10.5,11)),d.line((13,14,15,17),fill=WHITE,width=2),d.line((15,17,19,12),fill=WHITE,width=2)),
    inception=lambda d:[rbox(d,z,z+1,31-z,31-z,q,.45) for z,q in ((7,(168,112,74)),(10,(206,146,96)),(13,(255,196,130)))],
    infinity=lambda d:loops(d,(255,90,70)),survival_infinity=lambda d:loops(d,(200,130,255)),
    alchemy_bench=lambda d:flask(d,(90,220,110)),
    botanist_workbench=lambda d:(poly(d,(80,200,90),(8,22),(9,12),(16,7),(24,7),(23,15),(18,21)),d.line((8,23,20,11),fill=(200,250,190))),
    carpenters_table=lambda d:([rbox(d,8,y,23,y+4,(206,150,80),.4) for y in (13,19)],poly(d,S,(8,7),(20,7),(20,11),(8,11)),[d.point((x,12),fill=S) for x in range(8,20,2)],d.rectangle((20,6,24,11),fill=(146,100,58))),
    glassblower=lambda d:(rbox(d,8,8,23,23,(190,230,244),.4),d.rectangle((10,10,21,21),fill=(110,190,226)),d.line((11,16,16,11),fill=WHITE,width=2),d.line((13,20,20,13),fill=WHITE)),
    loom_table=lambda d:[d.rectangle((8+x*4,8+y*4,11+x*4,11+y*4),fill=((230,70,70),(255,210,80),(80,160,240))[(x+y)%3]) for x in range(4) for y in range(4)],
    mason_table=lambda d:(d.rectangle((8,8,23,23),fill=(96,70,64)),[d.rectangle((max(8,x),y,min(23,x+6),y+3),fill=(196,96,76)) for y,s in ((8,0),(13,4),(18,0)) for x in range(8-s,24,8)]),
    tinkering_table=lambda d:([poly(d,S,*((15.5+r*math.cos(a+b),15.5+r*math.sin(a+b)) for r,b in ((6,-.3),(9,-.18),(9,.18),(6,.3)))) for a in (z*TAU/8 for z in range(8))],ball(d,15.5,15.5,6.5,S),ball(d,15.5,15.5,3,(236,54,46))),
    upgrade_base=lambda d:[(ball(d,x,y,1.6,(70,74,84)),d.point((x,y),fill=S)) for x in (9,22) for y in (9,22)],
    **{f'stack_downgrade_tier_{n}':lambda d,n=n:(rbox(d,9,7,22,13,(186,132,82),.45),d.rectangle((14,7,17,13),fill=(238,212,150)),[poly(d,(236,70,60),(x,22),(x-2,17),(x+2,17)) for x in ((15,),(11,19),(9,15,21))[n-1]]) for n in (1,2,3)})
def upgrade(name,wood):
    best=name.startswith(('advanced_','auto_')) or 'infinity' in name; q=(96,72,42) if wood else (112,48,30); i=new(); d=ImageDraw.Draw(i); rbox(d,3,3,28,28,GOLD if best else (150,156,168),.45); d.rectangle((5,5,26,26),fill=lit(q,-.35)); d.rectangle((6,6,25,25),fill=q); [d.line((6,y,25,y),fill=lit(q,-.2)) for y in ((12,19) if wood else ())]
    if not wood: [d.point((x,y),fill=lit(q,.4)) for z in range(7,26,3) for x,y in ((z,6),(z,25),(6,z),(25,z))]
    best and [d.rectangle((x,y,x+1,y+1),fill=(120,240,255)) for x in (4,26) for y in (4,26)]; SIGNS[name.removeprefix('advanced_').removeprefix('auto_')](d); return edged(i)
# ---- where all of this goes, one function for each mod or kind
block=lambda c,edge=0,soft=.05:skin(c,edge,soft).resize((64,64),Image.NEAREST)
def microverse(p):
    """Microverse Projectors, a universe for each, and the Micro Miners sent into them."""
    for n in UNIVERSES:
        f='monilabs:block/machines/projectors/'+n; run=[universe(n,k) for k in range(24)]; idle=each(universe(n,0,False),machines.dull)
        p.put(f,idle); p.glow(f+'_active',run[0],film([lit_part(i) for i in run]),moves(4)); p.put(f+'_icon',lit_part(run[0])); machines.halted(p,f,idle)
    U='kubejs:item/microverse/'
    for n,looks in MINERS.items():
        p.put(f'{U}miner/microminer_t{n}',*(film([miner(*looks,k) for k in range(8)]),moves(3)) if n=='12' else (miner(*looks),))
        if n in ('2half','3half','4half','6','7','8'): p.put(f'{U}miner/microminer_t{n}_damaged',miner(*looks,broken=True))
    for k,n in enumerate(('basic_mining_laser','reinforced_mining_laser','supercharged_laser_array')): p.put(f'{U}component/{n}',mining_laser(k))
    for k,n in enumerate(('basic','advanced','elite')): p.put(f'{U}kit/{n}_drilling_kit',drilling_kit(k))
    for k,n in enumerate(('basic_micro_miner_guidance_system','advanced_micro_miner_guidance_system')): p.put(f'{U}component/{n}',navigator(k))
    for k,n in enumerate(('universal','extradimensional'),2): p.put(f'{U}component/{n}_navigator',film([navigator(k,f) for f in range(8)]),moves(5))
    for k,n in enumerate(('','hadal_')): p.put(f'{U}component/{n}warp_engine',film([warp_engine(k,f) for f in range(8)]),moves(3))
    for k,n in enumerate(('warp','universal_warp')):
        i=block((52,55,63) if k else (206,212,222))
        for q in ('core','controller'): p.put(f'kubejs:block/microverse/component/{n}_{q}',film([warp(k,q!='core',i,m) for m in range(8)]),moves(3,True))
def gear(p):
    """Fluid Cells, jetpacks, prospectors, magnets, chests and tanks for one thing, Monifactory's money and its fuel."""
    I='gtceu:item/'
    for n in CELLS:
        for k,i in zip(('base','overlay','cover'),fluid_cell(n)): p.put(f'{I}{n}/{k}',i)
        j=p.read(I+n); j['textures']['cover']=f'{I}{n}/cover'; p.model(I+n,{**j,'cover_is_mask':False})
    n=I+'liquid_fuel_jetpack'; j=p.read(n); del j['textures']['cover']; p.model(n,j)
    for k,i in zip(('base','overlay'),jetpack(0)): p.put(f'{n}/{k}',i)
    for k in range(8): p.put(f'{I}electric_jetpack/{k+1}',jetpack(1,k)[0])
    p.put(I+'advanced_electric_jetpack',jetpack(2)[0])
    for k,t in enumerate(('LV','HV','LuV')): p.put(f'{I}prospector.{t.lower()}',film([prospector(k,p.hull(t),f) for f in range(8)]),moves(4))
    for k,t in enumerate(('lv','hv')): p.put(f'{I}{t}_item_magnet',magnet(k))
    for n in COINS: p.put('kubejs:item/coins/monimoney/'+n,coin(n))
    for k,t in enumerate(TIERS[1:14],1):   # the sides of Super and Quantum Chests and Tanks, and the top of Item Collectors
        for n in ('chest','tank'):
            f=f'machines/vault/{n}_{t}'.lower(); i,g=vault(t,LABEL[t],n=='tank'); p.put(f,i)
            if k>4: p.put(f+'_emissive',g)
        if k<5: f=f'machines/item_collector/{t}'.lower(); l=[radar(t,k) for k in range(16)]; p.glow(f,radar(t),film(l),moves(2)); p.put(f+'_icon',l[3])
    for n in CREDITS: p.put(f'gtmutils:item/{n}_credit',credit(n))
    for t in TIERS[1:6]: p.put(f'gtexolegs:item/{t.lower()}_exoskeleton_legs',legs(t,p.hull(t),LABEL[t]))
    for n,f in dict(quantum=I+'quantum_star',gravi=I+'gravi_star',heart='kubejs:item/heart_of_a_universe',neutron='kubejs:item/quasi_stable_neutron_star').items():
        p.put(f,film([star(n,k) for k in range(8)]),moves(4))
def colours(p):
    """Naquadah fuel, the thrusters of jetpacks (KubeJS colours their first four layers, so ours is the fifth) and what is made of colours."""
    f='kubejs:item/lines/naquadah_fuel/'
    for n in RODS:
        l=[rod(n,k) for k in range(8 if 'hot' in n else 1)]; p.put(f+n,film(l),moves(4) if l[1:] else None)
        if n[0]!='e': p.model('kubejs:item/'+n,flat(f+n))
    for n,c,g in (('unsintered_naquadah_fuel_pellet',(92,84,96),None),('naquadah_fuel_pellet',(58,64,62),(90,210,110)),('depleted_naquadah_fuel_pellet',(104,88,64),None)):
        p.put(f+n,pellet(c,g)); p.model('kubejs:item/'+n,flat(f+n))
    for n in THRUSTERS:
        f='kubejs:item/microverse/component/thruster/'+n; p.put(f,thruster(n)); p.model(f'kubejs:item/{n}_thruster',flat(*['gtceu:block/void']*4,f))
    f='kubejs:item/lines/prismac/'
    for k,n in enumerate(('0_blank','1_red','2_yellow','3_green','4_cyan','5_blue','6_prismatic','7_orange','8_lime','9_teal','a_azure','b_indigo')):
        p.put(f'{f}infinity/core/{n}_core',prism(k))
    p.put(f+'infinity/core/c_supercritical_prismatic_core',film([prism(12,m) for m in range(8)]),moves(3))
    p.put(f+'capacitor/chromatic_capacitor_empty',chroma('empty'))
    for n in ('red','yellow','green','cyan','blue','magenta'): p.put(f'{f}capacitor/chromatic_capacitor_{n}',film([chroma(n,k) for k in range(8)]),moves(3))
def tables(p):
    """The tables of Extended Crafting, each with its own edge, and their parts; and Package Crafters like those tables."""
    X=p.jar('ExtendedCrafting'); E='extendedcrafting:block/'; iron=block(IRON); p.put(E+'table_iron',iron)
    for n in TABLES:
        edge=f'{E}{n}_table_edge'; p.put(edge,table_side(n,iron)); p.put(f'{E}{n}_table_top',film([table_top(n,iron,f) for f in (0,.22)]),moves(30,True))
        for k in ('','auto_'):
            f=f'{E}{n}_{k}table'; j=p.read(f,X); j['textures'].update({'0':E+'table_iron','2':edge,'3':edge,'particle':E+'table_iron'}); p.model(f,j)
    for n in PARTS: p.put(f'extendedcrafting:item/{n}_component',component(n)); p.put(f'extendedcrafting:item/{n}_catalyst',catalyst(n))
    # without the mod's own lines on top
    for k in ('component','catalyst'): n='extendedcrafting:item/the_ultimate_'+k; p.model(n,{'parent':'item/generated','textures':{'layer0':n}})
    for n,k in (('advanced',''),('elite',''),('ultimate',''),('epic','ex')):
        f=f'packagedex{k}crafting:block/{n}_crafter_'; p.put(f+'top',film([table_top(n,iron,q) for q in (0,.22)]),moves(30,True))
        p.put(f+'side',crafter_side(n,iron)); p.put(f+'bottom',crafter_bottom(n,iron))
    f='packagedauto:block/'; p.put(f+'machine_bottom',plate(iron,IRON))
    p.model(f+'packager_extension',
        {'parent':'block/cube_bottom_top','textures':{'side':f+'packager_extension_side','top':f+'packager_extension_top','bottom':f+'machine_bottom'}})
    for n in PACKERS:
        p.put(f'{f}{n}_side',packer(n,iron))
        p.put(f'{f}{n}_top',*(film([table_top('basic',iron,q) for q in (0,.22)]),moves(30,True)) if n=='crafter' else (packer(n,iron,'top'),))
def computer(p):
    """The parts of a high-performance computer, in the world and in its window."""
    H='overlay/machine/hpca/'; small='gtceu:gui/widget/hpca/{}_component'; cut=lambda q:over(*q).crop((5,5,59,59))
    for n in ('computation','advanced_computation','active_cooler','bridge','heat_sink','empty'):
        run=[rack(n,k) for k in range(8)]; p.put(H+n,rack(n)[0]); p.put(small.format(n),cut(run[0]))
        if n not in ('heat_sink','empty'): p.glow(f'{H}{n}_active',run[0][0],film([g for _,g in run]),moves({'active_cooler':1,'bridge':3}.get(n,5)))
        if n in BOARDS:
            l=[rack(n,k,True) for k in (0,4)]; p.put(small.format('damaged_'+n),cut(l[0]))
            for q in ('','_active'): p.glow(f"{H}damaged{'_advanced'*(n[0]=='a')}{q}",l[1][0],film([g for _,g in l]),moves(10))
def steps(p):
    """What comes in steps: capacitors, heavy plating, energy cores, rocket parts and upgrades."""
    for k,n in enumerate(('enderio:item/basic_capacitor','enderio:item/double_layer_capacitor','enderio:item/octadic_capacitor','kubejs:item/mod/enderio/compressed_octadic_capacitor','kubejs:item/mod/enderio/double_compressed_octadic_capacitor')):
        p.put(n,capacitor(k))
    for n in PLATING: p.put('kubejs:item/heavy_plating/'+n,film([plating(n,k) for k in range(12)]),moves(4 if n=='infinity' else 6))
    # GregTech's lightning is one for all; ours has the arms of its core
    for n in CORES:
        f=f'kubejs:item/sculk/core/{n}_energy_core'; p.put(f,core(n)); p.put(f+'_lit',film([core(n,k) for k in range(8)]),moves(3))
        p.model(f'kubejs:item/{n}_energy_core',flat(f,f+'_lit'))
    for n in ROCKET: p.put(f'ad_astra:item/{n}_engine',engine(n)); p.put(f'ad_astra:item/{n}_tank',rocket_tank(n))
    for k,n in enumerate(('basic','improved','advanced','ultimate')):
        p.put(f'pipez:item/{n}_upgrade',pipe_upgrade(k)); p.put(f'pipez:item/{n}_upgrade_overlay',clear)
    for n in STACKS:
        if n not in ('tier_1_plus','tier_5'): p.put('sophisticatedbackpacks:item/stack_upgrade_'+n,stack_upgrade(n,False))
        if n!='starter_tier': p.put('sophisticatedstorage:item/stack_upgrade_'+n,stack_upgrade(n,True))
    T='thermal:item/augments/upgrade_augment_'; p.put(T+'anim',clear)
    for k in range(4): p.put(f'{T}{k+1}',augment(k)); p.put(f'{T}{k+1}_lights',film([augment(k,m) for m in range(max(2,k+1))]),moves(8))
    for n,(c,_) in FURNACES.items():   # each with a top of its own
        f=f'ironfurnaces:block/{n}_furnace'; i=block(c,0,.06); p.put(f+'_front',furnace(n,i))
        p.put(f+'_front_on',film([furnace(n,i,k=k) for k in range(12)]),moves(2))
        for k in ('side','top'): p.put(f'{f}_{k}',furnace(n,i,k))
        for k in ('','_on'): p.model(f+k,{'parent':'minecraft:block/orientable','textures':{'top':f+'_top','front':f+'_front'+k,'side':f+'_side'}})
def storage(p):
    """The barrels, chests and shulker boxes of Sophisticated Storage: finer wood, and metal that lies over any wood or dye. And backpacks, which get more metal with every step."""
    S,B=p.jar('sophisticatedstorage'),p.jar('sophisticatedbackpacks'); N='sophisticatedstorage:'; was=lambda n:p.picture(S,N+n)
    sides=('side','top','top_open','bottom'); halves=('','left_','right_')
    for n in 'acacia bamboo birch cherry crimson dark_oak jungle mangrove oak spruce warped'.split():
        c=lit(mean(S.read(at(f'{N}block/{n}_barrel_bottom'))),.1)
        for k in sides: p.put(f'{N}block/{n}_barrel_{k}',barrel(k,c))
        for h in halves: f=f'entity/chest/{h}{n}'; p.put(N+f,chest_wood(was(f),h))
    for q in ('main','accent'):   # what the dye colours: the boards and their rim
        for k in sides:
            f=f"block/barrel_{k.removesuffix('_open')}_tintable_{q}"+'_open'*(k=='top_open')
            if (k,q)!=('top_open','accent'): p.put(N+f,under(barrel(k,(222,226,234)),was(f)))
        for h in halves: f=f'entity/chest/{h}tintable_{q}'; p.put(N+f,under(chest_wood(was(f),h,(222,226,234)),was(f)))
    i=new(64); hoops(ImageDraw.Draw(i),(70,68,72)); p.put(N+'block/barrel_metal_bands',i); i=new(64); handle(ImageDraw.Draw(i))
    p.put(N+'block/barrel_handle',i)
    box=was('entity/shulker_box/no_tint').convert('RGBA')
    [box.alpha_composite(was('entity/shulker_box/tintable_'+q).convert('RGBA')) for q in ('main','accent')]
    full=box.getchannel('A').point(lambda v:255*(v>0)).resize((256,256),0)
    for n in list(METALS)[1:]:
        for k in ('side','top','bottom'): p.put(f'{N}block/{n}_barrel_{k}',barrel_metal(n,k=='side'))
        for h in halves: f=f'entity/chest/{h}{n}_tier'; p.put(N+f,unfolded_metal(n,chest_sides(h),was(f)))
        m=unfolded_metal(n,SHULKER,box); m.putalpha(ImageChops.multiply(m.getchannel('A'),full)); p.put(f'{N}entity/shulker_box/{n}_tier',m)
    for a,b in itertools.combinations(METALS,2): p.put(f'{N}item/{a}_to_{b}_tier_upgrade',step_up(a,b))
    p.put(N+'item/basic_tier_upgrade',first_step())
    for q,mod in ((S,'sophisticatedstorage'),(B,'sophisticatedbackpacks')):   # their upgrades
        for f in q.namelist():
            m=re.fullmatch(rf'assets/{mod}/textures/item/(?:chipped/)?(\w+)\.png',f); n=m and (m[1] if m[1]=='upgrade_base' else m[1].removesuffix('_upgrade'))
            if n and n.removeprefix('advanced_').removeprefix('auto_') in SIGNS: p.put(f,upgrade(n,q is S))
    N='sophisticatedbackpacks:'; f=N+'block/backpack_base'; j,places=backpack_model(p.read(f,B)); p.model(f,j)
    p.put(N+'entity/backpack',worn_clips(p.picture(B,N+'entity/backpack')))
    for n in PACKS: p.put(f'{N}block/{n}_clips',clips(n,places))
def drawers(p):
    """Of Functional Storage, and their upgrades."""
    F=p.jar('functionalstorage'); D='functionalstorage:block/'; case=lambda c:block(c,.12,.05); metal,ender=case(IRON2),case(ENDER)
    for n in DRAWERS: p.put(f'functionalstorage:item/{n}_upgrade',drawer_upgrade(n))
    for n in 'acacia birch cherry crimson dark_oak jungle mangrove oak spruce warped'.split():
        c=lit(mean(F.read(at(f'{D}{n}_side'))),.1); p.put(f'{D}{n}_side',drawer(0,c)); [p.put(f'{D}{n}_front_{k}',drawer(k,c)) for k in (1,2,4)]
    for n in ('compacting_drawer_side','compacting_drawer_top','compacting_drawer_bottom','fluid_side','fluid_top'): p.put(D+n,plate(metal))
    for n in ('fluid_front','fluid_front_2','fluid_front_4'): p.put(D+n,tank_front(metal,p.picture(F,D+n)))
    for n in (1,2,4):   # outside, too, they had the dark picture of their inside
        f=f'{D}fluid_{n}'; j=p.read(f,F); j['textures']['outside']=D+'fluid_side'
        for e in j['elements']:
            for k,(x,edge) in dict(west=(0,0),east=(0,16),down=(1,0),up=(1,16),north=(2,0),south=(2,16)).items():
                if k in e['faces'] and e['to' if edge else 'from'][x]==edge and j['textures'].get(e['faces'][k]['texture'][1:],'').endswith('inner'):
                    e['faces'][k].update(texture='#outside')
        p.model(f,j)
    p.put(D+'fluid_inner',case((44,48,58))); p.put(D+'compacting_drawer_front',press(3,metal)); p.put(D+'simple_compacting_drawer_front',press(2,metal))
    p.put(D+'armory_front',armory(metal))
    p.put(D+'ender_side',plate(ender,ENDER)); p.put(D+'ender_front_1',film([ender_front(ender,k) for k in (0,1)]),moves(30,True))
    for n in ('controller_front','controller_extension'): p.put(D+n,film([controller(metal,n[-5:]=='front',k) for k in range(4)]),moves(12))
    f=D+'simple_compacting_drawer'; j=p.read(f,F); j['textures']['front']=f+'_front'   # it borrowed the picture of the other one, and its upper half twice
    for e in j['elements']:
        q=e['faces'].get('north')
        if e['to'][1]<=7 and q and q['texture']=='#front' and q['uv'][3]<=7: a,b,c,d=q['uv']; q['uv']=[a,b+8,c,d+8]
    p.model(f,j)
def sensors(p):
    """The sensor hatches of MoniLabs."""
    f='monilabs:block/overlay/machine/'; p.put(f+'exp_hatch_draining_base',drain())
    p.put(f+'exp_hatch_draining_emissive',film([drain(k) for k in range(8)]),moves(3))
    for n in ('exp_sensor','stability_hatch','type_hatch'): p.put(f'{f}{n}_base',dial(n[0]=='e'))
    for n,q,l in (('exp_sensor','xp',range(4)),('stability_hatch','stability',range(4)),('type_hatch','type',('normal','hostile','shattered','corrupted'))):
        for m in l: p.put(f'{f}{n}_overlay_{m}',film([reads(q,m,k) for k in range(8)]),moves(4))
    p.put(f+'type_hatch_overlay_none',reads('type','none'))
    for k in range(13): p.put(f'{f}overlay_chroma_sensor_{k}',reads('chroma',k-1))
def carried(p):
    """Hooks, wands, cards of LaserIO and space suits."""
    for n in HOOKS: p.put(f'rehooked:item/{n}_hook',hook(n))
    for n in WANDS: p.put(f'constructionwand:item/{n}_wand',wand(n))
    p.put('constructionwand:item/overlay_core',wand_core()); L='laserio:item/card_'; p.put(L+'channel',laser_channel())
    p.put('laserio:item/logistic_overclocker_card',overclocker(0)); p.put('laserio:item/overclocker_node',overclocker(1))
    for n,c in LASERS.items():
        l=('insert','extract','stock','sensor')[:2 if n=='redstone' else 4]; p.put(L+n,laser_card(c))
        for k,m in enumerate(l):
            j=flat(L+n,f'{L}{n}_{m}',L+'channel'); p.put(f'{L}{n}_{m}',laser_sign(c,m))
            if k==0: j['overrides']=[{'predicate':{'laserio:mode':x},'model':f'{L}{n}_{l[x]}'} for x in range(1,len(l))]
            p.model(L+n+f'_{m}'*(k>0),j)
    for n in SUITS:
        for k in ('helmet','suit','pants','boots'):
            f='ad_astra:item/'+('jet_suit' if (n,k)==('jet','suit') else {'space':'space_','netherite':'netherite_space_','jet':'jet_suit_'}[n]+k)
            p.put(f,suit(n,k))
            if k=='helmet': p.model(f,flat(f))
    p.put('ad_astra:item/gas_tank',gas_tank(False)); p.put('ad_astra:item/large_gas_tank',gas_tank(True))
def place(p): [f(p) for f in (microverse,gear,colours,tables,computer,steps,storage,drawers,sensors,carried)]
