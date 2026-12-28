"""Hatches and covers: signs that say what goes in or out, how much at once, and what a cover does. Orange is items, blue is fluids, yellow is energy."""
from tiers import *
W_,S_,D_,K_=(228,234,241),(164,174,188),(98,107,122),(30,33,39)
LIGHTG,DARKG,YELLOW=(216,222,229),(38,42,48),(255,210,56)
def points(i,c,way,shift=0,sides='across down'):
    """The arrows at the edges: pointing in for input, out for output. The same on hatches and covers."""
    d=ImageDraw.Draw(i)
    for n in range(4):
        a=(4+n if way=='in' else 7-n)-shift; l,r=12+n,19-n
        for q in ((a,l,a,r),(31-a,l,31-a,r))*('across' in sides)+((l,a,r,a),(l,31-a,r,31-a))*('down' in sides): d.rectangle(q,fill=c+(255,))
    return i
BIG=dict(zip('0123456789K',
    '0E11111111110E 040C040404040E 0E11010608101F 0E11010601110E 02060A121F0202 1F101E0101110E 0608101E11110E 1F010204080808 0E11110E11110E 0E11110F01020C 11121418141211'.split()))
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
def wrench():
    """Of the maintenance hatch, 20 x 20."""
    i=Image.new('L',(20,20)); d=ImageDraw.Draw(i); r=lambda *a,f=255:d.rectangle(a,fill=f)
    d.line((4,15,13,6),255,4); d.ellipse((9,1,18,10),fill=255); d.polygon(((13,5),(19,-1),(19,5)),fill=0); r(14,0,19,4,f=0); d.ellipse((1,12,7,18),fill=255); r(3,14,4,15,f=0); return i
def hatch(k):
    """The same in every style, as simple as GT Revival's: a square with arrows at the edges, a ring for energy, a wrench. The picture, and what of it shines."""
    i,g=none(),none(); d=ImageDraw.Draw(i); e=ImageDraw.Draw(g); kind,_,more=k.partition(' ')
    if kind in('pipe','item_in','item_out','fluid_in','fluid_out'):
        d.rectangle((8,8,23,23),fill=(58,63,71)); d.rectangle((9,9,22,22),fill=LIGHTG); d.rectangle((11,11,20,20),fill=DARKG)
        if more=='4x': d.rectangle((15,11,16,20),fill=LIGHTG); d.rectangle((11,15,20,16),fill=LIGHTG)
        if more=='9x':
            for q in (13,17): d.rectangle((q,11,q+1,20),fill=LIGHTG); d.rectangle((11,q,20,q+1),fill=LIGHTG)
        if kind!='pipe': points(g,ORANGE if 'item' in kind else BLUE,kind.split('_')[1])
    elif kind in('energy','energy_out'):
        a=4 if more else 10; e.ellipse((a,a,31-a,31-a),fill=YELLOW)
        if kind=='energy': e.ellipse((a+3,a+3,28-a,28-a),fill=K_ if more else (0,0,0,0))
    elif kind=='maintenance': stamp(i,wrench(),(6,6),LIGHTG)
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
def plated():
    """A sunken dark plate."""
    i=none(); d=ImageDraw.Draw(i)
    d.rounded_rectangle((4,4,27,27),3,fill=(18,20,25))
    for y in range(6,27): d.line((6,y,26,y),fill=mix((48,52,61),(30,33,39),(y-6)/20))
    d.line((6,27,25,27),fill=(70,75,86)); d.line((27,6,27,25),fill=(60,65,75)); d.line((5,6,5,25),fill=(25,27,32)); d.line((6,5,25,5),fill=(22,24,29))
    return i
ENDER,VIOLET,LASER,DATA=(26,150,126),(178,92,250),(255,72,64),(60,214,196)
def mark(m):
    """What covers and the rarer hatches show, 16 x 16. Orange is items, blue is fluids, yellow is energy."""
    i=Image.new('RGBA',(16,16),(0,0,0,0)); d=ImageDraw.Draw(i); R=lambda c,*q:d.rectangle(q,fill=c); E=lambda c,*q:d.ellipse(q,fill=c)
    T=lambda c,*q:d.polygon(q,fill=c); hi=lambda c:mix(c,(255,255,255),.5); lo=lambda c:mix(c,(0,0,0),.4); RED_,GOLD,PIT=(255,64,56),(255,206,72),(12,13,17)
    def cube(x,y,n,c=ITEM): R(c,x,y,x+n,y+n); R(hi(c),x,y,x+n,y+n//3); R(lo(c),x+n//2,y+n//3+1,x+n//2+(n>6),y+n//3+2)
    def drop(x,y,c=BLUE): T(c,(x+3,y),(x+4,y),(x+7,y+5),(x,y+5)); E(c,x,y+3,x+7,y+10); R(hi(c),x+2,y+5,x+2,y+8)
    def bolt(x,y): T(YELLOW,(x+5,y),(x,y+6),(x+3,y+6),(x+1,y+11),(x+7,y+4),(x+4,y+4),(x+7,y))
    kind,_,what=m.partition(' ')
    if kind=='conveyor': R(D_,0,9,15,14); [E(S_,x,9,x+5,14) for x in (0,5,10)]; [R(K_,x+2,11,x+3,12) for x in (0,5,10)]; cube(4,1,7)
    elif kind=='pump': drop(4,2)
    elif kind=='arm':
        R(S_,1,13,8,15); R(W_,3,5,5,13); R(W_,3,3,12,5); E(S_,2,2,6,6); R(D_,4,4,4,4); R(S_,11,5,13,6); R(S_,10,7,10,9); R(S_,14,7,14,9); cube(10,10,5)
    elif kind=='filter':
        c=BLUE if 'fluid' in what else ITEM; T(W_,(0,1),(15,1),(15,3),(9,9),(9,15),(6,13),(6,9),(0,3)); R(c,2,2,13,3); R(c,4,4,11,4); R(c,5,5,10,5)
        if 'tag' in what: [R(GOLD,*q) for q in ((11,8,11,14),(14,8,14,14),(10,9,15,9),(10,13,15,13))]
        if 'smart' in what: E(GOLD,10,9,15,14); R(PIT,12,11,13,12)
    elif kind=='detector':
        if what=='item': cube(3,3,9)
        elif what=='fluid': drop(4,2)
        elif what=='energy': bolt(4,2)
        elif what=='activity': T((90,232,120),(4,2),(5,2),(12,7),(12,8),(5,13),(4,13))
        elif what=='maintenance':
            d.line((3,12,10,5),fill=W_,width=3); E(W_,8,1,14,7); T((0,0,0,0),(11,4),(15,0),(15,4)); R((0,0,0,0),11,0,13,3); E(W_,1,10,5,14); R(PIT,3,12,3,12)
    elif kind=='voiding':
        R(S_,2,2,13,3); R(S_,6,0,9,1); T(S_,(3,5),(12,5),(11,15),(4,15)); [R(D_,x,6,x,14) for x in (5,10)]
        (cube(6,7,3) if what=='item' else [E(BLUE,6,9,9,12),R(BLUE,7,7,8,9)])
    elif kind=='ender':
        c=dict(item=ITEM,fluid=BLUE,redstone=RED_)[what]; E(lo(ENDER),0,0,15,15); E(ENDER,1,1,14,14); E(hi(ENDER),3,2,7,5); E(PIT,4,4,11,11)
        (cube(5,5,5) if what=='item' else E(c,5,5,10,10))
    elif kind=='shutter': [(R(S_,0,y,15,y+2),R(D_,0,y+3,15,y+3)) for y in (0,4,8,12)]
    elif kind=='controller': R(D_,2,10,13,15); R(S_,3,11,12,14); R(PIT,7,12,8,13); d.line((8,12,12,3),fill=W_,width=2); E(RED_,10,0,14,4)
    elif kind=='storage': c=(196,132,62); R(c,1,2,14,14); R(hi(c),1,2,14,4); R(lo(c),1,7,14,7); R(W_,6,6,9,9); R(PIT,7,7,8,8)
    elif kind=='crafting': c=(196,132,62); R(c,0,0,15,15); [R(PIT,x,y,x+2,y+2) for x in (2,6,11) for y in (2,6,11)]
    elif kind=='water': drop(4,0); R(W_,2,12,13,12); E(W_,0,10,7,15); E(W_,8,10,15,15); E(PIT,2,12,5,13); E(PIT,10,12,13,13)
    elif kind=='monitor': R(S_,0,1,15,12); R(PIT,1,2,14,11); R(S_,5,13,10,14); [R((90,232,120),2,y,x,y) for y,x in ((4,10),(6,12),(8,7))]
    elif kind=='wireless':
        R(S_,7,6,8,15); R(S_,5,14,10,15); E(ITEM,6,4,9,7); [d.arc(q,a,b,fill=ITEM) for q in ((3,1,12,10),(0,-2,15,13)) for a,b in ((145,215),(325,35))]
    elif kind=='crystal':
        c=W_ if what else VIOLET; T(c,(7,1),(8,1),(12,6),(12,8),(8,14),(7,14),(3,8),(3,6)); T(hi(c) if not what else (255,255,255),(7,2),(7,8),(4,7))
        T(lo(c) if not what else S_,(8,8),(11,7),(8,13))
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
    computer_monitor='monitor',wireless_transmitter='wireless',
    **{f'{k}_detector':'detector '+k for k in ('item','fluid','energy','activity','maintenance')},
    **{f'{k}_voiding':'voiding '+k for k in ('item','fluid')},**{f'ender_{k}_link':'ender '+k for k in ('item','fluid','redstone')})
def cover(name,way=None,k=0,more=False):
    """A cover: its picture on a dark plate with a steel rim. What moves things has arrows, which slide the way it moves them; detectors have a red rim, filters and voiding the colour of what they are for, and advanced ones a gold plus."""
    i=none(); d=ImageDraw.Draw(i)
    if way: d.rectangle((7,7,24,24),fill=K_); d.rectangle((7,7,24,24),outline=(58,63,74)); lay(i,mark(name)); return points(i,MOVES[name],way,(2,1,0,0)[k] if way=='in' else (0,1,2,2)[k])
    m=COVERS.get(name,name); rim=(214,54,48) if 'detector' in m else BLUE if 'fluid' in m else ORANGE if 'item' in m else (214,54,48) if 'redstone' in m else (150,158,172)
    d.rounded_rectangle((3,3,28,28),3,fill=mix(rim,(0,0,0),.45)); d.rounded_rectangle((3,3,27,27),3,fill=rim); d.line((5,3,25,3),fill=mix(rim,(255,255,255),.45)); d.line((3,5,3,25),fill=mix(rim,(255,255,255),.3)); d.rounded_rectangle((5,5,26,26),2,fill=K_); d.line((6,5,25,5),fill=(16,17,21)); lay(i,mark(m))
    if more: d.rectangle((20,2,29,11),fill=K_); d.rectangle((24,3,25,10),fill=(255,214,70)); d.rectangle((21,6,28,7),fill=(255,214,70))
    return i
def item(i,c=(104,111,124)):
    """The same picture as an item: on a steel plate, a little wider than the cover's own."""
    o=none(); d=ImageDraw.Draw(o); d.rounded_rectangle((0,0,31,31),4,fill=mix(c,(0,0,0),.5)); d.rounded_rectangle((0,0,30,30),4,fill=mix(c,(255,255,255),.3)); d.rounded_rectangle((1,1,30,30),4,fill=c); o.alpha_composite(i); return o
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
def rotor(k):
    """The rotor of a large turbine, 96 x 96 over three by three blocks, in greys: the game colours it like its metal."""
    m=Image.new('RGBA',(384,384)); d=ImageDraw.Draw(m); q=lambda r,a:(192+r*math.cos(math.radians(a)),192+r*math.sin(math.radians(a)))
    for a in range(0,360,45):
        a+=k*45/6; d.polygon([q(36,a-20),q(160,a-13),q(164,a+3),q(160,a+13),q(36,a+16)],fill=(120,124,132)); d.polygon([q(36,a-20),q(160,a-13),q(164,a-1),q(36,a+2)],fill=(238,241,246))
    d.ellipse((144,144,240,240),fill=(150,154,162)); d.ellipse((150,150,230,230),fill=(236,239,244)); d.ellipse((174,174,210,210),fill=(96,100,108))
    m=m.resize((96,96),Image.BOX); m.putalpha(m.getchannel('A').point(lambda v:255*(v>127))); return m
def turbine(p):
    """The rotor and the ring around it, and the hatch that holds it."""
    T='multiblock/large_turbine/'; p.put(T+'rotor_idle',rotor(0)); p.put(T+'rotor_spinning',film([rotor(k) for k in range(6)]),moves(1))
    ring=Image.new('RGBA',(96,96)); p.put(T+'base_bg',ring); d=ImageDraw.Draw(ring)
    for a,b,c in ((2,93,(20,22,27)),(2,92,(150,158,172)),(4,92,(92,99,112)),(6,89,(26,28,34))): d.ellipse((a,a,b,b),fill=c)
    p.put(T+'base_ring',ring); i=plated(); i.alpha_composite(rotor(0).resize((20,20),Image.BOX),(6,6)); p.put(H+'rotor_holder',i)
def covers(p):
    """And their items."""
    C,I='cover/','gtceu:item/'
    for n in MOVES:
        for way,q in (('out',''),('in','_inverted')):
            p.put(C+n+q,film([cover(n,way,k) for k in range(4)]),moves(4))
            if n!='pump': p.put(C+n+q+'_emissive',clear)
    items=dict(ore_dictionary_filter='item_tag_filter',smart_item_filter='item_smart_filter',item_filter='item_filter',fluid_filter='fluid_filter',
        shutter='shutter_module_cover',crafting='crafting_table_cover')
    for n in COVERS:
        p.put(C+n,cover(n))
        if n.endswith(('detector','voiding')) and n!='maintenance_detector':
            i=cover(n,more=True); p.put(C+n+'_advanced',i); p.put(f'{I}advanced_{n}_cover',item(i))
        for q in ('_emissive','_advanced_emissive'):
            if p.has(C+n+q): p.put(C+n+q,clear)
        if n!='filter': p.put(I+items.get(n,n+'_cover'),item(cover(n)))
    p.put(I+'fluid_tag_filter',item(cover('filter fluid tag')))
H='overlay/machine/overlay_'
def place(p):
    for n in range(len(TIERS)): p.put(f'overlay/machine/slots_{n}',slots(n)); p.put(f'overlay/machine/tank_{n}',tank(n))
    base=lambda k:shade(hatch(k)[0],.8); arrows=lambda k:shade(hatch(k)[1],.8); amps=('1a','2a','4a','8a','16a','64a')
    for k in ('pipe','pipe 4x','pipe 9x'): p.put(H+k.replace(' ','_'),base(k))
    for a in amps: p.put(H+f'energy_{a}_tinted',clear)
    for side in ('in','out'):
        p.put(H+f'pipe_{side}_emissive',clear); a,b=arrows('item_'+side),arrows('fluid_'+side); dual=b.copy(); dual.paste(a.crop((8,0,24,32)),(8,0))
        for n,i in (('item',a),('fluid',b),('dual',dual)): p.put(H+f'{n}_hatch_{side}put',i)
        for a in amps:
            i=shade(over(*hatch(('energy' if side=='in' else 'energy_out')+(a!='1a')*' amps')),.8)
            if a!='1a': number(i,a[:-1],YELLOW if side=='in' else K_,edge=None,small=True)
            p.glow(H+f'energy_{a}_{side}',i,i)
    fix=base('maintenance'); p.put(H+'maintenance',fix); p.put(H+'maintenance_configurable',fix); p.put(H+'muffler',base('muffler'))
    lamp=none(); ImageDraw.Draw(lamp).rectangle((5,5,9,9),fill=LAMP); lamp=shade(lamp); p.glow(H+'maintenance_full_auto',over(fix,lamp),lamp)
    tape=fix.copy(); d=ImageDraw.Draw(tape); [d.line((4,9+y,27,18+y),fill=c) for y,c in enumerate(((250,232,180),*[(232,204,140)]*4,(168,138,82)))]
    p.put(H+'maintenance_taped',tape)
    p.glow(H+'maintenance_cleaning',lay(fix.copy(),mark('pump').crop((3,1,13,14)),(19,17)),clear)
    # parallel, laser, ME and data hatches
    for n,much in enumerate(('4','16','64','256','1K','4K'),1):
        f=('monilabs:block/' if n>4 else '')+f'machines/parallel_hatch_mk{n}/overlay_front'; p.glow(f,parallel(much,False)[0],clear)
        p.glow(f+'_active',*parallel(much,True))
    p.put(H+'laser_base',clear); p.put(H+'laser_tinted',clear)
    for side,way in (('source','out'),('target','in')):
        for a,much in (('','256'),('_256a','256'),('_1024a','1K'),('_4096a','4K')): p.glow(H+f'laser_{side}{a}',*laser(much,way))
    A='overlay/appeng/me_'; both=lambda c,way:(('across down',c,way),)
    for n,c in (('bus',ORANGE),('hatch',BLUE)):
        for way in ('in','out'): p.put(A+f'{way}put_{n}',boxed('crystal',both(c,way)))
        p.put(A+f'stocking_input_{n}',boxed('crystal white',both(c,'in'),(226,190,255),(128,56,190)))
    mixed=(('across',BLUE,'in'),('down',ORANGE,'in')); p.put(A+'buffer_hatch',boxed('pattern',mixed)); p.put(A+'buffer_hatch_proxy',boxed('proxy',mixed))
    for n,*how in (('data_hatch','stick'),('data_hatch_creative','stick',None,(255,120,220)),('data_hatch_optical','bits')): p.glow(H+n,boxed(*how),clear)
    for k,m in (('optical','bits'),('computation','chip')):
        for way in ('in','out'): p.glow(H+f'{k}_{way}',boxed(m,both(DATA,way)),clear)
    turbine(p); covers(p)
