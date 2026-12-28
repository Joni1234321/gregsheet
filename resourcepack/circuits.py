"""The circuits and the boards they are built on, 80 x 80 like the materials: boxes with a clean tone for each side.
The user found the flat squares there were, which filled the whole slot, too big, and picked these beside GregTech's own. They lean like GregTech's, so that they are not taken for plates."""
from materials import *
from tiers import LABEL,TIERS,shine
S=8; U=N*S/32; PIN,CASE=(240,194,84),(38,41,50)
GOLD,SILVER=(255,220,104),(206,212,220)
BROWN,GREEN,DARK=(140,92,56),(44,128,82),(56,62,76)   # the three boards there are
# the picture, the tiers of the processor, assembly, computer and mainframe, the colour of its board, its shape, what lies on its chip, how big its chip is, how far apart its wires are and how many layers its board has. In the order you can make them
CIRCUITS={'gtceu:item/%s_electronic_circuit':('LV MV',BROWN,'square','tubes',3.9,3.9,1),'gtceu:item/%s_integrated_circuit':('LV MV HV',BROWN,'square','dies',4.5,3.6,2),'gtceu:item/nand_chip':('ULV',GREEN,'square','dies',4.4,3.1,2),'gtceu:item/microchip_processor':('LV',GREEN,'square','dies',4.75,3.1,2),
    **{f'gtceu:item/{m}_processor':q for m,q in dict(micro=('MV HV EV IV',GREEN,'square','dies',5.1,3.1,2),nano=('HV EV IV LuV',DARK,'cross','ring',5.1,2.1,3),quantum=('EV IV LuV ZPM',DARK,'triangle','atom',5.45,1.7,3),crystal=('IV LuV ZPM UV',DARK,'hexagon','crystal',6.15,1.4,4),wetware=('LuV ZPM UV UHV',DARK,'star','brain',7.3,1.2,4)).items()},
    **{f'kubejs:item/circuits/theme/{m}/circuit/{m}_processor':q for m,q in dict(optical=('ZPM UV UHV UEV',DARK,'gem','lens',6.6,1.05,5),extradimensional=('UV UHV UEV MAX',DARK,'circle','portal',8.5,.95,5)).items()}}
# the boards they are made on: colour, the shape of the circuit, how far apart the wires are, how many layers and how many holes in the corners, which tell the square ones apart
BOARDS={**{f'gtceu:item/{n}':q for n,q in dict(resin=(BROWN,'square',2.5,1,0),phenolic=(BROWN,'square',2.5,1,2),plastic=(GREEN,'square',2.5,2,4),epoxy=(DARK,'cross',2.3,3,0),fiber_reinforced=(DARK,'triangle',2,3,0),multilayer_fiber_reinforced=(DARK,'hexagon',1.7,4,0),wetware=(DARK,'star',1.5,4,0)).items()},
    'kubejs:item/circuits/theme/optical/board/carbon_mesh_reinforced':(DARK,'gem',1.3,5,0),'kubejs:item/circuits/theme/extradimensional/board/null_infused':(DARK,'circle',1.15,5,0)}
def picture(i):
    """With the dark edge that items have."""
    o=Image.new('RGBA',i.size); o.paste((24,26,32,255),(0,0),i.getchannel('A').filter(ImageFilter.GaussianBlur(9.6)).point(lambda v:255*(v>10))); o.alpha_composite(i); return o.resize((N,N),Image.BOX)
class Boxes:
    """Boxes seen from a side and a height, in degrees: x goes right, y towards you and z up. They are drawn from the back to the front."""
    def __init__(s,turn,up,y,size): s.see=view(TAU/4+math.radians(turn),math.radians(up)); s.y,s.size=y,size*U; s.i=Image.new('RGBA',(N*S,N*S)); s.d=ImageDraw.Draw(s.i)
    def at(s,p): return N*S/2+dot(p,s.see[0])*s.size,N*S/2+s.y*U-dot(p,s.see[1])*s.size
    def face(s,p,c): s.d.polygon([s.at(q) for q in p],fill=c+(255,))
    def edge(s,p,c,w=.4): s.d.line([s.at(q) for q in p],fill=c+(255,),width=round(w*U),joint='curve')
    def tone(s,n): x,y,z=(dot(n,q) for q in s.see); f=-.52*x+.68*y+.52*z; return .1 if f>.62 else -.02 if f>.42 else -.2 if f>.1 else -.36 if f>-.25 else -.52
    def box(s,x,y,z,u,v,w,c,rim=.38,cut=0):
        """From one corner to the other; cut takes off its upright edges, and rim is how light the edge of its top is."""
        a=[(x+cut,y),(u-cut,y),(u,y+cut),(u,v-cut),(u-cut,v),(x+cut,v),(x,v-cut),(x,y+cut)] if cut else [(x,y),(u,y),(u,v),(x,v)]
        for (p,q),(r,t) in zip(a,a[1:]+a[:1]):
            m=math.hypot(t-q,r-p); n=((t-q)/m,(p-r)/m,0)
            if dot(n,s.see[2])>.01: s.face([(p,q,z),(r,t,z),(r,t,w),(p,q,w)],lit(c,s.tone(n)))
        s.face([(p,q,w) for p,q in a],lit(c,s.tone((0,0,1)))); b=[(min(max(p,x+.2),u-.2),min(max(q,y+.2),v-.2),w) for p,q in a]; rim and s.edge(b+b[:1],lit(c,rim))
    def dot(s,x,y,z,r,c): s.face([(x+r*math.cos(k*TAU/16),y+r*math.sin(k*TAU/16),z) for k in range(16)],c)
    def wire(s,p,z,c,w=.75):
        """Copper on a board through these points."""
        for (x,y),(u,v) in zip(p,p[1:]): l=math.hypot(u-x,v-y) or 1; a,b=(v-y)/l*w/2,(x-u)/l*w/2; s.face([(x+a,y+b,z),(u+a,v+b,z),(u-a,v-b,z),(x-a,y-b,z)],c)
        [s.dot(*q,z,w/2,c) for q in p[1:-1]]
def lid(b,k,y,z,R,c):
    """What lies on a chip shows how it is made: dies of silicon, a ring of carbon, an atom, a cut crystal, a brain, a lens with beams of light, a way to another world."""
    flat=lambda p,c:b.face([(u*R,y+v*R,z) for u,v in p],c); ring=lambda r,c,n=20:flat([(r*math.cos(i*TAU/n),r*math.sin(i*TAU/n)) for i in range(n)],c); line=lambda p,c,w:b.edge([(u*R,y+v*R,z) for u,v in p],c,w); dark=lit(c,-.78)
    flat(((-1,-1),(1,-1),(1,1),(-1,1)),dark)
    if k=='dies': [flat(((u,v),(u+.8,v),(u+.8,v+.8),(u,v+.8)),lit(c,.3) if u==v else c) for u in (-.9,.1) for v in (-.9,.1)]
    if k=='ring': ring(.98,c,6); ring(.62,dark,6); ring(.34,lit(c,.5),6)
    if k=='atom':
        for g in (1,-1): line([(.7*math.cos(i*TAU/28)-g*.3*math.sin(i*TAU/28),g*.7*math.cos(i*TAU/28)+.3*math.sin(i*TAU/28)) for i in range(29)],c,.62)
        ring(.3,lit(c,.65))
    if k=='crystal':
        cut=lambda a,e,h:[(x*a*R,y+v*a*R,z+h*R) for x,v in ((e-1,-1),(1-e,-1),(1,e-1),(1,1-e),(1-e,1),(e-1,1),(-1,1-e),(-1,e-1))]; o,m=cut(.96,.42,0),cut(.5,.34,.2)
        for i,d in enumerate((.35,-.1,-.3,-.42,-.55,-.3,.1,.6)): b.face([o[i],o[(i+1)%8],m[(i+1)%8],m[i]],lit(c,d))
        b.face(m,lit(c,.3)); b.edge([m[6],m[7],m[0],m[1]],WHITE,.35)
    if k=='brain':
        for g in (-1,1): flat([(g*(.06+.86*abs(math.sin(i*TAU/36))**.75),-.92*math.cos(i*TAU/36)) for i in range(19)],lit(c,.22 if g<0 else .08)); [line(((g*.2,v),(g*.42,v+.13),(g*.66,v-.06)),lit(c,-.42),.5) for v in (-.42,.02,.46)]
    if k=='lens': [line(((-g*.95,-.95),(g*.95,.95)),lit(c,-.15),.5) for g in (-1,1)]; ring(.74,lit(c,-.15)); ring(.6,lit(c,.45)); ring(.3,WHITE)
    if k=='portal':
        for i in range(24): p,q=i*TAU/24,(i+1.15)*TAU/24; flat([(r*math.cos(e+t),r*math.sin(e+t)) for e,r,t in ((p,.98,0),(q,.98,0),(q,.5,.8),(p,.5,.8))],lit(c,.5) if i//2%2 else lit(c,-.15))
        ring(.4,dark); ring(.18,WHITE)
def outline(k,R):
    """The corners of a board, and its sides with contacts: which way each looks, how far out it is, how wide its row of contacts is and how far that is off the middle."""
    turn=lambda n,r,a=0:[(r*math.cos(a+i*TAU/n),r*math.sin(a+i*TAU/n)) for i in range(n)]
    if k=='cross': a=R*.52; return [((x,y),(-y,x),(-x,-y),(y,-x))[i] for i in range(4) for x,y in ((-a,-R),(a,-R),(a,-a))],[(x,y,R,a*1.8,0) for x,y in ((0,1),(0,-1),(1,0),(-1,0))]
    if k=='circle': return turn(28,R*.92),[(x,y,R*.91,R*.48,0) for x,y in turn(8,1,TAU/16)]
    if k=='star': return [(x*r,y*r) for i,(x,y) in enumerate(turn(16,R,TAU/16)) for r in (1.08 if i%2 else .8,)],[(x,y,R,R*.36,0) for x,y in turn(8,1)]
    p,wide={'square':([(x*R*.9,y*R*.9) for x,y in ((-1,-1),(1,-1),(1,1),(-1,1))],.56),'hexagon':(turn(6,R*1.04),.86),'gem':([(x*R,y*R) for x,y in ((-.65,-.82),(.65,-.82),(1.12,-.16),(0,1.1),(-1.12,-.16))],.74),'triangle':([(x*R,y*R) for x,y in ((0,-1.21),(1.047,.605),(-1.047,.605))],.66)}[k]; sides=[]
    for (x,y),(u,v) in zip(p,p[1:]+p[:1]): l=math.hypot(u-x,v-y); m,n=(v-y)/l,(x-u)/l; sides.append((m,n,m*x+n*y,l*wide,(y+v)/2*m-(x+u)/2*n))
    return p,sides
# boards with their chip on already, from which circuits are made: the board each is and what lies on its chip. They have no tier yet, so the chip is grey
UNITS={'gtceu:item/neuro_processing_unit':('gtceu:item/wetware','brain'),'kubejs:item/circuits/theme/optical/board/optical_processing_unit':('kubejs:item/circuits/theme/optical/board/carbon_mesh_reinforced','lens'),'kubejs:item/circuits/theme/extradimensional/board/extradimensional_processing_unit':('kubejs:item/circuits/theme/extradimensional/board/null_infused','portal')}
THICK=(1.5,1.2,.94,.77,.68)   # of a layer, by how many there are
def slab(b,p,layers,c,field,rim=None):
    """A board with these corners, every other layer darker. Its edge is thin and light, or wider in the colour rim."""
    th=THICK[layers-1]; z=layers*th
    for i in range(layers):
        for (x,y),(u,v) in sorted(zip(p,p[1:]+p[:1]),key=lambda e:dot((e[0][0]+e[1][0],e[0][1]+e[1][1],0),b.see[2])): m=math.hypot(u-x,v-y); n=((v-y)/m,(x-u)/m,0); dot(n,b.see[2])>.01 and b.face([(x,y,i*th),(u,v,i*th),(u,v,(i+1)*th),(x,y,(i+1)*th)],lit(c if (layers-1-i)%2==0 else lit(c,-.45),b.tone(n)))
    b.face([(x,y,z) for x,y in p],rim or lit(c,.38)); h=1-(1.35 if rim else .72)/max(abs(y) for _,y in p); b.face([(x*h,y*h,z) for x,y in p],field); return z
REACH=(.3,.3,.4,.5,.6,.72,.85)   # how far along the wires the colour gets from ULV to LuV; after that all the way
def run(b,p,z,w,q,part):
    """A gold wire from a contact to the chip, whose end at the chip is in the colour q."""
    b.wire(p,z,GOLD,w); p=p[::-1]; left=part*sum(math.dist(u,v) for u,v in zip(p,p[1:])); o=p[:1]
    for u,v in zip(p,p[1:]): l=math.dist(u,v); f=min(1,left/(l or 1)); left-=l; f>0 and o.append((u[0]+(v[0]-u[0])*f,u[1]+(v[1]-u[1])*f))
    part and b.wire(o,z,q,w)
def wires(b,k,sides,z,s,pitch,q=None,part=0):
    """From the contacts on its sides to a chip as wide as s: those in the middle of a side run into it, those beside it end in dots, before they meet those of the next side."""
    line=pitch*.42; w=min(.9,pitch*.33)
    for m,n,far,wide,off in sides:
        many=max(1,int(wide/pitch)); at=lambda a,o:(m*a-n*o,n*a+m*o); a=far-1; free=lambda e,o:far-e<min(l-u*at(e,o)[0]-v*at(e,o)[1] for u,v,l,*_ in sides if (u,v)!=(m,n))+pitch*.35
        for i in range(many):
            o=(i-(many-1)/2)*pitch+off; g=abs(o)-s*.4
            if g<=s*.02 or many==1: run(b,[at(a,o),at(max(abs(o)*.2,s*.3),min(max(o,-s*.4),s*.4))],z,line,q,part)
            else:
                beside=g>s*.2; e=max(0 if beside else s*.56,a-1.6-g*.9)
                while k in ('square','hexagon','gem','triangle') and beside and e<a and not free(e,o): e+=.1
                if beside and e>a-.7: continue   # no room for it in this corner
                if e<a: run(b,[at(a,o),at(e,o)],z,line,q,part); beside and b.dot(*at(e,o),z,line*.85,q or GOLD)
            b.face([(*at(a+u,o+v),z) for u,v in ((-.75,-w),(.45,-w),(.45,w),(-.75,w))],PIN)
def middle(b): x,y,u,v=b.i.getbbox(); o=Image.new('RGBA',b.i.size); o.paste(b.i.crop((x,y,u,v)),((o.width-u+x)//2,(o.height-v+y)//2)); return picture(o)
def circuit(c,q,step,shape,k,s,pitch,layers,n):
    """The colour of its chip, q, is that of the tier's label. From there it runs into the gold wires, further with every tier n, and from ZPM on they are all in it: the user liked how clear those were, and picked this for the others, with a darker edge in the colour too (as bright as the chip it made the early ones louder than the late ones), over colour on the whole wires, the contacts or a patch. The shape says how it is made (the user's idea): what is made by hand has vacuum tubes and what is made of silicon dies, both on a plain board with loose parts; after that every way has a board of its own.
    The board, c, was in the colour of the tier's machines, until the user found that so many colours told nothing: brown for the first ones, green for silicon and dark after that, picked over one green or one dark board for all.
    A processor, assembly, computer and mainframe are the same board, bigger each time. As in real life, the later it comes the bigger its chip, the finer its wires and the more layers its board."""
    b=Boxes(-24,56,.2,1.17); field=lit(c,-.3); part,rim=(1,None) if n>6 else (REACH[n],mix(q,(24,28,36),.4))
    if shape=='square': loose(b,c,q,step,k,s,pitch,layers,field,part,rim); return picture(b.i)
    p,sides=outline(shape,(7.6,8.5,9.5,10.5)[step]); r=s/2; z=slab(b,p,layers,c,field,rim); wires(b,shape,sides,z,s,pitch,q,part)
    b.box(-r,-r,z,r,r,z+1.3,CASE,.25); lid(b,k,0,z+1.3,r-max(.55,s*.1),q); return middle(b)
def loose(b,c,q,step,k,s,pitch,layers,field,part,rim):
    """A plain board with contacts along its front, few thick wires and loose parts: capacitors, resistors and little chips."""
    x=(7.4,8.2,9.1,10)[step]; y=x*.9; th=THICK[layers-1]; z=layers*th; m=int((x-1.5)/pitch); pitch=(x-1.6)/m; line=1.35; e=1.35 if rim else .75
    for i in range(layers): b.box(-x,-y,i*th,x,y,(i+1)*th,c if (layers-1-i)%2==0 else lit(c,-.45),.38*(i==layers-1),1.3)
    if rim: b.face([(-x+1.3,-y,z),(x-1.3,-y,z),(x,-y+1.3,z),(x,y-1.3,z),(x-1.3,y,z),(-x+1.3,y,z),(-x,y-1.3,z),(-x,-y+1.3,z)],rim)
    b.face([(-x+1.7,-y+e,z),(x-1.7,-y+e,z),(x-e,-y+1.7,z),(x-e,y-1.7,z),(x-1.7,y-e,z),(-x+1.7,y-e,z),(-x+e,y-1.7,z),(-x+e,-y+1.7,z)],field)
    back=(0,2.7,3,3.2)[step]; cy=(back-2.5)/2+.1*(step>0); top,front=cy-s/2,cy+s/2; far=-y+back/2+.35; B=max(far,-y+2.1); up=-y+back+.2 if step else -y+1.35
    for i in range(-m,m+1): b.box(i*pitch-1,y-2.2,z,i*pitch+1,y-.6,z+.12,PIN,.45)
    run(b,[(0,y-2.2),(0,front-.5)],z,line,q,part); up<top-.4 and run(b,[(0,up),(0,top+.4)],z,line,q,part); step or b.dot(0,up,z,line*.95,GOLD)
    for g in (-1,1): v=front-.45-pitch*.35; e=min(.9,pitch-s/2); run(b,[(g*pitch,y-2.2),(g*pitch,v+e),(g*(pitch-e),v),(g*(s/2-.5),v)],z,line,q,part)   # around the corner into its sides
    things=[(0,cy,'chip')]+[(0,far,'dip')]*(step>0)
    if m>1:
        for a in (-2*pitch,2*pitch): dip=step>1 and a>0; v=B+.3 if dip else B+.5+1.1*(step>1); run(b,[(a,y-2.2),(a,v)],z,line,q,part); things.append((min(a,x-3),B,'dip') if dip else (a,v,'cap')); (a>0 or step==3) and things.append((a,(v+y-2.2)/2+.3,'res'))
        if step==3: things.append((-x+5.6,B+.1,'cap'))
    elif step or k=='dies': things.append((x-2.3,B+.2,'cap'))
    for u,v,n in sorted(things,key=lambda p:dot((p[0],p[1],0),b.see[2])):
        if n=='cap': b.box(u-1.15,v-1.15,z,u+1.15,v+1.15,z+2.4,(66,72,86),.3,.63); b.dot(u,v,z+2.4,.7,SILVER)
        elif n=='res': b.box(u-.75,v-1.35,z,u+.75,v+1.35,z+1,(222,180,128),.4,.3); [b.face([(u-.75,v+d-.22,z+1),(u+.75,v+d-.22,z+1),(u+.75,v+d+.22,z+1),(u-.75,v+d+.22,z+1)],i) for d,i in ((-.5,(176,52,40)),(.4,(60,50,44)))]
        elif n=='dip': [b.box(u+i-.25,v-1.55,z,u+i+.25,v+1.55,z+.4,SILVER,.35) for i in (-1.25,0,1.25)]; b.box(u-2.2,v-1.05,z,u+2.2,v+1.05,z+1.3,CASE,.3)
        elif k=='tubes':   # glass on a foot, with a wire that glows
            for u in (-1.9,1.9) if step else (0,):
                b.box(u-1.7,cy-1.7,z,u+1.7,cy+1.7,z+.9,CASE,.25,.5); b.box(u-1.35,cy-1.35,z+.9,u+1.35,cy+1.35,z+5.2,(170,190,204),.55,.6); X,Y=b.at((u,cy,z+2.9)); w=b.size
                b.d.rounded_rectangle((X-w*.75,Y-w*1.25,X+w*.75,Y+w*1.35),w*.6,fill=lit(q,-.1)+(255,)); b.d.rounded_rectangle((X-w*.35,Y-w*.85,X+w*.35,Y+w*.95),w*.3,fill=(255,240,190,255))
        else: r=s/2; b.box(-r,cy-r,z,r,cy+r,z+1.6,CASE,.25); lid(b,k,cy,z+1.6,r-.7,q)
def universal(c,q):
    """What stands for any circuit of its tier has none of their shapes: a chip on its legs."""
    b=Boxes(-45,40,1,1.24); r=6.25
    for a in (-4.6,-2.3,0,2.3,4.6): [b.box(*p,PIN,.3) for p in ((-r-2,a-.6,0,-r,a+.6,.6),(a-.6,-r-2,0,a+.6,-r,.6),(r,a-.6,0,r+2,a+.6,.6),(a-.6,r,0,a+.6,r+2,.6))]
    b.box(-r,-r,0,r,r,1.6,c); b.box(-4,-4,1.6,4,4,3.4,CASE,.2); r=2.64; b.face([(-r,-r,3.4),(r,-r,3.4),(r,r,3.4),(-r,r,3.4)],q); r-=.2
    b.edge([(-r,r,3.4),(-r,-r,3.4),(r,-r,3.4)],lit(q,.5),.45); b.edge([(r,.2-r,3.4),(r,r,3.4),(.2-r,r,3.4)],lit(q,-.32)); return picture(b.i)
def board(c,k,pitch,layers,holes,printed,unit=None):
    """A board has the shape and the colour of the circuits made on it, so a blank one already tells what it is for. Printed, it has its wires and the place of the chip; a unit has the chip too."""
    b=Boxes(-24,56,.2,1.17); p,sides=outline(k,9); z=slab(b,p,layers,c,c); r=2.5; at=[(-r,-r,z),(r,-r,z),(r,r,z),(-r,r,z)]
    if printed: wires(b,k,sides,z,2*r,pitch); b.face(at,lit(c,-.4)); b.edge(at+at[:2],GOLD,.75)
    if unit: r=3.2; b.box(-r,-r,z,r,r,z+1.3,CASE,.25); lid(b,unit,0,z+1.3,r-.55,(128,136,150))
    for x,y in ((-6.6,-6.6),(6.6,6.6),(6.6,-6.6),(-6.6,6.6))[:holes]: b.dot(x,y,z,1.25,PIN); b.dot(x,y,z,.7,(24,26,32))
    return middle(b)
LIT='abcdef bc abdeg abcdg bcfg acdfg acdefg abc abcdefg abcdfg'.split()   # the strips of each digit: a on top, then round to f, and g in the middle
def display(n):
    """A programmed circuit is GregTech's little display, only sharper and with a bigger number: the user liked that far more than a number on a coloured square. The strips that are off show faintly.
    One green for all: 9 in 10 recipes with a circuit take 1 to 9, so a colour for the tens told nothing."""
    i=Image.new('RGBA',(N*S,N*S)); d=ImageDraw.Draw(i); case,frame,dark,on=(101,145,160),(206,220,231),(27,29,30),(166,226,46); face=lambda p,c:d.polygon([(x*U,y*U) for x,y in p],fill=c); box=lambda x,y,u,v,c:d.rectangle((x*U,y*U,u*U-1,v*U-1),fill=c)
    for x in (6.95,13.15,19.35): box(x,25.2,x+2.7,30.2,(232,180,84)); box(x+1.6,25.2,x+2.7,30.2,lit((232,180,84),-.5)); box(x,25.8,x+2.7,26.7,lit((232,180,84),-.6))
    face(((2.4,6.6),(5.1,4.1),(29.3,4.1),(26.6,6.6)),lit(case,-.18)); face(((26.6,6.6),(29.3,4.1),(29.3,23.3),(26.6,25.8)),lit(case,-.45))   # its top and side, then the front from the outside in
    for q in ((2.4,6.6,26.6,25.8,case),(2.4,6.6,26.6,7.1,lit(case,.42)),(2.4,6.6,2.9,25.8,lit(case,.3)),(3.3,7.5,25.7,24.9,frame),(3.3,7.5,25.7,8.05,WHITE),(3.3,7.5,3.85,24.9,WHITE),(3.3,24.35,25.7,24.9,lit(frame,-.22)),(25.15,8,25.7,24.9,lit(frame,-.22)),(4,8.2,25,24.2,dark),(4,8.2,25,8.9,(12,13,14)),(4,8.2,4.7,24.2,(12,13,14))): box(*q)
    w,h,t,g=8.6,13.2,2.3,.3; r=t/2; across=lambda y:((r+g,y),(t+g,y-r),(w-t-g,y-r),(w-r-g,y),(w-t-g,y+r),(t+g,y+r)); down=lambda x,y,v:((x,y+g),(x+r,y+r+g),(x+r,v-r-g),(x,v-g),(x-r,v-r-g),(x-r,y+r+g))
    for x,q in zip((5.35,15.55),f'{n:2d}'):
        for k,p in dict(a=across(r),b=down(w-r,r,h/2),c=down(w-r,h/2,h-r),d=across(h-r),e=down(r,h/2,h-r),f=down(r,r,h/2),g=across(h/2)).items(): face([(x+a,9.85+b) for a,b in p],on if q!=' ' and k in LIT[int(q)] else mix(dark,on,.16))
    return picture(i)
def place(p):
    """Monifactory itself makes the last two families and the universal circuits; the vacuum tube is no board and keeps its picture."""
    for n,(l,c,*how) in CIRCUITS.items():
        for m,t in enumerate(l.split()):
            f=n%('basic','good','advanced')[m] if '%' in n else n+('','_assembly','_computer','_mainframe')[m]
            i=circuit(c,shine(LABEL[t]),m,*how,TIERS.index(t))
            if n[0]=='k' and m==3: p.put(f+'_base',i); p.put(f+'_lights',clear)
            else: p.put(f,i)
    for t in TIERS[:11]: p.put(f'kubejs:item/circuits/universal/{t.lower()}_universal_circuit',universal(p.hull(t),shine(LABEL[t])))
    for n,how in BOARDS.items():
        for q in ('','_printed'): p.put(f'{n}{q}_circuit_board',board(*how,q!=''))
    for n,(b,on) in UNITS.items(): p.put(n,board(*BOARDS[b],True,on))
    p.put('kubejs:item/circuits/theme/optical/board/optical_processing_unit_overlay',clear)
    for n in range(33): p.put(f'gtceu:item/programmed_circuit/{n+1}',display(n))   # GregTech's file 1 is circuit 0
