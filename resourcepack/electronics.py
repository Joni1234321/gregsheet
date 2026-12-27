"""What circuits are made of, besides their boards: resistor to transistor, boules, wafers, chips, crystals and data. They are things that lie or stand there, drawn like the circuits with a clean tone for each side.
The user called the flat signs there were before a downgrade from GregTech's, whose parts lie there too."""
from circuits import Boxes,picture,N,S,U
from materials import *
STEEL,GOLD,DARK,CERAMIC,COPPER_=(206,212,222),(246,204,90),(46,50,60),(232,204,158),(226,124,58)
class Parts(Boxes):
    """Boxes, and what a lathe makes."""
    def tube(s,a,b,rings,shine=True):
        """From one point to another: rings are how far along each piece begins, how thick it is there and at its end, and its colour."""
        L=math.dist(a,b); d=tuple((q-p)/L for p,q in zip(a,b)); o=(0,0,1) if abs(d[2])<.9 else (1,0,0); cross=lambda p,q:(p[1]*q[2]-p[2]*q[1],p[2]*q[0]-p[0]*q[2],p[0]*q[1]-p[1]*q[0])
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
# the ends of a part say how good it is: wire, silver, gold, and light on a dark blue body
KINDS=('resistor','capacitor','diode','transistor','inductor')
ENDS=(STEEL,STEEL,GOLD,(110,206,255)); NAVY=(44,58,124); RED,BLUE=(214,62,48),(84,156,232); BANDS=((190,60,50),(60,160,80),(70,70,84),(120,80,200))
def leads(b,x,z,c=STEEL,y=0,drop=9):
    """Two wires, out of the ends and down."""
    for g in (-1,1): b.tube((g*(x-3),y,z),(g*(x+1.2),y,z),[(0,.62,.62,c)],False); b.tube((g*(x+1.2),y,z+.5),(g*(x+1.2),y,z-drop),[(0,.62,.62,c)],False)
def electronic(kind,grade):
    c=ENDS[grade]; top=grade==3; body=lambda q:NAVY if top else q
    if grade==0:
        if kind in ('resistor','diode'):
            b=Parts(24,34,3,1.12); leads(b,9.4,4)
            if kind=='resistor': b.tube((-9,0,4),(9,0,4),[(0,3.2,4.3,CERAMIC),(1.2,4.3,4.3,CERAMIC),(3.4,4.3,3.6,CERAMIC),(4.2,3.6,3.6,CERAMIC),(5.2,3.6,3.6,BANDS[0]),(7,3.6,3.6,CERAMIC),(8.2,3.6,3.6,BANDS[1]),(10,3.6,3.6,CERAMIC),(11,3.6,3.6,BANDS[2]),(12.8,3.6,3.6,CERAMIC),(13.8,3.6,4.3,CERAMIC),(14.6,4.3,4.3,GOLD),(16.4,4.3,4.3,CERAMIC),(17,4.3,3.2,CERAMIC)])
            else: b.tube((-8,0,4),(8,0,4),[(0,3,3.9,RED),(1,3.9,3.9,RED),(10.5,3.9,3.9,(236,238,244)),(13.4,3.9,3.9,RED),(15,3.9,3,RED)])
            return picture(b.i)
        b=Parts(24,26,4.5,1.12)
        if kind=='transistor':
            for x in (-3.6,0,3.6): b.box(x-.6,-.6,-7.5,x+.6,.6,1,STEEL)
            b.box(-5.8,-3.5,0,5.8,2.8,12,DARK,.45,2.2); b.face([(-3.6,2.8,8.6),(3.6,2.8,8.6),(3.6,2.8,7.6),(-3.6,2.8,7.6)],STEEL); b.face([(-3.6,2.8,6),(1.4,2.8,6),(1.4,2.8,5),(-3.6,2.8,5)],STEEL)
        else:
            for x in (-3,3): b.box(x-.6,-.6,-6,x+.6,.6,1,STEEL)
            if kind=='capacitor': b.tube((0,0,0),(0,0,14),[(0,5.2,5.6,BLUE),(.8,5.6,5.6,BLUE),(12.6,5.6,5,BLUE)]); b.flat([(4.2*math.cos(k*TAU/32),4.2*math.sin(k*TAU/32)) for k in range(32)],14,(222,228,236)); [b.edge([(-x*2.8,-y*2.8,14),(x*2.8,y*2.8,14)],(120,128,144),.55) for x,y in ((1,0),(0,1))]
            else: b.tube((0,0,0),(0,0,12),[(0,6.4,6.4,DARK),(2.4,5,5,COPPER_)]+[(2.4+k*1.2,5+.5*(k%2==0),5+.5*(k%2==0),COPPER_ if k%2==0 else (120,56,30)) for k in range(1,6)]+[(9,6.4,6.4,DARK)],False)
        return picture(b.i)
    b=Parts(30,40,2.2,1.28)
    if kind=='resistor':
        b.box(6.2,-5.2,0,9.4,5.2,5,c); b.box(-6.2,-4.9,.2,6.2,4.9,4.8,body(CERAMIC)); q=BANDS[:grade+1]; w=1.5; g=11/len(q)
        for k,e in enumerate(q): x=-5.5+g*(k+.5)-w/2; b.flat([(x,-4.7),(x+w,-4.7),(x+w,4.9),(x,4.9)],4.8,e if not top else lit(e,.3)); b.face([(x,4.9,4.8),(x+w,4.9,4.8),(x+w,4.9,.2),(x,4.9,.2)],lit(e,-.3 if not top else 0))
        b.box(-9.4,-5.2,0,-6.2,5.2,5,c)
    elif kind=='diode':
        b.tube((-9.6,0,4),(9.6,0,4),[(0,4.8,4.8,c),(3.6,4.2,4.2,body(RED)),(10.2,4.2,4.2,c if grade>1 else (236,238,244)),(12.4,4.2,4.2,body(RED))]+[(13.2,4.2,4.2,c),(14.2,4.2,4.2,body(RED))]*(grade>1)+[(15.6,4.8,4.8,c)])
    elif kind=='inductor':
        b.box(5.4,-5.4,0,9.2,5.4,8,DARK if not top else NAVY); b.box(5.4,-5.5,0,9.3,5.5,1.8,c); n=(4,5,7)[grade-1]; w=10.8/n
        b.tube((-5.4,0,4.4),(5.4,0,4.4),[q for k in range(n) for q in ((k*w,4,4,COPPER_ if not top else (255,150,80)),(k*w+w*.68,3.4,3.4,(112,52,30)))]); b.box(-9.2,-5.4,0,-5.4,5.4,8,DARK if not top else NAVY); b.box(-9.3,-5.5,0,-5.4,5.5,1.8,c)
    elif kind=='capacitor':
        b.y=5.2; b.box(-8.4,-1.6,0,8.4,1.6,1.1,c); b.box(-6.6,-6.6,.4,6.6,6.6,2.4,DARK,.4,1.6); b.tube((0,0,2.4),(0,0,10.6),[(0,5.6,5.6,body(BLUE)),(.9,5.2,5.2,body(BLUE)),(1.7,5.6,5.6,body(BLUE)),(7.6,5.6,5.1,body(BLUE))])
        a=lambda r,u,v:[(r*math.cos(k*TAU/64),r*math.sin(k*TAU/64)) for k in range(u,v+1)]; b.flat(a(4.7,0,64),10.6,c if grade>1 else (226,232,240)); b.flat(a(4.7,18,46),10.6,body(BLUE) if not top else (28,36,80))
    else:
        legs=[(-4.6,1),(4.6,1),(0,-1)] if grade==1 else [(-4.6,1),(4.6,1),(-4.6,-1),(4.6,-1)] if grade==2 else [(x,g) for g in (-1,1) for x in (-5.4,0,5.4)]; leg=lambda x,g:[b.box(x-1.2,min(g*4,g*6.2),1.8,x+1.2,max(g*4,g*6.2),2.8,c),b.box(x-1.2,min(g*6.2,g*9),0,x+1.2,max(g*6.2,g*9),1,c) if g<0 else (b.box(x-1.2,6.2,0,x+1.2,9,1,c),b.box(x-1.2,5.4,0,x+1.2,6.6,2.8,c))]
        [leg(x,g) for x,g in legs if g<0]; b.box(-8,-4.8,.8,8,4.8,5.8,body(DARK),.5); [leg(x,g) for x,g in legs if g>0]
        if grade>1: b.flat([(-4.4,-2.6),(4.4,-2.6),(4.4,2.6),(-4.4,2.6)],5.8,c); b.flat([(-3.4,-1.6),(3.4,-1.6),(3.4,1.6),(-3.4,1.6)],5.8,body(DARK))
        else: b.flat([(-4.4,-1.8),(2.4,-1.8),(2.4,-.7),(-4.4,-.7)],5.8,STEEL); b.flat([(-4.4,.6),(4.4,.6),(4.4,1.7),(-4.4,1.7)],5.8,STEEL)
    return picture(b.i)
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
def wafer(base,c=None,much=0,on=True):
    """A thin round mirror of what it was cut from, with a chip in every square, in the colour of the chips."""
    V=(24,46,0,1.08); b=Parts(*V); R=13.6; z=.7; c=c if on else dull(c); p=ring(R,96); q=ring(R-.55,96); hold=lambda p:(m:=Image.new('L',b.i.size),ImageDraw.Draw(m).polygon([b.at((*i,z)) for i in p],fill=255))[0]
    for k in range(5): b.flat(p,z*k/5,lit(base,-.6))
    b.flat(p,z,lit(base,.6)); b.flat(q,z,lit(base,-.38))
    def shine(shape,colour): m=Image.new('L',b.i.size); w=N*S/32; ImageDraw.Draw(m).polygon([(x*w,y*w) for x,y in shape],fill=255); b.i.paste(colour+(255,),(0,0),ImageChops.multiply(m,hold(q)))
    if not much:
        for x,u,k in ((-9,8.6,.02),(8.6,10,None),(10,14.6,.74),(14.6,16.4,.3),(19.6,20.8,.5)): shine(((x+8,0),(u+8,0),(u-8,32),(x-8,32)),lit(base,k) if k is not None else mix(base,SKYLIGHT,.55))
        return picture(b.i)
    w=(0,7.2,6,5,4.2,3.5,2.9)[much]; g=w*.07+.12; own=Parts(*V); n=int(R/w)+1; o=0 if much%2 else w/2; h=w/2-g
    for i in range(-n,n+1):
        for j in range(-n,n+1): x,y=i*w+o,j*w+o; own.flat([(x-h,y-h),(x+h,y-h),(x+h,y+h),(x-h,y+h)],z,c if (i+j)%2 else lit(c,-.17)); own.flat([(x-h,y-h),(x+h,y-h),(x+h,y-h*.55),(x-h,y-h*.55)],z,lit(c,.3))
    b.flat(q,z,base); b.i.paste(own.i,(0,0),ImageChops.multiply(hold(ring(R-1.2,96)),own.i.getchannel('A'))); b.glare([(*i,z) for i in q],((9.5,14),(15.2,16.6)),.3); return picture(b.i)
def chip(base,much,what,c,on=True):
    """One square of a wafer: its sign says what it is for, and the better it is, the more gold pads it has around it."""
    b=Parts(24,50,.4,1.08); X,Y,z=10.4,8.8,2.6; pad=GOLD if max(base)<200 else (150,84,30); c=c if on else dull(c); k=lit(c,-.66)
    b.box(-X,-Y,0,X,Y,z,base,.5); n=much+2
    for g in (-1,1):
        for i in range(n): x=(i-(n-1)/2)*(2*X-3)/n; y=(i-(n-1)/2)*(2*Y-3)/n; w=min(.8,8/n/2); b.flat([(x-w,g*(Y-1.9)),(x+w,g*(Y-1.9)),(x+w,g*(Y-.7)),(x-w,g*(Y-.7))],z,pad); b.flat([(g*(X-1.9),y-w),(g*(X-1.9),y+w),(g*(X-.7),y+w),(g*(X-.7),y-w)],z,pad)
    x,y=X-2.5,Y-2.5; box=lambda p,q,u,v,c:b.flat([(p,q),(u,q),(u,v),(p,v)],z,c); box(-x,-y,x,y,lit(c,-.35)); box(-x,-y,x-.5,y-.5,lit(c,.4)); box(-x+.5,-y+.5,x-.5,y-.5,c)
    if what=='p': b.flat([(-1.2,-5.2),(-5.4,1),(-1.2,1),(-3.2,5.4),(5.2,-1.6),(1,-1.6),(4.2,-5.2)],z,k)
    elif what=='c': box(-4.4,-4.4,4.4,4.4,k); box(-3.2,-3.2,3.2,3.2,c); box(-1.8,-1.8,1.8,1.8,k)
    elif what=='l': b.flat([(-3.6,-4.6),(3.2,0),(-3.6,4.6)],z,k); box(-6.4,-.7,-3,.7,k); box(2.4,-4.4,4,4.4,k); box(4,-.7,6.4,.7,k)
    elif what=='s': [box(*q,k) for q in ((-6,-4.4,-.6,.6),(.6,-4.4,6,-1.6),(.6,-.4,6,4.4),(-6,1.8,-.6,4.4))]
    else: [box(-6,v,6,v+1.5,k) for v in (-4.8,-2.1,.6,3.3)]
    b.glare([(-X,-Y,z),(X,-Y,z),(X,Y,z),(-X,Y,z)],((9.5,13.5),),.3); return picture(b.i)
GREEN,SKY=(96,220,112),(86,150,255)
CRYSTALS=dict(raw_crystal_chip=(0,GREEN),engraved_crystal_chip=(1,GREEN),engraved_lapotron_crystal_chip=(1,SKY),crystal_cpu=(2,GREEN),crystal_soc=(3,SKY))
def gem(b,z,r,h,c,cut=.42,lines=False):
    """Eight sides that slant up to a flat top."""
    ring=lambda a,h,e=cut:[(x*a*1.12,y*a*.92,z+h) for x,y in ((e-1,1),(-1,1-e),(-1,e-1),(e-1,-1),(1-e,-1),(1,e-1),(1,1-e),(1-e,1))]; o,m,t=ring(r*.86,0),ring(r,h*.4),ring(r*.64,h); f=(-.2,.12,.42,.22,.05,-.18,-.42,-.34)
    for p,q,d in ((o,m,-.3),(m,t,0)):
        for i in sorted(range(8),key=lambda i:p[i][1]+p[(i+1)%8][1]): n=(p[i][0]+p[(i+1)%8][0],p[i][1]+p[(i+1)%8][1],0); (d==0 or dot(n,b.see[2])>0) and b.face([p[i],p[(i+1)%8],q[(i+1)%8],q[i]],lit(c,f[i]+d))
    b.face(t,lit(c,.12)); b.edge([t[0],t[1],t[2],t[3]],lit(c,.75),.5); b.edge([m[7],m[0],m[1]],lit(c,.45),.4); u,v=r*.64*1.12,r*.64*.92
    if lines:
        k=lit(c,-.62); [b.wire([(x*g*u,y*g*v) for x,y in p],z+h,k,.8) or b.dot(g*p[-1][0]*u,g*p[-1][1]*v,z+h,.85,k) for g in (-1,1) for p in (((.3,0),(.8,0)),((0,.3),(0,.8)),((.2,-.2),(.56,-.6)),((-.2,-.2),(-.56,-.6)))]; w=2.1; b.flat([(-w,-w),(w,-w),(w,w),(-w,w)],z+h,k); w=1.1; b.flat([(-w,-w),(w,-w),(w,w),(-w,w)],z+h,WHITE)
    else: b.glare(t,((12,14.6),(15.6,16.6)),.5)
def crystal(n,c):
    """In the rock it grew in, cut and carved, then mounted as a processor and as a system."""
    b=Parts(24,46,(2.6,2.2,1.2,1.2)[n],1.12)
    if n==0:
        r=random.Random(4); b.box(-9,-7,0,9.4,7,2.6,(126,96,72),.3,3.4)
        for x,y,h,w in sorted(((-4.6,-2.6,6.4,3.4),(1.6,-3.4,9.6,4),(6.2,.6,5.4,2.8),(-2.2,2.4,7.4,3.6),(3.2,3.6,4.4,2.5),(-6.6,2.6,3.6,2.2)),key=lambda q:dot((q[0],q[1],0),b.see[2])):
            p=[(x+w*math.cos(k*TAU/6+.3),y+w*math.sin(k*TAU/6+.3)) for k in range(6)]; top=(x+.5,y,2.4+h+w*.8)
            for i in sorted(range(6),key=lambda i:dot((p[i][0]+p[(i+1)%6][0]-2*x,p[i][1]+p[(i+1)%6][1]-2*y,0),b.see[2])):
                u,v=p[i],p[(i+1)%6]; m=((u[0]+v[0])/2-x,(u[1]+v[1])/2-y,0); X=dot(m,b.see[0])/w; f=.3-.75*(X+.5)
                if dot(m,b.see[2])>0: b.face([(*u,2.4),(*v,2.4),(*v,h),(*u,h)],lit(c,f-.12))
                if dot(m,b.see[2])>-w*.5: b.face([(*u,h),(*v,h),top],lit(c,f+.28))
        return picture(b.i)
    if n==1: gem(b,0,10.6,5.4,c,lines=True); return picture(b.i)
    X,Y=(9.4,8.4) if n==2 else (10.6,9.4); m=(4,6)[n-2]
    b.box(-X,-Y,0,X,Y,2,DARK if n==2 else NAVY,.5,1.2)
    for i in range(m): p=(i-(m-1)/2)*(2*X-4)/m; q=(i-(m-1)/2)*(2*Y-4)/m; w=(.95,.62)[n-2]; [(b.flat([(p-w,g*(Y-1.7)),(p+w,g*(Y-1.7)),(p+w,g*(Y-.5)),(p-w,g*(Y-.5))],2,GOLD),b.flat([(g*(X-1.7),q-w),(g*(X-1.7),q+w),(g*(X-.5),q+w),(g*(X-.5),q-w)],2,GOLD)) for g in (-1,1)]
    gem(b,2,(6.2,7.4)[n-2],4.4,c,lines=n==3); return picture(b.i)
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
