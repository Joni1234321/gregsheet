"""Tables and machines that craft: Extended Crafting, Package Crafters like its tables, and Packaged Auto."""
from shapes import *
# ---- the tables of Extended Crafting, each with its own edge, and their parts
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
def tables(p):
    X=p.jar('ExtendedCrafting'); E='extendedcrafting:block/'; iron=block(IRON); p.put(E+'table_iron',iron)
    for n in TABLES:
        edge=f'{E}{n}_table_edge'; p.put(edge,table_side(n,iron)); p.put(f'{E}{n}_table_top',film([table_top(n,iron,f) for f in (0,.22)]),moves(30,True))
        for k in ('','auto_'):
            f=f'{E}{n}_{k}table'; j=p.read(f,X); j['textures'].update({'0':E+'table_iron','2':edge,'3':edge,'particle':E+'table_iron'}); p.model(f,j)
    for n in PARTS: p.put(f'extendedcrafting:item/{n}_component',component(n)); p.put(f'extendedcrafting:item/{n}_catalyst',catalyst(n))
    # without the mod's own lines on top
    for k in ('component','catalyst'): n='extendedcrafting:item/the_ultimate_'+k; p.model(n,{'parent':'item/generated','textures':{'layer0':n}})
# ---- Package Crafters
def crafter_side(name,i):
    """Of a Package Crafter: a parcel, bigger with every tier, and the arms that fill it."""
    n,c=list(TABLES).index(name),TABLES[name]; i=i.copy(); d=ImageDraw.Draw(i); frame(d,64,64,lit(IRON,.1),6); d.rectangle((9,9,54,54),fill=(20,22,28)); [d.rectangle((9,y,54,y+1),fill=c) for y in (9,53)]; s=9+n; q=(186,132,82); rbox(d,32-s,33-s,31+s,32+s,q,.45); d.rectangle((29,33-s,34,32+s),fill=(238,212,150)); d.rectangle((32-s,30,31+s,32),fill=lit(q,-.25))
    for z in range(n+1): y=round(33+(z-n/2)*(30/(n+1))); [rbox(d,a,y-1,b,y+1,(150,156,170),.4) for a,b in ((10,30-s),(33+s,53))]; [d.rectangle((x,y-1,x+1,y+1),fill=c) for x in (30-s,32+s)]
    [d.rectangle((x,y,x+3,y+3),fill=c) for x in (1,59) for y in (1,59)]; return i
def crafter_bottom(name,i): i=i.copy(); d=ImageDraw.Draw(i); frame(d,64,64,lit(IRON,.1),6); [d.rectangle((x,y,x+3,y+3),fill=TABLES[name]) for x in (1,59) for y in (1,59)]; return i
def crafters(p):
    iron=block(IRON)
    for n,k in (('advanced',''),('elite',''),('ultimate',''),('epic','ex')):
        f=f'packagedex{k}crafting:block/{n}_crafter_'; p.put(f+'top',film([table_top(n,iron,q) for q in (0,.22)]),moves(30,True))
        p.put(f+'side',crafter_side(n,iron)); p.put(f+'bottom',crafter_bottom(n,iron))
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
def packers(p):
    f='packagedauto:block/'; iron=block(IRON); p.put(f+'machine_bottom',plate(iron,IRON))
    p.model(f+'packager_extension',
        {'parent':'block/cube_bottom_top','textures':{'side':f+'packager_extension_side','top':f+'packager_extension_top','bottom':f+'machine_bottom'}})
    for n in PACKERS:
        p.put(f'{f}{n}_side',packer(n,iron))
        p.put(f'{f}{n}_top',*(film([table_top('basic',iron,q) for q in (0,.22)]),moves(30,True)) if n=='crafter' else (packer(n,iron,'top'),))
def place(p): tables(p); crafters(p); packers(p)
