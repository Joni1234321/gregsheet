"""Monifactory's Microverse: the projectors with a universe in each, the Micro Miners sent into them, and what those are made of."""
import machines
from shapes import *
# ---- the projectors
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
def projectors(p):
    for n in UNIVERSES:
        f='monilabs:block/machines/projectors/'+n; run=[universe(n,k) for k in range(24)]; idle=each(universe(n,0,False),machines.dull)
        p.put(f,idle); p.glow(f+'_active',run[0],film([lit_part(i) for i in run]),moves(4)); p.put(f+'_icon',lit_part(run[0])); machines.halted(p,f,idle)
# ---- the miners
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
U='kubejs:item/microverse/'
def miners(p):
    for n,looks in MINERS.items():
        p.put(f'{U}miner/microminer_t{n}',*(film([miner(*looks,k) for k in range(8)]),moves(3)) if n=='12' else (miner(*looks),))
        if n in ('2half','3half','4half','6','7','8'): p.put(f'{U}miner/microminer_t{n}_damaged',miner(*looks,broken=True))
# ---- their lasers, drilling kits, navigators and warp engines, and the blocks of a warp core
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
def components(p):
    for k,n in enumerate(('basic_mining_laser','reinforced_mining_laser','supercharged_laser_array')): p.put(f'{U}component/{n}',mining_laser(k))
    for k,n in enumerate(('basic','advanced','elite')): p.put(f'{U}kit/{n}_drilling_kit',drilling_kit(k))
    for k,n in enumerate(('basic_micro_miner_guidance_system','advanced_micro_miner_guidance_system')): p.put(f'{U}component/{n}',navigator(k))
    for k,n in enumerate(('universal','extradimensional'),2): p.put(f'{U}component/{n}_navigator',film([navigator(k,f) for f in range(8)]),moves(5))
    for k,n in enumerate(('','hadal_')): p.put(f'{U}component/{n}warp_engine',film([warp_engine(k,f) for f in range(8)]),moves(3))
    for k,n in enumerate(('warp','universal_warp')):
        i=block((52,55,63) if k else (206,212,222))
        for q in ('core','controller'): p.put(f'kubejs:block/microverse/component/{n}_{q}',film([warp(k,q!='core',i,m) for m in range(8)]),moves(3,True))
# ---- thrusters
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
def thrusters(p):
    """KubeJS colours their first four layers, so ours is the fifth."""
    for n in THRUSTERS: f=f'{U}component/thruster/{n}'; p.put(f,thruster(n)); p.model(f'kubejs:item/{n}_thruster',flat(*['gtceu:block/void']*4,f))
def place(p): projectors(p); miners(p); components(p); thrusters(p)
