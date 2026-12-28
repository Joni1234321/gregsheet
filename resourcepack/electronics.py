"""What circuits are made of, besides their boards: resistor to transistor, boules, wafers, chips, crystals and data. They are things that lie or stand there, drawn like the circuits with a clean tone for each side.
The user called the flat signs there were before a downgrade from GregTech's, whose parts lie there too."""
from circuits import Boxes,picture,N,S,U
from materials import *
STEEL,GOLD,DARK,COPPER_=(206,212,222),(246,204,90),(46,50,60),(226,124,58)
class Parts(Boxes):
    """Boxes, and what a lathe makes."""
    def tube(s,a,b,rings,shine=True):
        """From one point to another: rings are how far along each piece begins, how thick it is there and at its end, and its colour."""
        L=math.dist(a,b); d=tuple((q-p)/L for p,q in zip(a,b)); o=(0,0,1) if abs(d[2])<.9 else (1,0,0)
        e=cross(d,o); m=math.hypot(*e); e=tuple(q/m for q in e); f=cross(d,e); at=lambda l,r,k:tuple(a[i]+d[i]*l+r*(e[i]*math.cos(k)+f[i]*math.sin(k)) for i in (0,1,2)); near=dot(d,s.see[2]); n=48; ends=[q[0] for q in rings[1:]]+[L]
        for (l,r,R,c),v in sorted(zip(rings,ends),key=lambda q:q[0][0]*(1 if near>0 else -1)):
            sides=[]
            for i in range(n):
                k=(i+.5)*TAU/n; w=tuple(e[j]*math.cos(k)+f[j]*math.sin(k)+d[j]*(r-R)/(v-l) for j in (0,1,2)); q=math.hypot(*w); w=tuple(j/q for j in w); x,y,z=(dot(w,j) for j in s.see); sides.append((-.52*x+.68*y+.52*z if z>-.02 else -9,w))
            top=max(range(n),key=lambda i:sides[i][0]); way=1 if dot(sides[(top+3)%n][1],s.see[2])<dot(sides[top][1],s.see[2]) else -1
            for i,(g,w) in enumerate(sides):
                k=i*TAU/n; h=k+TAU/n; g>-9 and s.face([at(l,r,k),at(v,R,k),at(v,R,h),at(l,r,h)],lit(c,.62 if shine and (top-i)*way%n in (1,2) else s.tone(w)))
            if abs(near)>.05: m,g=(v,R) if near>0 else (l,r); s.face([at(m,g,k*TAU/n) for k in range(n)],lit(c,s.tone(d if near>0 else tuple(-q for q in d))+.06))
    def glare(s,p,l,much=.42):
        """Bands of light, each from here to there across the picture, with sharp edges, on what these corners hold."""
        m=Image.new('L',s.i.size); ImageDraw.Draw(m).polygon([s.at(q) for q in p],fill=255); g=Image.new('L',s.i.size); d=ImageDraw.Draw(g); w=N*S/32; [d.polygon(((a*w+9*w,0),(b*w+9*w,0),(b*w-9*w,N*S),(a*w-9*w,N*S)),fill=round(255*much)) for a,b in l]
        s.i.paste((255,255,255,255),(0,0),ImageChops.multiply(m,g))
    def flat(s,p,z,c): s.face([(*q,z) for q in p],c)
KINDS=('resistor','capacitor','diode','transistor','inductor')
# drawn after photos of real ones: the user asked whether we knew what we were drawing, since a chip resistor had coloured rings, which only those with wires have. On them is their symbol from a circuit drawing, which the user thought of. How good a part is: with wires, then for the surface of a board with ends of silver, of gold, and dark blue with ends that shine
ENDS=(STEEL,STEEL,GOLD,(110,206,255)); NAVY=(44,58,124); BLACK_,WHITE_,TAN,SLEEVE,ALU=(40,43,52),(236,240,246),(226,190,136),(44,62,122),(198,206,218)
arc=lambda r,u,v,x=0,y=0:[(x+r*math.cos(k*TAU/64),y+r*math.sin(k*TAU/64)) for k in range(u,v+1)]
def symbol(b,kind,at,c,w=.95):
    """What a part is in a drawing of a circuit. at(along, across) is where a point of it lies, both from -1 to 1."""
    hump=[(-.99+.66*k+.33-.33*math.cos(i*math.pi/10),-math.sin(i*math.pi/10)) for k in range(3) for i in range(11)]
    for l in dict(resistor=[[(-1,0),(-.66,0),(-.5,-.62),(-.17,.62),(.17,-.62),(.5,.62),(.66,0),(1,0)]],
        capacitor=[[(-1,0),(-.22,0)],[(-.22,-.72),(-.22,.72)],[(.22,-.72),(.22,.72)],[(.22,0),(1,0)]],diode=[[(-1,0),(1,0)],[(.4,-.62),(.4,.62)]],
        transistor=[[(-1,0),(-.3,0)],[(-.3,-.75),(-.3,.75)],[(-.3,-.25),(.45,-.8),(1,-.8)],[(-.3,.25),(.45,.8),(1,.8)]],inductor=[[(-.99,.55)]+hump+[(.99,.55)]])[kind]: b.edge([at(*q) for q in l],c,w)
    for t in dict(diode=[((-.42,-.62),(-.42,.62),(.4,0))],transistor=[((.5,.98),(.02,.86),(.34,.36))]).get(kind,()): b.face([at(*q) for q in t],c)
on=lambda x,y,u,v,z:lambda p,q:(x+p*u,y+q*v,z)   # flat on a part: its middle, and how far it reaches
def around(b,x,u,r,v):
    """The same on a part that is round, on the side of it that is to you: its middle, how far it reaches along, how thick the part is and how far it reaches around."""
    a=math.atan2(b.see[2][2],b.see[2][1]); return lambda p,q:(x+p*u,r*1.01*math.cos(a-q*v),r*1.01*math.sin(a-q*v))
def wires(b,l,z,c=STEEL):
    """A straight wire out of each end, as new ones have."""
    b.tube((-l,0,z),(l,0,z),[(0,.6,.6,c)],False)
def resistor(n):
    """With wires: a small bone of tan paint with four coloured rings, two on each end to leave room for its symbol. On a board: a flat black tile on white ceramic, with metal around both ends."""
    c=ENDS[n]
    if n==0:
        b=Parts(34,36,0,1.12); wires(b,15.4,0); r,R=4.2,4.8; T=TAN; brown=(134,70,34)
        b.tube((-9.4,0,0),(9.4,0,0),[(0,2.4,R-.3,T),(.7,R-.3,R,T),(1.1,R,R,brown),(2.6,R,R,T),(3.2,R,R,(38,36,40)),(4.7,R,R,T),(5,R,r,T),(5.8,r,r,T),(13,r,R,T),(13.8,R,R,T),(14.1,R,R,(206,48,40)),(15.6,R,R,T),(16.2,R,R,(214,160,40)),(17.7,R,R-.3,T),(18.1,R-.3,2.4,T)]); symbol(b,'resistor',around(b,0,4.3,r,1.05),(40,30,32),1.15); return b.i
    b=Parts(30,46,0,1.3); X,Y,h=10,5.8,3.2; white=(238,236,228) if n<3 else (150,176,236); face=(BLACK_,(30,92,72),NAVY)[n-1]
    b.box(X-3.2,-Y-.15,0,X,Y+.15,h+.35,c,.5); b.box(3.2-X,-Y,.1,X-3.2,Y,h-.5,white,0); b.box(3.2-X,-Y+.7,h-.5,X-3.2,Y-.7,h,face,.3); b.box(-X,-Y-.15,0,3.2-X,Y+.15,h+.35,c,.5)
    symbol(b,'resistor',on(-.1,0,6.2,4.6,h),WHITE_ if n<3 else (150,226,255),1.05); return b.i
def capacitor(n):
    """A can: its foil side, a pale stripe down its minus side, and a cross in its top so that it opens there when it bursts. On a board it is bare metal on a black foot, and black on top where its minus is."""
    c=ENDS[n]
    if n==0:
        b=Parts(24,26,0,1.12); [b.box(x-.55,-.55,z,x+.55,.55,1,STEEL) for x,z in ((-2.6,-5.4),(2.6,-7.4))]; r=5.7
        b.tube((0,0,0),(0,0,14.4),[(0,r-.4,r,SLEEVE),(.8,r,r,SLEEVE),(11.8,r,r-.55,SLEEVE),(12.4,r-.55,r,SLEEVE),(13.2,r,r,SLEEVE),(13.8,r,r-.6,SLEEVE)])
        for k in range(7,13): b.face([(r*math.cos(q*TAU/64)*1.01,r*math.sin(q*TAU/64)*1.01,z) for q,z in ((k,.6),(k+1,.6),(k+1,13.2),(k,13.2))],lit((206,216,236),-.02 if k<10 else -.12))
        for z in (2.8,6.2,9.6): b.face([(r*math.cos(q*TAU/64)*1.02,r*math.sin(q*TAU/64)*1.02,z+e) for q,e in ((8.4,0),(11.6,0),(11.6,1),(8.4,1))],SLEEVE)
        symbol(b,'capacitor',lambda p,q:(r*1.01*math.cos((22.2-p*6.4)*TAU/64),r*1.01*math.sin((22.2-p*6.4)*TAU/64),6.6-q*4.4),(214,224,244),1)
        b.flat(arc(r-.6,0,64),14.4,SLEEVE); b.flat(arc(r-1.2,0,64),14.4,(222,228,236)); [b.edge([(-x*3.2,-y*3.2,14.4),(x*3.2,y*3.2,14.4)],(128,136,152),.5) for x,y in ((1,0),(0,1))]; return b.i
    b=Parts(30,38,0,1.24); foot=(BLACK_,BLACK_,NAVY)[n-1]; can=(ALU,(222,196,128),(120,140,200))[n-1]; mark=(BLACK_,(96,58,30),(24,30,70))[n-1]; q=6.9
    b.box(5,-1.7,0,9,1.7,1,c)
    b.box(-q,-q,.3,q,q,2.4,foot,.45); b.box(-9,-1.7,0,-q+.1,1.7,1,c)
    b.tube((0,0,2.4),(0,0,11.6),[(0,6,6,can),(1.2,5.5,5.5,can),(2,6,6,can),(8.6,6,5.4,can)]); b.flat(arc(5.3,0,64),11.6,lit(can,.4)); b.flat(arc(5.3,25,39),11.6,mark)
    symbol(b,'capacitor',on(.7,0,3.9,4.4,11.6),(62,68,82) if n<3 else NAVY,1); return b.i
def diode(n):
    """Black, with one pale ring at the end where the current comes out. On a board a flat box with that ring, on tongues of metal."""
    c=ENDS[n]
    if n==0: b=Parts(34,36,0,1.12); wires(b,15.4,0); b.tube((-7.6,0,0),(7.6,0,0),[(0,4,4.5,BLACK_),(.6,4.5,4.5,BLACK_),(10.6,4.5,4.5,(214,220,230)),(13.2,4.5,4.5,BLACK_),(14.6,4.5,4,BLACK_)]); symbol(b,'diode',around(b,-2.1,4.4,4.5,.85),WHITE_,1); return b.i
    b=Parts(30,42,0,1.26); X,Y,h=8,5.4,5.4; f=(BLACK_,BLACK_,NAVY)[n-1]; tongue=lambda g:b.box(min(g*6,g*11),-2.6,0,max(g*6,g*11),2.6,1.2,c,.45)
    tongue(1); b.box(-X,-Y,.5,X,Y,h,f,.45); tongue(-1); x,w=3.6,2.7; k=(214,220,230) if n==1 else c
    b.flat([(x,-Y+.2),(x+w,-Y+.2),(x+w,Y),(x,Y)],h,k); b.face([(x,Y,h),(x+w,Y,h),(x+w,Y,.5),(x,Y,.5)],lit(k,-.25))
    symbol(b,'diode',on(-2.1,0,5,4.6,h),WHITE_ if n<3 else c,1.05); return b.i
def transistor(n):
    """Three legs. With wires a black half round with a flat front; on a board a small black tile with one leg on one side and two on the other, and later a big one with a plate of metal for its heat."""
    c=ENDS[n]
    if n==0:
        b=Parts(22,28,0,1.16)
        for x in (-3.3,0,3.3): b.box(x-.55,-.5,-8.4,x+.55,.6,1,STEEL)
        p=[(5.6*math.cos(k*math.pi/20),-6.4*math.sin(k*math.pi/20)+1.4) for k in range(20,-1,-1)]+[(5.6,2.4),(-5.6,2.4)]; H=11.6
        for (x,y),(u,v) in sorted(zip(p,p[1:]+p[:1]),key=lambda e:dot((e[0][0]+e[1][0],e[0][1]+e[1][1],0),b.see[2])):
            m=math.hypot(u-x,v-y); w=((y-v)/m,(u-x)/m,0); w=w if w[0]*(x+u)+w[1]*(y+v+2)>0 else (-w[0],-w[1],0); dot(w,b.see[2])>0 and b.face([(x,y,0),(u,v,0),(u,v,H),(x,y,H)],lit(BLACK_,b.tone(w)+(.2 if y==v else 0)))
        b.face([(x,y,H) for x,y in p],lit(BLACK_,.3)); b.edge([(-5.6,2.4,H),(5.6,2.4,H),(5.6,2.4,0)],lit(BLACK_,.5),.4)
        symbol(b,'transistor',lambda p,q:(p*4,2.4,5.9+q*3.6),(206,212,222),1); return b.i
    if n==1:
        b=Parts(28,50,0,1.24); X,Y,h=8.6,4.4,3.6; leg=lambda x,g:(b.box(x-1.5,min(g*6,g*9.4),0,x+1.5,max(g*6,g*9.4),.9,c,.45),b.box(x-1.5,min(g*3,g*6.6),.6,x+1.5,max(g*3,g*6.6),2.2,c,.45))
        leg(0,-1); b.box(-X,-Y,.8,X,Y,h,BLACK_,.5); [leg(x,1) for x in (-5.4,5.4)]; symbol(b,'transistor',on(-1.2,0,5.4,3.4,h),WHITE_,1); return b.i
    b=Parts(28,50,0,1.16); X,h=8.6,3.6; f=(BLACK_,NAVY)[n-2]
    b.box(-4.6,-11.6,0,4.6,-8.2,1.2,c,.45); b.box(-4.6,-8.8,.4,4.6,-4,2.4,c,.45); b.box(-X,-5.6,.3,X,5.4,h,f,.5); w=1.4
    for x in (-5.6,0,5.6): b.box(x-w,5.2,.8,x+w,7.4,2.3,c,.4); b.box(x-w,7,0,x+w,10.4,1,c,.45)
    symbol(b,'transistor',on(-.6,-.1,6,4,h),WHITE_ if n==2 else (150,226,255),1.05); return b.i
def inductor(n):
    """Copper wire around iron: a ring of it with wires, and on a board a coil in a grey block."""
    c=ENDS[n]; W=COPPER_
    if n==0:
        b=Parts(0,58,0,1.1); R,r=8,3.6; m=112; turns=14; iron=(70,76,90); F=[]
        for i in range(m):
            t,u=i*TAU/m,(i+1)*TAU/m; gap=abs((t/TAU-.25+.5)%1-.5)<.065; w=(t/TAU*turns)%1; k=iron if gap or w>.74 else W; q=r*(.86 if k is iron else 1)
            for j in range(24):
                a,e=j*TAU/24,(j+1)*TAU/24; g=(a+e)/2; at=lambda t,a:((R+q*math.cos(a))*math.cos(t),(R+q*math.cos(a))*math.sin(t),q*math.sin(a)); N=(math.cos(g)*math.cos(t),math.cos(g)*math.sin(t),math.sin(g))
                if dot(N,b.see[2])>0: mid=at((t+u)/2,g); F.append((dot(mid,b.see[2]),[at(t,a),at(u,a),at(u,e),at(t,e)],lit(k,b.tone(N)+(.12 if k is W and .15<w<.4 else -.12 if k is W and w>.58 else 0))))
        for x in (-1.7,1.7): b.tube((x,R+1,-2),(x,R+9.6,-2),[(0,.6,.6,W)],False)
        for _,p,k in sorted(F,key=lambda f:f[0]): b.face(p,k)
        return b.i
    b=Parts(30,46,0,1.26); q=8.2; f=((92,98,112),(66,70,82),NAVY)[n-1]
    b.box(q-1,-3,0,q+1.4,3,2.2,c,.4); b.box(-q,-q,.3,q,q,4.6,f,.45,1.6); b.box(-q-1.4,-3,0,1-q,3,2.2,c,.4); z=4.6
    b.flat(arc(6.9,0,64),z,lit(f,-.6)); k=(3,4,5)[n-1]
    for i in range(k): r=6.5-i*(3/k); b.flat(arc(r,0,64),z,lit(W,(.1,.32)[i%2])); b.flat(arc(r-3/k*.72,0,64),z,lit(W,-.55))
    b.tube((0,0,z-.2),(0,0,z+.9),[(0,5.1,5.1,f)],False); b.flat(arc(4.9,0,64),z+.9,lit(f,.12)); symbol(b,'inductor',on(0,.9,3.7,2.9,z+.9),WHITE_ if n<3 else c,1); return b.i
def electronic(kind,n): return picture(middle(globals()[kind](n)))
# what wafers are cut from: silicon with phosphorus, naquadah or neutronium in it, and Monifactory's null
STUFF=dict(silicon=(112,122,144),phosphorus=(236,176,122),naquadah=(74,66,80),neutronium=(230,236,238),null=(58,34,92))
MADE=dict(phosphorus='mpic hpic soc nand_memory nor_memory',naquadah='uhpic advanced_soc',neutronium='highly_advanced_soc uxpic quantum_soc',null='multidimensional_cpu hyperdynamic_ram'); stuff=lambda n:STUFF[next((k for k,l in MADE.items() if n in l.split()),'silicon')]
SKYLIGHT=(150,196,255)
def middle(i): x,y,u,v=i.getbbox(); o=Image.new('RGBA',i.size); o.paste(i.crop((x,y,u,v)),((i.width-u+x)//2,(i.height-v+y)//2)); return o
def mirror(c,t):
    """What a polished crystal shows: a dark room with a few bright windows in it. t is where around it, from its upper edge at 0 to its lower one at 1."""
    for a,k in ((.05,-.35),(.13,.35),(.2,-.45),(.34,.86),(.4,.3),(.5,-.3),(.64,-.62),(.7,-.05),(.76,.2),(.82,-.5)):
        if t<a: return lit(c,k)
    return lit(c,-.72)
def boule(c):
    """One crystal, as it is drawn out of the melt: a dark mirror with a ring for every turn, and a cone that ends in a sharp tip towards you."""
    b=Parts(-34,24,0,1.02); L,R,n,m=-13,7.7,5,120; X,Y,Z=b.see; body=17; w=body/n; blue=mix(c,SKYLIGHT,.6)
    P=[(L+w*(i+f),R+d) for i in range(n) for f,d in ((0,-.45),(.12,0),(.3,.1),(.7,.1),(.88,0))]+[(L+body,R-.45),(L+body+1.2,R*.96),(L+body+3.2,R*.82),(L+body+5.6,R*.58),(L+body+8.2,R*.3),(L+body+11,.12)]
    for (x,r),(u,v) in zip(P,P[1:]):
        slope=(r-v)/(u-x); cone=x>=L+body
        for k in range(m):
            t,h=k*TAU/m,(k+1)*TAU/m; g=(t+h)/2; N=(slope,math.cos(g),math.sin(g)); q=math.hypot(*N)
            if dot(N,Z)/q<-.01: continue
            a=(1-dot(N,Y)/math.hypot(dot(N,X),dot(N,Y),dot(N,Z)))/2+max(-.06,min(.06,slope*.12))*(not cone)+(.03*math.sin(k*2.4)*(x-L-body+2)/6 if cone else 0); col=mirror(c,a)
            if .66<a<.76: col=mix(col,blue,.75)
            b.face([(x,r*math.cos(t),r*math.sin(t)),(x,r*math.cos(h),r*math.sin(h)),(u,v*math.cos(h),v*math.sin(h)),(u,v*math.cos(t),v*math.sin(t))],col)
    return picture(middle(b.i))
dull=lambda c:mix(c,(70,74,84),.7)   # Monifactory's own, as they come from the machine
bars=lambda x,y,u,v:[(x,y),(u,y),(u,v),(x,v)]
#  What a chip is for: power, processor, memory, system or logic
FORMS=dict(p=[[(.1,-1),(-.72,.14),(-.1,.14),(-.3,1),(.72,-.24),(.12,-.24),(.5,-1)]],c=[bars(-.8,-.8,.8,-.46),bars(-.8,.46,.8,.8),bars(-.8,-.5,-.46,.5),bars(.46,-.5,.8,.5),bars(-.2,-.2,.2,.2)],m=[bars(-.85,y,.85,y+.36) for y in (-.8,-.18,.44)],
    s=[bars(x,y,x+.68,y+.68) for x in (-.8,.12) for y in (-.8,.12)],l=[[(-.5,-.8),(-.05,-.8)]+[(-.05+.62*math.sin(i*math.pi/16),-.8*math.cos(i*math.pi/16)) for i in range(17)]+[(-.05,.8),(-.5,.8)],bars(-.95,-.52,-.45,-.24),bars(-.95,.24,-.45,.52),bars(.5,-.15,.98,.15)])
def window(b,edge,pane,x,y,z,what,c):
    """What a chip is for, in a window in its colour."""
    b.flat(edge,z,(24,26,34)); b.flat(pane,z,c); [b.flat([(u*x,v*y) for u,v in q],z,lit(c,-.72)) for q in FORMS[what]]
def shine(b,p,z,l):
    """Straight bands of light and colour across what lies there, each from here to there."""
    m=Image.new('L',b.i.size); w=N*S/32; ImageDraw.Draw(m).polygon([b.at((*q,z)) for q in p],fill=255)
    for x,u,c in l: g=Image.new('L',b.i.size); ImageDraw.Draw(g).polygon([(v*w,h*w) for v,h in ((x+8,0),(u+8,0),(u-8,32),(x-8,32))],fill=255); b.i.paste(c+(255,),(0,0),ImageChops.multiply(m,g))
calm=lambda c:((-12,45,lit(c,.06)),(5.2,8.6,lit(c,.42)),(9.6,10.6,lit(c,.42)))
def wafer(base,what=None,c=None,on=True):
    """A thin round mirror of what it was cut from. Once it is engraved it is calmer, so that this shows at once, with what its chips are for in a round window."""
    b=Parts(24,46,0,1.08); R=13.6; z=.7; q=ring(R-.55,96); [b.flat(ring(R,96),z*k/5,lit(base,-.6)) for k in range(5)]; b.flat(ring(R,96),z,lit(base,.6)); b.flat(q,z,lit(base,-.38))
    shine(b,q,z,calm(base) if what else ((-9,8.6,lit(base,.02)),(8.6,10,mix(base,SKYLIGHT,.55)),(10,14.6,lit(base,.74)),(14.6,16.4,lit(base,.3)),(19.6,20.8,lit(base,.5))))
    if what: window(b,ring(9.2,96),ring(8.5,96),5.9,5.9,z,what,c if on else dull(c))
    return picture(b.i)
block=lambda x,y:[(-x,-y),(x,-y),(x,y),(-x,y)]
def chip(base,what,c,on=True):
    """A piece of a wafer, with the same sign in a square window."""
    b=Parts(24,50,.4,1.08); X,Y,z=10.4,8.8,2.6; b.box(-X,-Y,0,X,Y,z,base,0); b.flat(block(X,Y),z,lit(base,.6)); shine(b,block(X-.5,Y-.5),z,calm(base))
    window(b,block(7.4,5.8),block(6.8,5.2),5,4.3,z,what,c if on else dull(c)); return picture(b.i)
GREEN,SKY=(96,220,112),(86,150,255)
CRYSTALS=dict(raw_crystal_chip=(0,GREEN),engraved_crystal_chip=(1,GREEN),engraved_lapotron_crystal_chip=(1,SKY),crystal_cpu=(2,GREEN),crystal_soc=(3,SKY))
def crystal(n,c):
    """A chip of crystal instead of silicon, and one more step of work every time, as it is made: rough with rock still under it, sawn and engraved, then a chip with the sign of a processor, and of a system."""
    if n>1: return chip(c,'cs'[n-2],lit(c,.55))
    b=Parts(24,50,(.8,.4)[n],1.08); X,Y,z=10.4,8.8,3.4; side=lambda p,h,g,c:[(m:=math.hypot(u-x,v-y),w:=((v-y)/m,(x-u)/m,0),dot(w,b.see[2])>0 and b.face([(x,y,h),(u,v,h),(u,v,g),(x,y,g)],lit(c,b.tone(w)))) for (x,y),(u,v) in zip(p,p[1:]+p[:1])]
    if n==0:
        p=[(-10.2,-6.4),(-8,-8.7),(3.4,-8.5),(4.6,-7.6),(6,-8.6),(10.3,-8.2),(10,1.6),(8.9,2.6),(10.2,3.8),(9.8,6.2),(7,8.8),(-3,8.5),(-4.2,7.6),(-5.6,8.7),(-10,8.4)]; h=z+.2; wide=[(x*1.02,y*1.03) for x,y in p]
        side(wide,-.5,1.5,(190,132,84)); b.flat(wide,1.5,(170,124,86)); side(p,1.5,h,lit(c,.1)); b.flat(p,h,lit(c,.12))
        for q,f in (((p[0],p[1],p[2],(-1,-2.4),(-10.1,1)),.34),((p[2],p[3],p[4],p[5],p[6],(4.4,.4),(-1,-2.4)),-.02),((p[6],p[7],p[8],p[9],(4.4,.4)),-.2),((p[9],p[10],(3.4,4.8),(4.4,.4)),.5),((p[0],p[1],(-7.4,-5.8)),.75),((p[13],p[14],(-10.1,3.6),(-7,5)),-.22)): b.flat(q,h,lit(c,f))
        for l in (((-10.1,1),(-1,-2.4),(4.4,.4),(9.8,6.2)),((-1,-2.4),(3.4,-8.5)),((4.4,.4),(3.4,4.8),(7,8.8))): b.edge([(*q,h) for q in l],lit(c,.75),.45)
        return picture(b.i)
    # what is clear is lightest at its edges, where the light in it comes out
    b.box(-X,-Y,0,X,Y,z,lit(c,.25),0); b.flat(block(X,Y),z,lit(c,.6)); b.flat(block(X-.6,Y-.6),z,lit(c,-.08))
    for g in (-1,1):
        for l in (((3,0),(8.4,0)),((3,-2),(5,-2),(6.6,-3.8),(8.4,-3.8)),((3,2),(5,2),(6.6,3.8),(8.4,3.8)),((0,3),(0,6.8)),((-2,3),(-2,4.4),(-4.4,6.8)),((2,3),(2,4.4),(4.4,6.8))): p=[(g*x,g*y) for x,y in l]; b.wire(p,z,lit(c,.7),.8); b.dot(*p[-1],z,.85,lit(c,.7))
    b.flat(block(3.4,3.4),z,lit(c,.7)); b.flat(block(2.6,2.6),z,lit(c,-.5)); b.flat(block(1.2,1.2),z,WHITE); b.glare([(*q,z) for q in block(X-.6,Y-.6)],((8.6,12.6),(13.6,14.8)),.36); return picture(b.i)
def shards():
    """What is left of a crystal that broke."""
    b=Parts(24,46,2,1.12)
    for x,y,w,a in ((-5,-3.4,4.4,.3),(4.2,-3.8,3.8,1.1),(0,3.2,5,2),(7,3.4,2.6,.6),(-7.4,3.8,2.4,1.5)):
        p=[(x+w*m*math.cos(a+k),y+w*m*math.sin(a+k)) for k,m in ((0,1.25),(1.7,.8),(2.9,1.1),(4.6,.75))]; t=(x+w*.1,y-w*.15,w*.8)
        for i in range(4): u,v=p[i],p[(i+1)%4]; X=dot(((u[0]+v[0])/2-x,(u[1]+v[1])/2-y,0),b.see[0])/w; b.face([(*u,0),(*v,0),t],lit(GREEN,.25-.7*X))
    return picture(b.i)
def memory(n):
    """Data Stick, Data Orb and Data Module: a stick to plug in, a ball full of memory, and a drum of it. What they hold glows."""
    if n==0:
        b=Parts(28,42,1.6,1.22); b.box(5.6,-3.4,.7,11.6,3.4,3.7,STEEL,.45); [b.flat([(7.6,y-.8),(9.4,y-.8),(9.4,y+.8),(7.6,y+.8)],3.7,(74,80,94)) for y in (-1.7,1.7)]
        b.box(-11,-4.8,0,5.8,4.8,4.4,(40,122,84),.5,1.2); [b.box(x-2.3,-2.9,4.4,x+2.3,2.9,5.5,DARK,.4) for x in (-6.6,-.6)]; b.dot(3.8,2.6,4.4,1,(140,255,170)); b.dot(3.8,-2.6,4.4,1,(140,255,170)); return picture(b.i)
    if n==1:
        i=Image.new('RGBA',(N*S,N*S)); d=ImageDraw.Draw(i); w=N*S/32; R=11.8; c=(30,104,70); q=lambda x,y,r,f:d.ellipse(((16+x-r)*w,(16+y-r)*w,(16+x+r)*w,(16+y+r)*w),fill=f)
        for r,x,f in ((R,0,-.5),(R*.93,-.7,-.25),(R*.8,-1.7,0),(R*.56,-3,.16)): q(x,x,r,lit(c,f))
        for a in (-.8,-.4,0,.4,.8):   # rows of memory around it, as on a globe
            for k in range(-3,4):
                o=k*.52+.26*(round(a/.4)%2); y=math.sin(a)*R; x=math.cos(a)*math.sin(o)*R; z=math.cos(a)*math.cos(o)
                if z>.42: h,v=1.55*max(.35,math.cos(o)),1.3*math.cos(a)+.15; on=(k*3+round(a/.4))%4==0; d.rectangle(((16+x-h)*w,(16+y-v)*w,(16+x+h)*w,(16+y+v)*w),fill=(170,255,120) if on else lit(c,-.62)); on or d.rectangle(((16+x-h)*w,(16+y-v)*w,(16+x+h)*w,(16+y-v+.5)*w),fill=lit(c,.35))
        d.polygon([((16+x)*w,(16+y)*w) for x,y in ((-7.6,-4.6),(-4.4,-7.8),(-2.6,-8.2),(-8,-2.8))],fill=lit(c,.8)); return picture(i)
    b=Parts(24,34,3.6,1.06); c=(118,84,164); L=(255,96,255)
    b.tube((0,0,-2),(0,0,12),[(0,9.6,10.6,c),(1,10.6,10.6,c),(4,10,10,lit(L,-.1)),(4.7,10,10,lit(L,.45)),(5.7,10,10,lit(L,-.1)),(6.4,10.6,10.6,c),(9.2,10,10,lit(L,-.1)),(9.9,10.6,10.6,c),(13,10.6,9.8,c)],False)
    b.flat(ring(7.6),12,lit(c,-.5)); b.flat(ring(6.4),12,lit(c,-.1)); b.flat(ring(3.4),12,lit(L,-.1)); b.flat(ring(2),12,(255,220,255)); return picture(b.i)
def ring(r,n=40): return [(r*math.cos(k*TAU/n),r*math.sin(k*TAU/n)) for k in range(n)]
# chips: what for (power, system, processor, memory, logic), and the colour, which their wafer has too
CHIPS=dict(ulpic=('p',(104,150,96)),lpic=('p',(120,190,226)),mpic=('p',(255,146,50)),hpic=('p',(255,214,60)),uhpic=('p',(178,92,250)),simple_soc=('s',(120,180,120)),soc=('s',(70,200,190)),advanced_soc=('s',(70,130,240)),highly_advanced_soc=('s',(220,80,220)),
    cpu=('c',(90,210,110)),nano_cpu=('c',(60,140,240)),qbit_cpu=('c',(160,80,230)),ram=('m',(230,190,80)),nand_memory=('m',(214,120,80)),nor_memory=('m',(200,90,110)),ilc=('l',(150,158,172)))
CHIPS2=dict(uxpic=('p',(255,92,64)),quantum_soc=('s',(120,110,255)),multidimensional_cpu=('c',(240,70,200)),hyperdynamic_ram=('m',(255,226,110)))   # Monifactory's own
def place(p):
    I='gtceu:item/'; W='kubejs:item/circuits/component/wafer/'
    for n in KINDS:
        for k,f in enumerate((I,I+'smd_',I+'advanced_smd_','kubejs:item/circuits/component/smd/complex/')): p.put(f+n,electronic(n,k))
    for n,c in STUFF.items():
        a,b=(f'{I}{n}_boule',f'{I}{n}_wafer') if n!='null' else (W+'null_boule/boule',W+'null_boule/wafer'); p.put(a,boule(c)); p.put(b,wafer(c))
    for n,looks in CRYSTALS.items(): p.put(I+n,crystal(*looks))
    p.put(I+'raw_crystal_chip_parts',shards())
    for k,n in enumerate(('stick','orb','module')): p.put(f'{I}data_{n}',memory(k))
    for n,(what,c) in CHIPS.items(): s=stuff(n); p.put(I+n+'_chip'*(not n.endswith('soc')),chip(s,what,c)); p.put(f'{I}{n}_wafer',wafer(s,what,c))
    for n,(what,c) in CHIPS2.items():   # as they come from the machine they are dull
        for k,draw in dict(chip=chip,wafer=wafer).items():
            for q in ('','_base'):
                if p.monifactory(f'{W}{n}/{k}{q}'): p.put(f'{W}{n}/{k}{q}',draw(stuff(n),what,c,not q))
