"""Draws the Greg Pictures resource pack. python pack.py <folder for the zip> <GregTech jar> <Monifactory's kubejs/assets> <MoniLabs jar>"""
import sys,site; sys.path.append(site.getusersitepackages())
from PIL import Image,ImageDraw,ImageFilter
import insides,zipfile,io,re,json,math,os,colorsys,random,glob
OUT,G,KUBE,MONI=sys.argv[1],zipfile.ZipFile(sys.argv[2]),sys.argv[3],zipfile.ZipFile(sys.argv[4]); MUTILS=[zipfile.ZipFile(f) for f in glob.glob(os.path.join(os.path.dirname(sys.argv[2]),'gtmutils-*.jar'))]; P='assets/gtceu/textures/block/'
HEAT,CHEM,FLUID,SPLIT,BUILD,METAL,CRUSH=(255,138,40),(72,214,110),(64,196,255),(232,110,255),(110,150,255),(255,208,64),(255,92,80)
COL=dict(centrifuge=SPLIT,extractor=FLUID,assembler=BUILD,hatch=FLUID,circuit_assembler=BUILD,chemical_reactor=CHEM,macerator=CRUSH,electric_furnace=HEAT,
    electrolyzer=SPLIT,mixer=CHEM,bender=METAL,compressor=METAL,wiremill=METAL,lathe=METAL)
def sign(m):
    i=Image.new('L',(20,20),0); d=ImageDraw.Draw(i); r=lambda *a,f=255:d.rectangle(a,fill=f); p=lambda *a,f=255:d.polygon(a,fill=f)
    if m=='centrifuge':
        d.arc((1,1,18,18),195,320,255,3); d.arc((1,1,18,18),15,140,255,3); p((13,7),(19,7),(19,1)); p((0,12),(6,12),(0,18)); d.ellipse((7,7,12,12),fill=255)
    elif m=='extractor': p((9,0),(10,0),(16,10),(3,10)); d.ellipse((3,6,16,19),fill=255); r(6,12,7,15,f=0)
    elif m=='assembler': r(8,0,11,3); r(2,3,17,5); r(2,5,4,11); r(15,5,17,11); r(4,10,5,12); r(14,10,15,12); r(7,9,12,14); r(1,17,18,19)
    elif m=='circuit_assembler':
        r(4,4,15,15); r(8,8,11,11,f=0)
        for k in (5,9,13): r(k,0,k+1,2); r(k,17,k+1,19); r(0,k,2,k+1); r(17,k,19,k+1)
    elif m=='chemical_reactor': r(6,0,13,1); r(7,2,12,7); p((7,7),(12,7),(18,18),(1,18)); r(9,2,10,7,f=0); p((9,8),(10,8),(13,12),(6,12),f=0)
    elif m=='hatch': r(8,0,11,8); p((4,7),(15,7),(10,13),(9,13)); r(1,9,3,18); r(16,9,18,18); r(1,16,18,18)
    elif m=='macerator':
        r(0,1,19,4); r(0,15,19,18)
        for k in (0,7,14): p((k,4),(k+5,4),(k+3,9),(k+2,9))
        for k in (3,10): p((k,15),(k+6,15),(k+3,10))
    elif m=='electric_furnace': p((10,0),(13,5),(16,9),(16,14),(13,18),(6,18),(3,14),(3,9),(5,6),(7,9),(9,5)); p((10,10),(13,15),(11,18),(8,18),(6,15),f=0)
    elif m=='electrolyzer': p((12,0),(3,11),(9,11),(7,19),(16,8),(10,8))
    elif m=='mixer':
        for a in (90,210,330):
            x,y=9.5+5.5*math.cos(math.radians(a)),9.5-5.5*math.sin(math.radians(a)); d.ellipse((x-3.6,y-3.6,x+3.6,y+3.6),fill=255)
        r(8,8,11,11,f=0)
    elif m=='bender': d.line((1,8,9,17),255,4); d.line((10,17,18,8),255,4); r(8,0,11,5); p((5,5),(14,5),(10,11),(9,11))
    elif m=='compressor': r(0,8,19,11); r(8,0,11,2); p((5,2),(14,2),(10,6),(9,6)); r(8,17,11,19); p((9,13),(10,13),(14,17),(5,17))
    elif m=='wiremill':
        for k in (1,6,11): d.ellipse((k,4,k+7,15),outline=255,width=2)
        r(0,15,4,16); r(15,3,19,4)
    elif m=='lathe': r(0,3,4,13); r(5,6,19,10); p((11,12),(12,12),(16,19),(7,19))
    return i
mix=lambda a,b,t:tuple(round(x+(y-x)*t) for x,y in zip(a,b))
def stamp(i,mask,at,c): i.paste(Image.new('RGBA',mask.size,c+(255,)),at,mask)
TIER=dict(LV=(128,134,142),MV=(92,142,170),HV=(168,160,196),EV=(150,96,168)); STRIPE=dict(LV=(150,166,186),MV=(255,146,32),HV=(255,214,40),EV=(120,120,120))
none=lambda:Image.new('RGBA',(32,32),(0,0,0,0))
def big(m,t='LV'):
    """C: a flat plate and nothing but a big sign with a dark edge."""
    i=plate(TIER[t]); g=none(); s=sign(m); wide=Image.new('L',(32,32),0); wide.paste(s,(6,6)); wide=wide.filter(ImageFilter.MaxFilter(5)); stamp(i,wide,(0,0),(28,30,34)); stamp(g,s,(6,6),COL[m]); return i,g
def colour(m,t='LV'):
    """D: the whole front in the colour of what the machine does, with a white sign."""
    i=plate(mix(TIER[t],(0,0,0),.35),.22); g=none(); d=ImageDraw.Draw(g); d.rectangle((4,4,27,27),fill=mix(COL[m],(0,0,0),.36)+(255,)); stamp(g,sign(m),(6,6),(255,255,255)); return i,g
def sign2(k):
    i=Image.new('L',(20,20),0); d=ImageDraw.Draw(i); r=lambda *a,f=255:d.rectangle(a,fill=f); p=lambda *a,f=255:d.polygon(a,fill=f)
    if k=='blast': return sign('electric_furnace')
    if k=='reactor': return sign('chemical_reactor')
    if k=='freezer':
        r(9,0,10,19); r(0,9,19,10); d.line((3,3,16,16),255,2); d.line((16,3,3,16),255,2)
        for a in ((6,1,9,4),(13,1,10,4),(6,18,9,15),(13,18,10,15),(1,6,4,9),(1,13,4,10),(18,6,15,9),(18,13,15,10)): d.line(a,255,2)
    elif k in('item_in','fluid_in'): return sign('hatch')
    elif k in('item_out','fluid_out'): r(8,5,11,13); p((4,6),(15,6),(10,0),(9,0)); r(1,9,3,18); r(16,9,18,18); r(1,16,18,18)
    elif k=='energy': return sign('electrolyzer')
    elif k=='maintenance': d.line((4,15,13,6),255,4); d.ellipse((9,1,18,10),fill=255); p((13,5),(19,-1),(19,5),f=0); r(14,0,19,4,f=0); d.ellipse((1,12,7,18),fill=255); r(3,14,4,15,f=0)
    elif k=='muffler':
        for y in (3,8,13): r(2,y,17,y+2)
    return i
W_,S_,D_,K_=(228,234,241),(164,174,188),(98,107,122),(30,33,39)
LIGHTG,DARKG,ORANGE,BLUE,YELLOW=(216,222,229),(38,42,48),(255,138,36),(56,150,255),(255,210,56)
def points(i,c,way,shift=0,sides='across down'):
    """The arrows at the edges: pointing in for input, out for output. The same on hatches and covers."""
    d=ImageDraw.Draw(i)
    for n in range(4):
        a=(4+n if way=='in' else 7-n)-shift; l,r=12+n,19-n
        for q in ((a,l,a,r),(31-a,l,31-a,r))*('across' in sides)+((l,a,r,a),(l,31-a,r,31-a))*('down' in sides): d.rectangle(q,fill=c+(255,))
    return i
BIG=dict(zip('0123456789K','0E11111111110E 040C040404040E 0E11010608101F 0E11010601110E 02060A121F0202 1F101E0101110E 0608101E11110E 1F010204080808 0E11110E11110E 0E11110F01020C 11121418141211'.split()))
SMALL=dict(zip('0123456789K','75557 26227 71747 71317 55711 74717 74757 71122 75757 75717 55655'.split()))
def number(i,text,c,x=16,y=16,edge=K_,small=None):
    """How much, in the middle at x, y: letters of 5 by 7, or 3 by 5 when small or three of them, each dot two by two pixels, with a dark edge."""
    small=len(text)>2 if small is None else small; w,h,step=(3,5,1) if small else (5,7,2); m=Image.new('L',i.size,0); d=ImageDraw.Draw(m); left=x-(len(text)*(w+1)-1)
    for n,k in enumerate(text):
        for r in range(h):
            row=int((SMALL if small else BIG)[k][r*step:r*step+step],16)
            for q in range(w):
                if row>>(w-1-q)&1: X,Y=left+2*(n*(w+1)+q),y-h+2*r; d.rectangle((X,Y,X+1,Y+1),fill=255)
    if edge: stamp(i,m.filter(ImageFilter.MaxFilter(3)),(0,0),edge)
    stamp(i,m,(0,0),c); return i
def hatch(col,k='pipe'):
    """The same in every style, as simple as GT Revival's: a square with arrows at the edges, a ring for energy, a wrench."""
    i=plate(col,.16); g=none(); d=ImageDraw.Draw(i); e=ImageDraw.Draw(g); kind,_,more=k.partition(' '); pale=min(col)>200; LIGHTG,YELLOW=((92,98,108),(224,160,0)) if pale else ((216,222,229),(255,210,56))
    if kind in('pipe','item_in','item_out','fluid_in','fluid_out'):
        d.rectangle((8,8,23,23),fill=(58,63,71)); d.rectangle((9,9,22,22),fill=LIGHTG); d.rectangle((11,11,20,20),fill=DARKG)
        if more=='4x': d.rectangle((15,11,16,20),fill=LIGHTG); d.rectangle((11,15,20,16),fill=LIGHTG)
        if more=='9x':
            for q in (13,17): d.rectangle((q,11,q+1,20),fill=LIGHTG); d.rectangle((11,q,20,q+1),fill=LIGHTG)
        if kind!='pipe': points(g,ORANGE if 'item' in kind else BLUE,kind.split('_')[1])
    elif kind in('energy','energy_out'):
        y=YELLOW+(255,); a=4 if more else 10; e.ellipse((a,a,31-a,31-a),fill=y)
        if kind=='energy': e.ellipse((a+3,a+3,28-a,28-a),fill=K_+(255,) if more else (0,0,0,0))
    elif kind=='maintenance': s_=sign2('maintenance'); stamp(i,s_,(6,6),LIGHTG)
    elif kind=='muffler':
        d.ellipse((7,7,24,24),fill=LIGHTG); d.ellipse((9,9,22,22),fill=DARKG)
        for y in (12,15,18): d.rectangle((11,y,20,y),fill=LIGHTG)
    return i,g
TIER.update(ULV=(104,98,96),IV=(66,82,168),LuV=(206,209,217),ZPM=(52,55,61),UV=(58,120,80))
STRIPE.update(ULV=(255,85,85),LV=(119,136,153),MV=(255,140,0),HV=(255,215,0),EV=(105,105,105),IV=(65,105,225),LuV=(255,0,255),ZPM=(72,209,204),UV=(0,128,0))

def shade(i,push=1.0):
    """Light from the top left: every patch of one colour goes from light to dark, with a dark right edge."""
    s=i.load(); o=i.copy(); p=o.load(); W,H=i.size
    def run(x,y,dx,dy):
        n=0
        while 0<=x+dx*(n+1)<W and 0<=y+dy*(n+1)<H and s[x+dx*(n+1),y+dy*(n+1)]==s[x,y]: n+=1
        return n
    for y in range(H):
        for x in range(W):
            if not s[x,y][3]: continue
            u,b,l,r=run(x,y,0,-1),run(x,y,0,1),run(x,y,-1,0),run(x,y,1,0); n,m_=u+b+1,l+r+1; f=0
            if n>=2: f+=(.5-u/(n-1))*(.62 if n>3 else .5 if n==3 else .36)
            if m_>=3: f+=.10 if l==0 else -.16 if r==0 else 0
            f*=push; c=s[x,y][:3]; p[x,y]=(mix(c,(255,255,255),min(.6,f)) if f>0 else mix(c,(0,0,0),min(.6,-f*1.15)))+(255,)
    return o
LAMP=(80,220,110)
def plated(name,lamp=True):
    """A picture on a sunken dark plate with its shadow; the lamp says idle, running or paused."""
    i,g=none(),none(); d=ImageDraw.Draw(i)
    d.rounded_rectangle((4,4,27,27),3,fill=(18,20,25))
    for y in range(6,27): d.line((6,y,26,y),fill=mix((48,52,61),(30,33,39),(y-6)/20))
    d.line((6,27,25,27),fill=(70,75,86)); d.line((27,6,27,25),fill=(60,65,75)); d.line((5,6,5,25),fill=(25,27,32)); d.line((6,5,25,5),fill=(22,24,29))
    if not name: return i,g
    s=pic2(name); a=s.getchannel('A').point(lambda v:255*(v>0)); i.paste(Image.new('RGBA',(16,16),(14,15,19,255)),(9,9),a); g.alpha_composite(calm(shade(s)),(8,8))
    if lamp: ImageDraw.Draw(g).rectangle((24,6,25,7),fill=LAMP)
    return i,g
ALL='LRTB'
def skin(c,edge=.28,soft=.09,on=ALL):
    """A casing: one colour, a little lighter at the top than at the bottom, with a light and a dark edge. In an assembled multiblock it has only the edges named in on, and C is where four of them leave a corner open."""
    i=Image.new('RGBA',(32,32),c+(255,)); d=ImageDraw.Draw(i); L,D=mix(c,(255,255,255),edge),mix(c,(0,0,0),edge+.1); l,k=mix(c,L,.5),mix(c,D,.5); a,b=[2*(s in on) for s in 'LR']; e,f=[2*(s in on) for s in 'TB']
    for y in range(32):
        if y<16 and 'T' in on: d.line((0,y,31,y),fill=mix(c,(255,255,255),soft*(1-y/15.5)))
        if y>15 and 'B' in on: d.line((0,y,31,y),fill=mix(c,(0,0,0),soft*1.3*(y/15.5-1)))
    if 'T' in on: d.line((0,0,31,0),fill=L)
    if 'L' in on: d.line((0,0,0,31),fill=L)
    if 'T' in on: d.line((a//2,1,31-b//2,1),fill=l)
    if 'L' in on: d.line((1,e//2,1,31-f//2),fill=l)
    if 'B' in on: d.line((0,31,31,31),fill=D)
    if 'R' in on: d.line((31,0,31,31),fill=D)
    if 'B' in on: d.line((a//2,30,31-b//2,30),fill=k)
    if 'R' in on: d.line((30,e//2,30,31-f//2),fill=k)
    if 'C' in on: [d.rectangle((x,y,x+1,y+1),fill=q) for x,y,q in ((0,0,l),(30,0,l),(0,30,k),(30,30,k))]
    return i
def bolt(i,x,y,c):
    """A bolt of two by two pixels, lit from the top left, with its shadow."""
    for a,b,q in ((2,1,-.38),(2,2,-.38),(1,2,-.38),(0,0,.55),(1,0,.3),(0,1,.3),(1,1,-.12)): i.putpixel((x+a,y+b),mix(c,(255,255,255) if q>0 else (0,0,0),abs(q))+(255,))
def bolts(i,c,low=28,on=ALL):
    """One in each corner, just outside the plate of a machine's picture; in an assembled multiblock they go on along its outer edges."""
    for s,x in (('L',2),('R',28)):
        for v,y in (('T',2),('B',low)):
            if s in on and v in on: bolt(i,x,y,c)
    if on in ('LR','TB'): [bolt(i,*(q if on=='LR' else q[::-1]),c) for q in ((2,7),(28,7),(2,22),(28,22))]
    return i
def panels(i,low=25,end=28):
    """The sides of a single machine around its window: three plates with seams, rivets and two scratches, all slightly speckled. The user picked this over speckles alone, brushed metal, wear, vents and a tread plate.
    low: where its lower bolts are, end: the last row of metal. Below it a steam machine has bricks, which are only speckled."""
    r=random.Random(5); spot={(x,y):r.uniform(-1,1) for x in range(12) for y in range(12)}
    def tone(x,y,f):
        if not (2<=x<=29 and 2<=y<=28) or any(a<=x<=a+2 and b<=y<=b+2 for a in (2,28) for b in (2,low)): return
        i.putpixel((x,y),mix(i.getpixel((x,y))[:3],(255,255,255) if f>0 else (0,0,0),abs(f))+(255,))
    for y in range(32):
        for x in range(32): tone(x,y,round((.6*r.uniform(-1,1)+.5*spot[x//3,y//3])*3)*.017)
    for x in (8,23):
        for y in range(2,end+1): tone(x,y,-.225); tone(x+1,y,.12)
    for x in (*range(2,8),*range(24,30)):
        if end>15: tone(x,15,-.225); tone(x,16,.12)
    for y in (5,12,18,25):
        for x in (6,25):
            if y<=low: tone(x,y,.285); tone(x+1,y+1,-.1875)
    for x,y in ((3,22),(25,9)):
        for k in range(4):
            if y<=end: tone(x+k,y-k//2,.27 if 0<k<3 else .144)
    return i
TIERS='ULV LV MV HV EV IV LuV ZPM UV UHV UEV UIV UXV OpV MAX'.split()
def shine(c): h,s,v=colorsys.rgb_to_hsv(*(v/255 for v in c)); return tuple(round(v*255) for v in colorsys.hsv_to_rgb(h,min(s,.68),1))
def armour(i,c,t,q,low=28):
    """The higher its tier, the heavier a machine's casing: bolts, more bolts from HV, a raised frame from EV, plates on the corners from LuV, and from ZPM lines that glow in the colour of the tier's label, more of them with every tier.
    Gives the casing and the lines alone, for the layer that shines. What lies further out than 4 pixels also shows around the picture on the front; the window on the sides leaves the seams at 8, 15 and 23 free."""
    n=TIERS.index(t); g=none(); d,e=ImageDraw.Draw(i),ImageDraw.Draw(g); W,K=(255,255,255),(0,0,0); L,D=mix(c,W,.32),mix(c,K,.42); foot=low-1 if low<28 else 26
    if n>=4:
        for y in range(2,29):
            for x in range(2,30):
                if not (5<=x<=26 and 5<=y<=foot): i.putpixel((x,y),mix(i.getpixel((x,y))[:3],W,.13)+(255,))
        d.line((5,5,26,5),fill=D); d.line((5,5,5,foot),fill=D); d.line((6,6,25,6),fill=mix(c,K,.2)); d.line((6,6,6,foot-1),fill=mix(c,K,.2)); d.line((6,foot,26,foot),fill=L); d.line((26,6,26,foot),fill=L)
    if n>=6:
        for x,y,u,v in ((2,2,1,1),(29,2,-1,1),(2,low+(2 if low<28 else 1),1,-1),(29,low+(2 if low<28 else 1),-1,-1)):
            for m in range(8): d.line((x,y+v*m,x+u*(8-m),y+v*m),fill=mix(c,W,.24)); d.point((x+u*(8-m),y+v*m),fill=mix(c,K,.24))
    bolts(i,c,low)
    if n in (3,5,6): [bolt(i,x,y,c) for x,y in ((15,2),(15,low),(2,14),(28,14))]
    if n>=7:
        a,b=(8,23) if n>8 else (11,20); l=[(a,3,b,3),(a,28,b,28)]+[(x,a,x,b) for x in (3,28) if n>7]
        if n>9: a,b=(9,22) if n>10 else (12,19); l+=[(x,a,x,b) for x in (8,23)]
        if n>12: l+=[(4,15,7,15),(24,15,27,15)]
        for x,y,u,v in l: d.line((x+(x==u),y+(y==v),u+(x==u),v+(y==v)),fill=mix(c,K,.3))
        for x,y,u,v in l: d.line((x,y,u,v),fill=mix(shine(q),K,.12)); e.line((x,y,u,v),fill=shine(q))
    return i,g
LETTERS=dict(L='18181818181F1F',V='33333333331E0C',U='33333333333F1E',M='63777F6B636363',H='33333F3F333333',E='1F18181E18181F',I='03030303030303',u='00001B1B1B1F0F',Z='3F3F060C183F3F',P='3E33333E303030',X='33331E0C1E3333',O='1E33333333331E',p='00001E1B1B1E18',A='1E33333F333333')
def sign_plate(i,t,c):
    """The name of the tier under the window of a single machine or generator, like a rating plate in real life: the hull's colour and the strip alone did not tell, LV is grey on grey (the user missed it). It looks like the tier's label, with dark letters on light colours.
    Gives the side at 64 x 64, where letters of 7 pixels fit, and where the plate is."""
    i=i.resize((64,64),0); d=ImageDraw.Draw(i); W,K=(255,255,255),(0,0,0); ink=(20,20,22) if .299*c[0]+.587*c[1]+.114*c[2]>140 else W
    rows=[bytes.fromhex(LETTERS[k]) for k in t]; wide=[max(q).bit_length() for q in rows]; w=sum(wide)+len(t)-1; x=32-w//2; box=(x-3,52,x+w+2,62)
    d.rectangle(box,fill=(24,26,31)); d.rectangle((x-2,53,x+w+1,61),fill=c); d.line((x-2,53,x+w+1,53),fill=mix(c,W,.3)); d.line((x-2,61,x+w+1,61),fill=mix(c,K,.25))
    for q,n in zip(rows,wide): [d.point((x+a,54+y),fill=ink) for y in range(7) for a in range(n) if q[y]>>(n-1-a)&1]; x+=n+1
    return i,box
# what is on each multiblock casing, after the shapes GregTech gives it; wall() says what the letters mean
WALL=dict(heatproof='h15 b B',frost_proof='h10 h20 b',solid_steel='r8 r14 r20 b',clean_stainless_steel='f6 b',stable_titanium='g10 g15 g20 b',robust_tungstensteel='k b',palladium_substation='k o9 b',sturdy_hsse='v15 b V',sturdy_hsse_green='v10 v20 b',
    inert_ptfe='f4',bronze_plated_bricks='n',stainless_evaporation='w6 b',atomic='f6 f11 b',blank='b',corrosion_proof='h6 h24 r8 r14 r20 b',high_temperature_smelting='h15 v15 b',industrial_steam='f4 i7',large_scale_assembling='f5 o9 b',laser_safe_engraving='w6 b',
    nonconducting='r5 r10 r15 r20 r25 b',reaction_safe_mixing='h6 h24 o9 b',secure_maceration='v15 i7',shock_proof_cutting='x b',sifter='d b',stress_proof='+ b',vibration_safe='8 b',watertight='h6 h24 R')
WALL.update({'turbine_'+m:'p5 b' for m in ('steel','stainless_steel','titanium','tungstensteel')})
# the casings that do something: what is on them, their colour (a number, or the casing it is taken from) and the colour inside
IRON,DARK,CORE=(150,153,160),(24,26,31),(120,224,236)
METAL=dict(bronze='steam/bronze/side',steel='solid/machine_casing_solid_steel',stainless_steel='solid/machine_casing_clean_stainless_steel',titanium='solid/machine_casing_stable_titanium',tungstensteel='solid/machine_casing_robust_tungstensteel',polytetrafluoroethylene=(66,71,80))
WORKS={f'pipe/machine_casing_pipe_{m}':('e5' if m[0]=='p' else 'e5 b',c,DARK) for m,c in METAL.items()}
WORKS.update({f'gearbox/machine_casing_gearbox_{m}':('G b',c,IRON) for m,c in METAL.items()}); WORKS.update({f'firebox/machine_casing_firebox_{m}':('u b',c,DARK) for m,c in METAL.items()})
WORKS.update({'pipe/machine_casing_grate':('l b',METAL['steel'],DARK),'mechanic/machine_casing_assembly_control':('h6 h24 b',METAL['steel'],DARK),'mechanic/machine_casing_assembly_line':('G b',METAL['steel'],(112,126,178)),
    'pipe/machine_casing_engine_intake':('F b',METAL['titanium'],(196,164,210)),'pipe/machine_casing_extreme_engine_intake':('F b',METAL['tungstensteel'],(150,168,196)),'unique/crushing_wheels':('T b',(40,74,120),IRON),'unique/slicing_blades':('S b',(158,38,38),(196,200,208)),
    'unique/heat_vent':('u b',(70,70,72),DARK),'unique/electrolytic_cell':('h15 q8 b',(74,77,84),(44,47,53)),'cleanroom/plascrete':('',(222,227,229),DARK),'cleanroom/filter_casing':('s',(214,220,222),DARK),'cleanroom/sterilizing_filter_casing':('s',(214,220,222),(176,72,232)),
    'solid/machine_coke_bricks':('n',None,DARK),'solid/machine_primitive_bricks':('n',None,DARK),'hpca/computer_heat_vent_side':('s b',(198,192,187),DARK),'hpca/computer_heat_vent_top_bot':('b',(198,192,187),DARK),'hpca/high_power_casing':('w8 f11 b',(198,192,187),CORE)})
WORKS.update({f'hpca/{a}computer_casing/{f}':(q,(198,192,187),CORE) for a,q in (('','f6 f9 b'),('advanced_','C b')) for f in ('front','back','side','top','bottom')})
WORKS.update({'fusion/fusion_casing'+m:('k q10 b',None,(216,222,232)) for m in ('','_mk2','_mk3')})
# Monifactory's own; their colours are those of the mod's pictures
OWN={'monilabs:casing/'+n:q for n,q in dict(bioalloy='f4 q8 b',bioalloy_fusion='k q8 b',cryolobus='8 b',eltz='x q9 b',energetic_titanium='k q8 b',energetic_titanium_active='k q8 b',lapotronic_tungstensteel='k q8 b',lapotronic_tungstensteel_active='k q8 b',microverse='f4 f8',netherite='f5 i8').items()}
OWN.update({f'kubejs:casing/{n}/casing':q for n,q in dict(biosculk='o6 b',cryococcus='h15 o8 b',dark_steel='h15 v15 i7',soularium='h15 v15 i11 b').items()})
OWN.update({'monilabs:casing/chromodynamic/chromodynamic_conduction_casing'+n:'z b' for n in ('','_azure','_blue','_cyan','_green','_indigo','_lime','_magenta','_orange','_pink','_red','_teal','_yellow')})
# glass: the colour of its frame, what the pane is filled with, and what else it has: a second line inside, or plates with bolts in the corners
GLASS={'gtceu:casings/transparent/'+n:q for n,q in dict(cleanroom_glass=((222,227,229),(0,0,0,0),''),tempered_glass=((206,222,208),(218,238,224,76),''),laminated_glass=((116,119,118),(0,0,0,0),'line'),fusion_glass=((108,116,130),(0,0,0,0),'plates')).items()}
GLASS.update({'kubejs:lines/prism/'+n:(c,(0,0,0,0),'') for n,c in dict(red_aligned_glass=(186,70,64),green_aligned_glass=(74,156,68),blue_aligned_glass=(78,90,190),lyso_ce_glass=(146,146,166)).items()})
# batteries: how many cells, the tier, and the colour of the charge
BATTERY=dict(empty_tier_i=(1,'',DARK),empty_tier_ii=(2,'',DARK),empty_tier_iii=(3,'',DARK),ev_lapotronic=(1,'EV',(204,136,236)),iv_lapotronic=(1,'IV',(110,160,255)),luv_lapotronic=(2,'LuV',(255,92,240)),zpm_lapotronic=(2,'ZPM',(88,226,216)),uv_lapotronic=(3,'UV',(84,222,96)),uhv_ultimate=(3,'UHV',(255,84,64)))
SHINING=TIERS[7:]
PULSE=re.compile('bioalloy$|eltz$|_active$|conduction_casing_')
HOT=dict(cupronickel=1800,kanthal=2700,nichrome=3600,rtm_alloy=4500,hssg=5400,naquadah=7200,trinium=9001,tritanium=10800,omnic=12600)   # the heat a coil gives, in kelvin
def heat(t):
    """The colour of metal that hot: a dull orange at first, then yellow, white and at last blue."""
    l=((1800,(238,84,18)),(2700,(250,124,28)),(3600,(255,158,46)),(4500,(255,188,82)),(5400,(255,214,130)),(7200,(255,238,206)),(9001,(222,234,255)),(10800,(178,208,255)),(12600,(150,180,255)))
    for (a,c),(b,e) in zip(l,l[1:]):
        if t<=b: return mix(c,e,max(0,t-a)/(b-a))
    return l[-1][1]
def snake(x,y,on):
    """A heating wire as in a kiln: one tube that bends back and forth over the whole height of the coils, and goes on from block to block and around the corners. The user picked it for the heating coils because real Kanthal and Nichrome are bent like this."""
    u,a,b=(x-4)%16,10.5 if 'T' in on else -9,20.5 if 'B' in on else 40; X,Y=(7.5,a) if y<a else (u-u%8+3.5,y) if y<=b else (15.5,b)
    if y<a or y>b: v,w=(u-X+8)%16-8,y-Y; r=math.hypot(v,w); d,t=r-4,(r-4)*(v+w)/r
    else: d=t=u-X
    if abs(d)<=2.5: t/=2.8; return .18 if t<=-.75 else .42 if t<=-.25 else 0 if t<=.2 else -.24 if t<=.65 else -.45,(x+4)//8
def transformer(x,y,on):
    """A fat round coil on every block, which runs on through those above and below, with an iron core across its ends, all the way around. For the fusion coils, which are magnets and not heaters."""
    e=y-3 if 'T' in on and y<16 else 28-y if 'B' in on and y>15 else 9; t=(x-15.5)/12.5
    if e<5: return (.5 if x==14 or x<17 and (e==3)==(y<16) else -.35 if x==17 else .1) if 13<x<18 and 0<e<4 else ((.32,-.12,.1,-.12,-.4) if y<16 else (-.45,.02,-.2,.02,.3))[e],None
    if abs(t)>1: return
    f=.4*math.cos((t+.38)*1.75)-.24 if t>-.9 else -.05; v=y-2.6*math.sqrt(1-t*t)   # seen a little from above, so the wires sag
    if 'T' in on and y<16 and v<8.2: return f+.35,None
    if 'B' in on and y>15 and v>=19: return (f+.3,None) if v<21.6 else None
    return max(-.62,min(.5,f+(.16,.02,-.1,-.42)[int(v%4)])),int(v//4)
def coil(c,glow=None,dim=0,on=ALL,shape=snake):
    """A coil with a dark frame above and below, so that it runs on around corners, of one colour or of four; with a glow only the wire and its light on what is around it, for the layer that shines. A shape gives a pixel's light and the number of its wire, None for metal that stays cold, or nothing where it is dark."""
    on=on.strip('LR'); many=isinstance(c,list); q=(120,124,134) if many else c; i=none() if glow else skin(mix(q,(30,30,34),.72),.16,.05,on); metal=mix((104,108,118),q,.12); t,b=[3*(s in on) for s in 'TB']
    lit=lambda c,f:mix(c,(255,255,255) if f>0 else (0,0,0),abs(f))+(255,); at=lambda x,y:shape(x%32,y%32,on if 0<=y<32 else ''); wire=lambda p:p and p[1] is not None
    for y in range(t,32-b):
        for x in range(32):
            p=at(x,y)
            if glow:
                g=mix(glow,(0,0,0),dim); n=sum(bool(wire(at(x+u,y+v))) for u,v in ((1,0),(-1,0),(0,1),(0,-1)))
                if wire(p): i.putpixel((x,y),lit(g,p[0]*.75))
                elif n: i.putpixel((x,y),mix(g,mix(metal,(0,0,0),.5) if p else (18,18,21),.8-.1*n)+(255,))
            else: i.putpixel((x,y),lit(c[p[1]%4] if many else c,p[0]) if wire(p) else lit(metal,p[0]) if p else ((11,11,13) if at(x,y-1) or at(x-1,y) else (22,22,26))+(255,))
    return i
def flames(k):
    """Fire behind the bars of a firebox, k from 0 to 1 and round again."""
    i=none(); T=2*math.pi
    for x in (*range(7,11),*range(14,18),*range(21,25)):
        h=11+3*math.sin(x*1.9+T*k)+2.5*math.sin(x*3.7-2*T*k)
        for y in range(8,25):
            t=(24-y)/h
            if t<1: i.putpixel((x,y),((255,222,118) if t<.28 else (255,164,46) if t<.6 else (222,84,22))+(255,))
    return i
def cog(i,n,r,R,hole,c,k=0,slant=0,twist=0):
    """A wheel with n teeth, turned by k of a tooth; slanted ones make a saw, twisted ones a fan."""
    for y in range(32):
        for x in range(32):
            u,v=x-15.5,y-15.5; q=math.hypot(u,v); a=(math.atan2(v,u)/(2*math.pi)*n+k+q*twist)%1
            if hole<q<(r+(R-r)*a if slant else R if a<.5 else r): f=-(u+v)/(q+1)*.2; i.putpixel((x,y),(mix(c,(255,255,255),f) if f>0 else mix(c,(0,0,0),-f*1.5))+(255,))
def wall(c,parts,inner,turn=0,on=ALL):
    """A multiblock's casing: h v a seam across or down, g a short groove, r a rib, f a sunken square, w a square and p a fan in the metal inside, o a round and 8 an eight-sided dent, k corner brackets, x a cross brace, + a slot, d holes, n bricks,
    b bolts in the corners, B V bolts beside the seam, i bolts further in, R rows of rivets, q a round light, e the end of a pipe, s l slots across or down, u the bars of a firebox, C a chip, z a wire, c battery cells, dark ones empty;
    and behind a window G a gear, S a saw blade, T two rollers, F a fan, which turn.
    In an assembled multiblock the casing has only the edges named in on: seams, ribs, bricks and sunken squares go on into the next one, and the bolts and brackets stay at the outside."""
    i=skin(c,.17,.05,on); d=ImageDraw.Draw(i); l,r,t,b=[s in on for s in ALL]; L,D,S=mix(c,(255,255,255),.22),mix(c,(0,0,0),.32),mix(c,(0,0,0),.09)
    def dent(shape,a,fill): shape((a+1,a+1,31-a,31-a),fill=L); shape((a,a,30-a,30-a),fill=D); shape((a+1,a+1,30-a,30-a),fill=fill)
    def panel(a,fill):
        x,y,u,v=a if l else -4,a if t else -4,30-a if r else 35,30-a if b else 35; d.rectangle((x+1,y+1,u+1,v+1),fill=L); d.rectangle((x,y,u,v),fill=D); d.rectangle((x+1,y+1,u,v),fill=fill)
        if on=='C':
            for x in (0,31-a):
                for y in (0,31-a): d.rectangle((x,y,x+a,y+a),fill=c); d.line((a if x==0 else x,y,a if x==0 else x,y+a),fill=D if x==0 else L); d.line((x,a if y==0 else y,x+a,a if y==0 else y),fill=D if y==0 else L)
    def ring(a,fill): b=(a,a,31-a,31-a); d.ellipse(b,fill=fill); d.arc(b,135,315,fill=D); d.arc(b,315,135,fill=L)
    for part in parts.split():
        k,n=part[0],int(part[1:] or 0)
        if k in 'hg': a=2 if k=='h' else 6; u,v=a*l,31-a*r; d.line((u,n,v,n),fill=D); d.line((u,n+1,v,n+1),fill=L)
        elif k=='v': d.line((n,2*t,n,31-2*b),fill=D); d.line((n+1,2*t,n+1,31-2*b),fill=L)
        elif k=='r': u,v=(9,22) if 'h6' in parts else (5*t,31-5*b); d.line((n,u,n,v),fill=L); d.line((n+1,u,n+1,v),fill=mix(c,(0,0,0),.05)); d.line((n+2,u,n+2,v),fill=D)
        elif k in 'fw': panel(n,inner if k=='w' else S)
        elif k=='o': ring(n,S)
        elif k=='8': dent(lambda b,fill:d.polygon([(b[0]+5,b[1]),(b[2]-5,b[1]),(b[2],b[1]+5),(b[2],b[3]-5),(b[2]-5,b[3]),(b[0]+5,b[3]),(b[0],b[3]-5),(b[0],b[1]+5)],fill=fill),6,S)
        elif k=='p':
            ring(n,mix(inner,(0,0,0),.24))
            for a in range(0,360,60): d.pieslice((n+2,n+2,29-n,29-n),a,a+34,fill=inner)
            d.ellipse((13,13,18,18),fill=D); d.ellipse((14,14,17,17),fill=mix(inner,(255,255,255),.3))
        elif k=='k':
            for x,y,u,v,s in ((2,2,1,1,l and t),(29,2,-1,1,r and t),(2,29,1,-1,l and b),(29,29,-1,-1,r and b)):
                for m in range(9*s): d.line((x,y+v*m,x+u*(9-m),y+v*m),fill=mix(c,(255,255,255),.13)); d.point((x+u*(9-m),y+v*m),fill=D)
        elif k=='x':
            for m in range(0,32) if on in ('','C') else range(5,27):
                for x in (m,31-m): d.point((x,m-1),fill=L); d.point((x,m),fill=mix(c,(255,255,255),.1)); d.point((x,m+1),fill=D)
        elif k=='+': d.rectangle((14,7,18,25),fill=L); d.rectangle((7,14,25,18),fill=L); d.rectangle((13,6,17,24),fill=D); d.rectangle((6,13,24,17),fill=D); d.rectangle((14,7,17,24),fill=mix(c,(0,0,0),.45)); d.rectangle((7,14,24,17),fill=mix(c,(0,0,0),.45))
        elif k=='d':
            for x in (*[2]*(not l),*range(7,24,5),*[27]*(not r)):
                for y in (*[2]*(not t),*range(7,24,5),*[27]*(not b)): d.rectangle((x+1,y+1,x+2,y+2),fill=L); d.rectangle((x,y,x+1,y+1),fill=mix(c,(0,0,0),.42))
        elif k=='n':
            for y in (*[-1]*(not t),7,15,23,*[31]*(not b)): d.line((2*l,y,31-2*r,y),fill=D); d.line((2*l,y+1,31-2*r,y+1),fill=L)
            for y,xs in ((1,(-1,15,31)),(9,(7,23)),(17,(-1,15,31)),(25,(7,23))):
                for x in xs:
                    if not (x<0 and l or x>30 and r): d.line((x,y+(y<2 and t),x,min(y+5,29 if b else 31)),fill=D); d.line((x+1,y+(y<2 and t),x+1,min(y+5,29 if b else 31)),fill=L)
        elif k=='b': bolts(i,c,on=on.replace('LR','') if 'B' in parts and on=='LR' else on)
        elif k=='q': ring(n,inner); d.ellipse((n+2,n+2,29-n,29-n),fill=mix(inner,(255,255,255),.12)); d.ellipse((n+3,n+3,n+5,n+5),fill=mix(inner,(255,255,255),.55))
        elif k=='e': d.ellipse((n,n,31-n,31-n),fill=mix(c,(255,255,255),.16)); d.arc((n,n,31-n,31-n),315,135,fill=D); d.arc((n,n,31-n,31-n),135,315,fill=L); ring(n+3,mix(inner,(0,0,0),.3)); d.ellipse((n+5,n+5,27-n,27-n),fill=mix(inner,(0,0,0),.6))
        elif k=='s':
            for y in (8,15,22): d.rectangle((6,y,25,y+2),fill=inner); d.line((6,y-1,25,y-1),fill=D); d.line((6,y+3,25,y+3),fill=L)
        elif k=='l':
            for x in (6,12,18,24): d.rectangle((x,6,x+2,25),fill=inner); d.line((x-1,6,x-1,25),fill=D); d.line((x+3,6,x+3,25),fill=L)
        elif k=='u':
            dent(d.rectangle,5,inner)
            for x in (11,18): d.rectangle((x,6,x+2,25),fill=mix(c,(0,0,0),.25)); d.line((x,6,x,25),fill=L); d.line((x+2,6,x+2,25),fill=D)
        elif k=='C':
            for x in (10,13,17,20): d.line((x,6,x,25),fill=(92,90,92)); d.line((6,x,25,x),fill=(92,90,92))
            d.rectangle((9,9,22,22),fill=(44,43,48)); d.line((9,9,22,9),fill=(78,77,84)); d.line((9,9,9,22),fill=(78,77,84)); d.rectangle((13,13,18,18),fill=inner); d.line((13,13,18,13),fill=mix(inner,(255,255,255),.45)); d.line((13,18,18,18),fill=mix(inner,(0,0,0),.25))
        elif k=='z':
            for q,o in ((mix(c,(0,0,0),.5),1),(inner,0)): d.line([(x+o,y+o) for x,y in ((11,24),(7,24),(7,7),(24,7),(24,23),(16,23),(16,17),(12,17),(12,12),(19,12),(19,17))],fill=q,width=2)
        elif k=='c':
            for a,b in {1:((9,22),),2:((5,14),(17,26)),3:((6,11),(13,18),(20,25))}[n]:
                m=(a+b)//2; d.rectangle((m-1,4,m+2-(b-a)%2,5),fill=mix(c,(255,255,255),.45)); d.rectangle((a,6,b,23),fill=DARK); d.line((a,6,b,6),fill=D); d.line((a,6,a,23),fill=D); d.line((a,24,b,24),fill=L); d.line((b,7,b,24),fill=L)
                for y in (8,12,16,20):
                    if inner==DARK: d.line((a+2,y+1,b-2,y+1),fill=(48,51,58))
                    else: d.rectangle((a+2,y,b-2,y+2),fill=inner); d.line((a+2,y,b-2,y),fill=mix(inner,(255,255,255),.4)); d.line((a+2,y+2,b-2,y+2),fill=mix(inner,(0,0,0),.25))
        elif k in 'GSTF':
            dent(d.rectangle,5,DARK)
            if k=='G': cog(i,8,6.6,9.4,2.2,inner,turn)
            elif k=='S': cog(i,10,7.4,9.8,1.8,inner,turn,slant=1)
            elif k=='F': cog(i,4,0,9.6,2.2,inner,turn,twist=.05); cog(i,1,2.2,2.2,0,mix(inner,(255,255,255),.2))
            else:
                for y,w in ((6,1),(16,-1)):
                    for v in range(9):
                        for x in range(6,26): f=math.sin((v+.5)/9*math.pi); i.putpixel((x,y+v),mix((30,32,37),mix(inner,(0,0,0),.45 if (x+w*v+round(turn*5)*w)%5<2 else 0),.25+.75*f)+(255,))
        elif k=='R': [bolt(i,x,y,c) for x in (2,7,12,18,23,28) for y in (*[2]*t,*[28]*b)]
        elif k=='i': [bolt(i,x,y,c) for x in (n,29-n) for y in (n,29-n)]
        else: [bolt(i,*((x,y) if k=='B' else (y,x)),c) for x,s in ((2,l if k=='B' else t),(28,r if k=='B' else b)) if s for y in (11,18)]
    if parts=='b' or set('fwk')&set(parts):   # the plain ones show faintly where one plate ends
        if not r: d.line((31,2*t,31,31-2*b),fill=mix(i.getpixel((31,15))[:3],(0,0,0),.10))
        if not b: d.line((2*l,31,31-2*r,31),fill=mix(i.getpixel((15,31))[:3],(0,0,0),.10))
    return i

PH=0.0   # where in its round a running machine is, 0 to 1; standing still is 0
def pic2(m):
    """Every machine's picture, 16 x 16: steel in greys, and what it works on in its own colour. Running it moves, but keeps its shape, so that it can be told at any moment."""
    t=PH; K=int(t*8+.001); i=Image.new('RGBA',(16,16),(0,0,0,0)); d=ImageDraw.Draw(i); R=lambda c,*q:d.rectangle(q,fill=c); E=lambda c,*q:d.ellipse(q,fill=c); T=lambda c,*q:d.polygon(q,fill=c); Ln=lambda c,w,*q:d.line(q,fill=c,width=w)
    hi=lambda c:mix(c,(255,255,255),.5); lo=lambda c:mix(c,(0,0,0),.35); down=lambda k:round(k*(1-math.cos(2*math.pi*t))/2); at=lambda r,a,x=7.5,y=7.5:(x+r*math.cos(math.radians(a)),y+r*math.sin(math.radians(a)))
    F1,F2,F3=(255,122,30),(255,214,70),(255,246,214); BLUE_,GREEN_,RED_,PINK,TEAL,GOLD,COPPER,WOOD,BRICK,STONE=(70,160,255),(70,222,104),(255,86,70),(236,104,255),(40,206,190),(255,206,72),(236,134,84),(176,122,70),(196,96,72),(140,146,156); PIT=(58,40,70)
    def flame(x,y,big=1):
        k=(K//2+x)%4 if t else 0; s,u=(0,1,0,-1)[k],(0,1,0,1)[k]
        if big: T(F1,(x+4+s,y+u),(x+7,y+4-u),(x+8,y+7),(x+6,y+10),(x+2,y+10),(x,y+7),(x+1,y+3+u),(x+2,y+5)); T(F2,(x+4+s,y+5+u),(x+6,y+8),(x+5,y+10),(x+3,y+10),(x+2,y+8))
        else: T(F1,(x+2+s,y+u),(x+4,y+3),(x+3,y+5),(x+1,y+5),(x,y+3)); R(F2,x+2,y+3-u,x+2,y+5)
    def bubbles(c,*spots):
        """Each spot is x, its lowest and its highest y, and how far it is on its way at first."""
        for x,a,b,f in spots: y=a-int((t+f)%1*(a-b+1)); R(hi(c),x,y,x,y)
    def bolt(c,*q):
        s=(0,0,1,0,0,-1,0,0)[K]; T(F3 if K in(2,5) else c,*[(x+s,y) for x,y in q])
    def cog(c,x,y,r,turn=45):
        E(c,x-r,y-r,x+r,y+r)
        for a in range(0,360,45): px,py=at(r+1,a+turn*t,x,y); R(c,round(px-.6),round(py-.6),round(px+.6),round(py+.6))
    if m=='centrifuge':
        E(W_,0,0,15,15); E(PIT,2,2,13,13)
        for a in range(0,360,90): x,y=at(4,a+90*t); R(PINK,round(x-1.5),round(y-1.5),round(x+1.5),round(y+1.5))
        R(W_,6,6,9,9); R(D_,7,7,8,8)
    elif m=='extractor': c=(60,190,255); q=down(2); R(S_,1,0,14,1); T(c,(7,4+q),(8,4+q),(12,10),(3,10)); E(c,3,6,12,15); R(W_,4,2,11,2+q); R(hi(c),5,9,6,12-q); R(hi(c),6,13,7,13)
    elif m=='assembler': c=(92,140,255); q=down(1); y=down(2); R(D_,6,0,9,1); R(W_,2-q,2,13+q,4); R(W_,2-q,5,4-q,8); R(W_,11+q,5,13+q,8); R(S_,4-q,8,4-q,9); R(S_,11+q,8,11+q,9); R(c,5,7+y,10,12+y//2); R(hi(c),5,7+y,10,8+y//2); R(S_,0,14,15,15)
    elif m=='circuit_assembler':
        c=(38,160,92)
        for n,k in enumerate((4,7,10)): y=F3 if t and K//2==n else GOLD; R(y,k,0,k+1,15); R(y,0,k,15,k+1)
        R(c,2,2,13,13); R((30,44,40),5,5,10,10); x,y=((6,6),(8,6),(8,8),(6,8))[K//2]; R(hi(c),x,y,x+1,y+1)
    elif m in('chemical_reactor','reactor'): c=GREEN_; g=(44,62,60); T(W_,(5,5),(10,5),(15,13),(15,15),(0,15),(0,13)); R(W_,5,0,10,1); R(W_,6,2,9,5); R(g,7,2,8,6); T(g,(7,6),(8,6),(11,10),(4,10)); T(c,(4,10),(11,10),(13,13),(2,13)); bubbles(c,(5,13,10,.3),(7,13,4,.0),(9,13,9,.6),(11,13,11,.1)); R(hi(c),5,10,7,10)
    elif m=='macerator':
        q=down(1); c=RED_; R(S_,0,0,15,2+q); R(S_,0,13-q,15,15)
        for k in (0,6,11): T(W_,(k,3+q),(k+4,3+q),(k+2,6+q))
        for k in (3,8): T(W_,(k,12-q),(k+4,12-q),(k+2,9-q))
        s=(0,0,1,1,0,0,-1,-1)[K]; R(c,3+s,7,6+s,8); R(hi(c),4+s,7,5+s,7); R(c,9-s,7,12-s,8); R(lo(c),11-s,8,12-s,8)
    elif m=='electric_furnace':
        k=K//2; s,u=(0,1,0,-1)[k],(0,1,0,1)[k]; T(F1,(8+s,u),(11,4-u),(13,7),(13,11),(10,14),(5,14),(2,11),(2,7),(4,4+u),(5,7),(7,4)); T(F2,(8+s,6+u),(10,9),(10,12),(8,14),(7,14),(5,12),(5,10-u)); R(S_,1,15,14,15); R(F3,7,11+u,8,13)
    elif m=='electrolyzer': R(S_,0,3,2,15); R(S_,13,3,15,15); R(RED_ if K%4!=2 else hi(RED_),0,0,2,3); R(BLUE_ if K%4!=0 or not t else hi(BLUE_),13,0,15,3); bolt((255,214,56),(9,0),(4,8),(7,8),(5,15),(11,6),(8,6))
    elif m=='mixer':
        w=(4,3,1,2,4,3,1,2)[K]; s=(0,1,1,0,0,-1,-1,0)[K]; T(W_,(0,5),(15,5),(12,15),(3,15)); T(TEAL,(2,7),(13,7),(11,13),(4,13)); R(hi(TEAL),3+s+(s!=0),7,5+s+(s!=0),7); R(hi(TEAL),10-s,8,11-s,8); R(D_,7,0,8,10); R(K_,8-w,10,7+w,11)
    elif m=='bender': q=down(3); T(S_,(3,q),(12,q),(8,6+q//2),(7,6+q//2)); R(W_,3,0,12,1+q); y=(255,208,56); T(y,(0,5),(3,5),(7,10),(8,10),(12,5),(15,5),(15,7),(9,14),(6,14),(0,7)); R(hi(y),0,5,2,5); R(hi(y),13,5,15,5)
    elif m=='compressor': c=(255,164,52); q=down(2); R(S_,1,0,14,1); R(S_,6,2,9,3); R(W_,4,2+q,11,4+q); R(S_,1,14,14,15); R(W_,4,11,11,13); R(c,2-q//2,6+q,13+q//2,9); R(hi(c),2-q//2,6+q,13+q//2,6+q); R(lo(c),2-q//2,9,13+q//2,9)
    elif m=='wiremill':
        c=COPPER; R(W_,1,0,14,2); R(W_,1,13,14,15); R(c,3,3,12,12)
        for y in range(3): R(lo(c),3,5+(y*3+K//2 if t else y*3)%8,12,5+(y*3+K//2 if t else y*3)%8)
        q=(0,1,2,3,3,2,1,0)[K]; R(c,13,5+q,15,6+q)
    elif m=='lathe':
        c=(186,220,70); s=down(4); R(S_,0,2,3,12); R(W_,3,4,4,10); R(c,5,5,15,9); R(hi(c),5,5+K//2%2,15,6+K//2%2); R(lo(c),5,9,15,9); T(W_,(6+s,15),(12+s,15),(10+s,10),(8+s,10))
        if t: R(F2,8+s+K%2,9,8+s+K%2,9)
    elif m=='freezer':
        c=(120,216,255); w=(232,248,255); Ln(c,2,2,2,13,13); Ln(c,2,13,2,2,13); R(w,7,0,8,15); R(w,0,7,15,8)
        for x,y in ((5,2),(10,2),(5,13),(10,13),(2,5),(13,5),(2,10),(13,10)): R(c,x,y,x,y)
        if t: [R(BLUE_,round(x),round(y),round(x),round(y)) for a in (0,90,180,270) for r in (1+K%7,) for x,y in (at(r,a),at(r,a,8.4,8.4))]; [R(F3,round(x),round(y),round(x),round(y)) for a in (45,135,225,315) for x,y in (at(2+K%7,a),)]
    elif m=='alloy_smelter':
        q=down(2); R(COPPER,1,q,6,3+q); R(S_,9,2-q if t else 0,14,5-q if t else 3); T(D_,(0,6),(15,6),(12,13),(3,13)); T(GOLD,(2,7),(13,7),(12,9),(3,9)); x=3+K; R(F3,x,7,x+1,7) if t else None
        for n,x in enumerate((3,7,11)): R((F1,F2)[(n+K//2)%2],x,14-(n+K//2)%2 if t else 14,x+1,15)
    elif m=='arc_furnace':
        R(S_,3,0,5,7); R(S_,10,0,12,7); T(D_,(0,10),(3,10),(4,13),(11,13),(12,10),(15,10),(13,15),(2,15)); R((F1,F2)[K//2%2],5,12,10,12); c=(190,225,255) if K%4!=2 else F3; q=(0,1,0,-1)[K//2]
        T(c,(4,8),(7,10+q),(8,8-q),(11,8),(9,11),(8,10+q),(6,12))
    elif m=='autoclave': d.rounded_rectangle((0,3,15,13),4,fill=S_); d.rounded_rectangle((2,5,13,11),3,fill=(40,58,80)); q=down(1); T(PINK,(7,5),(8,5),(10+q,8),(8,11),(7,11),(5-q,8)); y=(6,7,8,9,9,8,7,6)[K]; R(hi(PINK),7,y,7,min(10,y+2)); bubbles(BLUE_,(3,10,6,.1),(12,10,6,.6)); R(D_,3,14,4,15); R(D_,11,14,12,15); R(W_,6,1,9,2)
    elif m=='block_breaker': q=down(2); T(S_,(4,q),(11,q),(8,8+q),(7,8+q)); R(W_,3,0,12,1+q); c=STONE; s=q//2; R(c,1-s,10,6-s,15); R(c,9+s,10,14+s,15); R(lo(c),7-s,11,8+s,15); R(hi(c),1-s,10,5-s,10); R(hi(c),10+s,10,14+s,10); T(S_,(4,q),(11,q),(8,8+q),(7,8+q))
    elif m=='brewery': c=(214,140,255); R(WOOD,6,0,9,1); R(W_,6,2,9,5); E(W_,1,4,14,15); E((52,44,64),3,6,12,13); T(c,(3,9),(12,9),(12,11),(10,13),(5,13),(3,11)); bubbles(c,(5,13,9,.4),(7,12,7,.0),(9,13,8,.65),(11,11,9,.2))
    elif m=='canner': y=6+(0,5,4,3,2,1,0,0)[K]; R(S_,3,2,12,15); R(W_,3,2,12,3); R(W_,3,14,12,15); R((44,54,50),3,6,12,11); R(GREEN_,3,y,12,11); R(hi(GREEN_),4,min(11,y+1),5,min(11,y+4)); R(D_,5,0,10,1)
    elif m=='chemical_bath': q=down(3); T(W_,(0,6),(15,6),(13,15),(2,15)); R(COPPER,5,q,10,4+q); R(hi(COPPER),5,q,10,q); T(BLUE_,(2,8),(13,8),(12,13),(3,13)); s=K//2%2; R(hi(BLUE_),3+s,8,6+s,8); R(hi(BLUE_),9+s,10,9+s,10)
    elif m=='cutter':
        cog(W_,7.5,6.5,5); E(S_,5,4,10,9); R(D_,7,6,8,7); R(WOOD,0,11,15,15); R(hi(WOOD),0,11,15,11); R(K_,7,11,8,14)
        if t: x,y=((10,9),(11,8),(13,8),(14,10))[K%4]; R(hi(WOOD),x,y,x,y); x,y=((9,9),(12,9),(13,10),(15,9))[(K+2)%4]; R(GOLD,x,y,x,y)
    elif m=='distillery':
        E(W_,0,5,9,15); E((60,48,44),2,7,7,13); T(COPPER,(2,10),(7,10),(7,12),(5,13),(3,13)); bubbles(COPPER,(3,12,8,.2),(5,12,8,.7)); R(W_,3,1,5,5); Ln(W_,2,4,1,11,1); Ln(W_,2,12,1,12,7); q=(0,0,0,1,1,1,0,0)[K]; T(BLUE_,(12,9+q),(14,12+q),(13,15),(11,15),(10,12+q)); R(hi(BLUE_),11,12+q,11,13)
    elif m=='distillation_tower':
        R(S_,4,0,11,15); R(W_,4,0,5,15)
        for n,(y,c) in enumerate(((2,(255,226,120)),(6,F1),(10,COPPER),(13,(110,70,60)))): q=t and K//2==3-n; c=hi(c) if q else c; R(c,6,y,9,y+1); R(c,12,y,15,y+1)
        R(D_,1,13,3,15)
    elif m=='electromagnetic_separator': d.arc((1,0,14,13),180,360,fill=RED_,width=4); R(RED_,1,6,4,9); R(RED_,11,6,14,9); R(W_,1,10,4,12); R(W_,11,10,14,12); q=down(3); s=down(2); R(STONE,6,8-s,7,9-s); R(STONE,8,12-q,9,13-q); R(STONE,3,14-(q>1),4,15-(q>1)); R(STONE,12,14-(s>1),13,15-(s>1))
    elif m=='extruder': x=(15,10,11,12,13,14,15,15)[K]; R(S_,0,3,7,12); R(W_,0,3,7,4); T(D_,(8,4),(10,6),(10,9),(8,11)); R(F1,10,6,x,9); R(F2,10,6,x,7); R(D_,2,6,5,9); q=2+K//2; R(F1,q,7,q,8) if t else None
    elif m=='fermenter': c=(150,200,60); R(S_,3,0,12,1); d.rounded_rectangle((1,2,14,15),3,fill=W_); d.rounded_rectangle((3,4,12,13),2,fill=(44,54,36)); R(c,3,8,12,13); bubbles(c,(5,13,7,.55),(7,13,8,.1),(9,13,5,.3),(11,13,8,.8)); s=K//2%2; R(hi(c),3+s*2,8,5+s*2,8)
    elif m=='fluid_heater': q=down(1); T(BLUE_,(7,0),(8,0),(12,6),(3,6)); E(BLUE_,3,2,12,10); R(hi(BLUE_),5,5,6,7); bubbles(BLUE_,(8,9,4,.1),(10,9,5,.6)) if t else None; [flame(x,10,0) for x in (0,5,10)]
    elif m=='fluid_solidifier':
        c=(120,216,255); q=down(2); T(BLUE_,(4,q),(6,3+q),(5,6+q),(3,6+q),(2,3+q)); R(D_,9,0,10,4+q//2); T(D_,(7,4+q//2),(12,4+q//2),(10,6+q//2),(9,6+q//2)); R(S_,0,8,15,15); R(c,3,10,12,13); R(hi(c),3,10,12,10); x=3+K; R(F3,x,11,x+1,12) if t else None
    elif m=='forge_hammer':
        q=(0,0,0,1,2,2,1,0)[K]; R(S_,2,q,13,5+q); R(W_,2,q,13,1+q); R(D_,6,6+q,9,7+q); s=q==2; R(F1,4-s,9+s,11+s,10); R(F2,5,9+s,8,9+s); T(S_,(0,12),(15,12),(12,15),(3,15)); R(W_,0,12,15,12)
        if s: R(F2,1,9-K%2,1,9-K%2); R(F2,14,8+K%2,14,8+K%2)
    elif m=='forming_press': q=down(3); R(S_,0,0,15,3); R(D_,6,4,9,5); R(W_,4,4+q-(q>0),11,5+q-(q>0)); R(GOLD,1,8,14,10); R(K_,6,8,9,10); R(W_,0,12,15,12); R(S_,0,13,15,15); R(D_,1,4,2,7); R(D_,13,4,14,7)
    elif m in('gas_collector','air_scrubber'):
        up=m=='air_scrubber'; c=(206,214,224) if up else (186,224,255); q=down(2); g=GREEN_ if up else BLUE_
        if up: T(g,(7,10-q//2),(8,10-q//2),(12,13-q//2),(3,13-q//2)); R(g,6,13-q//2,9,15-q)
        E(c,0,3,6,9); E(c,3,0,11,8); E(c,8,2,15,9); R(c,3,6,12,9)
        if not up: q=(0,1,1,0,0,-1,-1,0)[K]; T(g,(3,12+q),(12,12+q),(8,15),(7,15)); R(g,6,11,9,12+q)
        if t: x=2+K+K//2; R(F3,x,4,x+1,4); R(BLUE_ if not up else STONE,13-K,6,14-K,6)
    elif m=='miner':
        q=(0,1,1,0,0,1,1,0)[K]; R(S_,3,0,12,3+q); R(W_,3,0,12,0); T(GOLD,(4,4+q),(11,4+q),(8,13+q),(7,13+q)); [Ln(lo(GOLD),1,4+max(0,(y-4))//3,y+q,11-max(0,(y-3))//3,y-1+q) for y in (range(6+K%4-(4 if K%4>1 else 0)+(2 if K%4>1 else 0),12,4) if t else (6,9))]
        R(STONE,0,12,4,15); R(STONE,11,12,15,15); R(lo(STONE),5,14,10,15)
        if t: x,y=((4,11),(3,10),(2,10),(1,11))[K%4]; R(STONE,x,y,x,y); R(STONE,15-x,y,15-x,y)
    elif m=='laser_engraver': R(S_,4,0,11,4); R(W_,4,0,11,1); R(D_,6,5,9,6); R((70,80,130),0,12,15,15); R((130,150,220),0,12,15,12); w=(0,0,1,2,3,4,5,0)[K]; R(RED_,6-w,12,9+w,12); R(RED_ if K%2==0 else hi(RED_),7,7,8,11); R(F3,7,10,8,11); (R(F2,5-K%2,10,5-K%2,10),R(F2,10+K%2,9,10+K%2,9)) if t else None
    elif m=='ore_washer': q=down(2); T(W_,(0,7),(15,7),(13,15),(2,15)); T(COPPER,(4,4+q),(7,2+q),(11,3+q),(12,6+q),(9,8+q),(5,7+q)); R(hi(COPPER),6,3+q,8,4+q); T(BLUE_,(2,9),(13,9),(12,13),(3,13)); y=(1+K)%8 if t else 1; R(BLUE_,2,y,3,min(8,y+2)); y=(K+4)%8 if t else 0; R(BLUE_,13,y,14,min(8,y+2)); R(hi(BLUE_),4+K//2,9,6+K//2,9) if t else None
    elif m=='packer': q=down(2); T(WOOD,(0,5),(15,5),(15,15),(0,15)); R(hi(WOOD),0,5,15,6); T(lo(WOOD),(0,4),(3-q,1),(7-q,1),(7-q,4)); T(lo(WOOD),(8+q,4),(8+q,1),(12+q,1),(15,4)); (R(COPPER,6,4-q if q<2 else 1,9,4),) if q else None; R(W_,6,5,9,15); R(S_,6,9,9,15)
    elif m=='polarizer':
        q=(0,0,1,1,1,1,0,0)[K]; R(RED_,0,3,7-q,12); R(BLUE_,8+q,3,15,12); R(W_,2,6,3,9); R(W_,4,6,5,7); R(W_,11,6,13,6); R(W_,11,8,13,9); on=not t or K//2%2==0
        R(W_,0,1,3,2) if on else R(W_,4,0,6,1); R(W_,12,1,15,2) if on else R(W_,9,0,11,1)
        if q: R(F2,7,5+K%2,8,5+K%2); R(F2,7,10-K%2,8,10-K%2)
    elif m=='rock_crusher': c=STONE; q=down(2); T(c,(4,5),(9,3),(14,7),(13,13),(5,14),(1,10)); T(hi(c),(4,5),(9,3),(10,6),(5,8)); (Ln(lo(c),1,8,6,7,9),Ln(lo(c),1,7,9,9,12)) if K in(3,4,5) else None; R(BLUE_,q,q,3+q,3+q); R(F1,12-q,q,15-q,3+q); R(F2,13-q,q,14-q,1+q)
    elif m in('scanner','research_station'): E(W_,0,0,11,11); E((34,60,90),2,2,9,9); Ln(S_,3,10,10,14,14); c=TEAL if m=='scanner' else PINK; y=(5,6,7,8,6,4,3,4)[K]; R(c,3,5,8,6); R(hi(c),4,3,5,4) if not t else R(hi(c),3+(y in(3,8)),y,8-(y in(3,8)),y)
    elif m=='sifter':
        s=(0,0,1,1,0,0,-1,-1)[K]; R(S_,max(0,s),4,15+min(0,s),6); R(D_,max(0,s),7,15+min(0,s),8); [R(W_,k+s,7,k+1+s,8) for k in (1,4,7,10,13)]; R(COPPER,2-s,1,5-s,3); R(COPPER,7-s,0,11-s,3)
        for x,y in ((3,2),(8,1),(12,3),(6,5)): y=9+(y+K)%8 if t else 9+y; R(COPPER,x,y,x+1,min(15,y+1)) if y<16 else None
    elif m=='thermal_centrifuge': E(W_,1,0,14,11); E(PIT,3,2,12,9); [R(F1,round(x-1.4),round(y-1.2),round(x+1.4),round(y+1.2)) for a in range(0,360,90) for x,y in (at(3,a+90*t,7.5,5.5),)]; R(W_,6,5,9,6); [flame(x,10,0) for x in (0,5,10)]
    elif m=='coal': R(S_,1,0,14,4); R(W_,1,0,14,1); flame(4,5); T((52,54,62),(0,13),(4,11),(11,11),(15,13),(15,15),(0,15)); R((96,100,112),3,12,4,12); (R(F1,5+K%3,13,6+K%3,13),R(F1,10-K%3,14,10-K%3,14)) if t else None
    elif m=='lava': q=(0,0,1,1,2,2,1,1)[K]; R(S_,1,0,14,4); R(W_,1,0,14,1); T(F1,(1,8-q//2),(4,6+q//2),(7,8-q//2),(10,6+q//2),(14,8-q//2),(14,15),(1,15)); R(F2,3+q,9,5+q,10); R(F2,9-q,11,12-q,12); R(F2,4,13-q//2,6,13-q//2)
    elif m=='solar':
        E(F2,4,4,11,11); E(F3,6,6,9,9); q=down(1)
        for x,y,X,Y,dx,dy in ((7,0,8,2,0,1),(7,13,8,15,0,-1),(0,7,2,8,1,0),(13,7,15,8,-1,0)): R(F1,x+q*dx*(dx>0),y+q*dy*(dy>0),X+q*dx*(dx<0),Y+q*dy*(dy<0))
        for x,y,dx,dy in ((2,2,-1,-1),(12,2,1,-1),(2,12,-1,1),(12,12,1,1)): R(F1,x+q*dx,y+q*dy,x+1+q*dx,y+1+q*dy)
    elif m=='combustion':
        q=down(2); x,y=at(2.4,360*t-90,9,12.5); R(S_,1,0,14,9); R((50,40,40),3,2,12,9); R(W_,3,5-q+1 if t else 5,12,8-q if t else 7); (R(F1,4,2,11,4-q if t else 4),R(F2,6,2,9,2 if t else 3)) if q<2 else None; Ln(D_,2,7,8,round(x),round(y)); E(W_,6,10,12,15); R(D_,round(x)-1,round(y)-1,round(x),round(y)) if t else R(D_,8,12,10,13)
    elif m in('steam_turbine','gas_turbine','plasma_turbine'):
        c=dict(steam_turbine=(104,190,246),gas_turbine=F1,plasma_turbine=(190,110,255))[m]
        for a in range(0,360,60): T(c,at(2,a+60*t),at(7.6,a-14+60*t),at(7.6,a+22+60*t))
        E(W_,5,5,10,10); R(D_,7,7,8,8)
    elif m=='boiler': d.rounded_rectangle((1,0,14,9),3,fill=S_); R(W_,3,1,12,2); E(W_,5,3,10,8); x,y=((7,5),(8,4),(8,4),(8,5),(8,5),(8,5),(8,4),(7,4))[K]; R(RED_,7,5,9,6) if not t else (R(RED_,7,5,8,6),R(RED_,x,y,x+1,y)); [flame(x,10,0) for x in (0,5,10)]
    elif m=='assembly_line':
        R(D_,0,11,15,14); s=round(6*t) if t else 0
        for k in (0,4,8,12): E(W_,k,11,k+3,14); (R(D_,k+1+(K//2%4 in(1,2)),12+(K//2%4 in(2,3)),k+1+(K//2%4 in(1,2)),12+(K//2%4 in(2,3)))) if t else None
        for n,c in enumerate((BLUE_,GREEN_,GOLD)): x=(n*6+round(18*t))%18 if t else n*6; x=x-2 if x>15 else x; R(c,x,6,min(15,x+3),10)
        q=down(1); R(S_,6,0,9,2); R(W_,7,3,8,4+q); R(W_,4,2,5,4+q); R(W_,10,2,11,4+q)
    elif m=='cracking_unit': c=(255,150,60); q=down(1); E(c,q,5,5+q,10); E(c,10+q-(q>0),0,15,5); E(c,10+q-(q>0),10,15,15); Ln(S_,2,5,7,10,3); Ln(S_,2,5,8,10,12); bolt(F2,(8,4),(6,8),(8,8),(7,12),(10,7),(8,7))
    elif m=='data_bank':
        for n,y in enumerate((0,6,12)): R(S_,0,y,15,y+3); R(D_,1,y+1,9,y+2); x=1+(K+n*3)%8; R(BLUE_,x,y+1,x+1,y+2) if t else None; on=not t or (K+n*2)%4<2; R(BLUE_ if on else D_,11,y+1,12,y+2); R(GREEN_ if not t or (K+n)%3 else D_,14,y+1,14,y+2)
    elif m=='evaporation_plant':
        q=down(1); E(F2,4-q,-q,11+q,7+q); R(F3,6,2,9,5); R(W_,0,10,15,15); R(BLUE_,1,11,14,13); s=K//2; R(hi(BLUE_),2+s,11,6+s,11)
        for n,x in enumerate((2,7,13)): y=9-(K+n*3)%5 if t else 8; R(S_,x,y-(1 if t else 0),x+(n==1),y if t else 9)
    elif m=='drilling_rig': q=(0,1,1,0,0,1,1,0)[K]; Ln(S_,2,7,0,1,14); Ln(S_,2,8,0,14,14); R(W_,4,8,11,9); R(D_,7,2+q*2,8,12); R(W_,7,3+K%4*2,8,3+K%4*2) if t else None; T((50,50,60),(7,11),(8,11),(11,15),(4,15)); R(BLUE_,6-q,14,9+q,15)
    elif m=='fusion_reactor':
        c=(120,170,255); E(S_,0,0,15,15); E(c,2,2,13,13); E((236,244,255),4,4,11,11); E((30,30,60),5,5,10,10); R(PINK,7,7,8,8)
        if t: [R(F3 if n else PINK,round(x-.6),round(y-.6),round(x+.6),round(y+.6)) for n,a in enumerate((0,180)) for x,y in (at(4.8,a+360*t),)]
    elif m=='hpca':
        c=PINK; R(S_,2,2,13,13); R((40,30,60),4,4,11,11); q=down(1); R(c,6-q,6-q,9+q,9+q); R(hi(c),7,7,8,8) if t else None
        for n,k in enumerate((4,10)): f=lambda s:hi(c) if t and (K//2+n+s)%4==0 else c; R(f(0),k,0,k+1,1); R(f(1),k,14,k+1,15); R(f(2),0,k,1,k+1); R(f(3),14,k,15,k+1)
    elif m=='implosion_compressor':
        q=down(2)
        for a in range(0,360,45): T(F1 if a%90 else F2,at(3,a-30),at(8-(q if a%90 else 2-q if t else 0),a),at(3,a+30))
        E(F3,5,5,10,10); E(RED_,6+(q>1),6+(q>1),9-(q>1),9-(q>1))
    elif m=='multi_furnace': flame(0,0); flame(7,0); R(S_,0,12,15,15); R(W_,0,12,15,12)
    elif m=='tank': s=K//2%2; d.rounded_rectangle((2,0,13,15),2,fill=S_); R((34,54,80),4,2,11,13); R(BLUE_,4,6,11,13); R(hi(BLUE_),4,6,11,6); R(hi(BLUE_),5,8,5,11)
    elif m=='network_switch':
        q=((3,3,12,3),(12,12,3,12),(3,12,3,3),(12,3,12,12),(3,3,12,12)); [Ln(S_,1,*a) for a in q]
        for a in q if t else (): x,y=round(a[0]+(a[2]-a[0])*t),round(a[1]+(a[3]-a[1])*t); R(F3,x,y,x,y)
        for n,(x,y,c) in enumerate(((0,0,BLUE_),(11,0,GREEN_),(11,11,PINK),(0,11,GOLD))): E(hi(c) if t and K//2==n else c,x,y,x+4,y+4)
    elif m=='power_substation': R(S_,5,0,10,1); R(W_,2,2,13,15); R((40,44,54),4,4,11,13); y=13-round(9*t); R((60,92,70),4,y,11,13) if t else None; bolt(F2,(9,4),(5,9),(7,9),(6,13),(10,8),(8,8))
    elif m=='primitive_blast_furnace': R(BRICK,0,0,15,15); [R(lo(BRICK),0,y,15,y) for y in (3,7,11)]; R((40,28,28),3,4,12,15); flame(4,4); R(F3,7,13,8,14)
    elif m=='primitive_pump': q=(0,0,0,1,1,1,0,0)[K]; R(S_,2,1,10,4); R(S_,8,1,11,8); R(W_,2,1,10,2); R(D_,4,0,7,0); T(BLUE_,(9,9+q),(10,9+q),(13,13),(11,15),(8,15),(6,13)); R(hi(BLUE_),8,12,8,13)
    elif m=='pyrolyse_oven': R(WOOD,1,0,14,4); E((222,180,120),11,0,15,4); R(lo(WOOD),2,2,9,2); R(F1,3+K,4,4+K,4) if t else None; flame(0,6); flame(7,6)
    elif m=='coke_oven': T((58,60,70),(3,5),(8,2),(13,5),(12,10),(5,10),(2,8)); T((110,114,128),(4,5),(8,3),(9,5),(6,7)); (R(F1,6+K%3,8,7+K%3,8),R(F1,10,5+K%3,10,6+K%3)) if t else None; [flame(x,10,0) for x in (0,5,10)]
    elif m=='processing_array':
        for n,(x,y,c) in enumerate(((0,0,BLUE_),(9,0,GREEN_),(9,9,RED_),(0,9,GOLD))): q=t and K//2==n; R(W_ if q else S_,x,y,x+6,y+6); R(hi(c) if q else c,x+2-(1 if q else 0),y+2-(1 if q else 0),x+4+(1 if q else 0),y+4+(1 if q else 0))
    elif m=='tank_valve': E(RED_,1,1,14,14); E((40,30,34),4,4,11,11); R(RED_,7,2,8,13); R(RED_,2,7,13,8); E(W_,6,6,9,9)
    elif m=='ebf': flame(4,3); R(S_,0,0,15,1); R(S_,0,14,15,15); [R(hi(COPPER) if t and K//2==3-n else COPPER,x,y,x+2,y+1) for x in (0,13) for n,y in enumerate((3,6,9,12))]; R(F1,5,12,10,13)
    elif m=='gear': cog(S_,7.5,7.5,6); E((40,44,54),4,4,11,11); E(BLUE_,6,6,9,9)
    else: raise KeyError(m)
    return i
TURN=dict.fromkeys(('steam_turbine','gas_turbine','plasma_turbine','centrifuge','thermal_centrifuge'),(3,4))   # how many bright streaks, and frames until the next one stands where this one was
def blur(name,k):
    """What spins fast, as the eye sees it: no blades any more, but a disc with streaks of light that trail off behind them."""
    n,steps=TURN[name]; turbine='turbine' in name; y0=5.5 if name=='thermal_centrifuge' else 7.5; c=(255,122,30) if name in('gas_turbine','thermal_centrifuge') else (104,190,246) if name=='steam_turbine' else (190,110,255) if turbine else (236,104,255)
    r0,r1=(3.1,7.9) if turbine else (2.2,5.7) if name=='centrifuge' else (1.6,4.3); dark=mix(c,(20,22,28),.52); o=Image.new('RGBA',(16,16),(0,0,0,0)); p=o.load()
    for y in range(16):
        for x in range(16):
            s=h=0
            for a in (-.33,0,.33):
                for b in (-.33,0,.33):
                    X,Y=x+a-7.5,y+b-y0; r=math.hypot(X,Y)
                    if not r0<=r<=r1: continue
                    # u: how far behind the front of a streak this spot is, 0 to 1. Streaks lean back towards the rim.
                    u=((k/steps*360/n-math.degrees(math.atan2(Y,X))-(r-r0)*(5 if turbine else 0))%(360/n))/(360/n); h+=1; s+=(1-u)**1.35
            if h>=5: f=round(s/h*6)/6; p[x,y]=(mix(mix(dark,c,min(1,f*1.5)),(255,255,255),max(0,f-.66)*1.3))+(255,)
    return o
def frames(name,n=8):
    """A running machine: every frame with its own shadow, the lamp green."""
    global PH; out=[]
    for k in range(n):
        PH=k/n; s=shade(pic2(name)); s.alpha_composite(blur(name,k)) if name in TURN else None; a=s.getchannel('A').point(lambda v:255*(v>0)); g=none(); g.paste(Image.new('RGBA',(16,16),(14,15,19,255)),(9,9),a); g.alpha_composite(calm(s),(8,8)); ImageDraw.Draw(g).rectangle((24,6,25,7),fill=LAMP); out.append(g)
    PH=0.0; return out
def calm(i):
    """Glowing pictures: white steel a little darker, or shaders turn it into one white spot."""
    o=i.copy(); p=o.load()
    for y in range(o.height):
        for x in range(o.width):
            r,g,b,a=p[x,y]
            if a and min(r,g,b)>150 and max(r,g,b)-min(r,g,b)<45: p[x,y]=(round(r*.92),round(g*.93),round(b*.95),a)
    return o

def inside(name):
    """The colour a machine's window has: the strongest one in its picture."""
    n={}
    for c,(r,g,b,a) in pic2(name).getcolors(256):
        if a and max(r,g,b)-min(r,g,b)>70: n[r,g,b]=n.get((r,g,b),0)+c
    return max(n,key=n.get) if n else (130,190,235)
def window(name,state,k=0):
    """The window in a single machine's sides, 64 x 64, as the wall and what glows on it: glass in the machine's colour, dark when it stands still, lit with small lights rising while it runs, grey with a red lamp when paused.
    The user picked this over two others that also work, and for the front the machine's inside (insides.py): the machine's own picture, small, on the side, and that picture moving behind the glass (this function in commit 7df7b436 draws it)."""
    wall,glow=Image.new('RGBA',(64,64),(0,0,0,0)),Image.new('RGBA',(64,64),(0,0,0,0)); w=ImageDraw.Draw(wall); q=inside(name); run=state=='run'; x=glow if run else wall; d=ImageDraw.Draw(x)
    w.rounded_rectangle((22,15,41,46),4,fill=(24,26,31)); w.line((26,47,38,47),fill=(255,255,255,90)); w.line((26,14,38,14),fill=(0,0,0,110)); w.rounded_rectangle((23,16,40,45),3,outline=(92,98,110)); w.line((26,16,37,16),fill=(126,133,146)); w.rounded_rectangle((24,17,39,44),2,fill=(16,18,22))
    for y in range(19,43):
        f=(y-19)/23; g=mix(q,(62,66,74),.8) if state=='pause' else q; d.line((25,y,38,y),fill=mix(mix(g,(255,255,255),.22),mix(g,(0,0,0),.30),f) if run else mix(mix(g,(34,37,44),.62),mix(g,(18,20,25),.80),f))
    if run:
        for n in range(4): y=42-int((k/8+n*.29)%1*23); a=(27,34,30,36)[n]; d.rectangle((a,y,a+1,min(42,y+1)),fill=mix(q,(255,255,255),.72))
    px=x.load()
    for X,Y,h,s in ((26,21,11,.7 if run else .22),(27,21,5,.4 if run else .12)):   # light on the glass
        for y in range(Y,Y+h): px[X,y]=mix(px[X,y][:3],(255,255,255),s)+(255,)
    if state=='pause': ImageDraw.Draw(glow).rectangle((36,19,37,20),fill=RED)
    return wall,glow
# Every coil block's own colour, as far apart as they go
COILS=dict(cupronickel=(236,124,48),kanthal=(246,208,60),nichrome=(246,132,186),rtm_alloy=(62,104,246),hssg=(76,196,92),naquadah=(74,78,90),trinium=(168,78,238),tritanium=(228,34,34),
    molybdenum_disilicide=(150,98,58),tungstensteel=(48,200,208),superconductor=(240,243,248))
ITEM,ENDER,VIOLET,LASER,DATA=(255,150,50),(26,150,126),(178,92,250),(255,72,64),(60,214,196)
def mark(m):
    """What covers and the rarer hatches show, 16 x 16. Orange is items, blue is fluids, yellow is energy."""
    i=Image.new('RGBA',(16,16),(0,0,0,0)); d=ImageDraw.Draw(i); R=lambda c,*q:d.rectangle(q,fill=c); E=lambda c,*q:d.ellipse(q,fill=c); T=lambda c,*q:d.polygon(q,fill=c); hi=lambda c:mix(c,(255,255,255),.5); lo=lambda c:mix(c,(0,0,0),.4); RED_,GOLD,PIT=(255,64,56),(255,206,72),(12,13,17)
    def cube(x,y,n,c=ITEM): R(c,x,y,x+n,y+n); R(hi(c),x,y,x+n,y+n//3); R(lo(c),x+n//2,y+n//3+1,x+n//2+(n>6),y+n//3+2)
    def drop(x,y,c=BLUE): T(c,(x+3,y),(x+4,y),(x+7,y+5),(x,y+5)); E(c,x,y+3,x+7,y+10); R(hi(c),x+2,y+5,x+2,y+8)
    def bolt(x,y): T(YELLOW,(x+5,y),(x,y+6),(x+3,y+6),(x+1,y+11),(x+7,y+4),(x+4,y+4),(x+7,y))
    kind,_,what=m.partition(' ')
    if kind=='conveyor': R(D_,0,9,15,14); [E(S_,x,9,x+5,14) for x in (0,5,10)]; [R(K_,x+2,11,x+3,12) for x in (0,5,10)]; cube(4,1,7)
    elif kind=='pump': drop(4,2)
    elif kind=='arm': R(S_,1,13,8,15); R(W_,3,5,5,13); R(W_,3,3,12,5); E(S_,2,2,6,6); R(D_,4,4,4,4); R(S_,11,5,13,6); R(S_,10,7,10,9); R(S_,14,7,14,9); cube(10,10,5)
    elif kind=='filter':
        c=BLUE if 'fluid' in what else ITEM; T(W_,(0,1),(15,1),(15,3),(9,9),(9,15),(6,13),(6,9),(0,3)); R(c,2,2,13,3); R(c,4,4,11,4); R(c,5,5,10,5)
        if 'tag' in what: [R(GOLD,*q) for q in ((11,8,11,14),(14,8,14,14),(10,9,15,9),(10,13,15,13))]
        if 'smart' in what: E(GOLD,10,9,15,14); R(PIT,12,11,13,12)
    elif kind=='detector':
        if what=='item': cube(3,3,9)
        elif what=='fluid': drop(4,2)
        elif what=='energy': bolt(4,2)
        elif what=='activity': T((90,232,120),(4,2),(5,2),(12,7),(12,8),(5,13),(4,13))
        elif what=='maintenance': d.line((3,12,10,5),fill=W_,width=3); E(W_,8,1,14,7); T((0,0,0,0),(11,4),(15,0),(15,4)); R((0,0,0,0),11,0,13,3); E(W_,1,10,5,14); R(PIT,3,12,3,12)
    elif kind=='voiding': R(S_,2,2,13,3); R(S_,6,0,9,1); T(S_,(3,5),(12,5),(11,15),(4,15)); [R(D_,x,6,x,14) for x in (5,10)]; (cube(6,7,3) if what=='item' else [E(BLUE,6,9,9,12),R(BLUE,7,7,8,9)])
    elif kind=='ender': c=dict(item=ITEM,fluid=BLUE,redstone=RED_)[what]; E(lo(ENDER),0,0,15,15); E(ENDER,1,1,14,14); E(hi(ENDER),3,2,7,5); E(PIT,4,4,11,11); (cube(5,5,5) if what=='item' else E(c,5,5,10,10))
    elif kind=='shutter': [(R(S_,0,y,15,y+2),R(D_,0,y+3,15,y+3)) for y in (0,4,8,12)]
    elif kind=='controller': R(D_,2,10,13,15); R(S_,3,11,12,14); R(PIT,7,12,8,13); d.line((8,12,12,3),fill=W_,width=2); E(RED_,10,0,14,4)
    elif kind=='storage': c=(196,132,62); R(c,1,2,14,14); R(hi(c),1,2,14,4); R(lo(c),1,7,14,7); R(W_,6,6,9,9); R(PIT,7,7,8,8)
    elif kind=='crafting': c=(196,132,62); R(c,0,0,15,15); [R(PIT,x,y,x+2,y+2) for x in (2,6,11) for y in (2,6,11)]
    elif kind=='water': drop(4,0); R(W_,2,12,13,12); E(W_,0,10,7,15); E(W_,8,10,15,15); E(PIT,2,12,5,13); E(PIT,10,12,13,13)
    elif kind=='monitor': R(S_,0,1,15,12); R(PIT,1,2,14,11); R(S_,5,13,10,14); [R((90,232,120),2,y,x,y) for y,x in ((4,10),(6,12),(8,7))]
    elif kind=='wireless': R(S_,7,6,8,15); R(S_,5,14,10,15); E(ITEM,6,4,9,7); [d.arc(q,a,b,fill=ITEM) for q in ((3,1,12,10),(0,-2,15,13)) for a,b in ((145,215),(325,35))]
    elif kind=='crystal': c=W_ if what else VIOLET; T(c,(7,1),(8,1),(12,6),(12,8),(8,14),(7,14),(3,8),(3,6)); T(hi(c) if not what else (255,255,255),(7,2),(7,8),(4,7)); T(lo(c) if not what else S_,(8,8),(11,7),(8,13))
    elif kind=='pattern': [(R(VIOLET,x,y,x+3,y+3),R(hi(VIOLET),x,y,x+3,y)) for x in (1,6,11) for y in (1,6,11)]
    elif kind=='proxy': [(R(VIOLET,x,y,x+6,y+6),R(hi(VIOLET),x,y,x+6,y),R(PIT,x+2,y+2,x+4,y+4)) for x,y in ((0,0),(9,9))]; d.line((5,5,10,10),fill=W_,width=2)
    elif kind=='stick': R(D_,4,0,11,15); R(S_,5,0,10,2); R(DATA,5,5,10,12); [R(K_,6,y,9,y) for y in (7,9)]; R(hi(DATA),5,5,10,5)
    elif kind=='bits':
        for x,y,k in ((1,1,1),(5,1,0),(11,1,1),(1,9,0),(7,9,1),(11,9,0)): R(DATA,x,y,x+(k==0)*3,y+5); k or R(PIT,x+1,y+1,x+2,y+4)
    elif kind=='chip': [(R(GOLD,k,0,k,15),R(GOLD,0,k,15,k)) for k in (4,7,8,11)]; R((52,60,74),2,2,13,13); R(DATA,5,5,10,10); R(hi(DATA),5,5,10,5)
    return i
def lay(i,s,at=(8,8)): a=s.getchannel('A').point(lambda v:255*(v>0)); i.paste(Image.new('RGBA',s.size,(14,15,19,255)),(at[0]+1,at[1]+1),a); i.alpha_composite(calm(shade(s)),at); return i
MOVES={'conveyor':ORANGE,'arm':ORANGE,'pump':BLUE}
COVERS=dict(filter='filter item',item_filter='filter item',fluid_filter='filter fluid',ore_dictionary_filter='filter item tag',smart_item_filter='filter item smart',shutter='shutter',machine_controller='controller',storage='storage',crafting='crafting',infinite_water='water',
    computer_monitor='monitor',wireless_transmitter='wireless',**{f'{k}_detector':'detector '+k for k in ('item','fluid','energy','activity','maintenance')},**{f'{k}_voiding':'voiding '+k for k in ('item','fluid')},**{f'ender_{k}_link':'ender '+k for k in ('item','fluid','redstone')})
def cover(name,way=None,k=0,more=False):
    """A cover: its picture on a dark plate with a steel rim. What moves things has arrows, which slide the way it moves them; detectors have a red rim, filters and voiding the colour of what they are for, and advanced ones a gold plus."""
    i=none(); d=ImageDraw.Draw(i)
    if way: d.rectangle((7,7,24,24),fill=K_); d.rectangle((7,7,24,24),outline=(58,63,74)); lay(i,mark(name)); return points(i,MOVES[name],way,(2,1,0,0)[k] if way=='in' else (0,1,2,2)[k])
    m=COVERS[name]; rim=(214,54,48) if 'detector' in m else BLUE if 'fluid' in m else ORANGE if 'item' in m else (214,54,48) if 'redstone' in m else (150,158,172)
    d.rounded_rectangle((3,3,28,28),3,fill=mix(rim,(0,0,0),.45)); d.rounded_rectangle((3,3,27,27),3,fill=rim); d.line((5,3,25,3),fill=mix(rim,(255,255,255),.45)); d.line((3,5,3,25),fill=mix(rim,(255,255,255),.3)); d.rounded_rectangle((5,5,26,26),2,fill=K_); d.line((6,5,25,5),fill=(16,17,21)); lay(i,mark(m))
    if more: d.rectangle((20,2,29,11),fill=K_); d.rectangle((24,3,25,10),fill=(255,214,70)); d.rectangle((21,6,28,7),fill=(255,214,70))
    return i
def item(i,c=(104,111,124)):
    """The same picture as an item: on a steel plate, a little wider than the cover's own."""
    o=none(); d=ImageDraw.Draw(o); d.rounded_rectangle((0,0,31,31),4,fill=mix(c,(0,0,0),.5)); d.rounded_rectangle((0,0,30,30),4,fill=mix(c,(255,255,255),.3)); d.rounded_rectangle((1,1,30,30),4,fill=c); o.alpha_composite(i); return o
def wheel(n,r,r2,hole):
    """A gear, drawn eight times as large and then made small, so that its teeth are all alike."""
    m=Image.new('L',(256,256),0); d=ImageDraw.Draw(m); at=lambda q,b:(128+8*q*math.cos(b),128+8*q*math.sin(b)); w=math.pi/n*.62
    for a in range(n): b=2*math.pi*a/n; d.polygon([at(r-1,b-w*1.25),at(r2,b-w*.8),at(r2,b+w*.8),at(r-1,b+w*1.25)],fill=255)
    for q,c in ((r,255),(hole,0)): d.ellipse((128-8*q,128-8*q,128+8*q,128+8*q),fill=c)
    return m.resize((32,32),Image.BOX).point(lambda v:255*(v>127))
def shape(m):
    """The hollow in a mold."""
    i=Image.new('L',(32,32),0); d=ImageDraw.Draw(i); r=lambda *a,f=255:d.rectangle(a,fill=f); e=lambda *a,f=255:d.ellipse(a,fill=f); p=lambda *a,f=255:d.polygon(a,fill=f)
    if m.endswith('_pipe'):
        a,b=dict(tiny=(3,1),small=(5,2),normal=(7,4),large=(9,6),huge=(11,8))[m[:-5]]; r(16-a,16-a,15+a,15+a); r(16-b,16-b,15+b,15+b,f=0)
    elif m=='anvil': r(6,8,25,13); p((3,8),(8,8),(8,13)); r(12,14,19,19); r(8,20,23,24)
    elif m=='ball': e(6,6,25,25)
    elif m=='block': r(7,7,24,24)
    elif m=='bottle': r(13,4,18,8); p((13,9),(18,9),(23,15),(8,15)); r(8,15,23,26)
    elif m=='cylinder': e(8,4,23,11); r(8,8,23,23); e(8,20,23,27); d.arc((8,4,23,11),0,180,fill=0)
    elif m=='gear': return wheel(8,8.5,13,4)
    elif m=='small_gear': return wheel(6,5.5,9,2)
    elif m=='rotor':
        for a in range(4): b=math.pi/2*a; p(*[(15.5+q*math.cos(b+s),15.5+q*math.sin(b+s)) for q,s in ((3,-.5),(12.5,-.12),(12.5,.62),(4,.9))])
        e(11,11,20,20); e(14,14,17,17,f=0)
    elif m=='ingot': p((9,10),(22,10),(27,22),(4,22))
    elif m=='nugget': p((13,11),(18,11),(21,15),(20,20),(12,21),(10,16))
    elif m=='plate': r(4,12,27,19)
    elif m=='foil': r(4,15,27,16)
    elif m=='name': [r(6,y,x,y+2) for y,x in ((8,25),(14,21),(20,24))]
    elif m=='pill': d.line((11,20,20,11),fill=255,width=8); e(6,16,14,25); e(17,6,25,15); d.line((13,12,19,18),fill=0)
    elif m=='bolt': r(10,8,21,12); r(14,13,17,24)
    elif m=='cell': d.rounded_rectangle((9,5,22,26),3,fill=255); d.rounded_rectangle((12,8,19,23),2,fill=0)
    elif m=='ring': e(5,5,26,26); e(9,9,22,22,f=0)
    elif m=='rod': d.line((8,23,23,8),fill=255,width=5)
    elif m=='wire': [e(x,y,x+5,y+5) for x,y in ((7,7),(19,7),(7,19),(19,19),(13,13))]
    return i
def mold(m,c):
    """A mold: casting is blue, since a fluid runs in, and extruding orange, since items go in. The hollow is dark, with light on its lower edge."""
    i=none(); d=ImageDraw.Draw(i); d.rounded_rectangle((1,1,30,30),4,fill=mix(c,(0,0,0),.5)); d.rounded_rectangle((1,1,29,29),4,fill=mix(c,(255,255,255),.45))
    for y in range(2,30): d.line((2+(y in(2,29)),y,29-(y in(2,29)),y),fill=mix(mix(c,(255,255,255),.14),mix(c,(0,0,0),.12),(y-2)/27))
    s=shape(m); light=Image.new('L',(32,32),0); light.paste(s,(1,1)); stamp(i,light,(0,0),mix(c,(255,255,255),.6)); stamp(i,s,(0,0),mix(c,(0,0,0),.82)); return i
def circuit(n):
    """A programmed circuit is its number; the tens have a colour of their own."""
    c=((22,122,84),(38,88,186),(128,62,176),(184,64,40))[n//10]; i=none(); d=ImageDraw.Draw(i)
    for x in (5,11,17,23): d.rectangle((x,1,x+3,30),fill=(214,176,74)); d.line((x+3,1,x+3,30),fill=(140,108,40))
    d.rounded_rectangle((1,4,30,27),3,fill=mix(c,(0,0,0),.5)); d.rounded_rectangle((1,4,29,26),3,fill=mix(c,(255,255,255),.35))
    for y in range(5,27): d.line((2,y,29,y),fill=mix(mix(c,(255,255,255),.08),mix(c,(0,0,0),.22),(y-5)/21))
    return number(i,str(n),(255,255,255),16,16,mix(c,(0,0,0),.7))
def parallel(text,on):
    """The parallel hatch: how many at once, between two lines side by side. It lights up while its machine runs."""
    i,_=plated(None); c=(120,236,255) if on else (150,178,190); d=ImageDraw.Draw(i); g=none(); [q.rectangle((7,y,24,y+1),fill=c) for q in (d,ImageDraw.Draw(g)) for y in (6,24)]; number(i,text,c); return i,number(g,text,c,edge=None)
def laser(text,way):
    """A laser hatch: a red lens, arrows for in or out, and its amps."""
    i,g=none(),none(); d,e=ImageDraw.Draw(i),ImageDraw.Draw(g); d.rounded_rectangle((3,2,28,29),3,fill=(58,63,74)); d.rounded_rectangle((4,3,27,28),3,fill=K_)
    for q in (d,e):
        q.ellipse((11,4,20,13),fill=LASER); q.ellipse((13,6,18,11),fill=(255,214,204))
        for n in range(4):
            for a in ((5+n,) if way=='in' else (8-n,)): q.rectangle((a,5+n,a,12-n),fill=LASER); q.rectangle((31-a,5+n,31-a,12-n),fill=LASER)
    number(i,text,(255,255,255),16,21); return i,g
def boxed(pic,colour=None,frame=LIGHTG,fill=DARKG):
    """A hatch with a picture in its square."""
    i=none(); d=ImageDraw.Draw(i); d.rectangle((7,7,24,24),fill=frame); d.rectangle((8,8,23,23),fill=fill); i=shade(i,.8); i.alpha_composite(shade(mark(pic)),(8,8))
    for side,c,way in colour or (): points(i,c,way,1,side)
    return i
plate=lambda c,edge=0:none()   # hatches are drawn on nothing; the casing below is its own picture
flat=lambda:plated(None)[0]
# How bright the pictures glow, of 15. Shaders make full light about twice as bright as the picture itself: colours turn white, and idle machines shone like running ones.
RUN_LIGHT,IDLE_LIGHT,HATCH_LIGHT=11,7,9
SPEED=dict(steam_turbine=1,gas_turbine=1,plasma_turbine=1,centrifuge=1,cutter=1,mixer=2,combustion=1,thermal_centrifuge=1,forge_hammer=2,lathe=2,freezer=4,autoclave=4,canner=4,tank=6,evaporation_plant=5,chemical_bath=4,ore_washer=4,gear=2,solar=5)
SAME='alloy_smelter arc_furnace assembler autoclave bender block_breaker brewery canner centrifuge chemical_bath chemical_reactor circuit_assembler compressor cutter distillery electric_furnace electrolyzer electromagnetic_separator extractor extruder fermenter fluid_heater fluid_solidifier forge_hammer forming_press gas_collector air_scrubber laser_engraver lathe macerator miner mixer ore_washer packer polarizer rock_crusher scanner sifter thermal_centrifuge wiremill'.split()
FRONTS={'machines/'+m:m for m in SAME}
FRONTS.update({'machines/furnace':'electric_furnace','machines/steam_miner':'miner','machines/high_pressure_steam_miner':'miner','generators/boiler/coal':'coal','generators/boiler/lava':'lava'})
FRONTS.update({'multiblock/'+a:b for a,b in dict(assembly_line='assembly_line',bedrock_ore_miner='miner',coke_oven='coke_oven',cracking_unit='cracking_unit',data_bank='data_bank',distillation_tower='distillation_tower',electric_blast_furnace='ebf',
    evaporation_plant='evaporation_plant',fluid_drilling_rig='drilling_rig',fusion_reactor='fusion_reactor',hpca='hpca',implosion_compressor='implosion_compressor',large_chemical_reactor='chemical_reactor',large_miner='miner',multi_furnace='multi_furnace',
    multiblock_tank='tank',network_switch='network_switch',power_substation='power_substation',primitive_blast_furnace='primitive_blast_furnace',primitive_pump='primitive_pump',pyrolyse_oven='pyrolyse_oven',research_station='research_station',
    steam_grinder='macerator',steam_oven='electric_furnace',tank_valve='tank_valve',vacuum_freezer='freezer',processing_array='processing_array',advanced_processing_array='processing_array',multiblock_workable='gear',blast_furnace='ebf').items()})
FRONTS.update({'multiblock/gcym/'+a:b for a,b in dict(blast_alloy_smelter='alloy_smelter',large_arc_smelter='arc_furnace',large_assembler='assembler',large_autoclave='autoclave',large_brewer='brewery',large_centrifuge='centrifuge',large_chemical_bath='chemical_bath',
    large_circuit_assembler='circuit_assembler',large_cutter='cutter',large_distillery='distillery',large_electrolyzer='electrolyzer',large_engraving_laser='laser_engraver',large_extractor='extractor',large_extruder='extruder',large_maceration_tower='macerator',
    large_material_press='forming_press',large_mixer='mixer',large_packer='packer',large_sifting_funnel='sifter',large_solidifier='fluid_solidifier',large_wiremill='wiremill',mega_blast_furnace='ebf',mega_vacuum_freezer='freezer').items()})
FRONTS.update({'multiblock/generator/'+a:b for a,b in dict(extreme_combustion_engine='combustion',large_combustion_engine='combustion',large_gas_turbine='gas_turbine',large_plasma_turbine='plasma_turbine',large_steam_turbine='steam_turbine',large_bronze_boiler='boiler',
    large_steel_boiler='boiler',large_titanium_boiler='boiler',large_tungstensteel_boiler='boiler').items()})
WINDOWS=[f for f in FRONTS if not f.startswith('multiblock/')]   # single machines, steam machines and boilers
SIDES={'generators/combustion':'combustion','generators/steam_turbine':'steam_turbine','generators/gas_turbine':'gas_turbine'}
WALLS=dict(heatproof=(104,150,120),inert_ptfe=(66,71,80),frost_proof=(120,178,202)); RED,OFFC=(255,70,70),(92,99,109); clear=none()
TIER.update(ULV=(104,98,96),IV=(66,82,168),LuV=(206,209,217),ZPM=(52,55,61),UV=(58,120,80))
STRIPE.update(ULV=(255,85,85),LV=(119,136,153),MV=(255,140,0),HV=(255,215,0),EV=(105,105,105),IV=(65,105,225),LuV=(255,0,255),ZPM=(72,209,204),UV=(0,128,0),UHV=(139,0,0),UEV=(139,0,139),UIV=(0,0,205),UXV=(255,69,0),OpV=(220,20,60),MAX=(189,183,107))
def each(i,f):
    o=i.copy(); p=o.load()
    for y in range(o.height):
        for x in range(o.width):
            if p[x,y][3]: p[x,y]=tuple(f(p[x,y][:3]))+(255,)
    return o
over=lambda i,g:(lambda o:(o.alpha_composite(g),o)[1])(i.copy())
def mean(b,cut=0): i=Image.open(io.BytesIO(b)).convert('RGB'); w=i.width; return i.crop((round(w*cut),)*2+(w-round(w*cut),)*2).resize((1,1),Image.BOX).getpixel((0,0))
def rich(c,colour=1.25,light=1.0): g=sum(c)/3; return tuple(max(0,min(255,round((g+(v-g)*colour)*light))) for v in c)
def glass(c,pane,extra):
    """A block of glass, and the picture it joins with: four tiles with no edge, the edges left and right, those above and below, and only the inner corners."""
    L,D=mix(c,(255,255,255),.3),mix(c,(0,0,0),.35)
    def tile(sides='',corners=False):
        i=Image.new('RGBA',(32,32),pane); d=ImageDraw.Draw(i)
        if extra=='line':
            q=mix(c,(0,0,0),.15)
            for s,l in dict(l=(5,0,5,31),r=(26,0,26,31),t=(0,5,31,5),b=(0,26,31,26)).items():
                if s in sides: d.line(l,fill=q)
            if len(sides)==4:
                for x,y in ((2,2),(27,2),(2,27),(27,27)): d.rectangle((x,y,x+2,y+2),fill=pane)
                d.line((2,5,4,5),fill=pane); d.line((27,5,29,5),fill=pane); d.line((2,26,4,26),fill=pane); d.line((27,26,29,26),fill=pane)
                for x in (5,26): d.line((x,2,x,4),fill=pane); d.line((x,27,x,29),fill=pane)
            if corners:
                for l in ((0,5,5,5),(5,0,5,5),(26,5,31,5),(26,0,26,5),(0,26,5,26),(5,26,5,31),(26,26,31,26),(26,26,26,31)): d.line(l,fill=q)
        if len(sides)==4:
            if extra=='plates':
                for x,y,u,v in ((2,2,1,1),(29,2,-1,1),(2,29,1,-1),(29,29,-1,-1)):
                    for m in range(7): d.line((x,y+v*m,x+u*(6-m),y+v*m),fill=c)
                bolts(i,c)
            for x,y,n in ((8,12,5),(8,15,8),(18,23,6)): d.line((x,y,x+n-1,y-n+1),fill=mix(c,(255,255,255),.6)+((pane[3]+90,) if pane[3] else ()))
        for s,a,b,q in (('l',(1,0,1,31),(0,0,0,31),L),('t',(0,1,31,1),(0,0,31,0),L),('r',(30,0,30,31),(31,0,31,31),D),('b',(0,30,31,30),(0,31,31,31),D)):
            if s in sides: d.line(a,fill=c); d.line(b,fill=q)
        if len(sides)==4: d.line((1,1,30,1),fill=c); d.line((1,1,1,30),fill=c)
        if corners:
            for x in (0,30):
                for y in (0,30): d.rectangle((x,y,x+1,y+1),fill=c)
        return i
    o=Image.new('RGBA',(64,64))
    for i,at in ((tile(),(0,0)),(tile('lr'),(32,0)),(tile('tb'),(0,32)),(tile(corners=True),(32,32))): o.paste(i,at)
    return tile('lrtb'),o
WARN=dict(acidhazard='o',antimatterhazard='o',biohazard='o',bosshazard='o',causalityhazard='o',explosionhazard='o',firehazard='o',frosthazard='o',generichazard='v',gregificationhazard='o',highpressurehazard='o',hightemperaturehazard='o',highvoltagehazard='v',
    laserhazard='v',magichazard='',magneticfieldhazard='o',mobhazard='o',mobspawnhazard='o',noisehazard='o',radioactivehazard='o',spatialhazard='o',turrethazard='o',voidhazard='o')
SIGN,INK=(244,190,40),(34,32,32)
def warn(m,c):
    """A warning sign, round or with three corners, on a bolted wall of this colour. Its symbol is drawn eight times as large and made small."""
    i=bolts(skin(c,.17,.05),c); mask=lambda:Image.new('L',(256,256),0); q=mask(); d=ImageDraw.Draw(q); small=lambda q:q.resize((32,32),Image.BOX).point(lambda v:255*(v>=120)); up=lambda a:[(x*8,y*8) if isinstance(x,(int,float)) else x for x,y in a]
    P=lambda *a,f=255:d.polygon(up(a),fill=f); E=lambda x,y,r,f=255:d.ellipse(((x-r)*8,(y-r)*8,(x+r)*8,(y+r)*8),fill=f); R=lambda x,y,u,v,f=255:d.rectangle((x*8,y*8,u*8-1,v*8-1),fill=f)
    at=lambda x,y,a,r:(x+r*math.cos(math.radians(a)),y+r*math.sin(math.radians(a))); line=lambda a,b,w,f=255:d.line(up((a,b)),fill=f,width=round(w*8))
    ring=lambda x,y,r,w,a=0,b=360:d.arc(((x-r)*8,(y-r)*8,(x+r)*8,(y+r)*8),a,b,fill=255,width=round(w*8))
    if m=='acidhazard': P((22.4,6.4),(24.2,10.2),(16,14),(14.2,10.2)); P((14.8,8.8),(13,9.6),(15.4,15),(17.2,14.2)); E(12.6,18,1.5); P((12.6,14.8),(14,17.6),(11.2,17.6)); R(8,21,24,24); E(12.6,21,2.3,0)
    elif m=='antimatterhazard': E(16,16,8.4); d.pieslice((9*8,9*8,23*8,23*8),270,450,fill=0); R(9.5,15,13.5,17,0); R(15,8,17,24); R(18,15,22,17); R(19,14,21,18)
    elif m=='biohazard':
        for a in (30,150,270): E(*at(16,17,a,4.6),4.9)
        for a in (30,150,270): E(*at(16,17,a,5.9),3.4,0)
        for a in (30,150,270): line(at(16,17,a,7.4),at(16,17,a,12),1.7,0)
        ring(16,17,5.7,1.2); E(16,17,1.5,0)
    elif m=='bosshazard': E(16,16,6.6); R(12.4,20,19.6,24); E(13.3,16.6,1.7,0); E(18.7,16.6,1.7,0); P((16,18.2),(17,20.2),(15,20.2),f=0); R(14,22,14.8,24,0); R(17.2,22,18,24,0); P((10.4,12),(10,6.4),(13.2,9.4),(16,5.4),(18.8,9.4),(22,6.4),(21.6,12)); R(10.6,11.4,21.4,12.4,0)
    elif m=='causalityhazard': R(10,7,22,9); R(10,23,22,25); P((11,9),(21,9),(21,11),(17.2,16),(21,21),(21,23),(11,23),(11,21),(14.8,16),(11,11)); P((12.6,9.6),(19.4,9.6),(18.4,12),(13.6,12),f=0); P((16,16.6),(18.6,20),(16.8,21),(15.2,21),(13.4,20),f=0)
    elif m=='explosionhazard': E(14.6,18.4,6.2); P((16.6,11.4),(19.4,10),(21,13),(18.2,14.6)); line((19.6,11),(21.4,8.6),1.3); [line(at(22.4,8.2,a,1.4),at(22.4,8.2,a,3),1) for a in range(0,360,60)]; E(12.4,16,1.4,0)
    elif m=='firehazard': P((16.5,5.6),(18,9),(21.4,12.6),(23,17.4),(21.2,22),(17.4,24.6),(14.6,24.6),(10.8,22),(9,17.6),(10.4,13.2),(12.6,15.4),(13.6,10)); P((16.2,14.6),(19,18.8),(18.6,21.8),(16,23.2),(13.4,21.8),(13.2,19),(14.8,19.4),f=0)
    elif m=='frosthazard':
        for a in range(0,360,60):
            line((16,16),at(16,16,a+30,9.4),1.7); x,y=at(16,16,a+30,5.2)
            for b in (a-22,a+82): line((x,y),at(x,y,b,3.7),1.5)
    elif m=='generichazard': P((14,9.6),(18,9.6),(17.4,19),(14.6,19)); R(14.4,20.6,17.6,23.6)
    elif m=='gregificationhazard': ring(16,16,8,3.4,38,318); R(16,15,24,18); R(20.8,15,24,21.6)
    elif m=='highpressurehazard': ring(16,16,8.4,2); line((16,17),(20,11.4),1.9); E(16,17,1.9); [E(*at(16,16,a,4.9),.8) for a in (180,225)]; R(13,20,19,21.6)
    elif m=='hightemperaturehazard': E(14.6,9,2.4); R(12.2,9,17,19); E(14.6,20.4,4.2); R(14,9.4,15.2,15,0); [R(18.6,y,22,y+1.4) for y in (8,11,14)]
    elif m=='highvoltagehazard': P((17.8,9),(11.8,18),(15.2,18),(13.4,25),(20.6,15.4),(17,15.4),(19.2,9))
    elif m=='laserhazard': [line((13.4,19),at(13.4,19,a,5),1.1) for a in range(0,360,45)]; E(13.4,19,2.2); R(13.4,18.3,24.2,19.7)
    elif m=='magneticfieldhazard': ring(16,14.6,7.6,4.2,180,360); R(8.4,14.4,12.6,18.6); R(19.4,14.4,23.6,18.6); R(8.8,20,12.6,22.4); R(19.4,20,23.2,22.4)
    elif m=='mobhazard': R(9,9,14,14); R(18,9,23,14); R(14,14,18,21); R(12,17,20,23); R(14,21,18,23,0)
    elif m=='mobspawnhazard': [(R(x,9,x+2,23),R(9,x,23,x+2)) for x in (9,15,21)]
    elif m=='noisehazard': ring(16,15.4,7.8,2.2,180,360); d.rounded_rectangle((7.4*8,14.6*8,12.4*8,23*8),12,fill=255); d.rounded_rectangle((19.6*8,14.6*8,24.6*8,23*8),12,fill=255)
    elif m=='radioactivehazard': [d.pieslice((7*8,7*8,25*8,25*8),a-30,a+30,fill=255) for a in (90,210,330)]; E(16,16,3.1,0); E(16,16,2)
    elif m=='spatialhazard': R(9,9,23,23); R(10.6,10.6,21.4,21.4,0); [line((x,y),(32-x,32-y),1.3) for x,y in ((10,10),(22,10))]; R(12.6,12.6,19.4,19.4); R(14.2,14.2,17.8,17.8,0)
    elif m=='turrethazard': R(7.4,11,15,14); R(6.6,10.2,8.6,14.8); P((13,8.6),(22,8.6),(24,11),(24,14),(22,16.2),(13,16.2)); P((16,17),(20,17),(23,24),(13,24)); R(16.6,21,19.4,24,0)
    elif m=='voidhazard':
        E(16,16,3.2)
        for a in (0,120,240):
            for t in range(60): x,y=at(16,16,a+t*3.6,2.6+t*.11); w=1.7*(1-t/75); d.ellipse(((x-w)*8,(y-w)*8,(x+w)*8,(y+w)*8),fill=255)
    if m=='magichazard':
        star=lambda r,k:[at(16,16.8,a*36-90,r if a%2==0 else r*k) for a in range(10)]
        for l,o,f in ((star(14,.42),1,mix(c,(0,0,0),.45)),(star(14,.42),0,(74,20,104)),(star(11,.42),0,(176,58,214)),(star(6,.42),0,(226,150,248))): a=mask(); ImageDraw.Draw(a).polygon([((x+o)*8,(y+o)*8) for x,y in l],fill=255); stamp(i,small(a),(0,0),f)
        return i
    corners=lambda g:[(16,2.6+g*1.9),(29-g*1.65,26.8-g),(3+g*1.65,26.8-g)]
    for g,o,f in ((0,1,mix(c,(0,0,0),.45)),(0,0,INK),(1.3,0,SIGN)):
        a=mask(); e=ImageDraw.Draw(a); r=12.2-g; e.ellipse(((16-r+o)*8,(16-r+o)*8,(16+r+o)*8,(16+r+o)*8),fill=255) if WARN[m]=='o' else e.polygon([((x+o)*8,(y+o)*8) for x,y in corners(g)],fill=255); stamp(i,small(a),(0,0),f)
    for y in range(32):   # a little lighter at the top than at the bottom, as the wall is
        for x in range(32):
            if i.getpixel((x,y))[:3]==SIGN: i.putpixel((x,y),(mix(SIGN,(255,255,255),.22*(1-y/15)) if y<15 else mix(SIGN,(150,84,10),.3*(y-15)/16))+(255,))
    stamp(i,small(q),(0,0),INK); return i
def stripes(left,shift):
    """Yellow and black across the block; the next block goes on where this one ends, so it needs no frame."""
    i=Image.new('RGBA',(32,32))
    for y in range(32):
        for x in range(32): k=((x if left else 31-x)+y+shift)%32; i.putpixel((x,y),((250,208,84) if k==0 else (206,148,24) if k==15 else SIGN if k<15 else (58,55,54) if k==16 else (24,22,22) if k==31 else (40,38,38))+(255,))
    return i
def film(l):
    """Pictures under each other, as Minecraft wants a moving one."""
    w=l[0].width; o=Image.new('RGBA',(w,w*len(l)))
    for k,i in enumerate(l): o.paste(i,(0,w*k))
    return o
moves=lambda time,soft=False:{'animation':{'frametime':time,'interpolate':soft}}
def pack(name,text):
    z=zipfile.ZipFile(f'{OUT}/{name}.zip','w',zipfile.ZIP_DEFLATED); done=set(); ns=G.namelist(); have=set(ns)
    def put(p,i,meta=None):
        b=io.BytesIO(); i.save(b,'PNG',optimize=True); f=p if p.startswith('assets/') else P+p; z.writestr(f,b.getvalue()); done.add(p)
        if meta: z.writestr(f+'.mcmeta',json.dumps(meta))
    def casing(p,draw,meta={}):
        """A multiblock's casing, loose, and beside it what the game puts together once it is assembled (Gregsheet says when: CompatGregtechMultiblocks.Assembled): the middle of a wall, its left and right edge, its top and bottom edge, and an inner corner."""
        l=[draw(on) for on in ('','LR','TB','C')]; joined=[Image.new('RGBA',(64,64)) for _ in l[0]]; f=p if p.startswith('assets/') else P+p
        for k,o in enumerate(joined): [o.paste(x[k],(n%2*32,n//2*32)) for n,x in enumerate(l)]
        put(p,film(draw(ALL)),{**meta,'ldlib':{'connection':re.sub(r'assets/(\w+)/textures/(.*)\.png',r'\1:\2_ctm',f)}}); put(p[:-4]+'_ctm.png',film(joined),meta)
    def fronts(folder,name,face='front'):
        """Idle stands still with a grey lamp, running moves with a green one, paused is grey with a red one. Multiblocks have a picture on a plate; single machines, steam machines, boilers and generators a window that shows their inside (insides.py), with coloured glass on the sides.
        In the inventory they keep their picture, which is easier to tell at that size. What else GregTech has there is left out."""
        a=f'{folder}/overlay_{face}'; i,g=plated(name); shown=lambda c:each(g,lambda q:c if q==LAMP else q); idle=shown(OFFC); dull=lambda q:q if q==RED else mix((sum(q)//3,)*3,(40,42,46),.45)
        if folder in WINDOWS or folder in SIDES:
            put(f'{folder}/icon.png',over(i,idle)); put(f'{folder}/icon_emissive.png',idle)
            lamp=lambda i,c:(ImageDraw.Draw(i).rectangle((46,14,48,16),fill=c),i)[1]; bright=lambda i:(lambda o,b:(o.paste(calm(i.crop(b)),b),o)[1])(Image.new('RGBA',i.size),(insides.X0,insides.Y0,insides.X1+1,insides.Y1+1))   # the room is lit, its frame is not
            rest=insides.still(name); idle,run=lamp(rest.copy(),OFFC),[lamp(insides.picture(name,k),LAMP) for k in range(insides.N)]
            for q,i,g in (('',idle,bright(idle)),('_paused',each(lamp(rest,RED),dull),clear)): put(a+q+'.png',i); put(a+q+'_emissive.png',g)
            put(a+'_active.png',run[0]); put(a+'_active_emissive.png',film([bright(i) for i in run]),moves(2 if name in insides.SLOW else 1))
        else:
            f=frames(name,TURN[name][1] if name in TURN else 8)
            put(a+'.png',over(i,idle)); put(a+'_emissive.png',idle)
            # both layers move, in step, for machines that use only the first
            for q,x in (('_active',[over(flat(),x) for x in f]),('_active_emissive',f)): put(a+q+'.png',film(x),moves(SPEED.get(name,3)))
            put(a+'_paused.png',over(i,each(shown(RED),dull))); put(a+'_paused_emissive.png',clear)
        if folder in WINDOWS:
            a=f'{folder}/overlay_side'; f=[window(name,'run',k) for k in range(8)]; stop=window(name,'pause')
            put(a+'.png',window(name,'idle')[0]); put(a+'_emissive.png',clear); put(a+'_active.png',f[0][0]); put(a+'_active_emissive.png',film([x for _,x in f]),moves(SPEED.get(name,3))); put(a+'_paused.png',stop[0]); put(a+'_paused_emissive.png',stop[1])
        for n in ns:
            if n.startswith(P+folder+'/overlay_') and n.endswith('.png') and n[len(P):] not in done: put(n[len(P):],clear)
    for folder,m in FRONTS.items():
        if any(n.startswith(P+folder+'/overlay_front') for n in ns): fronts(folder,m)
    for folder,m in SIDES.items(): fronts(folder,m,'side')
    fronts('generators/boiler/solar','solar','top')
    # casings: the tiers with bolts and a strip in the colour of our label, steam machines with bolts, and multiblocks each with its own shapes
    def hull(t): f=f'casings/voltage/{t.lower()}/top.png'; k=os.path.join(KUBE,'gtceu/textures/block',f); return TIER.get(t) or rich(mean(open(k,'rb').read() if os.path.exists(k) else G.read(P+f)),1.4,1.1)
    def strip(i,c):
        for y,q in ((29,mix(c,(255,255,255),.25)),(30,c),(31,mix(c,(0,0,0),.3))): ImageDraw.Draw(i).line((0,y,31,y),fill=q)
        return i
    for t,c in STRIPE.items():
        f=f'casings/voltage/{t.lower()}/'; k=os.path.join(KUBE,'gtceu/textures/block',f,'top.png')
        if P+f+'side.png' not in have and not os.path.exists(k): continue
        w=hull(t); top,shining=armour(skin(w),w,t,c); side,lines=armour(skin(w),w,t,c,25)
        machine,box=sign_plate(strip(armour(panels(skin(w)),w,t,c,25)[0],c),t,c)
        for n,i in (('top',top),('bottom',top),('side',strip(side,c)),('side_machine',machine)): put(f+n+'.png',i)
        if t in SHINING: put(f+'lines_top.png',shining); put(f+'lines_side.png',lines); lines=lines.resize((64,64),0); ImageDraw.Draw(lines).rectangle(box,fill=(0,0,0,0)); put(f+'lines_side_machine.png',lines)
    for n in ns:
        if not n.startswith(P+'casings/') or not n.endswith('.png') or '_ctm' in n: continue
        q=n[len(P):-4]
        if re.fullmatch(r'casings/(solid/machine_casing_\w+|gcym/\w+_casing|mechanic/machine_casing_turbine_\w+|steam/(bronze|steel)/\w+)',q): m=re.sub(r'.*/|machine_casing_|_casing$','',q); a=(WALLS.get(m) or rich(mean(G.read(n))),WALL.get(m,'b'),rich(mean(G.read(n),.35))); put(q+'.png',wall(*a)) if '/steam/' in q else casing(q+'.png',lambda on:[wall(*a,on=on)])
        m=re.fullmatch(r'(casings/coils/machine_coil_\w+?)(_bloom)?',q)
        if m and P+m[1]+'.png' in have:
            c,t=COILS[m[1][27:]],heat(HOT.get(m[1][27:],4500)); casing(q+'.png',lambda on:[coil(c,t,on=on),coil(c,t,.2,on)],moves(24,True)) if m[2] else casing(q+'.png',lambda on:[coil(c,on=on)])
    # casings that do something: pipes, gearboxes, fireboxes, fans, computers and the like, and what moves or shines while they run
    own=lambda c,n: rich(mean(G.read(P+'casings/'+(c or n)+'.png'))) if c is None or isinstance(c,str) else c
    for n,(parts,c,q) in WORKS.items():
        if P+f'casings/{n}.png' in have: casing(f'casings/{n}.png',lambda on:[wall(own(c,n),parts,q,on=on)])
    for n in ('pipe/machine_casing_engine_intake','pipe/machine_casing_extreme_engine_intake','unique/crushing_wheels','unique/slicing_blades'):
        parts,c,q=WORKS[n]; casing(f'casings/{n}_active.png',lambda on:[wall(own(c,n),parts,q,-k/5,on) for k in range(5)],moves(2))
    parts,c,q=WORKS['mechanic/machine_casing_assembly_line']; l=[none() for k in range(5)]
    for k,i in enumerate(l): i.paste(wall(own(c,n),parts,q,-k/5).crop((6,6,25,25)),(6,6))
    put('casings/mechanic/machine_casing_assembly_line_bloom.png',film(l),moves(3)); fire=film([flames(k/8) for k in range(8)]); put('casings/firebox/machine_casing_firebox_bloom.png',fire,moves(3)); put('casings/unique/heat_vent_bloom.png',fire,moves(3))
    parts,c,q=WORKS['unique/electrolytic_cell']; casing('casings/unique/electrolytic_cell_active.png',lambda on:[wall(c,parts,e,on=on) for e in ((226,214,84),(84,206,214))],moves(20,True))
    casing('casings/fusion/fusion_coil.png',lambda on:[coil((150,152,160),on=on,shape=transformer)]); c=rich(mean(G.read(P+'casings/fusion/superconducting_coil.png'))); casing('casings/fusion/superconducting_coil.png',lambda on:[coil(mix(c,(150,176,206),.5),on=on,shape=transformer)])
    for n,q in (('fusion_coil',(214,196,255)),('superconducting_coil',(150,214,255))): casing(f'casings/fusion/{n}_bloom.png',lambda on:[coil(c,q,on=on,shape=transformer),coil(c,q,.2,on,transformer)],moves(24,True))
    for m in ('bronze','steel'):
        b=wall(rich(mean(G.read(P+'casings/solid/machine_coke_bricks.png'))),'n',DARK); put(f'casings/steam/bricked_{m}/bottom.png',b); c=own(METAL[m] if m=='bronze' else 'steam/steel/side',''); put(f'casings/steam/bricked_{m}/top.png',wall(c,'b',DARK))
        i=wall(c,'b B',DARK); i.paste(b.crop((0,16,32,32)),(0,16)); d=ImageDraw.Draw(i); d.line((0,14,31,14),fill=mix(c,(0,0,0),.27)); d.line((0,15,31,15),fill=mix(c,(0,0,0),.5)); put(f'casings/steam/bricked_{m}/side.png',i); put(f'casings/steam/bricked_{m}/side_machine.png',panels(i,11,13))
    i=none(); d=ImageDraw.Draw(i); d.rounded_rectangle((9,5,22,24),2,fill=(92,97,107)); d.line((11,5,20,5),fill=(140,146,156)); d.line((11,24,20,24),fill=(52,56,64)); d.rounded_rectangle((11,7,20,22),1,fill=(20,23,29)); d.line((13,12,16,9),fill=(96,108,124)); d.line((13,14,18,9),fill=(62,70,82)); put('casings/hermetic_casing/hermetic_casing_overlay.png',i)
    for n,parts in OWN.items():
        a,f=n.split(':'); f=f'{a}/textures/block/{f}.png'; b=MONI.read('assets/'+f) if a=='monilabs' else open(os.path.join(KUBE,f),'rb').read(); c,q=rich(mean(b)),rich(mean(b,.35),1.3,1.1)
        if parts[0]=='z': i=Image.open(io.BytesIO(b)).convert('RGB'); c=(62,65,71); q=(122,126,134) if n.endswith('casing') else max(i.getdata(),key=lambda q:(max(q)-min(q),sum(q)))
        lamp='q' in parts or parts[0]=='z'; casing('assets/'+f,lambda on:[wall(c,parts,q,on=on),wall(c if lamp else mix(c,(255,255,255),.1),parts,mix(q,(255,255,255),.35) if '_active' in n else mix(q,(0,0,0),.3),on=on)],moves(30,True)) if PULSE.search(n) else casing('assets/'+f,lambda on:[wall(c,parts,q,on=on)])
    for n,q in GLASS.items():
        a,f=n.split(':'); i,o=glass(*q); put(f'assets/{a}/textures/block/{f}.png',i,{'ldlib':{'connection':f'{a}:block/{f}_ctm'}}); put(f'assets/{a}/textures/block/{f}_ctm.png',o)
    for n,strong in (('prism_frame',.25),('prism_frame_active',.6)):   # MoniLabs' prism glass goes round the rainbow
        l=[glass(tuple(round(v*255) for v in colorsys.hsv_to_rgb(k/8,strong,.76)),(0,0,0,0),'') for k in range(8)]; f='assets/monilabs/textures/block/prismac/'+n
        put(f+'.png',film([i for i,o in l]),{**moves(10,True),'ldlib':{'connection':f'monilabs:block/prismac/{n}_ctm'}}); put(f+'_ctm.png',film([o for i,o in l]),moves(10,True))
    for m in WARN: put(f'casings/signs/machine_casing_{m}.png',warn(m,own(METAL['steel'],'')))
    for k,q in dict(a=(True,8),b=(False,8),c=(True,24),d=(False,24)).items(): put(f'casings/signs/machine_casing_stripes_{k}.png',stripes(*q))
    for n,(cells,t,q) in BATTERY.items():
        c=hull(t) if t else IRON; l=[bolts(wall(c,f'c{cells}',e),c,25 if t else 28) for e in ((q,mix(q,(0,0,0),.22)) if t else (q,))]
        put(f'casings/battery/{n}/side.png',film([strip(i,STRIPE[t]) for i in l]) if t else l[0],moves(40,True) if t else None); put(f'casings/battery/{n}/top.png',wall(c,'o6 q11 b',q if t else (104,108,116)))
    c,t=[COILS[k] for k in ('tritanium','kanthal','hssg','rtm_alloy')],heat(HOT['omnic']); f='assets/kubejs/textures/block/coil/omnic_matrix/coil'; casing(f+'.png',lambda on:[coil(c,on=on)]); casing(f+'_bloom.png',lambda on:[coil(c,t,on=on),coil(c,t,.2,on)],moves(24,True))
    # hatches: simple, with a little shading
    H='overlay/machine/overlay_'; base=lambda k:shade(hatch((0,0,0),k)[0],.8); arrows=lambda k:shade(hatch((0,0,0),k)[1],.8)
    for k in ('pipe','pipe 4x','pipe 9x'): put(H+k.replace(' ','_')+'.png',base(k))
    for amp in ('1a','2a','4a','8a','16a','64a'): put(H+f'energy_{amp}_tinted.png',clear)
    for side in ('in','out'):
        put(H+f'pipe_{side}_emissive.png',clear); a,b=arrows('item_'+side),arrows('fluid_'+side); dual=b.copy(); dual.paste(a.crop((8,0,24,32)),(8,0))
        for n,i in (('item',a),('fluid',b),('dual',dual)): put(H+f'{n}_hatch_{side}put.png',i)
        for amp in ('1a','2a','4a','8a','16a','64a'):
            i=shade(over(*hatch((0,0,0),('energy' if side=='in' else 'energy_out')+(amp!='1a')*' amps')),.8)
            if amp!='1a': number(i,amp[:-1],*((YELLOW,16,16,None) if side=='in' else (K_,16,16,None)),True)
            put(H+f'energy_{amp}_{side}.png',i); put(H+f'energy_{amp}_{side}_emissive.png',i)
    wrench=base('maintenance'); put(H+'maintenance.png',wrench); put(H+'maintenance_configurable.png',wrench); put(H+'muffler.png',base('muffler'))
    lamp=none(); ImageDraw.Draw(lamp).rectangle((5,5,9,9),fill=LAMP+(255,)); lamp=shade(lamp); put(H+'maintenance_full_auto.png',over(wrench,lamp)); put(H+'maintenance_full_auto_emissive.png',lamp)
    tape=wrench.copy(); d=ImageDraw.Draw(tape); [d.line((4,9+y,27,18+y),fill=c) for y,c in ((0,(250,232,180)),(1,(232,204,140)),(2,(232,204,140)),(3,(232,204,140)),(4,(232,204,140)),(5,(168,138,82)))]; put(H+'maintenance_taped.png',tape); put(H+'maintenance_cleaning.png',lay(wrench.copy(),mark('pump').crop((3,1,13,14)),(19,17))); put(H+'maintenance_cleaning_emissive.png',clear)
    # parallel, laser, ME and data hatches, and the rotor in its holder
    for n,much in enumerate(('4','16','64','256','1K','4K'),1):
        f=('assets/monilabs/textures/block/' if n>4 else '')+f'machines/parallel_hatch_mk{n}/overlay_front'; (i,_),(j,g)=parallel(much,False),parallel(much,True); put(f+'.png',i); put(f+'_active.png',j); put(f+'_emissive.png',clear); put(f+'_active_emissive.png',g)
    put(H+'laser_base.png',clear); put(H+'laser_tinted.png',clear)
    for side,way in (('source','out'),('target','in')):
        for amp,much in (('','256'),('_256a','256'),('_1024a','1K'),('_4096a','4K')): i,g=laser(much,way); put(H+f'laser_{side}{amp}.png',i); put(H+f'laser_{side}{amp}_emissive.png',g)
    A='overlay/appeng/me_'; both=lambda c,way:(('across down',c,way),)
    for n,c in (('bus',ORANGE),('hatch',BLUE)):
        for way in ('in','out'): put(A+f'{way}put_{n}.png',boxed('crystal',both(c,way)))
        put(A+f'stocking_input_{n}.png',boxed('crystal white',both(c,'in'),(226,190,255),(128,56,190)))
    mixed=(('across',BLUE,'in'),('down',ORANGE,'in')); put(A+'buffer_hatch.png',boxed('pattern',mixed)); put(A+'buffer_hatch_proxy.png',boxed('proxy',mixed))
    for n,i in (('data_hatch',boxed('stick')),('data_hatch_creative',boxed('stick',None,(255,120,220))),('data_hatch_optical',boxed('bits')),*((f'{k}_{way}',boxed(m,both(DATA,way))) for k,m in (('optical','bits'),('computation','chip')) for way in ('in','out'))): put(H+n+'.png',i); put(H+n+'_emissive.png',clear)
    T_='multiblock/large_turbine/'
    def big_wheel(k):
        """The rotor, 96 x 96 over three by three blocks, in greys: the game colours it like its metal."""
        m=Image.new('RGBA',(384,384),(0,0,0,0)); d=ImageDraw.Draw(m); q=lambda r,a:(192+r*math.cos(math.radians(a)),192+r*math.sin(math.radians(a)))
        for a in range(0,360,45): a+=k*45/6; d.polygon([q(36,a-20),q(160,a-13),q(164,a+3),q(160,a+13),q(36,a+16)],fill=(120,124,132)); d.polygon([q(36,a-20),q(160,a-13),q(164,a-1),q(36,a+2)],fill=(238,241,246))
        d.ellipse((144,144,240,240),fill=(150,154,162)); d.ellipse((150,150,230,230),fill=(236,239,244)); d.ellipse((174,174,210,210),fill=(96,100,108)); m=m.resize((96,96),Image.BOX); m.putalpha(m.getchannel('A').point(lambda v:255*(v>127))); return m
    put(T_+'rotor_idle.png',big_wheel(0)); put(T_+'rotor_spinning.png',film([big_wheel(k) for k in range(6)]),moves(1))
    ring=Image.new('RGBA',(96,96),(0,0,0,0)); d=ImageDraw.Draw(ring); d.ellipse((2,2,93,93),fill=(20,22,27)); d.ellipse((2,2,92,92),fill=(150,158,172)); d.ellipse((4,4,92,92),fill=(92,99,112)); d.ellipse((6,6,89,89),fill=(26,28,34)); put(T_+'base_ring.png',ring); put(T_+'base_bg.png',Image.new('RGBA',(96,96),(0,0,0,0)))
    i,_=plated(None); i.alpha_composite(big_wheel(0).resize((20,20),Image.BOX),(6,6)); put(H+'rotor_holder.png',i)
    # covers, and their items
    C='cover/'; I_='assets/gtceu/textures/item/'
    for n in MOVES:
        for way,q in (('out',''),('in','_inverted')):
            put(C+n+q+'.png',film([cover(n,way,k) for k in range(4)]),moves(4))
            if n!='pump': put(C+n+q+'_emissive.png',clear)
    for n in COVERS:
        put(C+n+'.png',cover(n)); q=n.split('_')[-1]
        if q in('detector','voiding') and n!='maintenance_detector': put(C+n+'_advanced.png',cover(n,more=True)); put(f'{I_}advanced_{n}_cover.png',item(cover(n,more=True)))
        if P+C+n+'_emissive.png' in have: put(C+n+'_emissive.png',clear)
        if P+C+n+'_advanced_emissive.png' in have: put(C+n+'_advanced_emissive.png',clear)
        it={'filter':None,'ore_dictionary_filter':'item_tag_filter','smart_item_filter':'item_smart_filter','item_filter':'item_filter','fluid_filter':'fluid_filter','shutter':'shutter_module_cover','crafting':'crafting_table_cover'}.get(n,n+'_cover')
        if it: put(I_+it+'.png',item(cover(n)))
    COVERS['fluid_tag']='filter fluid tag'; put(I_+'fluid_tag_filter.png',item(cover('fluid_tag')))
    # the number of a programmed circuit, and the shapes of molds
    for n in range(33): put(f'{I_}programmed_circuit/{n+1}.png',circuit(n))   # GregTech's file 1 is circuit 0
    for n in ns:
        m=re.fullmatch(r'assets/gtceu/textures/item/(\w+)_(casting|extruder)_mold\.png',n)
        if m and shape(m[1]).getbbox(): put(f'{I_}{m[1]}_{m[2]}_mold.png',mold(m[1],(92,148,214) if m[2]=='casting' else (232,138,58)))
    put(I_+'empty_mold.png',mold('',(140,146,156)))
    # models: the arrows of hatches and the rings of transformers and battery buffers glow, so does every machine that has no glowing picture in GregTech, and all turn grey when paused
    M='assets/gtceu/models/block/machine/'
    for n in ('part/hatch_machine_emissive','part/hatch_machine_emissive_color_ring','part/hatch_machine','part/hatch_machine_color_ring','transformer_like_machine'):
        j=json.loads(G.read(M+f'template/{n}.json'))
        for e in j['elements']:
            if any(f['texture'] in('#overlay','#overlay_emissive','#overlay_in_io_emissive') for f in e['faces'].values()): e.update(forge_data={'block_light':HATCH_LIGHT,'sky_light':0},shade=False)
        z.writestr(M+f'template/{n}.json',json.dumps(j))
    models=0; root='gtceu:block/'; lit={}
    # the lines on machines from ZPM up: a layer of their own between the casing and the picture, soft at rest and brighter while the machine runs
    lines=lambda level:{'from':[-.005]*3,'to':[16.005]*3,'forge_data':{'block_light':level,'sky_light':0},'shade':False,'faces':{f:{'uv':[0,0,16,16],'texture':'#lines_top' if f in ('up','down') else '#lines_side','cullface':f} for f in ('north','south','west','east','up','down')}}
    for t in map(str.lower,SHINING):
        n=f'assets/gtceu/models/block/casings/voltage/{t}.json'; j=json.loads(G.read(n)); e=json.loads(G.read(M+'template/sided/sided.json'))['elements']; e.insert(1,lines(IDLE_LIGHT)); j['textures'].update({f'lines_{k}':f'{root}casings/voltage/{t}/lines_{k}' for k in ('top','side')}); z.writestr(n,json.dumps({**j,'elements':e}))
    def light(parent,level,plain=''):
        """A machine's base model again, with its glowing layer at this light; plain='_plain': without a high tier's lines, for a hatch in an assembled multiblock."""
        if (parent,level,plain) not in lit:
            p,t=parent,parent.rsplit('/',1)[1]
            while 'elements' not in (j:=json.loads(G.read(f'assets/gtceu/models/{p[6:]}.json'))): p=j['parent']
            for e in j['elements']:
                if 'forge_data' in e: e['forge_data']={'block_light':level,'sky_light':0}
            if parent==f'{root}casings/voltage/{t}' and t in map(str.lower,SHINING) and not plain: j['elements'].insert(1,lines(level))
            lit[parent,level,plain]=f'{root}lit/{parent[len(root):]}_{level}{plain}'; z.writestr(f'assets/gtceu/models/{lit[parent,level,plain][6:]}.json',json.dumps({'parent':parent,'elements':j['elements']}))
        return lit[parent,level,plain]
    def around(e):
        """The lines around a block of these parts. The front of quantum chests and tanks is a frame around a window: there the lines are only on the frame."""
        layer=lines(IDLE_LIGHT); frame=[q for q in e if q['faces'].get('north',{}).get('texture')=='#side' and q['from'][2]==q['to'][2]==0]; front=layer['faces'].pop('north') if frame else {}
        return [layer,*({**layer,'from':[*q['from'][:2],-.005],'to':[*q['to'][:2],-.005],'faces':{'north':{**front,'uv':q['faces']['north']['uv']}}} for q in frame)]
    def lined(j):
        """The lines of a high tier on blocks that are no single machine: hatches, transformers, battery buffers, chargers, quantum chests and tanks. A hatch has them only while it is loose, for an assembled multiblock gives it its own casing. Says whether it changed anything."""
        found=False
        for k,v in [*j.get('variants',{}).items(),*((json.dumps(p.get('when','')),p.get('apply')) for p in j.get('multipart',[]))]:
            if 'replaceable_textures' in j and not re.search(r'is_formed\W+false',k): continue
            for v in v if isinstance(v,list) else [v]:
                m=v.get('model') if isinstance(v,dict) else None; x=re.fullmatch(root+r'(casings/voltage/(\w+))/side',m.get('textures',{}).get('side','')) if isinstance(m,dict) else None
                if not x or x[2] not in map(str.lower,SHINING): continue
                p=parent=m['parent']; read=lambda p:json.loads(next(q for q in (z,G,MONI,*MUTILS) if f'assets/{p.replace(":","/models/",1)}.json' in q.NameToInfo).read(f'assets/{p.replace(":","/models/",1)}.json'))
                if parent not in lit:
                    while 'elements' not in (e:=read(p)): p=e['parent']
                    e=e['elements']; at=[n for n,q in enumerate(e) if any(f['texture']=='#side' for f in q['faces'].values())]; lit[parent]=parent
                    if at and not any(f['texture']=='#lines_side' for q in e for f in q['faces'].values()): lit[parent]=f'{root}lit/lines/'+parent.split('block/',1)[1]; e[at[-1]+1:at[-1]+1]=around(e); z.writestr(f'assets/gtceu/models/{lit[parent][6:]}.json',json.dumps({'parent':parent,'elements':e}))
                if lit[parent]!=parent: m['parent']=lit[parent]; m['textures'].update({f'lines_{q}':f'{root}{x[1]}/lines_{q}' for q in ('top','side')}); found=True
        return found
    # hatches that share one picture in GregTech get one each, and all glow alike
    for k in ('input','output'):
        for amp in ('','_4a','_16a','_64a'):
            j=json.loads(G.read(M+f'part/energy_{k}_hatch{amp}.json')); [e.update(forge_data={'block_light':HATCH_LIGHT,'sky_light':0}) for e in j['elements'] if 'forge_data' in e]; z.writestr(M+f'part/energy_{k}_hatch{amp}.json',json.dumps(j))
    def swap(n,glow=False,**new):
        """This block's model again, with other pictures; glow: with its bright layer as bright as other hatches."""
        f=os.path.join(KUBE,M[7:]+n+'.json'); j=json.loads(open(f,encoding='utf8').read() if os.path.exists(f) else G.read(M+n+'.json'))   # Monifactory made ME stocking EV
        for q,v in j['variants'].items(): v['model'].setdefault('textures',{}).update({k:f'{root}{x}' for k,x in new.items()}); v['model']['parent']=light(v['model']['parent'],HATCH_LIGHT,'_plain' if 'is_formed=true' in q else '') if glow else v['model']['parent']
        lined(j); z.writestr(M+n+'.json',json.dumps(j))
    for n in ns:
        m=re.fullmatch(M+r'(\w+_(\d+a)_laser_(source|target)_hatch|\w+_parallel_hatch)\.json',n)
        if m: q=H+f'laser_{m[3]}_{m[2]}'; swap(m[1],True,**({f'overlay_laser_{m[3]}':q,f'overlay_laser_{m[3]}_emissive':q+'_emissive'} if m[2] else {}))
    for n in MONI.namelist():   # MoniLabs' parallel hatches have no glowing picture in their models
        if re.fullmatch(r'assets/monilabs/models/block/machine/\w+_parallel_hatch\.json',n):
            j=json.loads(MONI.read(n))
            for q,v in j['variants'].items(): m=v['model']; m['textures']['overlay_front_emissive']=m['textures']['overlay_front']+'_emissive'; m['parent']=light(m['parent'],HATCH_LIGHT,'_plain' if 'is_formed=true' in q else '')
            z.writestr(n,json.dumps(j))
    for n in ('bus','hatch'): swap(f'me_stocking_input_{n}',overlay=A+f'stocking_input_{n}')
    for n,q in (('data_receiver','optical_in'),('data_transmitter','optical_out'),('computation_receiver','computation_in'),('computation_transmitter','computation_out')): swap(n+'_hatch',overlay=H+q,overlay_emissive=H+q+'_emissive')
    z.writestr(M+'steam_input_hatch.json',G.read(M+'steam_input_hatch.json').decode().replace('cover/pump"','cover/pump_inverted"'))   # its arrows point in
    for n in ns:
        if not n.startswith(M) or not n.endswith('.json') or '/template/' in n: continue
        t=G.read(n).decode()
        if not any(f'{root}{f}/overlay_' in t for f in (*FRONTS,*SIDES,'generators/boiler/solar')): continue
        j=json.loads(t); before=json.dumps(j)
        # steam machines are built from parts, each with its own condition
        for k,v in [*j.get('variants',{}).items(),*((json.dumps(p.get('when','')),p.get('apply')) for p in j.get('multipart',[]))]:
            for v in v if isinstance(v,list) else [v]:
                if not isinstance(v,dict): continue
                q=v.get('model',{}).get('textures',{}) if isinstance(v.get('model'),dict) else {}
                body=v['model']['parent'][len(root):]+'/side_machine' if q else ''   # only machines have the plates, not hulls and hatches
                for side in ('front','top','side'):
                    x=q.get('overlay_'+side,''); f=x[len(root):].rsplit('/',1)[0]
                    if not x.startswith(root) or not (side=='front' and f in FRONTS or f in SIDES or side=='top' and f=='generators/boiler/solar'): continue
                    if 'suspend' in k and x.endswith('/overlay_'+side): x+='_paused'
                    if f in SIDES: q['side']+='_machine'; x=re.sub('overlay_(top|side)','overlay_side',x); q['overlay_top']=q['overlay_side']=x; q['overlay_top_emissive']=q['overlay_side_emissive']=x+'_emissive'; break
                    if body+'.png' in done: q['side']=root+body
                    q['overlay_'+side]=x; q['overlay_'+side+'_emissive']=x+'_emissive'
                    if f in WINDOWS: x=x.replace('overlay_front','overlay_side'); q['overlay_side']=x; q['overlay_side_emissive']=x+'_emissive'; break
                if body[16:-13] in map(str.lower,SHINING) and q.get('side')==root+body: q['lines_side']=root+body[:-12]+'lines_side_machine'   # they stop at the plate with the tier
                if any('_emissive' in s and x.rsplit('/',1)[0][len(root):] in (*FRONTS,*SIDES,'generators/boiler/solar') for s,x in q.items()): v['model']['parent']=light(v['model']['parent'],RUN_LIGHT if '_active' in json.dumps(q) else IDLE_LIGHT)
                for f in (*WINDOWS,*SIDES) if 'idle' in k else ():
                    face,held=f"{root}{f}/overlay_{'side' if f in SIDES else 'front'}",n.replace('/block/machine/','/item/')
                    if face in q.values() and held in have and held not in z.NameToInfo: z.writestr(held,json.dumps({**v['model'],'textures':{s:re.sub(r'(voltage/.*)_machine$',r'\1',x.replace(face,f'{root}{f}/icon')) for s,x in q.items()}}))   # without the plate with the tier, which the icon would cover by half
        if json.dumps(j)!=before: z.writestr(n,json.dumps(j)); models+=1
    for q in (G,MONI,*MUTILS):
        for n in q.namelist():
            if re.fullmatch(r'assets/\w+/models/block/machine/\w+\.json',n) and n not in z.NameToInfo and lined(j:=json.loads(q.read(n))): z.writestr(n,json.dumps(j))
    # running coils, fireboxes and other casings shine as bright as running machines; the lamps that share their model keep their light
    for f,t in [*((n,G.read(n).decode()) for n in ns if n.startswith('assets/gtceu/models/block/') and n.endswith('_active.json')),('assets/kubejs/models/block/omnic_matrix_coil_block_active.json',open(os.path.join(KUBE,'kubejs/models/block/omnic_matrix_coil_block_active.json'),encoding='utf8').read())]:
        j=json.loads(t)
        if j.get('parent') in ('gtceu:block/cube_2_layer/all','gtceu:block/fire_box_active'): j['parent']=light(j['parent'],RUN_LIGHT); z.writestr(f,json.dumps(j))
    icon=bolts(skin(TIER['MV']),TIER['MV']); icon=icon.resize((64,64),0); icon.alpha_composite(insides.picture('chemical_reactor',0)); b=io.BytesIO(); icon.resize((128,128),0).save(b,'PNG'); z.writestr('pack.png',b.getvalue())
    z.writestr('pack.mcmeta',json.dumps({'pack':{'pack_format':15,'description':text}})); z.write(__file__,'source/pack.py'); z.write(insides.__file__,'source/insides.py')
    z.writestr('credits.txt','Drawn for Monifactory by a script (source/pack.py). For personal use, CC BY-NC-SA 4.0.\nThe simple hatches follow GregTech Revival 32x by ILAORE (CC BY-NC-SA 4.0).\nThe model files are GregTech CEu\'s (LGPL-3.0) with glowing layers added.\n')
    print(name,len(done),'pictures',models,'models'); z.close()
if __name__=='__main__': pack('Greg Pictures','GregTech machines with a window that shows them at work')
