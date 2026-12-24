"""What grows with the tier, so that a machine's or part's looks say how far up it is. The casing's colour comes from pack.py; here it gets its bolts, frame and lines (armour), its metal (surface), the cooling on top (roof) and the frame of its window (front).
The user picked all of these from pictures of every tier side by side, and wants more of this kind: a new step up should show, not only a new colour."""
from PIL import Image,ImageDraw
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
