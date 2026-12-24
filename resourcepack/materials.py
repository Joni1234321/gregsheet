"""What is made of a material: ingots, plates, dusts, gems, rods and gears, 32 x 32, and the ores in the ground. The game tints them, so one drawing does for every material.
A shape is a dict (x,y) -> how light that pixel is, from -1 to 1, and is drawn once. A set (dull, shiny, radioactive...) is a look of it, and layers() makes the three pictures GregTech lays over each other: in the material's first colour, in its second ("_secondary"), and as drawn ("_overlay")."""
from PIL import Image,ImageDraw,ImageFilter
import math,random,colorsys,functools
from insides import mix,lit,WHITE,BLACK,TAU
ORDER=((-1,0),(1,0),(0,-1),(0,1))
#       how strong light and shadow are, how uneven the surface is
LOOK=dict(dull=(.75,0),metallic=(1,0),shiny=(1.3,0),bright=(1.55,0),radioactive=(.9,0),magnetic=(1,0),rough=(.9,.2),sand=(.8,.26),fine=(.9,.08),quartz=(1.25,.1),wood=(.8,.05),glass=(1.5,0))
def layers(s,look='metallic'):
    strong,uneven=LOOK.get(look,(1.15,0)); r=random.Random(3); a,b,c=(Image.new('RGBA',(32,32)) for _ in range(3)); A,B,C=a.load(),b.load(),c.load()
    for (x,y),f in s.items():
        if look=='wood': f+=.22*math.sin((x+y)*1.3+math.sin(x*.5)*1.5)-.05
        f=f*strong+r.uniform(-uneven,uneven); v=round(255*max(0,min(1,.74+(.26 if f>0 else .46)*f))); A[x,y]=(v,v,v,255)
        if f<-.1: B[x,y]=(150,150,150,round(255*min(.6,-f*.62)))
        if f>.34: C[x,y]=(255,255,255,round(255*min(.9,(f-.34)*1.05)))
    for x in range(32):
        for y in range(32):
            if (x,y) not in s and any((x+u,y+v) in s for u,v in ORDER): A[x,y]=(58,58,58,255); B[x,y]=(255,255,255,215) if look=='radioactive' else (40,40,40,150)   # the dark edge of an item; what is radioactive glows around it
    return a,b,c
def poly(s,p,f):
    m=Image.new('L',(32,32)); ImageDraw.Draw(m).polygon(p,fill=255); m=m.load(); s.update({(x,y):f(x,y) if callable(f) else f for y in range(32) for x in range(32) if m[x,y]})
def line(s,p,f):
    m=Image.new('L',(32,32)); ImageDraw.Draw(m).line(p,fill=255); m=m.load(); s.update({q:f for q in s if m[q]})
def bar(s,x,y,u,v,w,caps=True,f=lambda t,l:0):
    """A round bar from one point to another, w wide; f(across, along) adds to its light."""
    L=math.hypot(u-x,v-y); X,Y=(u-x)/L,(v-y)/L
    for b in range(32):
        for a in range(32):
            l=(a-x)*X+(b-y)*Y; t=(a-x)*-Y+(b-y)*X
            if -.4<=l<=L+.4 and abs(t)<=w/2: q=2*t/w; s[a,b]=max(-1,min(1,.62*math.cos((q+.42)*2.1)-.05+(-.35 if q>.6 else 0)+f(q,l)))+(.25 if caps and l>L-1.2 else 0)
def disc(s,x,y,r,f,hole=0,flat=1.0):
    """f(distance, angle from 0 to 1, way to the light) gives the light, or None for a gap."""
    for b in range(32):
        for a in range(32):
            u,v=a+.5-x,(b+.5-y)/flat; m=math.hypot(u,v)
            if hole<=m<r and (q:=f(m,math.atan2(v,u)/TAU%1,-(u+v)/(m*1.42+.01))) is not None: s[a,b]=q
def stone(s,x,y,R,sides,r,flat=1.0,cut=False,wrap=False,turn=0.0):
    """A lump with flat sides, each lit by the way it faces; cut like a gem, it has a bright table in the middle."""
    p=[(x+R*r.uniform(.78,1.1)*math.cos(TAU*k/sides+turn),y+flat*R*r.uniform(.78,1.1)*math.sin(TAU*k/sides+turn)) for k in range(sides)]
    for b in range(int(y-R*1.3)-1,int(y+R*1.3)+2):
        for a in range(int(x-R*1.3)-1,int(x+R*1.3)+2):
            for (i,j),(u,v) in zip(p,p[1:]+p[:1]):
                o,q,w=((i-a-.5)*(v-b-.5)-(u-a-.5)*(j-b-.5),(u-a-.5)*(y-b-.5)-(x-a-.5)*(v-b-.5),(x-a-.5)*(j-b-.5)-(i-a-.5)*(y-b-.5))
                if min(o,q,w)>=0 or max(o,q,w)<=0:
                    X,Y=(i+u)/2-x,(j+v)/2-y; l=-(X+Y)/(math.hypot(X,Y)*1.42+.01); d=math.hypot(a+.5-x,(b+.5-y)/flat)/R
                    f=(.75*l+.05 if d>.42 else .62) if cut else .45*l*d+.18+(.4 if d<.3 else 0)+r.uniform(-.12,.12)
                    if wrap or 0<=a<32 and 0<=b<32: s[a%32,b%32]=f
                    break
def ingot(s,dy=0,stamp=True):
    P=lambda *q:[(x,y+dy) for x,y in q]
    poly(s,P((2,18),(6,12),(13,16),(13,24)),lambda x,y:.02-.03*(y-dy-14)); poly(s,P((13,16),(26,9),(30,14),(13,24)),lambda x,y:-.38-.03*(y-dy-14)); poly(s,P((6,12),(19,5),(26,9),(13,16)),lambda x,y:.42+.02*(x-16))
    line(s,P((6,12),(19,5)),.95); line(s,P((6,12),(13,16),(26,9)),.8); line(s,P((13,17),(13,23)),.35)
    if stamp: poly(s,P((11,12),(18,8),(21,10),(14,13)),.1); line(s,P((11,12),(18,8)),-.25); line(s,P((14,14),(21,10)),.8)
def slab(s,y,h,bands=0):
    poly(s,[(2,y),(14,y+7),(14,y+7+h),(2,y+h)],-.08); poly(s,[(14,y+7),(29,y-1),(29,y-1+h),(14,y+7+h)],-.5); poly(s,[(2,y),(17,y-8),(29,y-1),(14,y+7)],lambda a,b:.34+(.32 if (a+2*b)%23<4 else .18 if (a+2*b)%23==6 else 0))
    line(s,[(2,y),(17,y-8)],.8); line(s,[(2,y),(14,y+7),(29,y-1)],.75); [line(s,[(2,y+4+k*4),(14,y+11+k*4),(29,y+3+k*4)],-.9) for k in range(bands)]
def gear(s,n,R,r,hole,spokes=0,sharp=0):
    def f(m,a,w):
        if m>r: return None if (a*n%1*(R-r)>R-m if sharp else abs((a*n)%1-.5)*2>.62-.12*(m-r)/(R-r)) else .30+.45*w
        if m>r-1.3: return .55*w+.1
        if spokes and hole+2.6<m<r-2.4 and abs((a*spokes)%1-.5)*TAU*m/spokes>1.5: return None
        return -.7*w-.1 if m<hole+1.4 else .3+.12*w
    disc(s,16,16,R,f,hole)
def heap(s,cx,low,w,h,seed,n,grain=.34):
    r=random.Random(seed)
    for y in range(low-h,low+3):
        for x in range(cx-w,cx+w+1):
            u=(x-cx)/w; top=low-h*(1-abs(u)**1.45)+r.uniform(-.6,.6)
            if top<=y<=low+2.4*math.sqrt(max(0,1-u*u)): s[x,y]=max(-1,min(1,.42-.85*(x-cx+w)/(2*w)+r.uniform(-grain,grain)+(.25 if y<top+2 else 0)-.25*(y>low)))
    for _ in range(n):
        x,y=r.randint(cx-w+2,cx+w-2),r.randint(low-h//2,low)
        if (x,y) in s and (x+1,y+1) in s: s.update({(x,y):.95,(x+1,y):.4,(x,y+1):-.7})
def spring(s,n,w,x0,y0,step):
    for k in range(n):
        x,y=x0+k*step,y0-k*step*.95
        for t in range(90):
            a=t/90*TAU; p=round(x+(math.cos(a)*w+math.sin(a)*2.8)*.71),round(y+(math.cos(a)*w-math.sin(a)*2.8)*.71)
            for i in (0,1): q=(p[0],p[1]+i); s[q]=(.75 if i==0 else -.05) if math.sin(a)>0 else max(-.75,min(s.get(q,-.75),-.55))
def rotor(s,R=14.6): disc(s,16,16,R,lambda m,a,w:None if m<3 or (q:=(a*5+m*.028)%1)>.66 else .75 if q<.10 else .42-q*1.25); disc(s,16,16,4.8,lambda m,a,w:.8*w+.1 if m>3.4 else -.75 if m<1.7 else .35)
thread=lambda q,l:.42 if int(l)%3==0 else -.42 if int(l)%3==2 else 0
def foil(s): poly(s,[(9,6),(23,3),(28,17),(17,23)],lambda x,y:.18+.42*math.sin((x*.34+y*.94)*.8)); bar(s,8,10,17,24,9,False); disc(s,17.5,24,4.6,lambda m,a,w:-.75 if m<1.3 else .5 if int(m*1.25)%2 else -.3)
def screw(s): bar(s,6,26,18,14,4.2,False,thread); bar(s,18,14,21,11,10); disc(s,22,10,4.6,lambda m,a,w:-.8 if abs((a-.125)%.5)*m<.55 or abs((a-.125)%.5-.5)*m<.4 else .55+.2*w)
def turbine_blade(s): poly(s,[(8,28),(4,24),(18,5),(26,2),(29,6),(24,15)],lambda x,y:max(-.7,min(.9,.55-.09*((x-6)*.68+(y-24)*.73+2)))); poly(s,[(3,24),(8,29),(6,31),(1,26)],-.2); line(s,[(5,23),(18,5),(26,2)],.95)
def chips(s,l,cut,seed): r=random.Random(seed); [stone(s,x,y,R,r.choice((5,6)),r,.85,cut,turn=r.uniform(0,1)) for x,y,R in l]
def brilliant(s,w,h,top):
    """A cut gem from its side: the crown above, and below it facets that run together in the point."""
    c=16; m=top+round(h*.32); T=[c-w*.55,c-w*.2,c+w*.2,c+w*.55]; G=[c-w,c-w*.45,c,c+w*.45,c+w]
    for k,f in enumerate((.35,.8,.55,.1)): poly(s,[(G[k],m),(T[min(3,k)],top),(T[min(3,k+1)],top),(G[k+1],m)],f)
    poly(s,[(T[0],top),(T[3],top),(c+w*.28,m-1),(c-w*.28,m-1)],.62)
    for k,f in enumerate((.42,-.05,-.3,-.62)): poly(s,[(G[k],m),(G[k+1],m),(c,top+h)],f)
    poly(s,[(c-w*.45,m),(c+w*.12,m),(c,top+h-4)],.7); line(s,[(c-w,m),(c+w,m)],-.35)
def cut(s,p,k=.55,flat=1.0):
    """A cut gem from above: facets around a table that is k as large."""
    c=(sum(x for x,_ in p)/len(p),sum(y for _,y in p)/len(p)); q=[(c[0]+(x-c[0])*k,c[1]+(y-c[1])*k) for x,y in p]
    for n in range(len(p)): a,b=p[n],p[(n+1)%len(p)]; X,Y=(a[0]+b[0])/2-c[0],(a[1]+b[1])/2-c[1]; poly(s,[a,b,q[(n+1)%len(p)],q[n]],max(-.8,min(.9,-(X+Y)/(math.hypot(X,Y)*1.42)*.8+(.12 if n%2 else -.08))))
    poly(s,q,lambda x,y:.75 if 0<(x-c[0])+(y-c[1])+4<4 else .34)
ring=lambda n,r,x=16,y=16,flat=1,turn=.5:[(x+r*math.cos(TAU*(k+turn)/n),y+r*flat*math.sin(TAU*(k+turn)/n)) for k in range(n)]
def prism(s,x,y,u,v,w):
    """A crystal: a six-sided rod with a point at its end."""
    L=math.hypot(u-x,v-y); X,Y=(u-x)/L,(v-y)/L; at=lambda l,t:(x+X*l-Y*t,y+Y*l+X*t); e=L-w*1.1
    for a,b,f in ((-w,-w*.35,.75),(-w*.35,w*.4,.3),(w*.4,w,-.42)): poly(s,[at(0,a),at(0,b),at(e,b),at(e,a)],f); poly(s,[at(e,a),at(e,b),at(L,0)],f+.18)
GEMS=dict(dull=lambda s:cut(s,ring(8,12)),fine=lambda s:cut(s,ring(10,11.5),.6),diamond=lambda s:brilliant(s,13,23,5),ruby=lambda s:cut(s,ring(6,13.5,flat=.92,turn=0),.5),emerald=lambda s:cut(s,[(10,3),(22,3),(26,8),(26,24),(22,29),(10,29),(6,24),(6,8)],.52),
    certus=lambda s:prism(s,8,27,24,4,6),gem_vertical=lambda s:(prism(s,10,28,8,12,3.4),prism(s,22,28,24,10,3.6),prism(s,16,29,16,3,5)),gem_horizontal=lambda s:cut(s,[(3,17),(10,8),(23,7),(29,14),(23,24),(9,25)],.5),
    quartz=lambda s:(prism(s,10,27,5,11,3.4),prism(s,22,27,27,12,3.6),prism(s,13,28,12,5,4),prism(s,19,28,20,7,3.8)),lapis=lambda s:chips(s,((11,12,7.5),(21,14,6.8),(14,22,7.6),(23,23,4.6)),False,5),lignite=lambda s:chips(s,((13,13,9.6),(21,20,8.6),(10,22,5.6)),True,8),
    flint=lambda s:(poly(s,[(15,2),(24,9),(26,19),(18,29),(8,25),(6,13)],-.1),poly(s,[(15,2),(6,13),(8,25),(13,17)],.4),poly(s,[(15,2),(24,9),(17,15),(13,17)],.75),poly(s,[(17,15),(26,19),(18,29),(13,17)],-.5)),
    netherstar=lambda s:[poly(s,[(16,16),(16+13*math.cos(a),16+13*math.sin(a)),(16+4.6*math.cos(a+d*TAU/8),16+4.6*math.sin(a+d*TAU/8))],f+.25*(k in (2,3))) for k in range(4) for a in (TAU*k/4,) for d,f in ((1,-.1),(-1,.6))])
def cone(s,x,y,u,v,w):
    """A drill: a cone with a groove winding up it."""
    L=math.hypot(u-x,v-y); X,Y=(u-x)/L,(v-y)/L
    for b in range(32):
        for a in range(32):
            l=(a-x)*X+(b-y)*Y; t=(a-x)*-Y+(b-y)*X; r=max(.7,w*(1-l/L))
            if 0<=l<=L and abs(t)<=r: q=(l+t*.45)%4; s[a,b]=.78 if q<1 else -.62 if q>=3 else .32-.5*t/r
def blade(s,p,f=.34,edge=.95): poly(s,p,lambda x,y:f-.04*((x+y)%3)); line(s,p[:2],edge)
SHAPES=dict(ingot=ingot,ingot_double=lambda s:(ingot(s,6,False),ingot(s,-3)),ingot_hot=ingot,nugget=lambda s:chips(s,((16,17,7.6),),False,4),plate=lambda s:slab(s,16,2),plate_double=lambda s:(slab(s,20,2),slab(s,14,2)),plate_dense=lambda s:slab(s,12,10,2),foil=foil,
    rod=lambda s:bar(s,7,25,24,8,4.6),rod_long=lambda s:bar(s,3,29,28,4,3.8),bolt=lambda s:(bar(s,10,22,18,14,4.6,False,thread),bar(s,17,15,21,11,9)),screw=screw,ring=lambda s:disc(s,16,16,9.5,lambda m,a,w:.75*w if m>7.6 else -.7*w if m<5.8 else .45,4.4),
    spring=lambda s:spring(s,5,6.2,9,23,4.1),spring_small=lambda s:spring(s,4,4.2,11,21,3.4),gear=lambda s:gear(s,10,14.5,11.2,3.2,5),gear_small=lambda s:gear(s,7,10.6,7.6,2.6),rotor=rotor,round=lambda s:disc(s,16,16,6.6,lambda m,a,w:1 if math.hypot(m*math.cos(a*TAU)+2.4,m*math.sin(a*TAU)+2.6)<1.5 else .5*w*m/6.6+.18*(1-m/6.6)),turbine_blade=turbine_blade,
    dust=lambda s:heap(s,16,24,13,15,3,7),dust_impure=lambda s:heap(s,16,24,13,14,6,2,.42),dust_pure=lambda s:heap(s,16,24,13,16,7,9,.24),dust_small=lambda s:heap(s,16,23,10,10,4,4),dust_tiny=lambda s:heap(s,16,22,7,6,5,2),
    crushed=lambda s:chips(s,((8,22,5),(24,22,5.2),(16,24,5.4),(11,16,5),(21,15,5.4),(16,10,4.6)),False,2),crushed_purified=lambda s:chips(s,((8,22,4.8),(24,22,5),(16,23,5.2),(12,15,4.8),(21,14,5),(16,8,4)),True,6),crushed_refined=lambda s:chips(s,((6,24,3.4),(12,25,3.6),(19,25,3.6),(26,24,3.4),(9,19,3.5),(16,19,3.8),(23,19,3.5),(12,13,3.4),(19,13,3.5),(16,8,3)),True,9),
    raw_ore=lambda s:chips(s,((20,11,8.6),(10,19,8.2),(22,23,6.8)),False,11),lens=lambda s:disc(s,16,16,13,lambda m,a,w:.75*w if m>11.4 else -.5*w if m>10.4 else .5 if .02<(m*math.cos(a*TAU)+m*math.sin(a*TAU)+9)%30/8<.5 else .2-.12*w*m/10),
    gem_chipped=lambda s:chips(s,((9,11,5.6),(22,10,4.8),(20,22,6),(9,23,4)),True,13),gem_flawed=lambda s:(cut(s,ring(7,11.5),.5),line(s,[(13,5),(16,13),(13,18),(19,26)],-.95),line(s,[(16,13),(22,16)],-.8)),gem_flawless=lambda s:brilliant(s,12,20,7),gem_exquisite=lambda s:brilliant(s,15,27,3),
    wire_fine=lambda s:s.update({(x,y):(.55 if y%2 else -.35)+.35*math.cos((x-11)/5.2)-.35 for y in range(10,23) for x in range(6,26)}),
    tool_head_buzz_saw=lambda s:gear(s,14,14.8,11.6,2.6,sharp=1),tool_head_chainsaw=lambda s:(bar(s,8,24,25,7,11,False,lambda t,l:(-.9 if int(l)%3==0 else .3) if abs(t)>.72 else -.05),bar(s,9,23,23,9,1.6,False,lambda t,l:-.9)),tool_head_drill=lambda s:(cone(s,12,20,29,3,8.5),bar(s,6,26,13,19,7)),
    tool_head_screwdriver=lambda s:(bar(s,5,27,25,7,3.4),blade(s,[(23,6),(28,2),(30,4),(26,9)],.5)),tool_head_wirecutter=lambda s:(poly(s,[(13,17),(20,4),(24,2),(24,8),(18,19)],.5),poly(s,[(15,20),(29,13),(31,8),(25,8),(14,16)],-.1),disc(s,14.5,18.5,4,lambda m,a,w:-.7 if m<1.4 else .6*w)),
    tool_head_wrench=lambda s:(bar(s,6,26,18,14,5.4),disc(s,21.5,10.5,8.4,lambda m,a,w:None if m>1.4 and abs((a-.875+.5)%1-.5)*TAU*m<3 else .55*w+.15)))
@functools.lru_cache(None)
def shape(name,look):
    s={}; (GEMS.get(look,GEMS['dull']) if name=='gem' else SHAPES[name])(s); return {q:f for q,f in s.items() if 0<=q[0]<32 and 0<=q[1]<32}
def dirt(o,s,seed):
    """The rock that still sticks to an ore, in its own brown."""
    r=random.Random(seed); low=max(y for _,y in s)
    for x,y in s:
        if r.random()<.10+.5*max(0,(y-low+13)/13)**2: o.putpixel((x,y),lit(r.choice(((112,82,58),(136,98,64),(92,72,56))),r.uniform(-.25,.2))+(235,))
def sparkle(o,x,y,r,c=(150,240,255)): p=o.load(); [p.__setitem__((x+u,y+v),mix(WHITE,c,min(1,(abs(u)+abs(v))/r))+(round(255*(1-.55*(abs(u)+abs(v))/(r+1))),)) for u in range(-r,r+1) for v in range(-r,r+1) if (u==0 or v==0 or abs(u)==abs(v)==1) and 0<=x+u<32 and 0<=y+v<32]
def magnet(o):
    """A horseshoe magnet in the corner, for what is magnetic."""
    d=ImageDraw.Draw(o); d.rounded_rectangle((0,0,10,11),4,fill=(16,18,22)); d.rounded_rectangle((1,1,9,12),4,fill=(220,52,48)); d.rectangle((4,4,6,12),fill=(16,18,22)); d.rectangle((1,9,3,11),fill=(226,230,238)); d.rectangle((7,9,9,11),fill=(226,230,238)); d.rectangle((0,12,10,12),fill=(16,18,22)); d.rectangle((5,5,5,12),fill=(0,0,0,0)); d.line((2,3,4,1),fill=(255,150,140))
def spool(o,wire):
    """The dark spool of a fine wire."""
    d=ImageDraw.Draw(o)
    for y in (22,6): d.ellipse((3,y,28,y+6),fill=(26,28,34)); d.ellipse((4,y,27,y+4),fill=(84,90,102) if y==6 else (60,65,75))
    d.ellipse((12,7,19,9),fill=(20,22,27)); [o.putpixel((x,y),wire.getpixel((x,y))) for x in range(6,26) for y in range(20,23) if wire.getpixel((x,y))[3]]
def material(look,name):
    """One picture of a set, by its name in GregTech: a shape, or its _secondary or _overlay."""
    name,_,part=name.partition('_secondary'); part='secondary' if _ else ''; over=name.endswith('_overlay'); name=name.removesuffix('_overlay')
    if name=='magnetic': o=Image.new('RGBA',(32,32)); magnet(o); return o
    s=shape(name,'ruby' if look=='opal' else look); a,b,c=layers(s,look)
    if name=='lens': a.putalpha(a.getchannel('A').point(lambda v:v*200//255))
    if not over: return b if part else a
    if look=='opal':   # goes round the rainbow
        for x,y in s: c.putpixel((x,y),tuple(round(v*255) for v in colorsys.hsv_to_rgb((x*.7+y+4*math.sin(x*.4))/30%1,.75,1))+(170 if s[x,y]>0 else 120,))
    if name in ('crushed','dust_impure'): dirt(c,s,4)
    if name in ('crushed_refined','dust_pure') and look!='magnetic': sparkle(c,22,9,4); sparkle(c,10,17,2)
    if name=='wire_fine': spool(c,c.copy())
    if name=='ingot_hot':   # white where it is hottest
        for x,y in s: h=max(0,min(1,.62+(x-16)*.03-(y-14)*.03+.25*s[x,y])); c.putpixel((x,y),(mix((255,150,40),(255,246,200),(h-.55)/.45) if h>.55 else mix((150,30,16),(255,150,40),h/.55))+(235,))
    if look=='magnetic': magnet(c)
    return c
def ore(kind,seed):
    """An ore in its rock, for any kind of stone: lumps of metal, cut gems, seams, shards or loose dust. As its first and second layer, with a shadow around it."""
    s={}; r=random.Random(seed); at=[(x+r.uniform(-2.6,2.6),y+r.uniform(-2.6,2.6),k*r.uniform(.85,1.15)) for x,y,k in ((7,7,1),(22,5,.7),(15,15,1.1),(27,17,.85),(5,22,.8),(19,26,1),(29,28,.55),(11,29,.5),(30,8,.45),(2,14,.45))]
    put=lambda x,y,f:s.__setitem__((round(x)%32,round(y)%32),f)
    if kind=='metal': [stone(s,x,y,4.2*k,6,r,.86,wrap=True) for x,y,k in at]
    elif kind=='gem': [stone(s,x,y,4.4*k,6,r,cut=True,wrap=True,turn=TAU/12) for x,y,k in at]
    elif kind=='shard':
        for x,y,k in at[:8]:
            t=r.uniform(-.5,.5)
            for l in range(round(11*k)): w=max(1,round(3.4*k*min(1,(11*k-l)/4))); [put(x-3+l*.5+t*l*.4+n-w/2,y+5*k-l,.8 if n==0 else .15 if n<w-1 else -.55) for n in range(w)]
    elif kind=='seam':
        for y,x,l,h in ((4,2,13,4),(3,19,9,3),(12,9,17,5),(20,0,12,4),(21,17,14,5),(28,6,16,3)): [put(x+u,y+v+(u//5)%2,(.5 if v==0 else -.45 if v==h-1 else .3 if (u+v*2)%6==0 else -.12)+r.uniform(-.12,.12)) for u in range(l) for v in range(h) if not (u in (0,l-1) and v in (0,h-1)) and r.random()>.03]
    else: [put(x+r.gauss(0,2.7*k),y+r.gauss(0,2.2*k),r.uniform(-.4,.9)) for x,y,k in at for _ in range(round(26*k))]
    a,b=Image.new('RGBA',(32,32)),Image.new('RGBA',(32,32)); near=lambda x,y,d:any(((x+u*d)%32,(y+v*d)%32) in s for u,v in ((1,1),(1,0),(0,1)))
    for x in range(32):
        for y in range(32):
            if (f:=s.get((x,y))) is None:
                if k:=120 if near(x,y,1) else 70 if near(x,y,-1) else 0: b.putpixel((x,y),(0,0,0,k))
                continue
            v=round(255*max(0,min(1,.76+(.24 if f>0 else .5)*f))); a.putpixel((x,y),(v,v,v,255))
            if f<-.15: b.putpixel((x,y),(140,140,140,round(255*min(.6,-f*.7))))
    return a,b
ORES=dict(dull='metal',rough='metal',diamond='gem',quartz='shard',lignite='seam',flint='shard',lapis='dust',fine='dust',powder='dust',paper='dust')
SETS={*LOOK,*GEMS,'opal'}
def has(n): return n.replace('_secondary','').removesuffix('_overlay') in ('gem','magnetic',*SHAPES)
