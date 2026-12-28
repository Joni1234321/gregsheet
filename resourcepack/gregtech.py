"""GregTech's things that are no machines, casings, parts or materials: Fluid Cells, what you wear and hold, the sides of Super and Quantum Chests and Tanks, Item Collectors and a computer's parts; and what its add-ons bring."""
from shapes import *
# ---- Fluid Cells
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
I='gtceu:item/'
def cells(p):
    for n in CELLS:
        for k,i in zip(('base','overlay','cover'),fluid_cell(n)): p.put(f'{I}{n}/{k}',i)
        j=p.read(I+n); j['textures']['cover']=f'{I}{n}/cover'; p.model(I+n,{**j,'cover_is_mask':False})
# ---- jetpacks, prospectors and magnets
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
def gear(p):
    n=I+'liquid_fuel_jetpack'; j=p.read(n); del j['textures']['cover']; p.model(n,j)
    for k,i in zip(('base','overlay'),jetpack(0)): p.put(f'{n}/{k}',i)
    for k in range(8): p.put(f'{I}electric_jetpack/{k+1}',jetpack(1,k)[0])
    p.put(I+'advanced_electric_jetpack',jetpack(2)[0])
    for k,t in enumerate(('LV','HV','LuV')): p.put(f'{I}prospector.{t.lower()}',film([prospector(k,p.hull(t),f) for f in range(8)]),moves(4))
    for k,t in enumerate(('lv','hv')): p.put(f'{I}{t}_item_magnet',magnet(k))
# ---- on blocks, over the casing of the tier: the sides of Super and Quantum Chests and Tanks, and the top of Item Collectors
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
def blocks(p):
    for k,t in enumerate(TIERS[1:14],1):
        for n in ('chest','tank'):
            f=f'machines/vault/{n}_{t}'.lower(); i,g=vault(t,LABEL[t],n=='tank'); p.put(f,i)
            if k>4: p.put(f+'_emissive',g)
        if k<5: f=f'machines/item_collector/{t}'.lower(); l=[radar(t,k) for k in range(16)]; p.glow(f,radar(t),film(l),moves(2)); p.put(f+'_icon',l[3])
# ---- the parts of a high-performance computer, in the world and in its window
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
def computer(p):
    H='overlay/machine/hpca/'; small='gtceu:gui/widget/hpca/{}_component'; cut=lambda q:over(*q).crop((5,5,59,59))
    for n in ('computation','advanced_computation','active_cooler','bridge','heat_sink','empty'):
        run=[rack(n,k) for k in range(8)]; p.put(H+n,rack(n)[0]); p.put(small.format(n),cut(run[0]))
        if n not in ('heat_sink','empty'): p.glow(f'{H}{n}_active',run[0][0],film([g for _,g in run]),moves({'active_cooler':1,'bridge':3}.get(n,5)))
        if n in BOARDS:
            l=[rack(n,k,True) for k in (0,4)]; p.put(small.format('damaged_'+n),cut(l[0]))
            for q in ('','_active'): p.glow(f"{H}damaged{'_advanced'*(n[0]=='a')}{q}",l[1][0],film([g for _,g in l]),moves(10))
# ---- its add-ons: the credits of GregTech Mutils and Exoskeleton Legs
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
def addons(p):
    for n in CREDITS: p.put(f'gtmutils:item/{n}_credit',credit(n))
    for t in TIERS[1:6]: p.put(f'gtexolegs:item/{t.lower()}_exoskeleton_legs',legs(t,p.hull(t),LABEL[t]))
def place(p): cells(p); gear(p); blocks(p); computer(p); addons(p)
