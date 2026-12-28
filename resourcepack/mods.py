"""Mods with only a few things in the pack, one after the other: Ender IO, Ad Astra, Iron Furnaces, Pipez, Thermal, Rehooked, Construction Wand and LaserIO."""
from shapes import *
# ---- Ender IO
def capacitor(n):
    """Of Ender IO: the better, the wider and the more lights, 1, 2, 8, 12 and 20."""
    i=new(); d=ImageDraw.Draw(i); h=(6,7,8,10,12)[n]; c=((255,150,70),(110,210,255),(90,240,170),(120,255,190),(170,255,220))[n]; w=((104,108,120),(120,126,140),(78,84,96),(66,70,84),(52,56,70))[n]; a,b=((1,1),(1,2),(2,4),(3,4),(4,5))[n]; cap=GOLD if n>3 else STEEL
    [d.rectangle((x,24,x+1,30),fill=(206,212,222)) for x in ((16-h//2-1,16+h//2-1) if n<3 else (8,15,22))]
    for x in range(16-h,16+h): f=.55*math.cos(((x-15.5+h)/(2*h)-.28)*math.pi*1.25)-.16; d.line((x,3,x,24),fill=lit(w,f)); d.line((x,3,x,5),fill=lit(cap,f)); n and d.line((x,22,x,23),fill=lit(cap,f))
    if n>1: d.rectangle((18-h,7,13+h,20),fill=(24,28,34))
    for x in range(a):
        for y in range(b): s=2 if n>1 else 3; X,Y=17-a*2+x*4-(n<2),14-b*3//2+y*3; d.rectangle((X,Y,X+s-1,Y+(1 if n>1 else 2)),fill=c); d.point((X,Y),fill=WHITE)
    return edged(i)
def ender_io(p):
    K='kubejs:item/mod/enderio/'
    for k,n in enumerate((*(f'enderio:item/{q}_capacitor' for q in ('basic','double_layer','octadic')),K+'compressed_octadic_capacitor',
        K+'double_compressed_octadic_capacitor')): p.put(n,capacitor(k))
# ---- Ad Astra: rocket engines and tanks, space suits and gas tanks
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
def ad_astra(p):
    for n in ROCKET: p.put(f'ad_astra:item/{n}_engine',engine(n)); p.put(f'ad_astra:item/{n}_tank',rocket_tank(n))
    for n in SUITS:
        for k in ('helmet','suit','pants','boots'):
            f='ad_astra:item/'+('jet_suit' if (n,k)==('jet','suit') else {'space':'space_','netherite':'netherite_space_','jet':'jet_suit_'}[n]+k)
            p.put(f,suit(n,k))
            if k=='helmet': p.model(f,flat(f))
    p.put('ad_astra:item/gas_tank',gas_tank(False)); p.put('ad_astra:item/large_gas_tank',gas_tank(True))
# ---- Iron Furnaces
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
def iron_furnaces(p):
    for n,(c,_) in FURNACES.items():   # each with a top of its own
        f=f'ironfurnaces:block/{n}_furnace'; i=block(c,0,.06); p.put(f+'_front',furnace(n,i))
        p.put(f+'_front_on',film([furnace(n,i,k=k) for k in range(12)]),moves(2))
        for k in ('side','top'): p.put(f'{f}_{k}',furnace(n,i,k))
        for k in ('','_on'): p.model(f+k,{'parent':'minecraft:block/orientable','textures':{'top':f+'_top','front':f+'_front'+k,'side':f+'_side'}})
# ---- Pipez and Thermal
def pipe_upgrade(n):
    """Of Pipez: an arrow more for every step."""
    c=((214,150,110),(255,214,70),(96,220,226),(96,232,120))[n]; i=new(); d=ImageDraw.Draw(i); rbox(d,3,3,28,28,(78,82,94),.4); d.rectangle((6,6,25,25),fill=(26,28,34)); d.rectangle((3,12,28,19),fill=lit(c,-.35)); d.line((3,12,28,12),fill=lit(c,.2)); d.line((3,19,28,19),fill=lit(c,-.6))
    for k in range(n+1): x=15.5+(k-n/2)*(6 if n<3 else 5.4); d.polygon(((x-2,12.5),(x+1.6,15.5),(x-2,18.5)),fill=lit(c,.55))
    [d.rectangle((x,y,x+1,y+1),fill=c) for x in (4,26) for y in (4,26)]; return edged(i)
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
def upgrades(p):
    for k,n in enumerate(('basic','improved','advanced','ultimate')):
        p.put(f'pipez:item/{n}_upgrade',pipe_upgrade(k)); p.put(f'pipez:item/{n}_upgrade_overlay',clear)
    T='thermal:item/augments/upgrade_augment_'; p.put(T+'anim',clear)
    for k in range(4): p.put(f'{T}{k+1}',augment(k)); p.put(f'{T}{k+1}_lights',film([augment(k,m) for m in range(max(2,k+1))]),moves(8))
# ---- Rehooked and Construction Wand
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
def hooks_and_wands(p):
    for n in HOOKS: p.put(f'rehooked:item/{n}_hook',hook(n))
    for n in WANDS: p.put(f'constructionwand:item/{n}_wand',wand(n))
    p.put('constructionwand:item/overlay_core',wand_core())
# ---- LaserIO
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
def laser_io(p):
    L='laserio:item/card_'; p.put(L+'channel',laser_channel())
    p.put('laserio:item/logistic_overclocker_card',overclocker(0)); p.put('laserio:item/overclocker_node',overclocker(1))
    for n,c in LASERS.items():
        l=('insert','extract','stock','sensor')[:2 if n=='redstone' else 4]; p.put(L+n,laser_card(c))
        for k,m in enumerate(l):
            j=flat(L+n,f'{L}{n}_{m}',L+'channel'); p.put(f'{L}{n}_{m}',laser_sign(c,m))
            if k==0: j['overrides']=[{'predicate':{'laserio:mode':x},'model':f'{L}{n}_{l[x]}'} for x in range(1,len(l))]
            p.model(L+n+f'_{m}'*(k>0),j)
def place(p): ender_io(p); ad_astra(p); iron_furnaces(p); upgrades(p); hooks_and_wands(p); laser_io(p)
