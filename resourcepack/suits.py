"""NanoMuscle and QuarkTech suits and jetpacks: as they are worn, and as items. Dark plates, and lines of light that run from a core in the chest (the user picked them over heavy steel plates and strands of muscle).
A worn picture is Minecraft's armor, twice as large (128 x 64). Its light is a picture of its own with 16 moments below each other, which Gregsheet adds on top, the brighter the more charge there is (CompatGregtechArmor)."""
from basics import *
from tiers import edged
RED,CYAN,GREEN=(255,58,48),(70,214,255),(150,255,50)
PLATE,RAISED,LIGHT=(46,50,60),(56,61,73),(66,71,84)
# by GregTech's own name of the picture: the colour of the lines, that of the core, and how much there is on it
SUITS=dict(nano_muscule_suite=(RED,RED,0),advanced_nano_muscle_suite=(CYAN,CYAN,1),quark_tech_suite=(GREEN,GREEN,2),advanced_quark_tech_suite=(GREEN,CYAN,3))
PACKS=dict(liquid_fuel_jetpack=((150,96,60),(255,150,50)),jetpack=((140,146,160),(255,206,60)),advanced_jetpack=((222,228,238),(110,220,255)),advanced_nano_muscle_suite_1=(LIGHT,CYAN),advanced_quark_tech_suite_1=(LIGHT,CYAN))
MOMENTS=16
class Sheet:
    """One worn picture and its light. Of a box of the body, `side` opens the face that is drawn on next."""
    def __init__(s,w=128,h=64): s.base=Image.new('RGBA',(w,h)); s.light={}; s.at=(0,0,w,h)
    def side(s,box,name):
        (u,v),(w,h,d)=box; x,y,W,H=dict(top=(d,0,w,d),bottom=(d+w,0,w,d),outer=(0,d,d,h),front=(d,d,w,h),inner=(d+w,d,d,h),back=(2*d+w,d,w,h))[name]; s.at=(u+x,v+y,W,H); return W,H
    def put(s,x,y,c):
        if 0<=x<s.at[2] and 0<=y<s.at[3]: s.base.putpixel((s.at[0]+x,s.at[1]+y),c+(255,))
    def plate(s,y0=0,y1=99,c=PLATE):
        """The whole face from here down to there, lit from the left, with an edge above and below."""
        W,H=s.at[2:]; y1=min(y1,H-1)
        for y in range(y0,y1+1):
            for x in range(W): s.put(x,y,lit(c,.12-.26*x/max(1,W-1)+(.2 if y==y0 else -.3 if y==y1 else 0)))
    def rect(s,a,b,c,d,q,f=.34):
        for y in range(b,d+1):
            for x in range(a,c+1): s.put(x,y,lit(q,f if y==b else -.42 if y==d else f*.5 if x==a else -.26 if x==c else .08-.2*(y-b)/max(1,d-b)))
    def seam(s,y): [s.put(x,y,lit(PLATE,-.5)) for x in range(s.at[2])]
    def glow(s,x,y,q,far=0,strong=1):
        """A point of light, this far from the core. Without power it is a dark line in its colour."""
        if 0<=x<s.at[2] and 0<=y<s.at[3]: s.put(x,y,lit(mix(BLACK,q,.5),.06)); s.light[s.at[0]+x,s.at[1]+y]=(q,far,strong,s.at)
    def shine(s):
        W,H=s.base.size; o=Image.new('RGBA',(W,H*MOMENTS),(0,0,0,255)); p=o.load()
        for k in range(MOMENTS):
            for (x,y),(q,far,strong,(X,Y,w,h)) in s.light.items():
                m=strong*(.62+.38*math.sin(TAU*(k/MOMENTS-far*.035)))
                for u in (-1,0,1):
                    for v in (-1,0,1):
                        # the plate beside a line is lit too, but not another side of the body
                        if X<=x+u<X+w and Y<=y+v<Y+h: c=lit(q,.35*m) if u==v==0 else q; f=.78*m if u==v==0 else .13*m if u*v==0 else .06*m; old=p[x+u,y+v+k*H]; p[x+u,y+v+k*H]=tuple(min(255,max(a,round(b*f)) if u==v==0 else round(a+b*f*(255-a)/255)) for a,b in zip(old,c))+(255,)
        return o
HEAD,BODY,ARM,LEG=((0,0),(16,16,16)),((32,32),(16,24,8)),((80,32),(8,24,8)),((0,32),(8,24,8))
AROUND=('outer','front','inner','back')
def mirrored(f): f(lambda x:x); f(lambda x:15-x)
def suit(name,legs):
    """What is worn over the body, or the leggings under it."""
    q,core,n=SUITS[name]; s=Sheet(); g=s.glow
    if legs:
        for f in AROUND:
            s.side(BODY,f); s.plate(15,23,RAISED); s.rect(0,15,s.at[2]-1,18,LIGHT)
            if f in ('front','back'): s.rect(5,14,10,19,PLATE); [g(x,y,core,16) for x in (7,8) for y in (16,17)]
            w,h=s.side(LEG,f); s.plate(); s.seam(8); s.seam(14); f in ('front','outer') and s.rect(0,9,w-1,13,LIGHT)
            if f=='front': [g(3,y,q,16+y) for y in range(0,18)]
            if f=='outer' and n: [g(3,y,q,18+y) for y in range(2,8)]
            if n>1: [g(x,15,q,31) for x in range(w)]
        return s
    # the helmet: the visor goes round to the ears, and a line over the head to the back
    for f in ('top','bottom')+AROUND: s.side(HEAD,f); s.plate(c=RAISED if f=='top' else PLATE)
    s.side(HEAD,'top'); [s.rect(a,0,b,15,LIGHT,.2) for a,b in ((5,10),)]; [g(x,y,q,30-y) for x in (7,8) for y in range(16)]
    s.side(HEAD,'front'); s.rect(1,4,14,10,(30,33,40),-.3); [g(x,y,q,8+abs(x-7.5)*.5,(1,.72,.5)[y-6]) for x in range(2,14) for y in (6,7,8)]; s.rect(5,12,10,15,LIGHT); [s.put(x,13,(30,33,40)) for x in (6,9)]; mirrored(lambda m:[g(m(2),y,q,10+y) for y in range(11,15)]); [g(x,y,q,14+x*0,.8) for x in (7,8) for y in range(0,3)]
    for f in ('outer','inner'):
        s.side(HEAD,f); X=(lambda x:x) if f=='outer' else (lambda x:15-x)   # 15 is where the face begins
        for x in range(12,16): [s.put(X(x),y,(30,33,40)) for y in (5,9)]; [g(X(x),y,q,12+(15-x)*.5,(1,.72,.5)[y-6]) for y in (6,7,8)]
        s.rect(4,4,11,11,LIGHT); s.rect(6,6,9,9,PLATE); [g(x,y,core if n==3 else q,16,.8) for x in (7,8) for y in (7,8)]; [g(X(x),7,q,20-x) for x in range(0,4)]; s.seam(13)
    s.side(HEAD,'back'); s.rect(4,0,11,12,RAISED); [g(x,y,q,24+y) for x in (7,8) for y in range(0,12)]; [g(x,7,q,24+abs(x-7.5)) for x in range(16) if not 3<x<12]
    # the chest: the core, from there up to the shoulders and down, and for QuarkTech also to the sides and the hips
    for f in ('top','bottom'): s.side(BODY,f); s.plate(c=RAISED)
    for f in ('outer','inner'):
        s.side(BODY,f); s.plate(); [s.seam(y) for y in (8,14,20)]
        if n>1: [g(x,7,q,8+(7-x if f=='outer' else x)) for x in range(8)]
    s.side(BODY,'front'); s.plate(); s.rect(2,1,13,13,RAISED); [s.rect(3,y,12,y+2,LIGHT,.2) for y in (15,18,21)]
    def lines(m):
        # the outer 3 pixels are under the arms
        [g(m(5-i),4-i,q,4+i*1.4) for i in range(3)]; [g(m(3),y,q,9-y) for y in (0,1)]
        if n>1: [g(m(3-i),7,q,4+i) for i in range(4)]; [g(m(5-i),11+i,q,5+i*1.4) for i in range(3)]; [g(m(3),y,q,y-4) for y in range(14,24)]
    mirrored(lines); n<2 and [g(x,y,q,y-7) for x in (7,8) for y in range(12,24)]
    [s.put(x,y,(28,31,38)) for x in range(16) for y in range(16) if math.hypot(x-7.5,y-7.5)<4.9]
    [g(x,y,WHITE if math.hypot(x-7.5,y-7.5)<1.3 else core,math.hypot(x-7.5,y-7.5),1) for x in range(4,12) for y in range(4,12) if math.hypot(x-7.5,y-7.5)<3.8 and not (n>1 and 2.1<math.hypot(x-7.5,y-7.5)<2.9)]
    s.side(BODY,'back'); s.plate(); s.rect(5,2,10,18,LIGHT); [g(x,y,core if n==3 else q,9+y*.6) for x in (7,8) for y in range(5,16)]; mirrored(lambda m:[g(m(3),y,q,10+y) for y in range(1,22)]); [s.rect(6,y,9,y+1,LIGHT,.2) for y in (20,22)]
    if name+'_1' in PACKS: tanks(s,*PACKS[name+'_1'])
    # arms: a shoulder, a line to the glove, and rings for QuarkTech
    for f in ('top','bottom')+AROUND:
        w,h=s.side(ARM,f); s.plate(c=RAISED if f=='top' else PLATE)
        if f=='bottom': continue
        if f=='top': [g(3,y,q,12) for y in range(1,7)]; continue
        s.rect(0,0,w-1,6,RAISED if f!='outer' else LIGHT); s.seam(7); s.rect(0,15,w-1,20,RAISED); s.rect(0,21,w-1,23,LIGHT)
        if f=='front': [g(3,y,q,12+y) for y in range(1,21)]
        if f=='outer': [g(x,3,core if n==3 else q,13) for x in range(2,6)]; n and [g(3,y,q,12+y) for y in range(9,20)]
        if f=='back': [g(4,y,q,12+y) for y in range(9,15)]
        if n>1: [g(x,y,q,12+y) for x in range(w) for y in (8,13)]
    # boots
    s.side(LEG,'bottom'); s.plate(c=(34,37,44))
    for f in AROUND:
        w,h=s.side(LEG,f); s.plate(14,23,PLATE); s.rect(0,14,w-1,16,LIGHT); s.rect(0,21,w-1,23,RAISED)
        if f=='front': [g(3,y,q,30+y) for y in range(15,21)]
        elif f=='back': [g(x,19,q,48) for x in (3,4)]
        if n>1: [g(x,20,q,50) for x in range(w)]
    return s
def tanks(s,c,q):
    """Flat on the back, for without Gregsheet: with it, real ones stand in front of these."""
    for x0 in (1,10):
        for x in range(5):
            f=.42*math.cos((x/4-.3)*math.pi*1.2)-.12
            for y in range(4,17): s.put(x0+x,y,lit(c,f+(.2 if y==4 else -.25 if y in (7,13) else 0)))
            if 0<x<4: [s.put(x0+x,y,lit((74,78,90),f)) for y in (2,3,17,18,19)]
        [s.glow(x0+x,8,q,20) for x in range(5)]
def jetpack(name):
    """The straps of a jetpack, and its tanks flat on the back."""
    c,q=PACKS[name]; s=Sheet(); strap=(92,64,44) if name!='advanced_jetpack' else (70,75,88)
    for f in ('top','front','back'): s.side(BODY,f); [s.put(x,y,lit(strap,(.12,0,-.2)[(x-2)%9])) for x in (2,3,4,11,12,13) for y in range(8 if f=='top' else 15)]
    s.side(BODY,'front'); [s.put(x,y,lit(strap,.12 if y==10 else -.2)) for x in range(16) for y in (10,11)]; s.rect(6,9,9,12,(150,156,168)); [s.glow(x,y,q) for x in (7,8) for y in (10,11)]
    for f in ('outer','inner'): s.side(BODY,f); [s.put(x,y,lit(strap,.12 if y==10 else -.2)) for x in range(8) for y in (10,11)]
    s.side(BODY,'back'); s.rect(6,3,9,14,(74,78,90)); [s.glow(x,y,q) for x in (7,8) for y in range(6,12)]; tanks(s,c,q)
    return s
def pack(name):
    """The parts of what stands on the back, for boxes of Gregsheet's own (CompatGregtechArmor.Pack): a tank, what is between the tanks, the cap and the nozzle, and the flame, which is only light. 64 x 32."""
    c,q=PACKS[name]; s=Sheet(64,32); steel=(82,87,100)
    for f in ('top','bottom')+AROUND:
        w,h=s.side(((0,0),(7,16,6)),f); s.plate(c=c)
        if f in AROUND:
            for x in range(w):
                for y in range(h): s.put(x,y,lit(c,.42*math.cos((x/(w-1)-.35)*math.pi*1.1)-.14+(.2 if y==0 else -.3 if y in (5,11,15) else 0)))
            [s.glow(x,3,q,2) for x in range(w)]; f=='back' and [s.glow(x,y,q,y) for x in (3,) for y in range(6,14)]
        w,h=s.side(((26,0),(4,10,4)),f); s.plate(c=steel); f=='back' and [s.glow(x,y,q,y) for x in (1,2) for y in range(2,8)]
        s.side(((42,0),(4,2,4)),f); s.plate(c=steel); s.side(((42,6),(4,4,4)),f); s.plate(c=lit(steel,-.25))
        w,h=s.side(((26,14),(4,12,4)),f)
        if f in AROUND:
            for x in range(w):
                for y in range(h): z=y/h; s.light[s.at[0]+x,s.at[1]+y]=(mix(WHITE,q if name=='liquid_fuel_jetpack' else (90,170,255),min(1,z*2.2)),y*2,max(0,1-z)**.7*(1 if 0<x<w-1 else .7),s.at)
    return s
class Shapes:
    """An item in units of which 32 make a picture. Drawn large and made smaller, to the 80 x 80 of an item at the user's GUI Scale 5: every shape is lit from above, and what glows has light around it."""
    BIG=10
    def __init__(s): s.i=Image.new('RGBA',(320,320)); s.glowing=Image.new('RGB',(320,320))
    def fill(s,draw,c,glow,f):
        m=Image.new('L',(320,320)); draw(ImageDraw.Draw(m)); a,b=m.getbbox()[1::2]; g=Image.new('RGBA',(1,320))
        for y in range(320): t=max(0,min(1,(y-a)/(b-a))); g.putpixel((0,y),lit(c,f*(1-2*t))+(255,))
        s.i.paste(g.resize((320,320)),(0,0),m); s.glowing.paste(c if glow else (0,0,0),(0,0),m)
    def poly(s,l,c,glow=False,f=.14): s.fill(lambda d:d.polygon([(x*s.BIG,y*s.BIG) for x,y in l],fill=255),c,glow,f)
    def box(s,x,y,u,v,c,round=.6,glow=False,f=.14): x,u=sorted((x,u)); s.fill(lambda d:d.rounded_rectangle((x*s.BIG,y*s.BIG,u*s.BIG-1,v*s.BIG-1),round*s.BIG,fill=255),c,glow,f)
    def disc(s,x,y,r,c,glow=False,f=.14): s.fill(lambda d:d.ellipse(((x-r)*s.BIG,(y-r)*s.BIG,(x+r)*s.BIG,(y+r)*s.BIG),fill=255),c,glow,f)
    def line(s,l,c,w=1.0,glow=True):
        for (x,y),(u,v) in zip(l,l[1:]): L=math.hypot(u-x,v-y); X,Y=(v-y)/L*w/2,(x-u)/L*w/2; s.poly([(x+X,y+Y),(u+X,v+Y),(u-X,v-Y),(x-X,y-Y)],c,glow,0)
        for x,y in l: s.disc(x,y,w/2,c,glow,0)
    def done(s):
        i=s.i.resize((80,80),Image.BOX); g=s.glowing.resize((80,80),Image.BOX).filter(ImageFilter.GaussianBlur(2.6)).point(lambda v:min(255,round(v*.9))); c=ImageChops.screen(i.convert('RGB'),g); c.putalpha(i.getchannel('A')); return edged(c)
def item(name):
    """A piece of a suit as an item: helmet, chestplate, leggings or boots, of the NanoMuscle or QuarkTech suit, and their advanced chestplates."""
    look,kind=name.replace('nanomuscle','nano').replace('quarktech','quark').rsplit('_',1); q,core,n=SUITS[dict(nano='nano_muscule_suite',advanced_nano='advanced_nano_muscle_suite',quark='quark_tech_suite',advanced_quark='advanced_quark_tech_suite')[look]]
    s=Shapes(); hi=lit(q,.3); p,r,l,dark=lit(PLATE,.10),lit(RAISED,.14),lit(LIGHT,.18),(22,24,30)
    def both(f): f(lambda x:x,.0); f(lambda x:32-x,-.12)
    if kind=='helmet':
        s.poly([(8,5),(13,2.6),(19,2.6),(24,5),(27,10),(27.4,21),(24,27),(20,29.4),(12,29.4),(8,27),(4.6,21),(5,10)],p,f=.24); s.poly([(9.5,5.6),(13.4,3.6),(18.6,3.6),(22.5,5.6),(24.6,11),(7.4,11)],r,f=.3)
        both(lambda m,f:[s.box(m(2.8),11.5,m(6.2),21,lit(l,f),1),s.box(m(4),14.6,m(5.2),18,core if n==3 else q,.4,True)])
        s.box(13.2,2.2,18.8,11.4,l,.8); s.line([(16,3.6),(16,10.6)],hi,1.5); s.box(6,11.6,26,21,dark,2.6); s.box(7.6,13.6,24.4,18.8,q,1.8,True,.25); s.box(9,14.2,23,15.4,lit(q,.6),.6,f=0)
        s.poly([(10,23),(22,23),(20.6,28.6),(11.4,28.6)],l,f=.22); [s.box(x,24.6,x+1.4,27.6,dark,.5) for x in (12.4,15.3,18.2)]
    elif kind=='chestplate':
        both(lambda m,f:[s.poly([(m(1.4),7.4),(m(4),4),(m(10.4),3),(m(13),9.4),(m(10.6),15.6),(m(3.4),16.6),(m(1),12)],lit(l,f),f=.3),s.box(m(3.8),9.6,m(7.8),11.2,core if n==3 else q,.4,True)])
        s.poly([(9,4),(23,4),(25,15.5),(23,29.4),(9,29.4),(7,15.5)],p,f=.24); s.poly([(10.6,3),(21.4,3),(18.8,7.6),(13.2,7.6)],dark); [s.box(9.4,y,22.6,y+2.5,r,.6,f=.26) for y in (20,23.2,26.4)]
        if n>1: both(lambda m,f:[s.line([(m(12),15.4),(m(8.4),15.4)],hi,.9),s.line([(m(12.8),18),(m(9.4),21.4),(m(10.2),28.6)],hi,.9)])
        else: s.line([(16,19),(16,28.6)],hi,1.5)
        both(lambda m,f:s.line([(m(12.6),11.8),(m(9.2),8.2),(m(9),5)],hi,.9)); s.disc(16,14.6,6.2,dark); s.disc(16,14.6,4.6,core,True,.2)
        if n>1: s.disc(16,14.6,3.4,dark); s.disc(16,14.6,2.4,core,True,0)
        s.disc(16,14.6,1.9,lit(core,.75),True,0)
        if n in (1,3): both(lambda m,f:[s.box(m(.8),17.6,m(5.4),27,lit((126,133,150),f),1.4,f=.3),s.box(m(.8),20,m(5.4),21.2,core,.2,True),s.box(m(2),26.6,m(4.2),28.2,(70,75,88),.3),s.poly([(m(2),28.2),(m(4.2),28.2),(m(3.1),31.2)],core,True)])
    elif kind=='leggings':
        both(lambda m,f:[s.poly([(m(7),8),(m(16),8),(m(15.4),14),(m(14),29.6),(m(6),29.6)],lit(p,f),f=.24),s.poly([(m(6.6),16),(m(14.6),16),(m(14.2),21.6),(m(6.6),21.6)],lit(l,f),f=.28),s.line([(m(10.6),10.6),(m(10.4),28.4)],hi),n>1 and s.line([(m(7),25.4),(m(13.8),25.4)],hi,.9)])
        s.box(6.6,2.8,25.4,9.6,l,1.2,f=.28); s.box(12.8,3.8,19.2,8.8,dark,.8); s.box(14,4.8,18,7.8,core,.6,True)
    else:
        both(lambda m,f:[s.poly([(m(5),5),(m(13),5),(m(13),20),(m(14),28),(m(1),28),(m(2),22.6),(m(5),19.4)],lit(p,f),f=.22),s.box(m(4.2),2.8,m(13.8),8,lit(l,f),.9,f=.28),s.box(m(.8),25.4,m(14.2),29.4,lit(r,f),1,f=.3),s.line([(m(9.4),9.4),(m(9.4),20),(m(4.6),23.4)],hi),n>1 and s.line([(m(2.2),27.2),(m(12.8),27.2)],hi,.9)])
    return s.done()
PIECES=[a+b for a in ('nanomuscle_','quarktech_') for b in ('helmet','chestplate','leggings','boots')]+['advanced_nanomuscle_chestplate','advanced_quarktech_chestplate']
def place(p):
    """As items, and as they are worn, where Gregsheet adds the light."""
    W='gregsheet:worn/'
    for n in PIECES: p.put('gtceu:item/'+n,item(n))
    for n,s in [(f'{n}_{k+1}',suit(n,k==1)) for n in SUITS for k in (0,1)]+[(n,jetpack(n)) for n in list(PACKS)[:3]]:
        p.put('gtceu:armor/'+n,s.base); p.put(W+n,s.shine())
    for n in PACKS: s=pack(n); p.put(f'{W}{n}_pack',s.base); p.put(f'{W}{n}_pack_light',s.shine())
