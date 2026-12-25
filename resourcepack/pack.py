"""Draws the Greg Pictures resource pack. python pack.py <folder for the zip> <GregTech jar> <Monifactory's kubejs/assets> <MoniLabs jar>"""
import sys,site; sys.path.append(site.getusersitepackages())
from PIL import Image,ImageChops,ImageDraw,ImageFilter
from tiers import *
import circuits,goods,insides,suits,materials,buckets,tools,screens,zipfile,io,itertools,re,json,math,os,colorsys,random,glob,warnings
warnings.filterwarnings('error','Duplicate name')   # Windows does not unpack a zip that holds a file twice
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
# the casing of each tier. ULV is brown and LV a light grey, for the user found two middle greys too alike; higher tiers keep the game's colour
TIER=dict(ULV=(110,80,62),LV=(150,157,167),MV=(92,142,170),HV=(168,160,196),EV=(150,96,168),IV=(66,82,168),LuV=(206,209,217),ZPM=(52,55,61),UV=(58,120,80))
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
def plated():
    """A sunken dark plate."""
    i=none(); d=ImageDraw.Draw(i)
    d.rounded_rectangle((4,4,27,27),3,fill=(18,20,25))
    for y in range(6,27): d.line((6,y,26,y),fill=mix((48,52,61),(30,33,39),(y-6)/20))
    d.line((6,27,25,27),fill=(70,75,86)); d.line((27,6,27,25),fill=(60,65,75)); d.line((5,6,5,25),fill=(25,27,32)); d.line((6,5,25,5),fill=(22,24,29))
    return i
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
def panels(i,low=28,end=29):
    """The sides of a single machine around its window: three plates with seams, rivets and two scratches, all slightly speckled. The user picked this over speckles alone, brushed metal, wear, vents and a tread plate.
    low: where its lower bolts are, end: the last row of metal. Below it a steam machine has bricks, which are only speckled."""
    r=random.Random(5); spot={(x,y):r.uniform(-1,1) for x in range(12) for y in range(12)}
    def tone(x,y,f):
        if not (2<=x<=29 and 2<=y<=29) or any(a<=x<=a+2 and b<=y<=b+2 for a in (2,28) for b in (2,low)): return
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
def linked(i,c,dim,on):
    """The glow of a fusion casing, for the layer that shines: its light, and a line from there to every casing it is joined with. The user picked it over lights alone and a line around the edge."""
    g=none(); c=mix(c,(0,0,0),dim); core=mix(c,(255,255,255),.6*(1-dim))
    for y in range(32):
        for x in range(32):
            r=math.hypot(x-15.5,y-15.5); e=min([abs(v-15.5) for s,v,w in (('L',y,15.5-x),('R',y,x-15.5),('T',x,15.5-y),('B',x,y-15.5)) if s not in on and w>0]+[9])
            q=mix(c,core,1.3 if r<2.6 else .85 if r<4.4 else .2) if r<5.2 else core if e<1 else c if e<2 else mix(i.getpixel((x,y))[:3],c,.45 if r<6.3 else .25) if r<7.6 or e<3 else None
            if q: g.putpixel((x,y),tuple(min(255,v) for v in q)+(255,))
    return g
def panel_light(c,on,burns=True):
    """One soft light in a thin steel frame around all the lamps that are joined. The user picked it over a strip of light through their middle and a neon line around the outside."""
    i=skin((74,80,92),.25,.05,on); far=.30+.42*max(c)/255; a,b=(insides.lit(c,-.12),insides.lit(c,far)) if burns else (insides.lit(c,-.66),insides.lit(c,-.46))
    for y in range(32):
        for x in range(32):
            d=min([v for s,v in (('L',x),('R',31-x),('T',y),('B',31-y)) if s in on]+[math.hypot(min(x,31-x)+1,min(y,31-y)+1) if on=='C' else 40]); f=min(1,(d-4)/11)
            if d>=3: i.putpixel((x,y),(insides.lit(c,-.42 if burns else -.8) if d<4 else mix(a,b,f*f*(3-2*f)))+(255,))
    return i
def frost():
    """Frost that grows over a side of the vacuum freezer (three by three blocks, 192 x 192) while it runs: 32 moments, eight beside each other. It comes in from the edges with ferns of ice and stays thin in the middle.
    Gregsheet draws it over the machine (CompatGregtechScenes.Freezer). The user picked it over snow with icicles and glowing seams."""
    r=random.Random(12); o=Image.new('RGBA',(1536,768)); ice=(214,240,255); ferns=[]
    def noise(seed,step):
        q=random.Random(seed); g=[[q.random() for _ in range(192//step+2)] for _ in range(192//step+2)]; soft=lambda t:t*t*(3-2*t)
        def at(x,y): i,j,u,v=x//step,y//step,soft(x%step/step),soft(y%step/step); return (g[j][i]*(1-u)+g[j][i+1]*u)*(1-v)+(g[j+1][i]*(1-u)+g[j+1][i+1]*u)*v
        return [[at(x,y) for x in range(192)] for y in range(192)]
    big,small=noise(4,22),noise(9,7)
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
                if v>0: p[x,y]=insides.lit(ice,.75*small[y][x]+.25*big[y][x])+(round(255*min(.72,.08+v)),)
        for f in ferns:
            for x,y,s in f[:round(len(f)*min(1,g*1.15))]:
                if 0<=x<192 and 0<=y<192: c=p[x,y]; p[x,y]=mix(c[:3],(255,255,255),s)+(max(c[3],round(255*s)),)
        o.paste(i,(k%8*192,k//8*192))
    return o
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

def calm(i):
    """Glowing pictures: white steel a little darker, or shaders turn it into one white spot."""
    o=i.copy(); p=o.load()
    for y in range(o.height):
        for x in range(o.width):
            r,g,b,a=p[x,y]
            if a and min(r,g,b)>150 and max(r,g,b)-min(r,g,b)<45: p[x,y]=(round(r*.92),round(g*.93),round(b*.95),a)
    return o

# the colour of the glass in the sides of each single machine
PANE=dict(reconstructor=(110,150,255),air_scrubber=(70,222,104),alloy_smelter=(255,206,72),arc_furnace=(255,122,30),assembler=(92,140,255),autoclave=(236,104,255),bender=(255,208,56),block_breaker=(130,190,235),brewery=(214,140,255),canner=(70,222,104),centrifuge=(236,104,255),chemical_bath=(70,160,255),chemical_reactor=(70,222,104),circuit_assembler=(38,160,92),coal=(255,122,30),compressor=(255,164,52),cutter=(176,122,70),distillery=(70,160,255),electric_furnace=(255,122,30),electrolyzer=(255,214,56),electromagnetic_separator=(255,86,70),extractor=(60,190,255),extruder=(255,122,30),fermenter=(150,200,60),fluid_heater=(70,160,255),fluid_solidifier=(120,216,255),forge_hammer=(255,122,30),forming_press=(255,206,72),gas_collector=(70,160,255),laser_engraver=(130,150,220),lathe=(220,238,162),lava=(255,122,30),macerator=(255,86,70),miner=(255,206,72),mixer=(40,206,190),ore_washer=(70,160,255),packer=(176,122,70),polarizer=(70,160,255),rock_crusher=(70,160,255),scanner=(40,206,190),sifter=(236,134,84),thermal_centrifuge=(255,122,30),wiremill=(236,134,84))
def window(name,state,k=0):
    """The window in a single machine's sides, 64 x 64, as the wall and what glows on it: glass in the machine's colour, dark when it stands still, lit with small lights rising while it runs, and with a rim in the colour of its sign when it is stuck (STUCK).
    The user picked this over two others that also work, and for the front the machine's inside (insides.py): the machine's own picture, small, on the side, and that picture moving behind the glass (this function in commit 7df7b436 draws it)."""
    wall,glow=Image.new('RGBA',(64,64),(0,0,0,0)),Image.new('RGBA',(64,64),(0,0,0,0)); w=ImageDraw.Draw(wall); q=PANE[name]; run=state=='run'; x=glow if run else wall; d=ImageDraw.Draw(x)
    w.rounded_rectangle((22,15,41,46),4,fill=(24,26,31)); w.line((26,47,38,47),fill=(255,255,255,90)); w.line((26,14,38,14),fill=(0,0,0,110)); w.rounded_rectangle((23,16,40,45),3,outline=(92,98,110)); w.line((26,16,37,16),fill=(126,133,146)); w.rounded_rectangle((24,17,39,44),2,fill=(16,18,22))
    for y in range(19,43):
        f=(y-19)/23; g=mix(q,(62,66,74),.8) if state in STUCK else q; d.line((25,y,38,y),fill=mix(mix(g,(255,255,255),.22),mix(g,(0,0,0),.30),f) if run else mix(mix(g,(34,37,44),.62),mix(g,(18,20,25),.80),f))
    if run:
        for n in range(4): y=42-int((k/8+n*.29)%1*23); a=(27,34,30,36)[n]; d.rectangle((a,y,a+1,min(42,y+1)),fill=mix(q,(255,255,255),.72))
    px=x.load()
    for X,Y,h,s in ((26,21,11,.7 if run else .22),(27,21,5,.4 if run else .12)):   # light on the glass
        for y in range(Y,Y+h): px[X,y]=mix(px[X,y][:3],(255,255,255),s)+(255,)
    if state in STUCK: ImageDraw.Draw(glow).rounded_rectangle((24,17,39,44),2,outline=STUCK[state])
    return wall,glow
STUCK=dict(power=(255,184,40),steam=(255,184,40),full=(255,96,70),pause=(150,190,255),charged=(92,226,120))
def stuck(i,why):
    """A machine that stands still for a reason: its window goes dark and a sign glows in it, and so does the frame around it, to be seen from across the base. As the wall and what glows, which swells and fades unless the machine is only paused.
    A bolt: out of power halfway (GregTech shows that like a working machine). An exclamation mark: a steam machine without steam or with its vent blocked. Boxes: no room for what it made (CompatGregtechMultiblocks says when). Bars: paused. A full battery: a generator whose power nobody takes."""
    c=STUCK[why]; i=i.copy(); box=(14,15,50,49); i.paste(Image.eval(i.crop(box).convert('RGB'),lambda v:round(v*.34)).convert('RGBA'),box[:2]); sign=Image.new('RGBA',(36,34)); e=ImageDraw.Draw(sign)
    if why=='power': e.polygon([(20,3),(9,18),(16,18),(13,30),(26,13),(19,13),(23,3)],fill=c)
    elif why=='steam': e.polygon([(14,4),(21,4),(19,20),(16,20)],fill=c); e.rounded_rectangle((15,24,20,29),1,fill=c)
    elif why=='full': [(e.rectangle((x,y,x+9,y+8),fill=c),e.line((x+3,y+2,x+6,y+2),fill=lit(c,-.5))) for x,y in ((7,21),(19,21),(13,11))]; e.polygon(((14,7),(21,7),(17,2)),fill=c)
    elif why=='pause': [e.rectangle((x,8,x+5,25),fill=c) for x in (10,20)]
    else: e.rounded_rectangle((10,6,25,29),2,outline=c,width=2); e.rectangle((15,3,20,5),fill=c); [e.rectangle((13,y,22,y+3),fill=c) for y in (9,14,19,24) if y<24 or not e.rectangle((13,24,22,26),fill=c)]
    halo=sign.filter(ImageFilter.GaussianBlur(3)); halo.alpha_composite(edged(sign)); glow=[]
    for k in range(1 if why=='pause' else 8):
        f=.62+.38*math.cos(math.tau*k/8); g=Image.new('RGBA',(64,64)); d=ImageDraw.Draw(g); w=i.crop(box); w.alpha_composite(Image.merge('RGBA',[*halo.split()[:3],halo.getchannel('A').point(lambda v:round(v*f))])); near=halo.getchannel('A').filter(ImageFilter.MaxFilter(3)).point(lambda v:255*(v>12)); g.paste(w,box[:2],near)
        for m,q in ((0,.0),(1,-.35)): d.rounded_rectangle((12-m,13-m,51+m,50+m),3,outline=mix((26,28,34),lit(c,q),f))
        glow.append(g)
    return i,film(glow)
def signs(folder):
    """What this machine can be stuck for, by the ending of its pictures; the folder of a single machine serves the steam machine too."""
    first='charged' if 'generator' in folder and 'boiler' not in folder else 'steam' if 'steam' in folder or 'boiler' in folder else 'power'; return {'_paused':'pause','_waiting':first,'_full':'full',**({'_waiting_steam':'steam'} if folder.startswith('machines/') else {})}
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
    i=plated(); c=(120,236,255) if on else (150,178,190); d=ImageDraw.Draw(i); g=none(); [q.rectangle((7,y,24,y+1),fill=c) for q in (d,ImageDraw.Draw(g)) for y in (6,24)]; number(i,text,c); return i,number(g,text,c,edge=None)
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
# How bright the pictures glow, of 15. Shaders make full light about twice as bright as the picture itself: colours turn white, and idle machines shone like running ones.
RUN_LIGHT,IDLE_LIGHT,HATCH_LIGHT,ORE_LIGHT=11,7,9,6
SPEED=dict(centrifuge=1,cutter=1,mixer=2,thermal_centrifuge=1,forge_hammer=2,lathe=2,autoclave=4,canner=4,chemical_bath=4,ore_washer=4)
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
# Monifactory's own multiblocks: casing, folder of the pictures and what is inside. There they show pictures of Monifactory's, or of a machine of GregTech's that often has little to do with them (a Greenhouse that implodes).
STEEL_,GCYM_,NETHERITE_='gtceu:block/casings/solid/machine_casing_solid_steel','gtceu:block/casings/gcym/','monilabs:block/casing/netherite'; DARK_='kubejs:block/casing/dark_steel/casing'
MULTIS=dict(simulation_supercomputer=(DARK_,'simulation_chamber','simulation'),simulation_quantumcomputer=(DARK_,'simulation_chamber','simulation'),loot_superfabricator=(DARK_,'loot_fabricator','loot'),loot_quantumfabricator=(DARK_,'loot_fabricator','loot'),
    matter_alterator=(GCYM_+'laser_safe_engraving_casing','matter_alterator','reconstructor'),antimatter_collider=(NETHERITE_,'generator/antimatter_collider','collider'),greenhouse=(STEEL_,'greenhouse','greenhouse'),
    naquadah_reactor=(GCYM_+'reaction_safe_mixing_casing','generator/naquadah_reactor','naquadah_reactor'),large_naquadah_reactor=(GCYM_+'atomic_casing','generator/naquadah_reactor','naquadah_reactor'),
    naquadah_refinery=(GCYM_+'stress_proof_casing','naquadah_refinery','naquadah_refinery'),quintessence_infuser=('kubejs:block/casing/soularium/casing','quintessence_infuser','quintessence'),discharger=('monilabs:block/casing/cryolobus','discharger','discharger'),
    omnic_synthesizer=(GCYM_+'atomic_casing','omnic_synthesizer','omnic'),antimatter_manipulator=(NETHERITE_,'antimatter_manipulator','manipulator'),dimensional_superassembler=(NETHERITE_,'dimensional_superassembler','superassembler'),
    rock_cycle_simulator=(GCYM_+'high_temperature_smelting_casing','rock_cycle_simulator','rock_crusher'),atmospheric_accumulator=(GCYM_+'corrosion_proof_casing','atmospheric_accumulator','gas_collector'),
    helical_fusion_reactor=(GCYM_+'atomic_casing','helical_fusion_reactor','helix'),implosion_collider=(STEEL_,'implosion_compressor','implosion_compressor'),mega_alloy_blast_smelter=(GCYM_+'high_temperature_smelting_casing','gcym/blast_alloy_smelter','alloy_smelter'))
NEW={**{'multiblock/'+f:m for _,f,m in MULTIS.values()},'multiblock/prismatic_crucible':'prism','multiblock/sculk_vat':'sculk_vat','multiblock/generator/lapotronic':'lapotronic','machines/reconstructor':'reconstructor'}; FRONTS.update(NEW)
def made():
    """The models that are in no file of GregTech's: Monifactory's are made while the game starts, after those of the Vacuum Freezer and the Centrifuge, and MoniLabs' get folders of their own for their pictures."""
    o={}; at='assets/gtceu/models/block/machine/'; root='gtceu:block/'
    for n,(casing,f,_) in MULTIS.items():
        j=json.loads(G.read(at+'vacuum_freezer.json').decode().replace('gtceu:vacuum_freezer','gtceu:'+n).replace(root+'casings/solid/machine_casing_frost_proof',casing).replace('multiblock/vacuum_freezer/','multiblock/'+f+'/'))
        if n=='greenhouse': j['dynamic_renders']=[{'type':'gtceu:growing_plant','offsets':[[x,1,z] for z in (-1,-3,-5) for x in (-1,1)]}]
        if n=='helical_fusion_reactor': j['dynamic_renders']=[{'type':'monilabs:helical_fusion'}]
        o[at+n+'.json']=j
    for t in map(str.lower,TIERS[1:11]):
        j=json.loads(G.read(at+'lv_centrifuge.json').decode().replace('gtceu:lv_centrifuge',f'gtceu:{t}_atomic_reconstructor').replace('voltage/lv',f'voltage/{t}').replace('machines/centrifuge/','machines/reconstructor/')); o[f'{at}{t}_atomic_reconstructor.json']=j
    for n in ('mv_lapotronic','hv_lapotronic','large_lapotronic_generator','extreme_lapotronic_generator','prismatic_crucible','sculk_vat'):
        f=f'assets/monilabs/models/block/machine/{n}.json'; o[f]=json.loads(MONI.read(f).decode().replace('monilabs:block/overlay/machine/lapotronic_multi/',root+'multiblock/generator/lapotronic/').replace('monilabs:block/overlay/machine/lapotronic/',root+'generators/lapotronic/').replace('multiblock/processing_array/','multiblock/prismatic_crucible/').replace('machines/fermenter/','multiblock/sculk_vat/'))
    for n,j in o.items():
        for v in j['variants'].values(): v['model']['textures']={k:x for k,x in v['model']['textures'].items() if not (k.startswith(('overlay_side','overlay_back','overlay_top')) and 'lapotronic/' not in x)}
    return {n:json.dumps(j) for n,j in o.items()}
WINDOWS=[f for f in FRONTS if not f.startswith('multiblock/')]   # single machines, steam machines and boilers: with coloured glass on their sides
ALIVE=['multiblock/multiblock_tank','multiblock/tank_valve','multiblock/primitive_pump']   # GregTech never says that these run, so they move once they are assembled
SIDES={'generators/lapotronic':'lapotronic','generators/combustion':'combustion','generators/steam_turbine':'steam_turbine_side','generators/gas_turbine':'gas_turbine_side'}; TOP={'generators/lapotronic':'lapotronic_top','generators/boiler/solar':'solar','generators/combustion':'combustion_top','generators/steam_turbine':'steam_turbine','generators/gas_turbine':'gas_turbine'}   # generators stand upright, so their top shows something else than their sides: the wheel of a turbine and its shaft, an engine's cylinder from above (the user found the same picture all round unreal)
WALLS=dict(heatproof=(104,150,120),inert_ptfe=(66,71,80),frost_proof=(120,178,202)); OFFC=(92,99,109); clear=none()
LABEL=dict(ULV=(255,85,85),LV=(119,136,153),MV=(255,140,0),HV=(255,215,0),EV=(105,105,105),IV=(65,105,225),LuV=(255,0,255),ZPM=(72,209,204),UV=(0,128,0),UHV=(139,0,0),UEV=(139,0,139),UIV=(0,0,205),UXV=(255,69,0),OpV=(220,20,60),MAX=(189,183,107))   # the colours of our tier labels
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
# pipes, cables and wires (CompatGregtechPipes puts them together): each kind's sizes in pixels, and how many tubes or cords lie side by side
PIPES=dict(fluid={8:1,12:1,16:1,20:1,24:1},fluid4={28:2},fluid9={28:3},item={12:1,16:1,20:1,24:1},cable={8:1,12:2,16:2,20:3,28:4},wire={6:1,10:2,14:2,18:3,26:4})
PIPES.update(fluid_wood=PIPES['fluid'],item_wood=PIPES['item'])
def pipe(kind,T,n):
    """The side as it runs on, the joint with a hole for its light, and the end, all in greys: the game colours them like the metal. Fluids are round, items square; a cable has as many cords as it carries amps, each in a woven sleeve.
    The user found windows, bolts and a ring on every block too busy."""
    grey=lambda v:(round(v*255),)*3+(255,); a=16-T//2; b=a+T-1; w=T/n; item,cable,wood=kind.startswith('item'),kind=='cable',kind.endswith('wood'); side,joint,end=[Image.new('RGBA',(32,32),grey(.88)) for _ in range(3)]
    low=.38 if cable else .58 if n>1 or kind=='wire' else .62; d=ImageDraw.Draw(side)
    for x in range(32):
        k=min(max(x-a,0),T-1); u=abs((k-int(k/w)*w+.5)/w*2-1); v=low+(1-low)*max(0,1-u**2.5); e=1 if T<16 else 2
        if item: v=1 if k<e else .56 if k>=T-e else .8
        if wood and k%4==3: v*=.8
        d.line((x,0,x,31),fill=grey(v))
        for y in range(32 if cable else 0):   # strands of four pixels, which go over and under each other
            c=int(k%w-w/2+32); over=((c+y)//4+(c-y)//4)%2; side.putpixel((x,y),grey(v*((1,.96,.88,.5) if over else (.88,.82,.72,.42))[(c+y if over else c-y)%4]))
    d=ImageDraw.Draw(joint); d.rectangle((a,a,b,b),fill=grey(.72 if cable else .86),outline=grey(.45 if cable else .56)); r=max(1.5,T*.2); q=[16-r,16-r,15+r,15+r]; hole=Image.new('L',(32,32),255); e=ImageDraw.Draw(hole); (e.rectangle if item else e.ellipse)([round(v) for v in q],fill=0); joint.putalpha(hole)
    d=ImageDraw.Draw(end); d.rectangle((0,0,31,31),fill=grey(.15 if cable else .42 if kind=='wire' else .86)); core=grey(1) if kind in ('cable','wire') else (15,18,24,255)
    if kind not in ('cable','wire'): d.rectangle((a,a,b,b),outline=grey(.56))
    if item: d.rectangle((a+2,a+2,b-2,b-2),fill=core); return side,joint,end
    # 2x has two cords and 8x eight, which make no square
    many=[(x,y) for x in range(n) for y in range(n) if not (kind in ('cable','wire') and (T in (10,12) and x!=y or T in (18,20) and x==y==1))]; s=.17 if n>1 else 2/T
    for x,y in many: d.ellipse((round(a+(x+s)*w),round(a+(y+s)*w),round(a+(x+1-s)*w)-1,round(a+(y+1-s)*w)-1),fill=core)
    return side,joint,end
def glowing(c):
    """The ring round a pipe, darker towards its edges; its middle is also the light on a joint."""
    i=none(); d=ImageDraw.Draw(i)
    for x in range(32): u=abs((x+.5)/16-1); d.line((x,0,x,31),fill=mix(mix(c,(255,255,255),.18),mix(c,(0,0,0),.4),u*u)+(255,))
    return i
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
    led=lambda i,c:(ImageDraw.Draw(i).rectangle((46,17,48,19),fill=c),i)[1]
    bright=lambda i:(lambda o,b:(o.paste(calm(i.crop(b)),b),o)[1])(Image.new('RGBA',i.size),(insides.X0,insides.Y0+3,insides.X1+1,insides.Y1+4))   # of a window: the room is lit, its frame is not
    dull=lambda q:mix((sum(q)//3,)*3,(40,42,46),.45)
    def fronts(folder,name,face='front'):
        """Idle stands still with a grey lamp, running moves with a green one, and a machine that is stuck shows a sign (stuck()). A window shows the machine's inside (insides.py), single machines have coloured glass on their sides too.
        In the inventory they show it at work but still, for at rest it is too dull to tell apart at that size. What else GregTech has there is left out."""
        a=f'{folder}/overlay_{face}'
        i=insides.icon(name); q=f'{folder}/icon'+'_top'*(face=='top'); put(q+'.png',i); put(q+'_emissive.png',bright(i))
        rest=insides.still(name); idle,run=led(rest.copy(),OFFC),[led(insides.picture(name,k),LAMP) for k in range(insides.N)]
        put(a+'.png',idle); put(a+'_emissive.png',bright(idle))
        for q,why in signs(folder).items(): i,g=stuck(each(idle,dull),why); put(a+q+'.png',i); put(a+q+'_emissive.png',g,moves(4) if g.height>64 else None)
        put(a+'_active.png',run[0]); put(a+'_active_emissive.png',film([bright(i) for i in run]),moves(2 if name in insides.SLOW else 1))
        if folder in WINDOWS:
            a=f'{folder}/overlay_side'; f=[window(name,'run',k) for k in range(8)]
            put(a+'.png',window(name,'idle')[0]); put(a+'_emissive.png',clear); put(a+'_active.png',f[0][0]); put(a+'_active_emissive.png',film([x for _,x in f]),moves(SPEED.get(name,3)))
            for q,why in signs(folder).items(): i,g=window(name,why); put(a+q+'.png',i); put(a+q+'_emissive.png',g)
        for n in ns:
            if n.startswith(P+folder+'/overlay_') and n.endswith('.png') and n[len(P):] not in done and not ('/overlay_top' in n and folder in TOP and face!='top'): put(n[len(P):],clear)
    for folder,m in FRONTS.items():
        if folder in NEW or any(n.startswith(P+folder+'/overlay_front') for n in ns): fronts(folder,m)
    for folder,m in SIDES.items(): fronts(folder,m,'side')
    for folder,m in TOP.items(): fronts(folder,m,'top')
    # casings: the tiers with bolts (their colour alone says which it is: the user wants no strip in the label's colour and no plate with the name), steam machines with bolts, and multiblocks each with its own shapes
    def hull(t): f=f'casings/voltage/{t.lower()}/top.png'; k=os.path.join(KUBE,'gtceu/textures/block',f); return TIER.get(t) or rich(mean(open(k,'rb').read() if os.path.exists(k) else G.read(P+f)),1.4,1.1)
    for t,c in LABEL.items():
        f=f'casings/voltage/{t.lower()}/'; k=os.path.join(KUBE,'gtceu/textures/block',f,'top.png')
        if P+f+'side.png' not in have and not os.path.exists(k): continue
        w=hull(t); n=TIERS.index(t); i,l=armour(skin(w),w,t,c); m=panels(skin(w)) if n<4 else skin(w); g=surface(m,w,t,c); m,h=armour(m,w,t,c); g=over(g,h)
        tops=[roof(*((m,g) if n<4 else (i,l)),w,t,c,k/8) for k in range(8)] if n>2 else [roof(m,g,w,t,c)]
        x=front(m,g,t,c); shown=dict(side=i,top=i,bottom=i,side_machine=m,bottom_machine=m,front_machine=x[0],top_machine=tops[0][0])
        if t in SHINING: shown.update(lines=l,lines_side=g,lines_front=x[1],lines_top=tops[0][1])
        for k,q in shown.items(): put(f'{f}{k}.png',q)
        if t in SHINING: put(f+'lines_top_active.png',film([l for _,l in tops]),moves(3,True))
        elif n>2: put(f+'top_machine_active.png',film([i for i,_ in tops]),moves(1))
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
    for m,t in (('','LuV'),('_mk2','ZPM'),('_mk3','UV')):
        parts,c,q=WORKS['fusion/fusion_casing'+m]; c=own(c,'fusion/fusion_casing'+m); casing(f'casings/fusion/fusion_casing{m}_bloom.png',lambda on:[linked(wall(c,parts,q,on=on),BATTERY[t.lower()+'_lapotronic'][2],d,on) for d in (0,.25)],moves(24,True))
    for n,q in (('fusion_coil',(214,196,255)),('superconducting_coil',(150,214,255))): casing(f'casings/fusion/{n}_bloom.png',lambda on:[coil(c,q,on=on,shape=transformer),coil(c,q,.2,on,transformer)],moves(24,True))
    for m in ('bronze','steel'):
        b=wall(rich(mean(G.read(P+'casings/solid/machine_coke_bricks.png'))),'n',DARK); put(f'casings/steam/bricked_{m}/bottom.png',b); c=own(METAL[m] if m=='bronze' else 'steam/steel/side',''); put(f'casings/steam/bricked_{m}/top.png',wall(c,'b',DARK))
        i=wall(c,'b B',DARK); i.paste(b.crop((0,16,32,32)),(0,16)); d=ImageDraw.Draw(i); d.line((0,14,31,14),fill=mix(c,(0,0,0),.27)); d.line((0,15,31,15),fill=mix(c,(0,0,0),.5)); put(f'casings/steam/bricked_{m}/side.png',i); put(f'casings/steam/bricked_{m}/side_machine.png',panels(i,11,13))
    i=none(); d=ImageDraw.Draw(i); d.rounded_rectangle((9,5,22,24),2,fill=(92,97,107)); d.line((11,5,20,5),fill=(140,146,156)); d.line((11,24,20,24),fill=(52,56,64)); d.rounded_rectangle((11,7,20,22),1,fill=(20,23,29)); d.line((13,12,16,9),fill=(96,108,124)); d.line((13,14,18,9),fill=(62,70,82)); put('casings/hermetic_casing/hermetic_casing_overlay.png',i)
    for n,parts in OWN.items():
        a,f=n.split(':'); f=f'{a}/textures/block/{f}.png'; b=MONI.read('assets/'+f) if a=='monilabs' else open(os.path.join(KUBE,f),'rb').read(); c,q=rich(mean(b)),rich(mean(b,.35),1.3,1.1)
        if parts[0]=='z': i=Image.open(io.BytesIO(b)).convert('RGB'); c=(62,65,71); q=(122,126,134) if n.endswith('casing') else max(i.getdata(),key=lambda q:(max(q)-min(q),sum(q)))
        lamp='q' in parts or parts[0]=='z'; casing('assets/'+f,lambda on:[wall(c,parts,q,on=on),wall(c if lamp else mix(c,(255,255,255),.1),parts,mix(q,(255,255,255),.35) if '_active' in n else mix(q,(0,0,0),.3),on=on)],moves(30,True)) if PULSE.search(n) else casing('assets/'+f,lambda on:[wall(c,parts,q,on=on)])
    for f in [n for n in ns if re.fullmatch(P+r'lamps/[a-z]+(_[a-z]+)?_borderless\.png',n) and '_off_' not in n]:
        q=f[len(P):-15]; c=(255,146,40) if q.endswith('orange') else mean(G.read(f)); put(q+'_borderless.png',panel_light(c,'')); put(q+'_borderless_emissive.png',panel_light(c,'')); put(q+'_off_borderless.png',panel_light(c,'',False))
        casing(q+'.png',lambda on:[panel_light(c,on)]); casing(q+'_emissive.png',lambda on:[panel_light(c,on)]); casing(q+'_off.png',lambda on:[panel_light(c,on,False)])
    put('assets/gregsheet/textures/scene/frost.png',frost())
    for n,q in GLASS.items():
        a,f=n.split(':'); i,o=glass(*q); put(f'assets/{a}/textures/block/{f}.png',i,{'ldlib':{'connection':f'{a}:block/{f}_ctm'}}); put(f'assets/{a}/textures/block/{f}_ctm.png',o)
    for n,strong in (('prism_frame',.25),('prism_frame_active',.6)):   # MoniLabs' prism glass goes round the rainbow
        l=[glass(tuple(round(v*255) for v in colorsys.hsv_to_rgb(k/8,strong,.76)),(0,0,0,0),'') for k in range(8)]; f='assets/monilabs/textures/block/prismac/'+n
        put(f+'.png',film([i for i,o in l]),{**moves(10,True),'ldlib':{'connection':f'monilabs:block/prismac/{n}_ctm'}}); put(f+'_ctm.png',film([o for i,o in l]),moves(10,True))
    for m in WARN: put(f'casings/signs/machine_casing_{m}.png',warn(m,own(METAL['steel'],'')))
    for k,q in dict(a=(True,8),b=(False,8),c=(True,24),d=(False,24)).items(): put(f'casings/signs/machine_casing_stripes_{k}.png',stripes(*q))
    for n,(cells,t,q) in BATTERY.items():
        c=hull(t) if t else IRON; l=[bolts(wall(c,f'c{cells}',e),c) for e in ((q,mix(q,(0,0,0),.22)) if t else (q,))]
        put(f'casings/battery/{n}/side.png',film(l),moves(40,True) if t else None); put(f'casings/battery/{n}/top.png',wall(c,'o6 q11 b',q if t else (104,108,116)))
    c,t=[COILS[k] for k in ('tritanium','kanthal','hssg','rtm_alloy')],heat(HOT['omnic']); f='assets/kubejs/textures/block/coil/omnic_matrix/coil'; casing(f+'.png',lambda on:[coil(c,on=on)]); casing(f+'_bloom.png',lambda on:[coil(c,t,on=on),coil(c,t,.2,on)],moves(24,True))
    L_='assets/gregsheet/textures/block/pipe/'
    for kind,sizes in PIPES.items():
        for T,n in sizes.items(): [put(f'{L_}{kind}_{T}{q}.png',i) for q,i in zip(('','_joint','_end'),pipe(kind,T,n))]
    for n,c in dict(fluid=BLUE,item=ORANGE,restrictive=(235,56,48),metal=(255,255,255)).items(): put(f'{L_}light_{n}.png',glowing(c) if n!='metal' else Image.new('RGBA',(32,32),c+(255,)))
    # hatches: simple, with a little shading
    for n in range(len(TIERS)): put(f'overlay/machine/slots_{n}.png',slots(n)); put(f'overlay/machine/tank_{n}.png',tank(n))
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
    # battery buffers, chargers, transformers, diodes and energy converters: the inside in the front, with how many amps go through in its corner, and sockets on the other sides
    W='machines/power/'; rounds=lambda n:[insides.picture(n,k) for k in range(insides.N)]
    def power(n,l,amps='',way='out'):
        b=insides.badge(amps,way) if amps else insides.new(); put(W+n+'.png',over(l[0],b)); put(W+n+'_emissive.png',film([over(bright(i),b) for i in l]),moves(2) if len(l)>1 else None)
    for t in TIERS:   # what their tier brings lies still on top
        put(f'{W}transformer_{t}.png'.lower(),windings(t,LABEL[t])); put(f'{W}charger_{t}.png'.lower(),cases(hull(t),t,LABEL[t],[(15+c*9,17,7,20) for c in range(4)]))
        put(f'{W}converter_{t}.png'.lower(),flanges(hull(t),t,LABEL[t]))
        for a,l in insides.BUFFERS.items(): put(f'{W}battery_buffer_{a}_{t}.png'.lower(),cases(hull(t),t,LABEL[t],[x[2:] for x in l]))
    for t in TIERS[1:9]:   # World Accelerators: the hand goes round faster with every tier
        f=f'machines/world_accelerator/{t}'.lower(); put(f+'.png',clock(t,LABEL[t])); put(f+'_leaf.png',clock(t,LABEL[t],leaf=True)); l=[clock(t,LABEL[t],k) for k in range(12)]; put(f+'_emissive.png',film(l),moves(max(1,9-TIERS.index(t)))); put(f+'_icon.png',l[2])
    C='storage/crates/'; D='storage/drums/'; put('overlay/machine/overlay_crate_taped.png',taped())
    put(C+'wooden_crate.png',crate(0)[0]); i,o,l,m,g=drum(0); put(D+'wooden_drum/side.png',over(i,o)); put(D+'wooden_drum/side_glass.png',over(i,g)); put(D+'wooden_drum/top.png',over(l,m)); put(D+'wooden_drum/bottom.png',l)
    for n,k in METALS.items():
        i,o=crate(k); put(f'{C}{n}.png',i); put(f'{C}{n}_parts.png',o); put(f'{C}{n}_taped.png',over(o,taped())); i,o,l,m,g=drum(k); put(f'{D}{n}/side_glass.png',g); put(f'{D}{n}/side.png',i); put(f'{D}{n}/side_parts.png',o); put(f'{D}{n}/top.png',l); put(f'{D}{n}/top_parts.png',m)
    for a in ('4','8','16'):
        n='battery_buffer_'+a; power(n,rounds(n),a); power(n+'_icon',[insides.icon(n)],a); b=insides.badge(a,'out')
        for level in range(-1,5):   # what glows of it with all batteries alike, for Gregsheet
            l=[over(bright(insides.picture(n,k,level=level)),b) for k in range(insides.N if level>0 else 1)]; put(f"{W}{n}_{'none' if level<0 else level}.png",film(l),moves(2) if level>0 else None)
    for n,amps in (('transformer',('1','2','4','16')),('diode',('1','2','4','8','16'))):
        for a in amps:
            power(f'{n}_{a}_in',rounds(n),a,'in'); power(f'{n}_{a}_icon',[insides.icon(n)],a,'in')
            if n=='transformer': power(f'{n}_{a}_out',rounds(n)[::-1],a)   # turned round with a wrench, the flux runs the other way too
    for n,l in dict(idle=[led(insides.still('charger'),OFFC)],running=[led(i,LAMP) for i in rounds('charger')],finished=[led(insides.picture('charger_full',0),LAMP)],icon=[insides.icon('charger')]).items(): power('charger_'+n,l)
    for a in ('1','4','8','16','64'):
        for out in ('eu','fe'): l=[insides.picture('converter',k,amps=int(a),out=out) for k in range(insides.N)]; power(f'converter_{a}_{out}',l,a if out=='eu' else 'FE')
        power(f'converter_{a}_icon',l[4:5],'FE')   # a new one turns EU into FE
    for a,way in (('','in'),('FE','in'),*((a,way) for a in ('1','2','4','8','16','64') for way in ('in','out'))):
        for q,i in zip(('','_emissive'),insides.socket(a,way)): put(f'{W}socket_{a}{way}{q}.png'.lower(),i)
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
    i=plated(); i.alpha_composite(big_wheel(0).resize((20,20),Image.BOX),(6,6)); put(H+'rotor_holder.png',i)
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
    # the parts of machines and the circuits, in the colour of their tier. MoniLabs makes the MAX parts, Monifactory itself the last two families and the universal circuits; the vacuum tube is no board and keeps its picture
    item_at=lambda k:'assets/{}/textures/{}.png'.format(*k.split(':'))
    for t in TIERS[1:]:
        for k in PARTS: put(item_at(f"{'monilabs' if t=='MAX' else 'gtceu'}:item/{t.lower()}_{k}"),part(k,hull(t),t,LABEL[t]))
    for k,(l,c) in circuits.CIRCUITS.items():
        for m,t in enumerate(l.split()):
            f=k%('basic','good','advanced')[m] if '%' in k else k+('','_assembly','_computer','_mainframe')[m]; i=circuits.circuit(hull(t),t,LABEL[t],m,c)
            if k[0]=='k' and m==3: put(item_at(f+'_base'),i); put(item_at(f+'_lights'),clear)
            else: put(item_at(f),i)
    for t in TIERS[:11]: put(item_at(f'kubejs:item/circuits/universal/{t.lower()}_universal_circuit'),circuits.circuit(hull(t),t,LABEL[t],0,WHITE))
    # Microverse Projectors, a universe for each, and the Micro Miners sent into them
    U='assets/monilabs/textures/block/machines/projectors/'
    for n in goods.UNIVERSES:
        run=[goods.universe(n,k) for k in range(24)]; idle=each(goods.universe(n,0,False),dull); put(f'{U}{n}.png',idle); put(f'{U}{n}_active.png',run[0]); put(f'{U}{n}_active_emissive.png',film([goods.lit_part(i) for i in run]),moves(4)); put(f'{U}{n}_icon.png',goods.lit_part(run[0]))
        for q,why in signs('').items(): i,g=stuck(idle,why); put(f'{U}{n}{q}.png',i); put(f'{U}{n}{q}_emissive.png',g,moves(4) if g.height>64 else None)
    U=item_at('kubejs:item/microverse/')[:-4]
    for n,looks in goods.MINERS.items():
        if n!='12': put(f'{U}miner/microminer_t{n}.png',goods.miner(*looks))
        if n in ('2half','3half','4half','6','7','8'): put(f'{U}miner/microminer_t{n}_damaged.png',goods.miner(*looks,broken=True))
    put(U+'miner/microminer_t12.png',film([goods.miner(*goods.MINERS['12'],k) for k in range(8)]),moves(3))
    for k,n in enumerate(('basic_mining_laser','reinforced_mining_laser','supercharged_laser_array')): put(f'{U}component/{n}.png',goods.mining_laser(k))
    for k,n in enumerate(('basic','advanced','elite')): put(f'{U}kit/{n}_drilling_kit.png',goods.drilling_kit(k))
    for k,n in enumerate(('basic_micro_miner_guidance_system','advanced_micro_miner_guidance_system')): put(f'{U}component/{n}.png',goods.navigator(k))
    for k,n in enumerate(('universal','extradimensional'),2): put(f'{U}component/{n}_navigator.png',film([goods.navigator(k,f) for f in range(8)]),moves(5))
    for k,n in enumerate(('','hadal_')): put(f'{U}component/{n}warp_engine.png',film([goods.warp_engine(k,f) for f in range(8)]),moves(3))
    # electronic parts, Fluid Cells, crystals, data, gear, Monifactory's money and the upgrades of its drawers
    for n in goods.KINDS:
        for k,f in enumerate((I_,I_+'smd_',I_+'advanced_smd_',item_at('kubejs:item/circuits/component/smd/complex/')[:-4])): put(f'{f}{n}.png',goods.electronic(n,k))
    held='assets/gtceu/models/item/'
    for n in goods.CELLS:
        for k,i in zip(('base','overlay','cover'),goods.fluid_cell(n)): put(f'{I_}{n}/{k}.png',i)
        j=json.loads(G.read(f'{held}{n}.json')); j['textures']['cover']=f'gtceu:item/{n}/cover'; z.writestr(f'{held}{n}.json',json.dumps({**j,'cover_is_mask':False}))
    for k,n in enumerate(('silicon','phosphorus','naquadah','neutronium')): put(f'{I_}{n}_boule.png',goods.boule(rich(mean(G.read(f'{I_}{n}_wafer.png'),.3)),k))
    f=item_at('kubejs:item/circuits/component/wafer/null_boule/')[:-4]; put(f+'boule.png',goods.boule((62,34,92),4)); put(f+'wafer.png',wafer((62,34,92)))
    for n,looks in goods.CRYSTALS.items(): put(f'{I_}{n}.png',goods.crystal(*looks))
    put(I_+'raw_crystal_chip_parts.png',goods.shards(goods.CRYSTALS['raw_crystal_chip'][1]))
    for k,n in enumerate(('stick','orb','module')): put(f'{I_}data_{n}.png',goods.memory(k))
    for k,i in zip(('base','overlay'),goods.jetpack(0)): put(f'{I_}liquid_fuel_jetpack/{k}.png',i)
    n=held+'liquid_fuel_jetpack.json'; j=json.loads(G.read(n)); del j['textures']['cover']; z.writestr(n,json.dumps(j))
    for k in range(8): put(f'{I_}electric_jetpack/{k+1}.png',goods.jetpack(1,k)[0])
    put(I_+'advanced_electric_jetpack.png',goods.jetpack(2)[0])
    worn='assets/gtceu/textures/armor/'; own='assets/gregsheet/textures/worn/'
    for n in suits.PIECES: put(f'{I_}{n}.png',suits.item(n))
    for f,s in [(f'{n}_{k+1}',suits.suit(n,k==1)) for n in suits.SUITS for k in (0,1)]+[(n,suits.jetpack(n)) for n in list(suits.PACKS)[:3]]: put(f'{worn}{f}.png',s.base); put(f'{own}{f}.png',s.shine())
    for n in suits.PACKS: s=suits.pack(n); put(f'{own}{n}_pack.png',s.base); put(f'{own}{n}_pack_light.png',s.shine())
    for k,t in enumerate(('LV','HV','LuV')): put(f'{I_}prospector.{t.lower()}.png',film([goods.prospector(k,hull(t),f) for f in range(8)]),moves(4))
    for k,t in enumerate(('lv','hv')): put(f'{I_}{t}_item_magnet.png',goods.magnet(k))
    for n in goods.COINS: put(item_at('kubejs:item/coins/monimoney/'+n),goods.coin(n))
    for n in goods.DRAWERS: put(item_at(f'functionalstorage:item/{n}_upgrade'),goods.drawer_upgrade(n))
    for t in TIERS[1:14]:   # the sides of Super and Quantum Chests and Tanks, and the top of Item Collectors
        for n in ('chest','tank'): i,g=goods.vault(t,LABEL[t],n=='tank'); put(f'machines/vault/{n}_{t}.png'.lower(),i); TIERS.index(t)>4 and put(f'machines/vault/{n}_{t}_emissive.png'.lower(),g)
        if TIERS.index(t)<5: f=f'machines/item_collector/{t}'.lower(); l=[goods.radar(t,k) for k in range(16)]; put(f+'.png',goods.radar(t)); put(f+'_emissive.png',film(l),moves(2)); put(f+'_icon.png',l[3])
    # the tables of Extended Crafting, each with its own edge, and their parts
    mods=os.path.dirname(sys.argv[2]); X=zipfile.ZipFile(glob.glob(os.path.join(mods,'ExtendedCrafting-*.jar'))[0]); E='extendedcrafting:block/'; iron=skin(goods.IRON,0,.05).resize((64,64),Image.NEAREST); put(item_at(E+'table_iron'),iron)
    for n in goods.TABLES:
        put(item_at(f'{E}{n}_table_top'),film([goods.table_top(n,iron,f) for f in (0,.22)]),moves(30,True)); put(item_at(f'{E}{n}_table_edge'),goods.table_side(n,iron))
        for f in (f'assets/extendedcrafting/models/block/{n}_{k}table.json' for k in ('','auto_')): j=json.loads(X.read(f)); j['textures'].update({'0':E+'table_iron','2':f'{E}{n}_table_edge','3':f'{E}{n}_table_edge','particle':E+'table_iron'}); z.writestr(f,json.dumps(j))
    for n in goods.PARTS: put(item_at(f'extendedcrafting:item/{n}_component'),goods.component(n)); put(item_at(f'extendedcrafting:item/{n}_catalyst'),goods.catalyst(n))
    for k in ('component','catalyst'): z.writestr(f'assets/extendedcrafting/models/item/the_ultimate_{k}.json',json.dumps({'parent':'item/generated','textures':{'layer0':f'extendedcrafting:item/the_ultimate_{k}'}}))   # without the mod's own lines on top
    # the parts of a high-performance computer, in the world and in its window
    HPCA='overlay/machine/hpca/'; small='assets/gtceu/textures/gui/widget/hpca/{}_component.png'
    for n in ('computation','advanced_computation','active_cooler','bridge','heat_sink','empty'):
        run=[goods.rack(n,k) for k in range(8)]; put(f'{HPCA}{n}.png',goods.rack(n)[0]); put(small.format(n),over(*run[0]).crop((5,5,59,59)))
        if n not in ('heat_sink','empty'): put(f'{HPCA}{n}_active.png',run[0][0]); put(f'{HPCA}{n}_active_emissive.png',film([g for _,g in run]),moves({'active_cooler':1,'bridge':3}.get(n,5)))
        if n in goods.BOARDS:
            b,l='damaged'+'_advanced'*(n[0]=='a'),[goods.rack(n,k,True) for k in (0,4)]; put(small.format('damaged_'+n),over(*l[0]).crop((5,5,59,59)))
            for q in ('','_active'): put(f'{HPCA}{b}{q}.png',l[1][0]); put(f'{HPCA}{b}{q}_emissive.png',film([g for _,g in l]),moves(10))
    # capacitors, heavy plating, energy cores, rocket parts and upgrades
    for k,n in enumerate(('enderio:item/basic_capacitor','enderio:item/double_layer_capacitor','enderio:item/octadic_capacitor','kubejs:item/mod/enderio/compressed_octadic_capacitor','kubejs:item/mod/enderio/double_compressed_octadic_capacitor')): put(item_at(n),goods.capacitor(k))
    for n in goods.PLATING: put(item_at('kubejs:item/heavy_plating/'+n),film([goods.plating(n,k) for k in range(12)]),moves(4 if n=='infinity' else 6))
    for n in goods.CORES:   # GregTech's lightning is one for all; ours has the arms of its core
        f=f'kubejs:item/sculk/core/{n}_energy_core'; put(item_at(f),goods.core(n)); put(item_at(f+'_lit'),film([goods.core(n,k) for k in range(8)]),moves(3)); z.writestr(f'assets/kubejs/models/item/{n}_energy_core.json',json.dumps({'parent':'minecraft:item/generated','textures':{'layer0':f,'layer1':f+'_lit'}}))
    for n in goods.ROCKET: put(item_at(f'ad_astra:item/{n}_engine'),goods.engine(n)); put(item_at(f'ad_astra:item/{n}_tank'),goods.rocket_tank(n))
    for k,n in enumerate(('basic','improved','advanced','ultimate')): put(item_at(f'pipez:item/{n}_upgrade'),goods.pipe_upgrade(k)); put(item_at(f'pipez:item/{n}_upgrade_overlay'),clear)
    for n in goods.STACKS:
        for m in ('backpacks','storage'):
            if n not in (('tier_1_plus','tier_5') if m=='backpacks' else ('starter_tier',)): put(item_at(f'sophisticated{m}:item/stack_upgrade_{n}'),goods.stack_upgrade(n,m=='storage'))
    for k in range(4): f=item_at(f'thermal:item/augments/upgrade_augment_{k+1}')[:-4]; put(f+'.png',goods.augment(k)); put(f+'_lights.png',film([goods.augment(k,m) for m in range(max(2,k+1))]),moves(8))
    put(item_at('thermal:item/augments/upgrade_augment_anim'),clear)
    # Package Crafters like those tables; barrels, chests and shulker boxes of Sophisticated Storage: finer wood, and metal that lies over any wood or dye
    for n,k in (('advanced',''),('elite',''),('ultimate',''),('epic','ex')):
        f=f'packagedex{k}crafting:block/{n}_crafter_'; put(item_at(f+'top'),film([goods.table_top(n,iron,q) for q in (0,.22)]),moves(30,True)); put(item_at(f+'side'),goods.crafter_side(n,iron)); put(item_at(f+'bottom'),goods.crafter_bottom(n,iron))
    S=zipfile.ZipFile(glob.glob(os.path.join(mods,'sophisticatedstorage-*.jar'))[0]); was=lambda k:Image.open(io.BytesIO(S.read(item_at('sophisticatedstorage:'+k)))); store=lambda k,i:put(item_at('sophisticatedstorage:'+k),i)
    for n in 'acacia bamboo birch cherry crimson dark_oak jungle mangrove oak spruce warped'.split():
        c=was(f'block/{n}_barrel_bottom').convert('RGB').resize((1,1),Image.BOX).getpixel((0,0)); [store(f'block/{n}_barrel_{k}',goods.barrel(k,goods.lit(c,.1))) for k in ('side','top','top_open','bottom')]; [store(f'entity/chest/{h}{n}',goods.chest_wood(was(f'entity/chest/{h}{n}'),h)) for h in ('','left_','right_')]
    for k in ('side','top','top_open','bottom'):   # what the dye colours: the boards and their rim
        for q in ('main','accent'):
            f='block/barrel_{}_tintable_{}'.format(k[:3] if k[:3]=='top' else k,q)+'_open'*(k=='top_open'); k=='top_open' and q=='accent' or store(f,goods.under(goods.barrel(k,(222,226,234)),was(f)))
    for h in ('','left_','right_'):
        for q in ('main','accent'): f=f'entity/chest/{h}tintable_{q}'; store(f,goods.under(goods.chest_wood(was(f),h,(222,226,234)),was(f)))
    i=goods.new(64); goods.hoops(ImageDraw.Draw(i),(70,68,72)); store('block/barrel_metal_bands',i); i=goods.new(64); goods.handle(ImageDraw.Draw(i)); store('block/barrel_handle',i)
    for n in list(goods.METALS)[1:]:
        for k in ('side','top','bottom'): store(f'block/{n}_barrel_{k}',goods.barrel_metal(n,k=='side'))
        for h in ('','left_','right_'): f=f'entity/chest/{h}{n}_tier'; store(f,goods.unfolded_metal(n,goods.chest_sides(h),was(f)))
        f='entity/shulker_box/tintable_main'; i=was('entity/shulker_box/no_tint').convert('RGBA'); i.alpha_composite(was(f).convert('RGBA')); i.alpha_composite(was('entity/shulker_box/tintable_accent').convert('RGBA')); m=goods.unfolded_metal(n,goods.SHULKER,i); m.putalpha(ImageChops.multiply(m.getchannel('A'),i.getchannel('A').point(lambda v:255*(v>0)).resize((256,256),0))); store(f'entity/shulker_box/{n}_tier',m)
    for a,b in itertools.combinations(goods.METALS,2): store(f'item/{a}_to_{b}_tier_upgrade',goods.step_up(a,b))
    store('item/basic_tier_upgrade',goods.first_step())
    # furnaces, each with a top of its own, and warp cores
    for n,(c,_) in goods.FURNACES.items():
        f=f'ironfurnaces:block/{n}_furnace_'; i=skin(c,0,.06).resize((64,64),Image.NEAREST); put(item_at(f+'front'),goods.furnace(n,i)); put(item_at(f+'front_on'),film([goods.furnace(n,i,k=k) for k in range(12)]),moves(2)); [put(item_at(f+k),goods.furnace(n,i,k)) for k in ('side','top')]
        for k in ('','_on'): z.writestr(f'assets/ironfurnaces/models/block/{n}_furnace{k}.json',json.dumps({'parent':'minecraft:block/orientable','textures':{'top':f+'top','front':f+'front'+k,'side':f+'side'}}))
    for n,big in (('warp',0),('universal_warp',1)):
        i=skin((52,55,63) if big else (206,212,222),0,.05).resize((64,64),Image.NEAREST); [put(item_at(f'kubejs:block/microverse/component/{n}_{k}'),film([goods.warp(big,k!='core',i,m) for m in range(8)]),moves(3,True)) for k in ('core','controller')]
    # credits, Exoskeleton Legs, naquadah fuel, the thrusters of jetpacks (KubeJS colours their first four layers, so ours is the fifth) and what is made of colours
    for n in goods.CREDITS: put(item_at(f'gtmutils:item/{n}_credit'),goods.credit(n))
    for t in TIERS[1:6]: put(item_at(f'gtexolegs:item/{t.lower()}_exoskeleton_legs'),goods.legs(t,hull(t),LABEL[t]))
    flat=lambda n,l:z.writestr(f'assets/kubejs/models/item/{n}.json',json.dumps({'parent':'minecraft:item/generated','textures':{f'layer{k}':f for k,f in enumerate(l)}})); f='kubejs:item/lines/naquadah_fuel/'
    for n in goods.RODS: l=[goods.rod(n,k) for k in range(8 if 'hot' in n else 1)]; put(item_at(f+n),film(l),moves(4) if l[1:] else None); n[0]=='e' or flat(n,[f+n])
    for n,c,g in (('unsintered_naquadah_fuel_pellet',(92,84,96),None),('naquadah_fuel_pellet',(58,64,62),(90,210,110)),('depleted_naquadah_fuel_pellet',(104,88,64),None)): put(item_at(f+n),goods.pellet(c,g)); flat(n,[f+n])
    f='kubejs:item/microverse/component/thruster/'
    for n in goods.THRUSTERS: put(item_at(f+n),goods.thruster(n)); flat(n+'_thruster',['gtceu:block/void']*4+[f+n])
    f='kubejs:item/lines/prismac/infinity/core/'
    for k,n in enumerate(('0_blank','1_red','2_yellow','3_green','4_cyan','5_blue','6_prismatic','7_orange','8_lime','9_teal','a_azure','b_indigo','c_supercritical_prismatic')): put(item_at(f'{f}{n}_core'),*((goods.prism(k),) if k<12 else (film([goods.prism(12,m) for m in range(8)]),moves(3))))
    for n in ('empty','red','yellow','green','cyan','blue','magenta'): put(item_at(f'kubejs:item/lines/prismac/capacitor/chromatic_capacitor_{n}'),*((film([goods.chroma(n,k) for k in range(8)]),moves(3)) if n!='empty' else (goods.chroma(n),)))
    # drawers, and the machines of Packaged Auto
    jar=lambda f:zipfile.ZipFile(glob.glob(os.path.join(mods,f+'-*.jar'))[0]); F=jar('functionalstorage'); D='functionalstorage:block/'; case=lambda c:skin(c,.12,.05).resize((64,64),Image.NEAREST); metal=case(goods.IRON2); was=lambda q,k:Image.open(io.BytesIO(q.read(item_at(k))))
    for n in 'acacia birch cherry crimson dark_oak jungle mangrove oak spruce warped'.split():
        c=goods.lit(was(F,f'{D}{n}_side').convert('RGB').resize((1,1),Image.BOX).getpixel((0,0)),.1); put(item_at(f'{D}{n}_side'),goods.drawer(0,c)); [put(item_at(f'{D}{n}_front_{k}'),goods.drawer(k,c)) for k in (1,2,4)]
    for n in ('compacting_drawer_side','compacting_drawer_top','compacting_drawer_bottom','fluid_side','fluid_top'): put(item_at(D+n),goods.plate(metal))
    for n in ('fluid_front','fluid_front_2','fluid_front_4'): put(item_at(D+n),goods.tank_front(metal,was(F,D+n)))
    for n in (1,2,4):   # outside, too, they had the dark picture of their inside
        f=f'assets/functionalstorage/models/block/fluid_{n}.json'; j=json.loads(F.read(f)); j['textures']['outside']=D+'fluid_side'
        for e in j['elements']:
            for k,(x,edge) in dict(west=(0,0),east=(0,16),down=(1,0),up=(1,16),north=(2,0),south=(2,16)).items():
                if k in e['faces'] and e['to' if edge else 'from'][x]==edge: j['textures'].get(e['faces'][k]['texture'][1:],'').endswith('inner') and e['faces'][k].update(texture='#outside')
        z.writestr(f,json.dumps(j))
    put(item_at(D+'fluid_inner'),case((44,48,58))); put(item_at(D+'compacting_drawer_front'),goods.press(3,metal)); put(item_at(D+'simple_compacting_drawer_front'),goods.press(2,metal)); put(item_at(D+'armory_front'),goods.armory(metal))
    ender=case(goods.ENDER); put(item_at(D+'ender_side'),goods.plate(ender,goods.ENDER)); put(item_at(D+'ender_front_1'),film([goods.ender_front(ender,k) for k in (0,1)]),moves(30,True))
    for n in ('controller_front','controller_extension'): put(item_at(D+n),film([goods.controller(metal,n[-5:]=='front',k) for k in range(4)]),moves(12))
    f='assets/functionalstorage/models/block/simple_compacting_drawer.json'; j=json.loads(F.read(f)); j['textures']['front']=D+'simple_compacting_drawer_front'   # it borrowed the picture of the other one, and its upper half twice
    for e in j['elements']:
        q=e['faces'].get('north'); low=e['to'][1]<=7 and q and q['texture']=='#front' and q['uv'][3]<=7
        if low: q['uv']=[q['uv'][0],q['uv'][1]+8,q['uv'][2],q['uv'][3]+8]
    z.writestr(f,json.dumps(j)); PACKED='packagedauto:block/'; put(item_at(PACKED+'machine_bottom'),goods.plate(iron,goods.IRON))
    for n in goods.PACKERS: put(item_at(f'{PACKED}{n}_top'),film([goods.table_top('basic',iron,q) for q in (0,.22)]) if n=='crafter' else goods.packer(n,iron,'top'),moves(30,True) if n=='crafter' else None); put(item_at(f'{PACKED}{n}_side'),goods.packer(n,iron))
    z.writestr('assets/packagedauto/models/block/packager_extension.json',json.dumps({'parent':'block/cube_bottom_top','textures':{'side':PACKED+'packager_extension_side','top':PACKED+'packager_extension_top','bottom':PACKED+'machine_bottom'}}))
    # the sensor hatches of MoniLabs
    f='monilabs:block/overlay/machine/'; [put(item_at(f+n),goods.dial(n[0]=='e')) for n in ('exp_sensor_base','stability_hatch_base','type_hatch_base')]; put(item_at(f+'exp_hatch_draining_base'),goods.drain()); put(item_at(f+'exp_hatch_draining_emissive'),film([goods.drain(k) for k in range(8)]),moves(3))
    for n,q,l in (('exp_sensor_overlay_','xp',range(4)),('stability_hatch_overlay_','stability',range(4)),('type_hatch_overlay_','type',('none','normal','hostile','shattered','corrupted'))): [put(item_at(f'{f}{n}{l_}'),*((goods.reads(q,l_),) if l_=='none' else (film([goods.reads(q,l_,k) for k in range(8)]),moves(4)))) for l_ in l]
    for k in range(13): put(item_at(f'{f}overlay_chroma_sensor_{k}'),goods.reads('chroma',k-1))
    # the upgrades of barrels and backpacks, and backpacks, which get more metal with every step
    for m in ('sophisticatedstorage','sophisticatedbackpacks'):
        q=S if m[13]=='s' else jar(m)
        for f in q.namelist():
            r=re.fullmatch(rf'assets/{m}/textures/item/(?:chipped/)?(\w+)\.png',f); n=r and (r[1] if r[1]=='upgrade_base' else r[1].removesuffix('_upgrade'))
            if n and n.removeprefix('advanced_').removeprefix('auto_') in goods.SIGNS: put(f,goods.upgrade(n,q is S))
    f='assets/sophisticatedbackpacks/models/block/backpack_base.json'; j,at=goods.backpack_model(json.loads(q.read(f))); z.writestr(f,json.dumps(j)); [put(item_at(f'sophisticatedbackpacks:block/{n}_clips'),goods.clips(n,at)) for n in goods.PACKS]; put('assets/sophisticatedbackpacks/textures/entity/backpack.png',goods.worn_clips(was(q,'sophisticatedbackpacks:entity/backpack')))
    # the first motor, pump and so on, hooks, wands, cards, space suits and stars
    for n in PARTS[:5]+['fluid_regulator']: put(item_at(f'ulvcovm:item/ulv_{n}'),(regulator(hull('ULV'),'ULV',LABEL['ULV']) if n[0]=='f' else part(n,hull('ULV'),'ULV',LABEL['ULV'])))
    for n in goods.HOOKS: put(item_at(f'rehooked:item/{n}_hook'),goods.hook(n))
    for n in goods.WANDS: put(item_at(f'constructionwand:item/{n}_wand'),goods.wand(n))
    put(item_at('constructionwand:item/overlay_core'),goods.wand_core()); L='laserio:item/card_'; put(item_at(L+'channel'),goods.laser_channel()); put(item_at('laserio:item/logistic_overclocker_card'),goods.overclocker(0)); put(item_at('laserio:item/overclocker_node'),goods.overclocker(1))
    for n,c in goods.LASERS.items():
        l=('insert','extract','stock','sensor')[:2 if n=='redstone' else 4]; put(item_at(L+n),goods.laser_card(c))
        for k,m in enumerate(l): put(item_at(f'{L}{n}_{m}'),goods.laser_sign(c,m)); z.writestr(f"assets/laserio/models/item/card_{n}{'_'+m if k else ''}.json",json.dumps({'parent':'minecraft:item/generated','textures':{'layer0':L+n,'layer1':f'{L}{n}_{m}','layer2':L+'channel'},**({} if k else {'overrides':[{'predicate':{'laserio:mode':x},'model':f'{L}{n}_{l[x]}'} for x in range(1,len(l))]})}))
    for n in goods.SUITS:
        for k in ('helmet','suit','pants','boots'):
            f='ad_astra:item/'+{'space':'space_','netherite':'netherite_space_','jet':'jet_suit_'}[n]+k if (n,k)!=('jet','suit') else 'ad_astra:item/jet_suit'; put(item_at(f),goods.suit(n,k)); k=='helmet' and z.writestr(f.replace('ad_astra:','assets/ad_astra/models/')+'.json',json.dumps({'parent':'minecraft:item/generated','textures':{'layer0':f}}))
    put(item_at('ad_astra:item/gas_tank'),goods.gas_tank(False)); put(item_at('ad_astra:item/large_gas_tank'),goods.gas_tank(True))
    for n,f in dict(quantum=I_+'quantum_star.png',gravi=I_+'gravi_star.png',heart=item_at('kubejs:item/heart_of_a_universe'),neutron=item_at('kubejs:item/quasi_stable_neutron_star')).items(): put(f,film([goods.star(n,k) for k in range(8)]),moves(4))
    # batteries by their charge, their hulls, and the chips with the wafers they are cut from
    for n,(t,*looks) in BATTERIES.items():
        for k in range(8): put(f'{I_}{n}/{k+1}.png',battery(hull(t),t,LABEL[t],*looks,k))
    for k,t in enumerate(TIERS[1:9]): put(f'{I_}{t.lower()}_battery_hull.png',battery(hull(t),t,LABEL[t],'cell',(0,1,2,0,1,2,1,2)[k],None,0))
    for n,(much,what,c) in CHIPS.items(): put(f"{I_}{n}{'' if n.endswith('soc') else '_chip'}.png",chip(much,what,c)); put(f'{I_}{n}_wafer.png',wafer(c,much))
    for n in ('silicon','phosphorus','naquadah','neutronium'): put(f'{I_}{n}_wafer.png',wafer(rich(mean(G.read(f'{I_}{n}_wafer.png'),.3))))
    for n,(much,what,c) in CHIPS2.items():   # as they come from the machine they are dull
        for k,i in (('chip',chip(much,what,c)),('wafer',wafer(c,much)),('chip_base',chip(much,what,c,False)),('wafer_base',wafer(c,much,False))):
            f=f'kubejs/textures/item/circuits/component/wafer/{n}/{k}.png'
            if os.path.exists(os.path.join(KUBE,f)): put('assets/'+f,i)
    for t in TIERS[:9]: put(f'{I_}{t.lower()}_solar_panel.png',solar(hull(t),t,LABEL[t])); put(f'{I_}{t.lower()}_voltage_coil.png',voltage_coil(hull(t),t,LABEL[t]))
    put(I_+'solar_panel.png',solar((120,126,138),'',None)); put('cover/solar_panel.png',solar(hull('MV'),'MV',None)); [put(item_at(f'kubejs:item/{t.lower()}_voltage_coil'),voltage_coil(hull(t),t,LABEL[t])) for t in ('UHV','UEV')]
    for n,(k,c) in enumerate(circuits.BOARDS.items()): [put(f'{I_}{k}{q}_circuit_board.png',circuits.board(c,n,q!='')) for q in ('','_printed')]
    for t in TIERS[1:]: put(item_at(f"{'monilabs' if t=='MAX' else 'gtceu'}:item/{t.lower()}_fluid_regulator"),regulator(hull(t),t,LABEL[t]))
    # the windows of machines
    U='assets/gtceu/textures/gui/'; own=lambda q,n:Image.open(io.BytesIO(q.read(n)))
    for n,i in screens.pictures(lambda n:own(G,f'{U}{n}.png')).items(): put(f'{U}{n}.png',i)
    for t in TIERS: put(f'{U}base/tier_{t.lower()}.png',screens.tier(hull(t),shine(LABEL[t])))
    with zipfile.ZipFile(io.BytesIO(G.read(next(n for n in ns if '/ldlib-forge' in n)))) as l: n='assets/ldlib/textures/gui/button_common.png'; put(n,screens.regrey(own(l,n),screens.KEY,True))
    # what is made of a material, in every set GregTech has; the sets of Monifactory itself have their own pictures
    for n in ns:
        m=re.fullmatch(r'assets/gtceu/textures/item/material_sets/(\w+)/(\w+)\.png',n)
        if not m or m[1] not in materials.SETS or not materials.has(m[2]): continue
        i=materials.material(m[1],m[2])
        if m[1]=='radioactive' and '_secondary' in m[2]: put(n,film([Image.merge('RGBA',[*i.split()[:3],i.getchannel('A').point(lambda v:round(v*(.72+.28*math.cos(math.tau*k/6))))]) for k in range(6)]),moves(5,True))   # its glow swells
        else: put(n,i)
    for n,i in (materials.own()|buckets.buckets()).items(): put(n,*(film(i),moves(2,True)) if isinstance(i,list) else (i,))
    f='assets/gtceu/models/item/bucket/bucket.json'; z.writestr(f,json.dumps({**json.loads(G.read(f)),'textures':{'cover':'forge:item/mask/bucket_light'},'cover_is_mask':False}))
    put('assets/ae2/textures/item/certus_quartz_crystal_charged.png',film(materials.charged()),{'animation':{'interpolate':True,'frames':[{'index':k,'time':3 if k else 50} for k in range(11)]}})
    put(I_+'material_sets/magic/ingot_hot_overlay.png',Image.open(io.BytesIO(G.read(I_+'material_sets/metallic/ingot_hot_overlay.png'))))   # Monifactory's own ingot, made for GregTech's glow
    f='assets/gtceu/models/item/material_sets/magic/ingot_hot.json'; z.writestr(f,open(os.path.join(KUBE,f[7:]),encoding='utf8').read().replace('metallic/ingot_hot_overlay','magic/ingot_hot_overlay'))
    z.writestr('assets/gtceu/models/item/material_sets/opal/gem.json',json.dumps({'parent':'gtceu:item/material_sets/ruby/gem','textures':{'layer2':'gtceu:item/material_sets/opal/gem_overlay'}}))
    for n,i in {**tools.handles(hull),**tools.heads()}.items():
        if f'{I_}tools/{n}.png' in have or n[7:] in tools.POLES: put(f'{I_}tools/{n}.png',i)
    for n in tools.POLES: f=f'assets/gtceu/models/item/tools/{n}.json'; z.writestr(f,re.sub(r'tools/handle\w*',f'tools/handle_{n}',G.read(f).decode()))
    # ores shine a little in the dark, and every other side is mirrored, so a vein does not repeat itself: turned, its light would come from below
    for k,(s,kind) in enumerate(materials.ORES.items()):
        o=materials.ore(kind,k+3)
        for i,l in zip(o,('','_layer2')): put(f'material_sets/{s}/ore{l}.png',i); put(f'material_sets/{s}/ore_emissive{l}.png',i)
        for n in ('ore','ore_emissive'):
            f=f'assets/gtceu/models/block/material_sets/{s}/{n}.json'; j=json.loads(G.read(f))
            for e in j['children']['ore_texture']['elements']:
                if n=='ore': e['forge_data']={'block_light':ORE_LIGHT,'sky_light':0}
                for a,q in e['faces'].items(): q.update({'up':{'rotation':90},'west':{'uv':[16,0,0,16]},'east':{'uv':[16,0,0,16]}}.get(a,{}))
            z.writestr(f,json.dumps(j))
    # the number of a programmed circuit, and the shapes of molds
    for n in range(33): put(f'{I_}programmed_circuit/{n+1}.png',circuit(n))   # GregTech's file 1 is circuit 0
    for n in ns:
        m=re.fullmatch(r'assets/gtceu/textures/item/(\w+)_(casting|extruder)_mold\.png',n)
        if m and shape(m[1]).getbbox(): put(f'{I_}{m[1]}_{m[2]}_mold.png',mold(m[1],(92,148,214) if m[2]=='casting' else (232,138,58)))
    put(I_+'empty_mold.png',mold('',(140,146,156)))
    # models: the arrows of hatches glow, so does every machine that has no glowing picture in GregTech, and all turn grey when paused
    M='assets/gtceu/models/block/machine/'
    for n in ('part/hatch_machine_emissive','part/hatch_machine_emissive_color_ring','part/hatch_machine','part/hatch_machine_color_ring','transformer_like_machine'):
        j=json.loads(G.read(M+f'template/{n}.json'))
        for e in j['elements']:
            if any(f['texture'] in('#overlay','#overlay_emissive','#overlay_in_io_emissive') for f in e['faces'].values()): e.update(forge_data={'block_light':HATCH_LIGHT,'sky_light':0},shade=False)
        z.writestr(M+f'template/{n}.json',json.dumps(j))
    j=json.loads(G.read(M+'template/part/hpca_part_machine.json')); j['elements'][-1].update(forge_data={'block_light':RUN_LIGHT,'sky_light':0}); z.writestr(M+'template/part/hpca_part_machine.json',json.dumps(j))   # what glows on a computer's parts
    models=0; root='gtceu:block/'; lit={}
    # the lines on machines from ZPM up: a layer of their own between the casing and the picture, soft at rest and brighter while the machine runs
    lines=lambda level:{'from':[-.005]*3,'to':[16.005]*3,'forge_data':{'block_light':level,'sky_light':0},'shade':False,'faces':{f:{'uv':[0,0,16,16],'texture':'#lines','cullface':f} for f in ('north','south','west','east','up','down')}}
    for t in map(str.lower,SHINING):
        n=f'assets/gtceu/models/block/casings/voltage/{t}.json'; j=json.loads(G.read(n)); e=json.loads(G.read(M+'template/sided/sided.json'))['elements']; e.insert(1,lines(IDLE_LIGHT)); j['textures']['lines']=f'{root}casings/voltage/{t}/lines'; z.writestr(n,json.dumps({**j,'elements':e}))
    def light(parent,level,plain=''):
        """A machine's base model again, with its glowing layer at this light; plain='_plain': without a high tier's lines, for a hatch in an assembled multiblock."""
        if (parent,level,plain) not in lit:
            p,t=parent,parent.rsplit('/',1)[1]
            while 'elements' not in (j:=json.loads(G.read(f'assets/gtceu/models/{p[6:]}.json'))): p=j['parent']
            for e in j['elements']:
                if 'forge_data' in e: e['forge_data']={'block_light':level,'sky_light':0}
            own={}; faces=j['elements'][0]['faces']   # a single machine has a picture of its own around the window in its front, a generator around those in its sides and top
            for f in ('north',) if 'casings/voltage/' in parent else ('west','east','up') if 'generator' in parent else (): faces[f]['texture']='#front'; own['front']='#side'
            if parent==f'{root}casings/voltage/{t}' and t in map(str.lower,SHINING) and not plain: l=lines(level); l['faces']['north']['texture'],l['faces']['up']['texture']='#lines_front','#lines_top'; own.update(lines_front='#lines',lines_top='#lines'); j['elements'].insert(1,l)
            lit[parent,level,plain]=f'{root}lit/{parent[len(root):]}_{level}{plain}'; z.writestr(f'assets/gtceu/models/{lit[parent,level,plain][6:]}.json',json.dumps({'parent':parent,'textures':own,'elements':j['elements']}))
        return lit[parent,level,plain]
    def around(e):
        """The lines around a block of these parts. The front of quantum chests and tanks is a frame around a window: there the lines are only on the frame."""
        layer=lines(IDLE_LIGHT); frame=[q for q in e if q['faces'].get('north',{}).get('texture')=='#side' and q['from'][2]==q['to'][2]==0]; front=layer['faces'].pop('north') if frame else {}
        return [layer,*({**layer,'from':[*q['from'][:2],-.005],'to':[*q['to'][:2],-.005],'faces':{'north':{**front,'uv':q['faces']['north']['uv']}}} for q in frame)]
    def topped(parent):
        """That model with one more still picture on its front, #tier."""
        if (n:=parent+'_tier') not in lit:
            j=json.loads(z.read(f'assets/gtceu/models/{parent[6:]}.json')); j['elements'].append({'from':[-.03]*3,'to':[16.03]*3,'forge_data':{'block_light':HATCH_LIGHT,'sky_light':0},'shade':False,'faces':{'north':{'uv':[0,0,16,16],'texture':'#tier','cullface':'north'}}}); z.writestr(f'assets/gtceu/models/{n[6:]}.json',json.dumps(j)); lit[n]=n
        return n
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
                    if at and not any(f['texture']=='#lines' for q in e for f in q['faces'].values()): lit[parent]=f'{root}lit/lines/'+parent.split('block/',1)[1]; e[at[-1]+1:at[-1]+1]=around(e); z.writestr(f'assets/gtceu/models/{lit[parent][6:]}.json',json.dumps({'parent':parent,'elements':e}))
                if lit[parent]!=parent: m['parent']=lit[parent]; m['textures']['lines']=f'{root}{x[1]}/lines'; found=True
        return found
    def dress(q,body,run=False):
        """The better surface of single machines, their roof and what their tier brings, in a model's pictures."""
        for s,x in dict(side='side_machine',bottom='bottom_machine',front='front_machine',top='top_machine',lines='lines_side',lines_front='lines_front',lines_top='lines_top').items():
            if body+x+'.png' in done: q[s]=root+body+x+('_active' if run and body+x+'_active.png' in done else '')
    for q,n in [(q,n) for q in (G,*MUTILS) for n in q.namelist()]:   # the converters for 64A are GregTech Mutils'
        m=re.fullmatch(rf"assets/\w+/models/block/machine/({'|'.join(TIERS).lower()})_(?:(\d+)a_energy_)?(battery_buffer|charger|transformer|diode|converter)(?:_(\d+)[ax])?\.json",n)
        if not m: continue
        j=json.loads(q.read(n)); t,a,kind,b=m.groups(); a=a or b; body=f'casings/voltage/{t}'
        for k,v in j['variants'].items():
            if kind=='battery_buffer': face,plug=a,'in'   # energy goes in everywhere but in the front: GregTech's "out" there is only what its template says when nobody asks
            elif kind=='charger': face,plug=k.split('=')[1],''
            elif kind=='transformer': up='true' in k; face,plug=f"{a}_{'out' if up else 'in'}",f"{int(a)*4}{'in' if up else 'out'}"
            elif kind=='converter': eu='true' in k; face,plug=f"{a}_{'eu' if eu else 'fe'}",'fein' if eu else a+'in'   # energy leaves through the front in both modes: GregTech shows EU to FE the wrong way round
            else: a=re.search(r'amp_mode=(\d+)a',k)[1]; face,plug=a+'_in',a+'out'
            q={x:v['model']['textures'][x] for x in ('side','top','bottom')}; run=face=='running'; inside=f'{root}{W}{kind}_{face}'
            for side in ('back','side','top','bottom') if plug else (): q['overlay_'+side]=f'{root}{W}socket_{plug}'; q[f'overlay_{side}_emissive']=f'{root}{W}socket_{plug}_emissive'
            if 'is_formed=true' in k: parent=light(root+'machine/template/sided/sided',HATCH_LIGHT)   # a diode in the wall of a cleanroom looks like the wall
            else: parent=light(root+body,RUN_LIGHT if run else IDLE_LIGHT if face=='idle' else HATCH_LIGHT); dress(q,body+'/',run)
            if kind!='diode': parent=topped(parent); q['tier']=f"{root}{W}{kind}_{a+'_' if kind=='battery_buffer' else ''}{t}"
            v['model']={'parent':parent,'textures':{**q,'overlay_front':inside,'overlay_front_emissive':inside+'_emissive'}}
            if k in ('','charger_state=idle','transform_up=false','fe_to_eu=false','amp_mode=1a,is_formed=false'):
                inside=f"{root}{W}{kind}_{'icon' if kind=='charger' else a+'_icon'}"; z.writestr(n.replace('/block/machine/','/item/'),json.dumps({**v['model'],'textures':{**q,'overlay_front':inside,'overlay_front_emissive':inside+'_emissive'}}))
        z.writestr(n,json.dumps(j))
    for t in map(str.lower,TIERS[1:9]):
        n=f'{M}{t}_world_accelerator.json'; j=json.loads(G.read(n)); body=f'casings/voltage/{t}'; f=f'{root}machines/world_accelerator/{t}'
        for k,v in j['variants'].items():
            q={x:v['model']['textures'][x] for x in ('side','top','bottom')}; run='active=true' in k and 'working_enabled=true' in k; dress(q,body+'/',run); [q.pop(x,None) for x in ('front','lines_front')]   # a clock on every side instead of a window
            for x in ('front','back','side'): q['overlay_'+x]=f+('_leaf' if 'mode=true' in k else ''); q[f'overlay_{x}_emissive']=f+'_emissive' if run else root+'void'
            v['model']={'parent':light(root+body,RUN_LIGHT if run else IDLE_LIGHT),'textures':q}
            if run and 'mode=false' in k: z.writestr(n.replace('/block/machine/','/item/'),json.dumps({**v['model'],'textures':{**q,**{f'overlay_{x}_emissive':f+'_icon' for x in ('front','back','side')}}}))
        z.writestr(n,json.dumps(j))
    for kind in ('chest','tank'):
        e=json.loads(G.read(M+'template/quantum/quantum_container.json'))['elements']; put_on=lambda a,q,**more:{'from':[-a]*3,'to':[16+a]*3,**more,'faces':{f:{'uv':[0,0,16,16],'texture':'#vault'+('_top' if f=='up' else '')+q,'cullface':f} for f in ('south','west','east','up')}}
        e+=[put_on(.01,''),put_on(.02,'_glow',forge_data={'block_light':HATCH_LIGHT,'sky_light':0},shade=False)]; z.writestr(M+f'template/quantum/vault_{kind}.json',json.dumps({'parent':f'{root}machine/template/quantum/quantum_{kind}','elements':e}))
        for t in TIERS[1:14]:
            high=TIERS.index(t)>4; t=t.lower(); n=f"{M}{t}_{'quantum' if high else 'super'}_{kind}.json"; f=f'{root}machines/vault/{kind}_{t}'; void=root+'void'
            if n not in have: continue
            j=json.loads(G.read(n)); m=j['variants']['']['model']; m['parent']=f'{root}machine/template/quantum/vault_{kind}'; m['textures'].update(vault=f,vault_glow=f+'_emissive' if high else void,vault_top=f if high else void,vault_top_glow=f+'_emissive' if high else void); lined(j); z.writestr(n,json.dumps(j))
    for t in map(str.lower,TIERS[1:5]):
        n=f'{M}{t}_item_collector.json'; j=json.loads(G.read(n)); body=f'casings/voltage/{t}'; f=f'{root}machines/item_collector/{t}'
        for k,v in j['variants'].items():
            q=v['model']['textures']; run=k=='active=true,working_enabled=true'; top=q['top']; dress(q,body+'/'); q.pop('front',None); q.update(top=top,overlay_top=f,overlay_top_emissive=f+'_emissive' if run else root+'void'); v['model']['parent']=light(root+body,RUN_LIGHT if run else IDLE_LIGHT)
            if run: z.writestr(n.replace('/block/machine/','/item/'),json.dumps({**v['model'],'textures':{**q,'overlay_top_emissive':f+'_icon'}}))
        z.writestr(n,json.dumps(j))
    for t in goods.UNIVERSES:
        n=f'assets/monilabs/models/block/machine/{t}_microverse_projector.json'; j=json.loads(MONI.read(n)); f='monilabs:block/machines/projectors/'+t
        for k,v in j['variants'].items():
            q='_active' if 'working' in k else '_waiting' if 'waiting' in k else '_paused' if 'suspend' in k else ''; m=v['model']; m['parent']=light(m['parent'],RUN_LIGHT if q in ('_active','_waiting') else IDLE_LIGHT); m['textures'].update(overlay_front=f+q,overlay_front_emissive=f+q+'_emissive' if q else root+'void')
            if k=='is_formed=false,recipe_logic_status=working': z.writestr(n.replace('/block/machine/','/item/'),json.dumps({**m,'textures':{**m['textures'],'overlay_front_emissive':f+'_icon'}}))
        z.writestr(n,json.dumps(j))
    for n,x in (('block/machine/template/drum/wooden_drum','side_glass'),('item/wood_drum','side')): z.writestr(f'assets/gtceu/models/{n}.json',json.dumps({'parent':'block/cube_bottom_top','textures':{k:f'{root}storage/drums/wooden_drum/{v}' for k,v in (('bottom','bottom'),('top','top'),('side',x))}}))
    for n in METALS:
        f=f'{root}storage/crates/{n}'; two=root+'cube_2_layer/tinted_bot/'
        if n!='gold': z.writestr(f'{M}{n}_crate.json',json.dumps({**json.loads(G.read(f'{M}{n}_crate.json')),'variants':{f'taped={k}':{'model':{'parent':two+'all','textures':{'bot_all':f,'top_all':f+x,'particle':f}}} for k,x in (('false','_parts'),('true','_taped'))}}))
        f=f'{root}storage/drums/{n}/'; j,held=({'parent':two+'bottom_top','textures':dict(bot_bottom=f+'top',bot_top=f+'top',bot_side=f+'side',top_bottom=root+'void',top_top=f+'top_parts',top_side=f+x)} for x in ('side_glass','side_parts')); z.writestr(f'{M}{n}_drum.json',json.dumps({**json.loads(G.read(f'{M}{n}_drum.json')),'variants':{'':{'model':j}}})); z.writestr(f'assets/gtceu/models/item/{n}_drum.json',json.dumps(held))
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
    more=made(); have|={n.replace('/block/machine/','/item/') for n in more}
    for n in (*ns,*more):
        if n not in more and (not n.startswith(M) or not n.endswith('.json') or '/template/' in n): continue
        t=more.get(n) or G.read(n).decode()
        if not any(f'{root}{f}/overlay_' in t for f in (*FRONTS,*SIDES,*TOP)): continue
        j=json.loads(t); before=json.dumps(j)
        # steam machines are built from parts, each with its own condition
        for k,v in [*j.get('variants',{}).items(),*((json.dumps(p.get('when','')),p.get('apply')) for p in j.get('multipart',[]))]:
            for v in v if isinstance(v,list) else [v]:
                if not isinstance(v,dict): continue
                q=v.get('model',{}).get('textures',{}) if isinstance(v.get('model'),dict) else {}
                body=v['model']['parent'][len(root):]+'/' if q else ''   # only machines have a roof and a better surface, not hulls and hatches
                for side in ('front','top','side'):
                    x=q.get('overlay_'+side,''); f=x[len(root):].rsplit('/',1)[0]
                    if not x.startswith(root) or not (side=='front' and f in FRONTS or f in SIDES or side=='top' and f in TOP): continue
                    if 'suspend' in k and x.endswith('/overlay_'+side): x+='_paused'
                    elif 'waiting' in k: x=f"{root}{f}/overlay_{side}_waiting{'_steam' if f.startswith('machines/') and re.search(r'/[lh]p_steam',n) else ''}"
                    elif f in ALIVE and 'is_formed=false' not in k: x=f'{root}{f}/overlay_front_active'
                    if f in SIDES: body=q['side'][len(root):-4]; x=re.sub('overlay_(top|side)','overlay_side',x); y=x.replace('overlay_side','overlay_top') if f in TOP else x; q.update(overlay_side=x,overlay_side_emissive=x+'_emissive',overlay_top=y,overlay_top_emissive=y+'_emissive'); break
                    q['overlay_'+side]=x; q['overlay_'+side+'_emissive']=x+'_emissive'
                    if f in WINDOWS: x=x.replace('overlay_front','overlay_side'); q['overlay_side']=x; q['overlay_side_emissive']=x+'_emissive'; break
                if any('_emissive' in s and x.rsplit('/',1)[0][len(root):] in (*FRONTS,*SIDES,*TOP) for s,x in q.items()):
                    run='_active' in json.dumps(q); v['model']['parent']=light(v['model']['parent'],RUN_LIGHT if run or 'waiting' in k else IDLE_LIGHT)
                    dress(q,body,run)
                for f in {*FRONTS,*SIDES,*TOP} if 'idle' in k else ():
                    held=n.replace('/block/machine/','/item/'); faces={f'{root}{f}/overlay_{side}':f'{root}{f}/{i}' for l,side,i in ((FRONTS,'front','icon'),(SIDES,'side','icon'),(TOP,'top','icon_top')) if f in l}
                    if any(x.startswith(tuple(faces)) for x in q.values()) and held in have and held not in z.NameToInfo:
                        shown=dict(q)
                        for a,i in faces.items(): shown={s:x.replace(a,i).replace(i+'_active',i) for s,x in shown.items()}
                        z.writestr(held,json.dumps({**v['model'],'textures':shown}))
        if json.dumps(j)!=before: z.writestr(n,json.dumps(j)); models+=1
    for q in (G,MONI,*MUTILS):
        for n in q.namelist():
            if not re.fullmatch(r'assets/\w+/models/block/machine/\w+\.json',n) or n in z.NameToInfo: continue
            j=json.loads(q.read(n)); new=lined(j); m=re.search(rf"/({'|'.join(TIERS).lower()}|steam)_(in|out)put_(bus|hatch)\.json",n)
            if m: new=True; k=(1 if m[3]=='bus' else 3) if m[1]=='steam' else [t.lower() for t in TIERS].index(m[1]); [v['model']['textures'].update(overlay_pipe=f"{root}overlay/machine/{'slots' if m[3]=='bus' else 'tank'}_{k}") for v in j['variants'].values()]
            if new: z.writestr(n,json.dumps(j))
    # running coils, fireboxes and other casings shine as bright as running machines; the lamps that share their model keep their light
    for f,t in [*((n,G.read(n).decode()) for n in ns if n.startswith('assets/gtceu/models/block/') and n.endswith('_active.json')),('assets/kubejs/models/block/omnic_matrix_coil_block_active.json',open(os.path.join(KUBE,'kubejs/models/block/omnic_matrix_coil_block_active.json'),encoding='utf8').read())]:
        j=json.loads(t)
        if j.get('parent') in ('gtceu:block/cube_2_layer/all','gtceu:block/fire_box_active'): j['parent']=light(j['parent'],RUN_LIGHT); z.writestr(f,json.dumps(j))
    icon=bolts(skin(TIER['MV']),TIER['MV']); icon=icon.resize((64,64),0); icon.alpha_composite(insides.picture('chemical_reactor',0)); b=io.BytesIO(); icon.resize((128,128),0).save(b,'PNG'); z.writestr('pack.png',b.getvalue())
    z.writestr('pack.mcmeta',json.dumps({'pack':{'pack_format':15,'description':text}})); [z.write(n,'source/'+os.path.basename(n)) for n in glob.glob(os.path.join(os.path.dirname(__file__),'*.py'))]
    z.writestr('credits.txt','Drawn for Monifactory by a script (source/pack.py). For personal use, CC BY-NC-SA 4.0.\nThe simple hatches follow GregTech Revival 32x by ILAORE (CC BY-NC-SA 4.0).\nThe model files are GregTech CEu\'s (LGPL-3.0) with glowing layers added.\n')
    print(name,len(done),'pictures',models,'models'); z.close()
if __name__=='__main__': pack('Greg Pictures','GregTech machines with a window that shows them at work')
