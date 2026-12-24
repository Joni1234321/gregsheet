"""What grows with the tier, so that a machine's or part's looks say how far up it is. The casing's colour comes from pack.py; here it gets its bolts, frame and lines (armour), its metal (surface), the cooling on top (roof) and the frame of its window (front).
The user picked all of these from pictures of every tier side by side, and wants more of this kind: a new step up should show, not only a new colour."""
from PIL import Image,ImageDraw,ImageFilter
import math,random,colorsys
from insides import mix,lit,WHITE,BLACK,STEEL,COPPER,TAU
ALL='LRTB'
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
TIERS='ULV LV MV HV EV IV LuV ZPM UV UHV UEV UIV UXV OpV MAX'.split()
def shine(c): h,s,v=colorsys.rgb_to_hsv(*(v/255 for v in c)); return tuple(round(v*255) for v in colorsys.hsv_to_rgb(h,min(s,.68),1))
def armour(i,c,t,q):
    """The higher its tier, the heavier a machine's casing: bolts, more bolts from HV, a raised frame from EV, plates on the corners from LuV, and from ZPM lines that glow in the colour of the tier's label, more of them with every tier.
    Gives the casing and the lines alone, for the layer that shines. What lies further out than 4 pixels also shows around the picture on the front; the window on the sides leaves the seams at 8, 15 and 23 free."""
    n=TIERS.index(t); g=Image.new('RGBA',(32,32)); d,e=ImageDraw.Draw(i),ImageDraw.Draw(g); W,K=(255,255,255),(0,0,0); L,D=mix(c,W,.32),mix(c,K,.42)
    if n>=4:
        for y in range(2,30):
            for x in range(2,30):
                if not (5<=x<=26 and 5<=y<=26): i.putpixel((x,y),mix(i.getpixel((x,y))[:3],W,.13)+(255,))
        d.line((5,5,26,5),fill=D); d.line((5,5,5,26),fill=D); d.line((6,6,25,6),fill=mix(c,K,.2)); d.line((6,6,6,25),fill=mix(c,K,.2)); d.line((6,26,26,26),fill=L); d.line((26,6,26,26),fill=L)
    if n>=6:
        for x,y,u,v in ((2,2,1,1),(29,2,-1,1),(2,29,1,-1),(29,29,-1,-1)):
            for m in range(8): d.line((x,y+v*m,x+u*(8-m),y+v*m),fill=mix(c,W,.24)); d.point((x+u*(8-m),y+v*m),fill=mix(c,K,.24))
    bolts(i,c)
    if n in (3,5,6): [bolt(i,x,y,c) for x,y in ((15,2),(15,28),(2,14),(28,14))]
    if n>=7:
        a,b=(8,23) if n>8 else (11,20); l=[(a,3,b,3),(a,28,b,28)]+[(x,a,x,b) for x in (3,28) if n>7]
        if n>9: a,b=(9,22) if n>10 else (12,19); l+=[(x,a,x,b) for x in (8,23)]
        if n>12: l+=[(4,15,7,15),(24,15,27,15)]
        for x,y,u,v in l: d.line((x+(x==u),y+(y==v),u+(x==u),v+(y==v)),fill=mix(c,K,.3))
        for x,y,u,v in l: d.line((x,y,u,v),fill=mix(shine(q),K,.12)); e.line((x,y,u,v),fill=shine(q))
    return i,g
def surface(i,c,t,q):
    """The metal of a single machine, better with every tier: rust, plates, rivets, polished steel, armour, studs, porcelain, carbon fibre, hexagons, scales, circuits, cut crystal, cracks with lava, a night sky and a force field. Up to HV it is the whole side, from EV what the raised frame leaves.
    Paints it on the wall i and gives what glows in it, for the layer that shines."""
    n=TIERS.index(t); g=Image.new('RGBA',(32,32)); r=random.Random(7+n); s=shine(q); px,gx=i.load(),g.load(); a=2 if n<4 else 6
    room=[(x,y) for y in range(a,32-a) for x in range(a,32-a) if n<6 or min(x,31-x)+min(y,31-y)>12]; free=set(room)
    def tone(x,y,f):
        if (x,y) in free: px[x,y]=lit(px[x,y][:3],f)+(255,)
    def tint(x,y,k,f): px[x,y]=mix(px[x,y][:3],k,f)+(255,)
    def glow(x,y,f=0):
        if (x,y) in free: px[x,y]=gx[x,y]=lit(s,f)+(255,)
    if n==0:
        for X,Y,R in ((4,24,4.2),(27,5,3.4),(7,9,2.4),(24,27,3.6),(13,4,2.4),(17,27,2.2)):
            for x,y in room:
                d=math.hypot(x-X,(y-Y)*.8)/R+r.uniform(-.25,.25)
                if d<1: tint(x,y,*(((150,78,38),.75) if d<.6 else ((122,76,52),.5)))
        for x,y in ((6,14),(26,20),(11,8),(21,24)): [tint(x,y+k,(168,92,44),f) for k,f in enumerate((.8,.55,.35))]
    elif n==2:
        for y in range(4,29,4): [(tone(x,y,.38),tone(x+1,y+1,-.25)) for x in (6,11,20,25)]
        for y in (9,21): [(tone(x,y,-.2),tone(x,y+1,.14)) for x in range(10,23)]
    elif n==3: [tone(x,y,{4:.18,5:.34,6:.34,7:.34,8:.18,11:.22}.get((x+y)%22,0)) for x,y in room]
    elif n==4: [tone(x,y,.4 if y%5==3 and x in (8,23) else (.34,.12,.02,-.10,-.42)[(y-6)%5]) for x,y in room]
    elif n==5:
        for x,y in room: u,v=(x-6)%5,(y-6)%5; tone(x,y,-.45 if 4 in (u,v) else .42 if u+v<2 else .24 if 0 in (u,v) else -.2 if 3 in (u,v) else .06)
    elif n==6: [tone(x,y,-.26 if (x+y)%10==1 or (x-y)%10==0 else .6 if (x+y)%10==2 or (x-y)%10==9 else .12-.02*((x-y)%10)) for x,y in room]
    elif n==7: [tone(x,y,(.15 if y%2 else .30) if (x//2+y//2)%4<2 else -.34 if x%2 else -.10) for x,y in room]
    elif n==8:
        for x,y in room: d,u,v=min((max(abs(u),abs(u)*.5+abs(v)*.866),u,v) for l in range(-1,5) for k in range(-1,5) for u,v in ((x-6.2-k*6.4-l%2*3.2,y-6.4-l*5.5),)); tone(x,y,-.5 if d>2.75 else .08-.09*(u+v))
    elif n==9:
        for x,y in room:
            f=-.5
            for l in range(-2,5):   # each row lies over the one above it
                u,v=(x-5.5+l%2*4)%8-3.5,y-6-l*5; e=7.4-.225*u*u-v
                if v>=0<=e: f=-.52 if e<1 else .5 if e<2 else .22-.07*(u+2)-.05*(5-v)
            tone(x,y,f)
    elif n==10:
        for x,y in room: tone(x,y,-.42)
        m=Image.new('L',(32,32)); d=ImageDraw.Draw(m)
        for l in ((6,9,11,9,14,12,14,19),(6,14,9,14,9,20,12,23,20,23),(25,8,19,8,17,10,17,16),(25,13,21,13,21,19,25,19),(12,6,12,7),(22,25,22,23,24,21)): d.line(l,fill=1)
        [glow(x,y,-.38) for x,y in room if m.getpixel((x,y))]; [glow(x+u,y+v) for x,y in ((14,20),(20,23),(17,17),(21,16),(6,14),(25,8)) for u in (0,1) for v in (0,1)]
    elif n==11:
        for x,y in room: l=(y-6)//5; v=((y-6)%5+.5)*.8; u=x-6+l%2*4; w=u%8-3.5; up=abs(w)<v; tone(x,y,.85 if up and abs(w)>v-.42 else (.44,-.24,.1,-.36,.27,-.1,.56,-.18,.02,.34,-.3,.16)[(u//8*2+(0 if up else 1 if w>.5 else -1)+l*5)%12])
    elif n==12:
        p=[(x+r.uniform(-2.6,2.6),y+r.uniform(-2.6,2.6)) for x in (4,12,20,28) for y in (4,12,20,28)]
        for x,y in room:
            d=sorted(math.hypot(x-u,y-v) for u,v in p); e=d[1]-d[0]; tone(x,y,-.35+r.uniform(-.1,.06))
            if e<.75: glow(x,y)
            elif e<1.7: tint(x,y,s,.42)
    elif n==13:
        for x,y in room: tint(x,y,mix((20,8,38),(150,40,150),max(0,.5-abs((x-15.5)*.8+y-15.5+2.5*math.sin(x*.5))/11)),.86)
        for x,y in r.sample(room,26): px[x,y]=lit((150,130,190),r.uniform(-.2,.5))+(255,)
        for x,y in ((9,10),(22,21),(20,8),(8,22),(14,17)): [glow(x+u,y+v,.9 if u==v==0 else .35) for u,v in ((0,0),(1,0),(-1,0),(0,1),(0,-1))]
    elif n==14:
        for x,y in room: d=math.hypot(x-15.5,y-15.5); v=(d-1.2)%4; tone(x,y,-.45); glow(x,y,-.02*d) if v<1 else tint(x,y,s,.35) if v<2 else None
    return g
def roof(i,g,c,t,q,k=0.0):
    """The top of a single machine is its cooling, which grows with the power: a lid, slits, one fan, a large one, four, cooling fins with copper pipes, then from ZPM a glowing core in its holder, larger and with more around it every tier, a black hole and a star. 64 x 64, with what glows; k from 0 to 1 is a round of what moves while the machine runs."""
    n=TIERS.index(t); i,g=i.resize((64,64),0),g.resize((64,64),0); d=ImageDraw.Draw(i); p,o=i.load(),g.load(); s=shine(q); L,D,pit=lit(c,.38),lit(c,-.5),(15,17,21)
    def dent(a,b,u,v,f=pit): d.rectangle((a,b,u+1,v+1),fill=L); d.rectangle((a,b,u,v),fill=D); d.rectangle((a+1,b+1,u,v),fill=f)
    def fan(cx,cy,r,c,blades,turn=0):
        for y in range(64):
            for x in range(64):
                u,v=x+.5-cx,y+.5-cy; m=math.hypot(u,v); a=(math.atan2(v,u)/TAU*blades+turn-k+m*.035)%1
                if m<r+1.6: p[x,y]=(lit(c,-.5 if u+v<0 else .4) if m>r else lit(c,.35-.3*(u+v)/(r*.24+1)) if m<r*.24 else lit(mix(c,(150,154,164),.45),.36-.75*a-.1*(u+v)/r) if a<.62 and m<r-1 else (9,10,13) if a<.72 else (17,19,24))+(255,)
    if n==0: d.ellipse((20,20,43,43),fill=lit(c,-.12)); d.arc((20,20,43,43),135,315,fill=D); d.arc((20,20,43,43),315,135,fill=L); [d.rectangle((x,y,x+2,y+2),fill=lit(c,.25)) for x,y in ((31,23),(31,38),(23,31),(38,31))]; d.rectangle((29,29,35,35),fill=pit)
    elif n==1: [dent(20,y,43,y+3) for y in (22,30,38)]
    elif n==2: [dent(x,y,x+15,y+3) for x in (14,34) for y in (14,22,30,38,46)]
    elif n==3: fan(32,32,14,c,5)
    elif n==4: fan(32,32,19,c,7)
    elif n==5: [fan(x,y,9,c,5,m*.3) for m,(x,y) in enumerate(((21.5,21.5),(42.5,21.5),(21.5,42.5),(42.5,42.5)))]
    elif n==6:
        dent(13,13,50,50,(28,31,38))
        for x in range(15,50,4): d.line((x,14,x,49),fill=(188,196,208)); d.line((x+1,14,x+1,49),fill=(128,136,150))
        for y in (20,42): d.rectangle((13,y,50,y+3),fill=COPPER); d.line((13,y,50,y),fill=lit(COPPER,.45)); d.line((13,y+3,50,y+3),fill=lit(COPPER,-.4))
        fan(32,32,10.5,(200,206,216),6)
    for y in range(64) if n>6 else ():
        for x in range(64):
            u,v=x+.5-32,y+.5-32; m=math.hypot(u,v); a=math.atan2(v,u)/TAU; w=-(u+v)/(m*1.42)*.42; r=n-1; R=21; shines=True; floor=lit((24,27,33),-.2*(u+v)/R)   # r is where the core ends, R where its hole does
            if m>=R+2: continue
            if m>=R: f,shines=lit(c,w-.05),False
            elif n==13: f=(4,2,8) if m<8 else mix((255,226,236),s,.1) if m<9.6 else mix((14,8,24),s,(1-(m-8)/12)**1.4*(.75+.35*math.sin(2*TAU*a+m*.55-TAU*k)) if m<20 else 0); f=mix(f,(255,214,226),max(0,1-abs(u)/20)) if abs(v)<1 else f
            elif m<r: f=lit(mix(WHITE,s,min(1,(m/r)**1.5*1.15)) if m<r-1 else lit(s,-.3),-.12+.12*math.cos(TAU*k))
            elif n<14 and m<r+3: f,shines=lit((92,98,110),w-.1),False
            elif n>9 and R-2.4<=m<R-.9 and (n>11 or (a*8+k)%1<.55): f=lit(s,-.1)
            elif n==14 and m<R-3 and abs((a*12+k)%1-.5)<.4*(1-(m-r)/(R-3-r)): f=mix(s,WHITE,.35*(1-(m-r)/8))
            elif 7<n<13 and .6<=m-(R+r)/2<3: f,shines=lit(COPPER if n<10 else (176,184,198),w),False
            elif n<13 and m>=r+3 and abs((a*(e:=(4,4,6,6,8,8)[n-7])+.5)%1-.5)*TAU*m/e<(2.6 if n<11 else 2): f,shines=lit((118,124,136),w),False
            else: f,shines=floor,False
            p[x,y]=(floor if shines and n!=13 and m>r else f)+(255,); o[x,y]=f+(255,) if shines else (0,0,0,0)   # what turns is only in the layer that shines
    return i,g
def front(i,g,t,q):
    """The wall around the window in a machine's front: clips hold it, then a steel frame, brackets and bolts, and from ZPM a tube of light runs around it. 64 x 64, with what glows. The window itself (insides.framed) is a picture of its own, on top of this."""
    n=TIERS.index(t); i,g=i.resize((64,64),0),g.resize((64,64),0); d,e=ImageDraw.Draw(i),ImageDraw.Draw(g); s=shine(q); st=STEEL if n<6 else (92,98,110) if n<9 else (58,62,72); l,o,r,b=7,8,56,55
    def box(x,y,u,v): x,u=sorted((x,u)); y,v=sorted((y,v)); d.rectangle((x,y,u,v),fill=st); d.line((x,y,u,y),fill=lit(st,.5)); d.line((x,y,x,v),fill=lit(st,.3)); d.line((x,v,u,v),fill=lit(st,-.45)); d.line((u,y,u,v),fill=lit(st,-.35))
    if n in (1,2): [box(x,y,x+7-2//n,y+4) for x in (14,43) for y in (o-2,b-2)]
    if n==2: [box(x,28,x+4,35) for x in (l-2,r-2)]
    if n<3: return i,g
    for k in range(3): d.rounded_rectangle((l+k,o+k,r-k,b-k),4-k,outline=lit(st,(.42,.05,-.35)[k]))
    if n>3:
        w=9 if n<6 else 12
        for x,u in ((l-1,1),(r+1,-1)):
            for y,v in ((o-1,1),(b+1,-1)): box(x,y,x+u*w,y+v*4); box(x,y,x+u*4,y+v*w); d.rectangle((*map(min,(x+u,y+v),(x+u*3,y+v*3)),*map(max,(x+u,y+v),(x+u*3,y+v*3))),fill=st)
    if n>4: [d.rectangle((x,y,x+1,y+1),fill=lit(st,.7)) for x,y in ((l,o),(r-1,o),(l,b-1),(r-1,b-1))+(((31,o),(31,b-1),(l,31),(r-1,31)) if n<8 else ())]
    for z in (d,e) if n>6 else ():
        if n<9: h=5 if n==7 else 12; [z.line(a,fill=s) for a in ((32-h,o+1,31+h,o+1),(32-h,b-1,31+h,b-1),(l+1,32-h,l+1,31+h),(r-1,32-h,r-1,31+h))]
        else: z.rounded_rectangle((l+1,o+1,r-1,b-1),3,outline=s)
        if n>10: z.rounded_rectangle((l+2,o+2,r-2,b-2),2,outline=lit(s,-.25))
        if n>12: [z.rectangle((x,y,x+3,y+3),fill=mix(s,WHITE,.75)) for x in (l,r-3) for y in (o,b-3)]
        if n>13: [z.rectangle(a,fill=mix(s,WHITE,.75)) for a in ((29,o,34,o+2),(29,b-2,34,b),(l,29,l+2,34),(r-2,29,r,34))]
    return i,g
PARTS='electric_motor electric_piston electric_pump conveyor_module robot_arm emitter sensor field_generator'.split()
ITEM,FLUID=(255,150,50),(56,150,255)
def part(k,c,t,q):
    """The parts machines are made of, in the casing's colour. With every tier they get larger and have more windings, rods, rollers and rings; from ZPM what was copper glows in the label's colour. What moves items has an orange one, the pump a blue window."""
    n=TIERS.index(t); i=Image.new('RGBA',(32,32)); d=ImageDraw.Draw(i); s=shine(q); hot=s if n>6 else (246,204,90) if n==6 else COPPER; W=WHITE; dark=(22,24,30); D=lambda c,f=-.2:lit(c,f)
    def tube(x,y,u,v,c,up=False,f=.55):
        for Y in range(y,v+1):
            for X in range(x,u+1): i.putpixel((X,Y),lit(c,f*(math.cos((((X-x+.5)/(u-x+1) if up else (Y-y+.5)/(v-y+1))-.28)*math.pi*1.25)-.42))+(255,))
    def box(x,y,u,v,c): d.rectangle((x,y,u,v),fill=c); d.line((x,y,u,y),fill=lit(c,.4)); d.line((x,y,x,v),fill=lit(c,.2)); d.line((x,v,u,v),fill=lit(c,-.4)); d.line((u,y,u,v),fill=lit(c,-.3))
    def disc(x,y,r,f):
        """f gives the colour by the distance from the middle, the angle from 0 to 1, and the way to the light."""
        for Y in range(32):
            for X in range(32):
                u,v=X+.5-x,Y+.5-y; m=math.hypot(u,v)
                if m<r and (e:=f(m,math.atan2(v,u)/TAU%1,-(u+v)/(m*1.42+.01))): i.putpixel((X,Y),e+(255,))
    orb=lambda x,y,r,s:disc(x,y,r,lambda m,a,w:mix(W,s,min(1,(m/r)**1.4*1.15))); knob=lambda x,y,r,c:disc(x,y,r,lambda m,a,w:lit(c,.45*w*m/r))
    if k=='electric_motor':
        h=(5,6,6,7,7,8,8,8,9,9,9,9,9,10)[n-1]; a,b=16-h,15+h; l=(9,8,7,6,6,5,5,4,4,4,3,3,3,3)[n-1]
        if n>1: [box(x,b-1,x+3,min(31,b+3),D(c)) for x in (l+1,18)]
        if n>4: [box(x,a-2,x+1,a+1,c) for x in range(l+3,21,3)]
        g=n>5; tube(24,14-g,30,17+g,STEEL)
        if n>3: box(27,11,29,20,STEEL); [d.line((27,y,29,y),fill=D(STEEL,-.5)) for y in (13,16,19)]
        tube(l,a,23,b,c); m=(1,2,3,3,4,4,4,4,5,5,5,6,6,6)[n-1]; w=2 if n<9 else 1; e=(18-l)/m
        for j in range(m):
            x=round(l+3+j*e+(e-w)/2)
            if n<7: tube(x,a+1,x+w-1+(n<4),b-1,hot,f=.6)
            else: d.rectangle((x-1,a+1,x+w,b-1),fill=D(c,-.5)); d.rectangle((x,a+2,x+w-1,b-2),fill=s); d.line((x,a+3,x,a+5),fill=mix(s,W,.6))
        [tube(x,a,x+1,b,D(c,-.15)) for x in (l,22)]
    elif k=='electric_piston':
        w=(7,8,8,9,9,10,10,10,11,11,11,11,11,12)[n-1]; l,r=16-w,15+w
        if n>6: d.rectangle((l+3,8,r-3,19),fill=D(s,-.35)); [d.line((l+3,y,r-3,y),fill=s) for y in range(9,20,3 if n<9 else 2)]
        for x,u in ((14,17),) if n<4 else ((10,12),(19,21)) if n<7 else ((8,10),(14,17),(21,23)): tube(x,7,u,20,STEEL,True,.65)
        if 1<n<4: [(d.line((13,y,18,y),fill=hot),d.line((13,y+1,18,y+1),fill=D(hot,-.4))) for y in (10,13,16)]
        box(l,3+(n<3),r,7,STEEL if n<6 else lit(c,.15)); box(l,19,r,29,c); box(l+2,18,r-2,20,D(c))
        if n>2: [bolt(i,x,y,c) for x in (l+1,r-3) for y in ((26,) if n<5 else (21,26))]
        if n>3: box(13,22,18,26,D(c,-.35)); d.rectangle((14,23,17,25),fill=hot)
        if n>8: d.line((l+4,28,r-4,28),fill=s); d.line((l+2,5,r-2,5),fill=s)
        if n>10: [d.line((x,21,x,27),fill=s) for x in (l+4,r-4)]
    elif k=='electric_pump':
        h=(5,6,6,7,7,8,8,8,9,9,9,9,9,10)[n-1]; r=(3,3.3,3.6,4,4.3,4.7,5,5.2,5.5,5.8,6,6.2,6.4,6.8)[n-1]
        tube(1,12,30,19,D(STEEL,-.05)); [tube(x,10-(n>2),x+1+(n>5),21+(n>2),STEEL) for x in ((1,) if n<4 else (1,5))+((29-(n>5),) if n<4 else (29-(n>5),25-(n>5)))]
        if n>4: box(12,14-h,19,17-h,D(c)); d.line((13,15-h,18,15-h),fill=hot)
        tube(9-(n>3),16-h,22+(n>3),15+h,c)
        if n>2: [bolt(i,x,y,c) for x in (9-(n>3),21+(n>3)) for y in (17-h,13+h)]
        disc(16,16,r+1.4,lambda m,a,w:lit(STEEL,-.4*w) if n<7 else s)
        disc(16,16,r,lambda m,a,w:lit(FLUID,.55) if (a*(2 if n<4 else 3 if n<7 else 4)+m*.07)%1<.3 and m>1 else lit(FLUID,-.35+.25*w*m/r)); orb(16,16,1.6,STEEL)
        if n>8: [d.line((x,18-h,x,13+h),fill=s) for x in (10,21) if h>r+1]
    elif k=='conveyor_module':
        m=2 if n<4 else 3 if n<9 else 4; l,r=(4,27) if n<3 else (3,28); y=19; e=4 if n<7 else 4.6
        for x in range(l,r+1): d.line((x,y-5,x,y+4),fill=dark)
        knob(l,y,5.4,dark); knob(r+1,y,5.4,dark); d.line((l,y-5,r,y-5),fill=(74,79,90)); d.line((l,y+4,r,y+4),fill=(48,52,60))
        for x in range(l,r,4 if n<7 else 3): d.point((x,y-5),fill=(130,136,148) if n<7 else s); n>6 and d.point((x+1,y-5),fill=s)
        for j in range(m): x=l+.5+j*(r-l)/(m-1); knob(x,y,e if m<4 else 3.6,c); disc(x,y,1.5,lambda m,a,w:hot if n>3 else D(c,-.5))
        box(l+1,y+1,r-1,y+(3 if n<6 else 4),D(c)); box(l+2,y+4,l+5,y+9,c); box(r-5,y+4,r-2,y+9,c)
        if n>2: [bolt(i,x,y+1,c) for x in ((15,) if n<5 else (9,21))]
        if n>8: d.line((l+3,y+2,r-3,y+2),fill=s)
        for x,w in {1:((12,7),),2:((6,6),(18,6)),3:((4,6),(13,6),(22,6))}[1 if n<4 else 2 if n<9 else 3]: box(x,y-5-w,x+w-1,y-6,ITEM); d.line((x+1,y-3-w,x+w-2,y-3-w),fill=D(ITEM,-.35))
    elif k=='robot_arm':
        w=3 if n<3 else 4 if n<7 else 5
        def limb(x,y,u,v): d.line((x,y,u,v),fill=D(c,-.35),width=w+1); d.line((x-.5,y-.5,u-.5,v-.5),fill=c,width=w-1); d.line((x-1,y-1,u-1,v-1),fill=lit(c,.35)); n>8 and d.line((x,y,u,v),fill=s)
        box(3 if n>3 else 5,27,18 if n>3 else 16,30,D(c)); box(7,23,14,27,c)
        if n>3: d.line((15,25,12,11),fill=D(hot,-.35),width=3); d.line((15,25,12,11),fill=hot)
        limb(10,24,7,9); limb(7,8,23,7); [knob(x,y,(2.4 if n<4 else 3 if n<7 else 3.5),STEEL if n<7 else (58,62,72)) for x,y in ((10.5,23.5),(7.5,8.5),(23.5,7.5))]
        [disc(x,y,1.2 if n<7 else 1.9,lambda m,a,w:hot if n>3 else dark) for x,y in ((10.5,23.5),(7.5,8.5),(23.5,7.5))]
        box(22,10,25,12,STEEL); [box(x,12,x+1,17 if n<6 else 19,STEEL) for x in ((19,27) if n>2 else (20,26))]; d.line((20,12,27,12),fill=STEEL)
        j=4 if n<3 else 5 if n<7 else 6; box(24-j//2-j%2,15,23+j//2,14+j,ITEM)
        if n>4: [bolt(i,x,28,c) for x in (4,16)]
    elif k=='emitter':
        r=(3,3.5,4,4.4,4.8,5.2,5.6,6,6.3,6.6,6.9,7.2,7.5,8)[n-1]; ray=s if n>6 else (255,206,92)
        box(9-(n>3)-(n>8),27,22+(n>3)+(n>8),30,c); tube(13 if n>4 else 14,13,18 if n>4 else 17,27,STEEL,True)
        for y in range(25-3*((1,2,2,3,3,4)[min(n,6)-1])+1,26,3) if n<7 else range(16,27,2): d.line((11-(n>4),y,20+(n>4),y),fill=hot); n<7 and d.line((11-(n>4),y+1,20+(n>4),y+1),fill=D(hot,-.4))
        if n>2: [box(x,12,x+1,20 if n<6 else 24,c) for x in (10-(n>5),20+(n>5))]
        d.polygon(((15.5,9-r),(15.5+r*.8,9),(15.5,9+r),(15.5-r*.8,9)),fill=ray); d.polygon(((15.5,9-r),(15.5,9+r),(15.5-r*.8,9)),fill=mix(ray,W,.55)); d.line((15,9-r*.4,15,9+r*.4),fill=W)
        for j in range(0 if n<2 else 1 if n<5 else 2 if n<9 else 3): a=r+3+j*3; [d.arc((15.5-a,9-a,15.5+a,9+a),*z,fill=mix(ray,W,.2) if j%2==0 else D(ray,-.15)) for z in ((-32,32),(148,212))]
    elif k=='sensor':
        R=(7.5,8.2,9,9.8,10.5,11,11.4,11.8,12.2,12.6,13,13,13,13.4)[n-1]; box(14,22,17,28,STEEL); box(10-2*(n>3),27,21+2*(n>3),30,D(c,-.15)); e=8 if n<9 else 12
        def dish(m,a,w):
            if m>R-1.6: return lit(c,.42 if w>0 else -.05)
            if n>6 and (abs(m-R*.55)<.6 or n>8 and abs(m-R+2.3)<.6 or n>11 and abs(m-R*.33)<.5): return s
            return lit(c,.2 if n>2 and abs(m-R*.55)<.55 else .02 if n>5 and m>4 and (a*e)%1*TAU*m/e<1 else -.42-.42*w*m/R+.1*m/R)
        disc(16,14,R,dish); n>3 and [d.line((x,y,16,14),fill=STEEL) for x,y in ((9,9),(22,9),(16,22))]
        orb(16,14,(1.7,1.9,2.2,2.4,2.6,2.9,3.2,3.5,3.8,4.1,4.4,4.7,5,5.6)[n-1],(255,92,80) if n<7 else s)
    else:
        R=13.6; r=1.9+.5*n; e=(2,2,4,4,4,6,6,6,8,8,8,10,10,12)[n-1]
        def ring(m,a,w):
            if n>6 and abs(m-R+1.5)<.55 and (n>9 or (a*8)%1<.55): return s
            if m>R-3: return lit(c,.5*w+.05)
            if n>4 and abs(m-(r+R-3)/2)<.7: return COPPER if n<7 else mix(s,dark,.25)
            return lit(STEEL,.42*w) if abs(((a+.125)*e+.5)%1-.5)*TAU*m/e<(1.8 if n<9 else 1.4) and m>r+.8 else dark
        disc(16,16,R,ring); orb(16,16,r,mix((90,190,220),dark,.3*(n<4)) if n<7 else s)
        if 2<n<7: [bolt(i,x,y,c) for x,y in ((15,2),(15,27),(3,14),(27,14))]
    return edged(i)
# circuits: the picture, the tiers of the processor, assembly, computer and mainframe, and the colour of the chips
CIRCUITS={'gtceu:item/nand_chip':('ULV',(120,126,138)),'gtceu:item/microchip_processor':('LV',(170,206,70)),'gtceu:item/%s_electronic_circuit':('LV MV',(150,98,52)),'gtceu:item/%s_integrated_circuit':('LV MV HV',(82,88,98)),
    **{f'gtceu:item/{m}_processor':q for m,q in dict(micro=('MV HV EV IV',(38,150,96)),nano=('HV EV IV LuV',(48,120,220)),quantum=('EV IV LuV ZPM',(150,70,220)),crystal=('IV LuV ZPM UV',(80,226,232)),wetware=('LuV ZPM UV UHV',(236,120,150))).items()},
    **{f'kubejs:item/circuits/theme/{m}/circuit/{m}_processor':q for m,q in dict(optical=('ZPM UV UHV UEV',(255,196,60)),extradimensional=('UV UHV UEV MAX',(236,70,236))).items()}}
def circuit_board(c,t,q,much,chip):
    """A circuit: the board has the colour of its tier, since circuits of one tier can replace each other, and the chips that of their family: one for a processor, two for an assembly, four for a computer and nine for a mainframe."""
    n=TIERS.index(t); i=Image.new('RGBA',(32,32)); d=ImageDraw.Draw(i); line=lit(c,.32) if n<7 else shine(q)
    for a in range(5,27,3): d.rectangle((a,1,a+1,30),fill=(232,190,84)); much>2 and d.rectangle((1,a,30,a+1),fill=(232,190,84))
    d.rectangle((3,3,28,28),fill=lit(c,-.12)); d.line((3,3,28,3),fill=lit(c,.45)); d.line((3,3,3,28),fill=lit(c,.3)); d.line((3,28,28,28),fill=lit(c,-.5)); d.line((28,3,28,28),fill=lit(c,-.4))
    for l in {1:((6,6,6,25),(25,6,25,25),(6,15,25,15),(15,5,15,26)),2:((5,10,26,10),(5,21,26,21),(15,5,15,26)),4:((5,15,26,15),(5,16,26,16),(15,5,15,26),(16,5,16,26))}.get(much,()): d.line(l,fill=line)
    w,at={1:(12,((10,10),)),2:(11,((5,5),(16,16))),4:(10,[(x,y) for x in (5,17) for y in (5,17)]),9:(6,[(x,y) for x in (5,13,21) for y in (5,13,21)])}[much]; e=1 if w<8 else 2
    for x,y in at:
        u,v=x+w-1,y+w-1; d.rectangle((x,y,u,v),fill=(30,32,38)); d.line((x,y,u,y),fill=(72,76,86)); d.line((x,v,u,v),fill=(16,17,21)); d.rectangle((x+e,y+e,u-e,v-e),fill=chip); d.line((x+e,y+e,x+e,v-e),fill=lit(chip,.3)); d.line((x+e,v-e,u-e,v-e),fill=lit(chip,-.35)); d.line((x+e,y+e,u-e,y+e),fill=lit(chip,.55))
    return i
def slots(n):
    """The square of a bus shows as many slots as the bus has: 1 at ULV, 4, 9 and so on up to 100. 64 x 64."""
    i=socket_square(); d=ImageDraw.Draw(i); s=min(10,n+1); w=30//s; a=32-w*s//2
    for y in range(s):
        for x in range(s):
            X,Y=a+x*w+(w>7),a+y*w+(w>7); e=w-2-2*(w>7)
            if w<6: d.rectangle((X,Y,X+e,Y+e),fill=lit(ITEM,.15-.25*y/s)); d.point((X,Y),fill=lit(ITEM,.5)); continue
            d.rectangle((X,Y,X+e,Y+e),fill=ITEM); d.line((X,Y,X+e,Y),fill=lit(ITEM,.45)); d.line((X,Y,X,Y+e),fill=lit(ITEM,.25)); d.line((X,Y+e,X+e,Y+e),fill=lit(ITEM,-.45)); d.line((X+e,Y,X+e,Y+e),fill=lit(ITEM,-.3)); d.line((X+1,Y+1+e//3,X+e-1,Y+1+e//3),fill=lit(ITEM,-.3))
    return i
def tank(n):
    """The tank of a fluid hatch gets wider with every tier, which doubles what it holds; its scale has one line for every doubling."""
    n=min(9,n); i=Image.new('RGBA',(64,64)); x,u,y,v=28-n,35+n,17,46; socket_square(i,x-1,y-1,u+1,v+1); r=random.Random(n)
    for Y in range(y+4,v+1):
        for X in range(x,u+1): i.putpixel((X,Y),(lit(FLUID,.6) if Y==y+4 else lit(FLUID,.28-.55*(X-x)/(u-x)-.2*(Y-y-4)/(v-y-4)))+(255,))
    for _ in range(n+1): i.putpixel((r.randint(x+1,u-5),r.randint(y+7,v-2)),lit(FLUID,.65)+(255,))
    for k in range(n+1): Y=round(v-3-k*2.4); ImageDraw.Draw(i).line((u-(3 if k%3==0 else 1),Y,u,Y),fill=WHITE)
    return i
def socket_square(i=None,x=16,y=16,u=47,v=47):
    """The dark square in the middle of a hatch, with a light rim."""
    i=i or Image.new('RGBA',(64,64)); d=ImageDraw.Draw(i); d.rectangle((x-1,y-1,u+1,v+1),fill=(58,63,71)); d.rectangle((x,y,u,v),fill=(196,203,212)); d.line((x,y,u,y),fill=(232,237,243)); d.line((x,y,x,v),fill=(220,226,233)); d.line((x,v,u,v),fill=(140,147,158)); d.rectangle((x+1,y+1,u-1,v-1),fill=(22,24,30)); return i
def edged(i): o=Image.new('RGBA',i.size); o.paste((16,18,22,255),(0,0),i.getchannel('A').point(lambda v:255*(v>0)).filter(ImageFilter.MaxFilter(3))); o.alpha_composite(i); return o   # a dark edge, as items have
# batteries: the tier, the shape, how large, and the colour of what is inside
BATTERIES={**{f'{t.lower()}_{m}_battery':(t,'cell',k,c) for m,l,c in (('cadmium','LV MV HV',(236,140,60)),('lithium','LV MV HV',(230,232,240)),('sodium','LV MV HV',(60,90,220)),('vanadium','EV IV LuV',(170,62,74)),('naquadria','- ZPM UV',(80,190,110))) for k,t in enumerate(l.split()) if t!='-'},
    'energy_crystal':('HV','crystal',1,(230,60,50)),'lapotron_crystal':('EV','crystal',1,(60,90,230)),'lapotronic_energy_orb':('IV','orb',1,(70,110,240)),'lapotronic_energy_orb_cluster':('LuV','cluster',1,(90,130,250)),'energy_module':('ZPM','orb',1,(70,200,200)),'energy_cluster':('UV','cluster',1,(60,190,90)),
    'zero_point_module':('ZPM','crystal',1,(120,220,236)),'max_battery':('UHV','cluster',1,(200,90,240))}
charge_colour=lambda k:mix((255,70,60),(255,206,60),k*2) if k<.5 else mix((255,206,60),(84,226,104),k*2-1)   # from empty to full
def battery(c,t,q,shape,size,inner,charge):
    """The case has the colour of the tier, the band on it that of what is inside, and the bar is the charge, of 7: from red over yellow to green, from ZPM in the colour the tier glows in. Without a colour inside it is only the hull."""
    n=TIERS.index(t); i=Image.new('RGBA',(32,32)); d=ImageDraw.Draw(i); k=charge/7; case=(88,92,102) if n==7 else c; glow=mix(shine(q),BLACK,.1) if n>6 else charge_colour(k)
    if shape=='cell':
        h,y=(7,9,11)[size],(9,7,5)[size]; round_=lambda x,f:lit(f,.5*math.cos(((x-16+h+.5)/(2*h)-.28)*math.pi*1.25)-.15)+(255,)
        for x in (14,) if size<2 else (9,19): d.rectangle((x,y-3,x+3,y),fill=(200,206,216)); d.line((x+3,y-3,x+3,y),fill=(120,126,138))
        for x in range(16-h,16+h): d.line((x,y,x,29),fill=round_(x,case)); d.line((x,y,x,y+3),fill=round_(x,inner or (128,134,146)))
        a,b,u,v=16-h+3+size//2,y+6,12+h-size//2,26
    else:
        if shape=='crystal': d.polygon(((15.5,2),(24,10),(24,21),(15.5,30),(7,21),(7,10)),fill=lit(inner,-.25)); d.polygon(((15.5,2),(15.5,30),(7,21),(7,10)),fill=inner); d.polygon(((15.5,2),(15.5,12),(7,10)),fill=lit(inner,.45)); d.polygon(((15.5,2),(24,10),(15.5,12)),fill=lit(inner,.15))
        r={'crystal':0,'orb':10,'cluster':12}[shape]
        for y in range(32) if r else ():
            for x in range(32):
                m=math.hypot(x-15.5,y-15.5)
                if m<r+3: i.putpixel((x,y),(lit(case,-.25*(x+y-31)/(m+1)) if m>r else lit(inner,.5-m/r*.7))+(255,))
        if shape=='cluster': [d.ellipse((x,y,x+7,y+7),fill=lit(inner,.35),outline=lit(inner,-.5)) for x in (6,18) for y in (6,18)]
        a,b,u,v=12,6,19,26
    d.rectangle((a-1,b-1,u+1,v+1),fill=(24,26,31)); s=(v-b+1)/7
    for z in range(7):
        y,e=round(v+1-(z+1)*s),round(v-z*s)-(s>2.2); d.rectangle((a,y,u,max(y,e)),fill=glow if z<charge else (36,39,46) if inner else (18,20,24)); z<charge and d.line((a,y,u-1,y),fill=lit(glow,.4))
    return edged(i)
# chips: how good, what for (power, system, processor, memory, logic), and the colour, which their wafer has too
CHIPS=dict(ulpic=(1,'p',(104,150,96)),lpic=(2,'p',(120,190,226)),mpic=(3,'p',(255,146,50)),hpic=(4,'p',(255,214,60)),uhpic=(5,'p',(178,92,250)),simple_soc=(1,'s',(120,180,120)),soc=(2,'s',(70,200,190)),advanced_soc=(3,'s',(70,130,240)),highly_advanced_soc=(4,'s',(220,80,220)),
    cpu=(2,'c',(90,210,110)),nano_cpu=(3,'c',(60,140,240)),qbit_cpu=(4,'c',(160,80,230)),ram=(3,'m',(230,190,80)),nand_memory=(3,'m',(214,120,80)),nor_memory=(3,'m',(200,90,110)),ilc=(1,'l',(150,158,172)))
CHIPS2=dict(uxpic=(6,'p',(255,92,64)),quantum_soc=(6,'s',(120,110,255)),multidimensional_cpu=(6,'c',(240,70,200)),hyperdynamic_ram=(5,'m',(255,226,110)))   # Monifactory's own
def chip(much,what,c,on=True):
    """A chip: the sign says what it is for, and the better it is, the more legs it has."""
    i=Image.new('RGBA',(32,32)); d=ImageDraw.Draw(i); legs=much+1; w=4 if legs<6 else 3; k=lit(c,-.62)
    for z in range(legs): p=16-(legs*w-w+2)//2+z*w; d.rectangle((p,2,p+1,29),fill=(246,204,90)); what!='m' and d.rectangle((2,p,29,p+1),fill=(246,204,90))
    d.rectangle((5,5,26,26),fill=(40,43,51)); d.line((5,5,26,5),fill=(84,89,101)); d.line((5,5,5,26),fill=(64,68,78)); d.line((5,26,26,26),fill=(22,24,29)); d.line((26,5,26,26),fill=(27,29,35)); d.point((7,7),fill=WHITE)
    c=c if on else mix(c,(70,74,84),.7); d.rectangle((9,9,22,22),fill=c); d.line((9,9,22,9),fill=lit(c,.45)); d.line((9,9,9,22),fill=lit(c,.25)); d.line((9,22,22,22),fill=lit(c,-.35)); d.line((22,9,22,22),fill=lit(c,-.25))
    if what=='p': d.polygon(((17,10),(12,16),(15,16),(13,21),(19,14),(16,14),(18,10)),fill=k)
    elif what=='c': d.rectangle((12,12,19,19),outline=k); d.rectangle((14,14,17,17),fill=k)
    elif what=='l': d.polygon(((13,12),(18,15),(18,16),(13,19)),fill=k); d.line((11,15,19,15),fill=k); d.line((11,16,20,16),fill=k)
    else: [d.rectangle(z,fill=k) for z in (((11,11,15,15),(17,11,20,13),(17,15,20,20),(11,17,15,20)) if what=='s' else [(11,y,20,y+1) for y in (11,14,17,20)])]
    return edged(i)
def wafer(c,much=0,on=True):
    """A wafer in the colour of its chips, cut into smaller squares the better they are; a bare one has none yet."""
    i=Image.new('RGBA',(32,32)); s=(0,8,6,5,4,4,3)[much]; c=c if on else mix(c,(70,74,84),.7)
    for y in range(29):
        for x in range(32):
            m=math.hypot(x-15.5,y-15.5)
            if m<14.6: i.putpixel((x,y),(lit(c if not s else (120,126,140),.45 if x+y<31 else -.25) if m>13 else lit(c,-.55) if s and 0 in ((x-1)%s,(y-1)%s) else lit(c,.25-.02*(x+y-16)+(.3 if (x-y)%19<3 else 0)))+(255,))
    return edged(i)
GOLD=(246,204,90)
# transformers, battery buffers and chargers: their moving inside is the same for every tier, and this lies still on top of it. Its corner stays free for the amps
def wire(n,q): return COPPER if n<6 else GOLD if n==6 else shine(q)
def corner_free(i): p=i.load(); [p.__setitem__((x,y),(0,0,0,0)) for x in range(64) for y in range(64) if math.hypot(x-49,y-49)<9.8]; return i
def windings(t,q):
    """The two coils of a transformer: more turns and thicker with every tier, of gold at LuV and glowing from ZPM."""
    n=min(8,TIERS.index(t)); i=Image.new('RGBA',(64,64)); p=i.load(); c=wire(TIERS.index(t),q); a,b=23-n//3,40+n//3
    for x0,x1,turns in ((14,26,2+n),(37,49,min(12,3+n*1.3))):
        for y in range(a,b+1):
            w=((y-a)*turns/(b-a+1))%1
            for x in range(x0,x1+1): p[x,y]=lit(c if n<7 or w<.6 else mix(c,BLACK,.45),.45*math.cos(w*TAU*.8)-.12-.04*abs(x-(x0+x1)/2))+(255,)
    return corner_free(i)
def cases(c,t,q,places):
    """The batteries in a buffer or charger get a case in the colour of the tier; its caps are gold at LuV and glow from ZPM."""
    n=TIERS.index(t); i=Image.new('RGBA',(64,64)); p=i.load(); cap=(200,206,216) if n<6 else wire(n,q)
    for x,y,w,h in places:
        y+=3
        for u in range(x,x+w):
            f=.42-1.05*abs((u-x+.5)/w-.3)
            for v in range(y,y+h):
                if v<y+3 or v>y+h-3 or u in (x,x+w-1) or w>4 and u in (x+1,x+w-2): p[u,v]=lit((92,96,106) if n==7 else c,f-.3*(v==y+h-1))+(255,)
        m=x+(w-1)/2; [p.__setitem__((u,v),lit(cap,.3-.3*(v-y+2))+(255,)) for u in range(math.floor(m-(w>4)),math.ceil(m+(w>4))+1) for v in (y-2,y-1)]
    return corner_free(i)
def flanges(c,t,q):
    """The two ends of an energy converter's drum: wider and with more bolts the higher the tier, which are gold at LuV and glow from ZPM."""
    n=TIERS.index(t); i=Image.new('RGBA',(64,64)); p=i.load(); w=3+(n>4); m=2+n//2
    for left in (26-w,38):
        for x in range(left,left+w):
            for y in range(15,49): p[x,y]=lit((92,96,106) if n==7 else c,.34-.64*(x-left)/(w-1)-.012*(y-15))+(255,)
        for b in range(m): y=round(18+27*b/(m-1)); [p.__setitem__((left+1+u,y+v),lit((232,236,244) if n<6 else wire(n,q),.2-.4*v)+(255,)) for u in range(w-2) for v in (0,1)]
    return corner_free(i)
# crates and drums: how well made they are. Their metal is in greys, which the game gives the colour of the metal or the paint; what keeps its own colour is a second picture on top
METALS=dict(bronze=1,gold=1,steel=2,aluminium=3,stainless_steel=4,titanium=5,tungsten_steel=6)
METAL=(222,222,222); WOOD=(150,108,62)
def rbox(d,a,b,u,v,c,f=.35): d.rectangle((a,b,u,v),fill=c); d.line((a,b,u,b),fill=lit(c,f)); d.line((a,b,a,v),fill=lit(c,f*.6)); d.line((a,v,u,v),fill=lit(c,-f)); d.line((u,b,u,v),fill=lit(c,-f*.8))
def crate(n):
    """Planks, then a diagonal strap, ribs, a lock, a belt around it, and gold. 64 x 64."""
    i=Image.new('RGBA',(64,64),(WOOD if n==0 else lit(METAL,-.12))+(255,)); d=ImageDraw.Draw(i); o=Image.new('RGBA',(64,64)); e=ImageDraw.Draw(o); r=random.Random(3)
    if n==0:
        for k in range(5): y=2+k*12; q=lit(WOOD,r.uniform(-.12,.1)); rbox(d,2,y,61,y+11,q,.25); [d.line((x:=r.randint(4,40),y+r.randint(3,9),x+r.randint(6,16),y+5),fill=lit(q,-.18)) for _ in range(3)]
        for x in (0,54): rbox(d,x,0,x+9,63,lit(WOOD,-.18),.3); [d.rectangle((x+4,y,x+5,y+1),fill=(70,60,52)) for y in range(6,64,12)]
        return i,o
    c=lit(METAL,-.12); ribs=(0,0,3,5,4,5,6)[n]
    for k in range(ribs): x=round(14+k*36/(ribs-1)); d.line((x-1,8,x-1,55),fill=lit(c,.6)); d.line((x,8,x,55),fill=lit(c,-.06)); d.line((x+1,8,x+1,55),fill=lit(c,-.36))
    if n==1: [(d.line((8+k,54-k,9+k,54-k),fill=WHITE),d.line((8+k,55-k,11+k,55-k),fill=METAL),d.line((8+k,56-k,11+k,56-k),fill=lit(c,-.42))) for k in range(48)]
    for a in ((0,0,63,7),(0,56,63,63),(0,0,7,63),(56,0,63,63)): rbox(d,*a,METAL,.4)
    corner=(150,156,168) if n<6 else GOLD
    for x in (0,63):
        for y in (0,63):
            u,v=(1 if x==0 else -1),(1 if y==0 else -1); z=9+n
            for k in range(z): (e if n>3 else d).line((x,y+v*k,x+u*(z-k),y+v*k),fill=lit(corner,.12) if n>3 else WHITE)
            (e if n>3 else d).line((x+u*z,y,x,y+v*z),fill=lit(corner if n>3 else c,-.45)); X,Y=x+u*3-(x>0),y+v*3-(y>0); e.rectangle((X,Y,X+1,Y+1),fill=(240,243,248)); e.point((X+2,Y+2),fill=(70,74,84))
    if n>1: [(d.rectangle((x,3,x+1,4),fill=WHITE),d.rectangle((x,59,x+1,60),fill=WHITE)) for x in range(18,48,7 if n<4 else 5)]
    if n>3: rbox(d,2,28,61,35,METAL,.4)
    if n>2: rbox(e,25,24,38,39,STEEL if n<6 else GOLD,.4); e.ellipse((29,27,34,32),fill=(22,24,30)); e.rectangle((31,30,32,36),fill=(22,24,30))
    if n>5: rbox(e,5,24,14,39,GOLD,.4); rbox(e,49,24,58,39,GOLD,.4)
    return i,o
def taped():
    """Two strips of tape across a crate that keeps what is in it when it is broken."""
    i=Image.new('RGBA',(64,64)); d=ImageDraw.Draw(i)
    for u,v,x,y in ((6,10,57,53),(57,10,6,53)):
        m=math.hypot(x-u,y-v); a,b=(v-y)/m,(x-u)/m; q=lambda w,f=0:[(u+a*w+f,v+b*w+f),(x+a*w+f,y+b*w+f),(x-a*w+f,y-b*w+f),(u-a*w+f,v-b*w+f)]
        d.polygon(q(7),fill=(96,80,50)); d.polygon(q(6),fill=(232,204,140)); d.polygon(q(2.2),fill=(244,222,166))
    return i
def drum(n):
    """Side and lid, each as the metal and what lies on it: a hoop more with every metal, and a glass with a higher level the more fits in it; the last picture is the glass empty, for the world, where Gregsheet fills it with what is really inside (CompatGregtechDrums). 64 x 64."""
    c=WOOD if n==0 else lit(METAL,-.08); h=STEEL if n==0 else lit(METAL,.5); hoops=(2,2,3,4,5,6,7)[n]; i,o,l,m=(Image.new('RGBA',(64,64)) for _ in range(4)); p=i.load(); d=ImageDraw.Draw(o)
    for x in range(64):
        f=.42*math.cos((x/63-.32)*math.pi*1.15)-.12
        for y in range(64): p[x,y]=lit(c,f-(.22 if n==0 and x%9==0 else 0)-(.05 if y>50 else 0))+(255,)
        for k in range(hoops):
            y=round(3+k*54/(hoops-1))
            for z in range(5): p[x,min(63,y+z)]=lit(h,f*.9+(.3,.12,0,-.14,-.4)[z])+(255,)
    d.rounded_rectangle((25,18,38,44),3,fill=(30,33,39)); d.rounded_rectangle((26,19,37,43),2,fill=(16,18,22)); [d.line((35,y,36,y),fill=(150,156,168)) for y in range(24,41,4)]; glass=o.copy(); top=41-round(20*(n+1)/7); d.rectangle((28,top,35,41),fill=FLUID); d.line((28,top,35,top),fill=lit(FLUID,.6)); d.line((29,top+1,29,40),fill=lit(FLUID,.4)); [d.line((34,y,35,y),fill=WHITE) for y in range(24,41,4)]
    p=l.load()
    for y in range(64):
        for x in range(64): q=max(abs(x-31.5),abs(y-31.5)); p[x,y]=(lit(h,.3 if x+y<63 else -.15) if q>28 else lit(h,-.45) if q>26 else lit(c,.12-.2*(x+y)/126-(.1 if n==0 and x%9==0 else 0)))+(255,)
    e=ImageDraw.Draw(m); k=STEEL if n<5 else GOLD; e.ellipse((35,9,52,26),fill=(40,44,52)); e.ellipse((37,11,50,24),fill=k); e.arc((37,11,50,24),140,310,fill=lit(k,.5)); e.ellipse((40,14,47,21),fill=lit(k,-.45))
    return i,o,l,m,glass
def clock(t,q,k=None,leaf=False):
    """The clock of a World Accelerator: the light behind its hand gets longer with every tier. Without k its face, with a leaf or a block for what it speeds up; with k, out of 12, only what glows in a round of the hand, and never over the leaf or block."""
    n=min(8,TIERS.index(t)); i=Image.new('RGBA',(64,64)); p=i.load(); s=shine(q) if n>6 else (120,220,255); long=.09*n+.02; ring=STEEL if n<6 else GOLD if n==6 else (92,98,110)
    for y in range(64):
        for x in range(64):
            u,v=x-31.5,y-31.5; r=math.hypot(u,v); a=(math.atan2(u,-v)/TAU)%1; w=-(u+v)/(r*1.42+.01)
            if k is None:
                if r<26: p[x,y]=((24,26,31) if r>25 else lit(ring,.4*w) if r>22 else (200,206,216) if 18.5<r<=21 and min(a*12%1,1-a*12%1)*r<.9 else (20,22,28))+(255,)
            elif r<18:
                b=(k/12-a)%1
                if b<long and not (26<=x<=38 and 36<=y<=47): p[x,y]=mix((20,22,28),s,(1-b/long)*.9)+(255,)
    d=ImageDraw.Draw(i); a=TAU*(k or 0)/12
    if k is None:
        if leaf: d.polygon(((27,45),(27,40),(31,37),(37,37),(37,41),(33,45)),fill=(90,200,90)); d.line((27,46,34,39),fill=(40,110,50))
        else: d.rectangle((28,38,36,46),fill=(150,156,168)); d.line((28,38,36,38),fill=WHITE); d.line((28,38,28,46),fill=(206,212,222)); d.rectangle((31,41,33,43),fill=(60,64,74))
    d.line((31.5,31.5,31.5+17*math.sin(a),31.5-17*math.cos(a)),fill=(150,156,168) if k is None else WHITE,width=2); d.rectangle((30,30,33,33),fill=(110,116,128) if k is None else s); return i
def solar(c,t,q):
    """More cells, and better ones: silver lines, then gold at LuV, then light. Without a tier it is the first, simple one."""
    n=TIERS.index(t)+1 if t else 0; i=Image.new('RGBA',(32,32)); d=ImageDraw.Draw(i); m=(1,1,2,2,3,3,4,4,5,6)[n]; rbox(d,1,1,30,30,c); d.rectangle((3,3,28,28),fill=(20,22,28)); p=26/m
    b=((92,98,112),(70,92,130),(52,104,190),(44,92,200),(40,76,204),(48,58,190),(62,48,176),(36,44,120),(24,70,96),(20,90,62))[n]; edge=None if n<7 else GOLD if n==7 else shine(q)
    for y in range(m):
        for x in range(m):
            x0,y0,x1,y1=[round(3+z*p) for z in (x,y,x+1,y+1)]; x1-=2 if x<m-1 else 1; y1-=2 if y<m-1 else 1
            for Y in range(y0,y1+1):
                for X in range(x0,x1+1): i.putpixel((X,Y),lit(b,.34-.5*((X-x0)+(Y-y0))/(x1-x0+y1-y0+1)+(.22 if (X+Y+x*5+y*3)%17<2 else 0))+(255,))
            if 0<n<5: [d.line((z,y0,z,y1),fill=lit(b,.45)) for z in range(x0+3,x1,5)]
            if edge: d.line((x0,y0,x1,y0),fill=edge); d.line((x0,y0,x0,y1),fill=edge)
    if n>4: [bolt(i,x,y,c) for x in (1,29) for y in (1,29)]
    return i
def voltage_coil(c,t,q):
    """More turns of thinner wire around the rod, of gold at LuV and glowing from ZPM."""
    n=min(10,TIERS.index(t)); i=Image.new('RGBA',(32,32)); d=ImageDraw.Draw(i); w=wire(n,q); h=(5,6,6,7,8,8,9,9,10,10,11)[n]; m=(3,4,5,6,7,8,9,10,11,11,11)[n]; l=(7,6,6,5,5,4,4,3,3,3,3)[n]; s=(32-2*l)/m
    for y in range(14,18): d.line((1,y,30,y),fill=lit(STEEL,.4-.25*(y-14)))
    for k in range(m):
        x=l+k*s
        for y in range(16-h,16+h):
            for X in range(round(x),max(round(x)+1,round(x+s)-(s>2.4))): i.putpixel((min(31,X),y),lit(w if n<7 or k%2==0 else mix(w,BLACK,.62),.62*math.cos(((y-16+h+.5)/(2*h)-.28)*math.pi*1.25)-.2+(.12 if X==round(x) else -.08))+(255,))
    for x in (l-2,30-l): rbox(d,x,15-h,x+3,16+h,c if n!=7 else (88,92,102))
    return edged(i)
# the boards circuits are built on: every step up has more lines, and a layer more every second step
BOARDS=dict(resin=(150,112,60),phenolic=(150,98,52),plastic=(206,212,218),epoxy=(222,178,110),fiber_reinforced=(62,176,84),multilayer_fiber_reinforced=(120,104,56),wetware=(84,96,206))
def board(c,n,printed):
    i=Image.new('RGBA',(32,32)); d=ImageDraw.Draw(i); line=(238,190,80) if n<6 else (120,240,230); [d.rectangle((3+k,3+k*2,28,27+k),fill=lit(c,-.45 if k%2 else -.2)) for k in range(min(3,n//2),0,-1)]
    d.rectangle((3,3,28,26),fill=c); d.line((3,3,28,3),fill=lit(c,.5)); d.line((3,3,3,26),fill=lit(c,.3)); d.line((3,26,28,26),fill=lit(c,-.35)); d.line((28,3,28,26),fill=lit(c,-.3)); [d.rectangle((x,y,x+1,y+1),fill=lit(c,-.6)) for x in (5,25) for y in (5,23)]
    if printed:
        r=random.Random(n)
        for m in range(4+n): y=6+m*17//(3+n); a,b=r.choice((8,9,11)),r.choice((14,17,20)); e=min(24,max(6,y+r.choice((-3,3)))); u=min(23,b+abs(e-y)); d.line((a,y,b,y),fill=line); d.line((b,y,u,e),fill=line); d.point((a,y),fill=WHITE); d.point((u,e),fill=WHITE)
        d.rectangle((12,11,19,18),fill=lit(c,-.55)); d.rectangle((13,12,18,17),outline=line)
    return edged(i)
def regulator(c,t,q):
    """A valve on a pipe whose needle climbs with the tier; from ZPM on it glows in the tier's colour."""
    n=TIERS.index(t); hot=shine(q) if n>6 else (210,62,54); i=Image.new('RGBA',(32,32)); d=ImageDraw.Draw(i); r=min(8.6,5.4+.3*n); round_=lambda k,s:.55*(math.cos((((k+.5)/s)-.28)*math.pi*1.25)-.42); w=5+min(4,n//2); wide=n>4
    [d.line((x,2,x,12),fill=lit(STEEL,round_(x-15,2))) for x in (15,16)]
    for a,b,u,v,k in ((1,16,30,23,STEEL),(1,14,3+wide,25,lit(c,-.05)),(28-wide,14,30,25,lit(c,-.05)),(16-w,2,15+w,4+(n>5),hot)): [d.line((a,y,u,y),fill=lit(k,round_(y-b,v-b+1))) for y in range(b,v+1)]
    for y in range(32):
        for x in range(32):
            u,v=x+.5-16,y+.5-19.5; m=math.hypot(u,v); a=(math.atan2(v,u)+math.pi)/math.pi
            if m<r+1.5: i.putpixel((x,y),((92,200,110) if a<.5 else (250,184,54) if a<.78 else (240,74,62)) if r-2.4<m<r-1 and v<1.5 and a<=1 else lit(c,-.45*(u+v)/r) if m>r-.5 else (240,241,236) if n<7 else (26,29,36))
    a=math.pi*(1+min(.95,.08+n*.068)); d.line((16,19.5,16+(r-1.5)*math.cos(a),19.5+(r-1.5)*math.sin(a)),fill=(24,26,32) if n<7 else WHITE); d.rectangle((15,19,16,20),fill=hot); return edged(i)
