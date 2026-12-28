"""The drawers of Functional Storage, which you look into, and their upgrades. Their boards are those of the barrels."""
from shapes import *
from storage import METALS,planks
ENDER=(28,66,70)
DRAWERS=dict(copper=(230,124,84),gold=(250,206,80),diamond=(96,220,226),netherite=(92,80,92))
def drawer_upgrade(name):
    """An arrow more for every step up."""
    n,c=list(DRAWERS).index(name),DRAWERS[name]; i=new(); d=ImageDraw.Draw(i); rbox(d,4,3,27,28,c,.4); d.rectangle((6,5,25,26),fill=lit(c,-.55)); rbox(d,8,14,23,24,(150,108,62)); d.line((8,18,23,18),fill=(84,58,36)); d.rectangle((14,17,17,20),fill=(214,220,230))
    for k in range(n+1): x=15.5+(k-n/2)*5; d.polygon(((x-2,11),(x,7.6),(x+2,11)),fill=lit(c,.45))
    [d.rectangle((x,y,x+1,y+1),fill=lit(c,.7)) for x in (5,25) for y in (4,26)]; return edged(i)
FACES={1:[(4,4,59,59)],2:[(4,4,59,27),(4,36,59,59)],4:[(4,4,27,27),(36,4,59,27),(4,36,27,59),(36,36,59,59)],3:[(4,4,59,27),(4,36,27,59),(36,36,59,59)]}   # where the models sink the fronts in, by how many there are
def drawer(n,c):
    """The front of a wooden one, or with 0 a side."""
    i=planks(64,64,lit(c,-.12),False); d=ImageDraw.Draw(i); frame(d,64,64,lit(c,.02))
    for a,b,u,v in FACES[n] if n else ():
        w,h=u-a+1,v-b+1; o=planks(w,h,lit(c,.1),False,a+b); e=ImageDraw.Draw(o); frame(e,w,h,lit(c,.14),3); e.rectangle((3,3,w-4,h-4),outline=lit(c,-.4)); m,k=w//2,7 if w>30 else 4; e.rectangle((m-k,h-6,m+k,h-3),fill=lit(c,-.6)); rbox(e,m-k,h-7,m+k-1,h-5,(176,182,196),.5); i.paste(o,(a,b))
    return i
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
def place(p):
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
