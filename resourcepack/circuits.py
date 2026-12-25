"""The circuits and the boards they are built on, 80 x 80 like the materials: boxes with a clean tone for each side.
The user found the flat squares there were, which filled the whole slot, too big, and picked these from five versions beside GregTech's own: every step of a circuit has a shape of its own (a chip, a board with two, a case, a cabinet), and the boards lean like GregTech's, so that they are not taken for plates."""
from materials import *
from tiers import TIERS,shine
S=8; U=N*S/32; PIN,CASE=(240,194,84),(38,41,50)
# the picture, the tiers of the processor, assembly, computer and mainframe, and the colour of the chips
CIRCUITS={'gtceu:item/nand_chip':('ULV',(120,126,138)),'gtceu:item/microchip_processor':('LV',(170,206,70)),'gtceu:item/%s_electronic_circuit':('LV MV',(150,98,52)),'gtceu:item/%s_integrated_circuit':('LV MV HV',(82,88,98)),
    **{f'gtceu:item/{m}_processor':q for m,q in dict(micro=('MV HV EV IV',(38,150,96)),nano=('HV EV IV LuV',(48,120,220)),quantum=('EV IV LuV ZPM',(150,70,220)),crystal=('IV LuV ZPM UV',(80,226,232)),wetware=('LuV ZPM UV UHV',(236,120,150))).items()},
    **{f'kubejs:item/circuits/theme/{m}/circuit/{m}_processor':q for m,q in dict(optical=('ZPM UV UHV UEV',(255,196,60)),extradimensional=('UV UHV UEV MAX',(236,70,236))).items()}}
BOARDS=dict(resin=(150,112,60),phenolic=(150,98,52),plastic=(206,212,218),epoxy=(222,178,110),fiber_reinforced=(62,176,84),multilayer_fiber_reinforced=(120,104,56),wetware=(84,96,206))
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
    def chip(s,x,y,z,w,h,c):
        """A square chip: dark, with a lid in the colour of its family."""
        r=w/2; s.box(x-r,y-r,z,x+r,y+r,z+h,CASE,.2); r*=.66; q=z+h; s.face([(x-r,y-r,q),(x+r,y-r,q),(x+r,y+r,q),(x-r,y+r,q)],c); r-=.2
        s.edge([(x-r,y+r,q),(x-r,y-r,q),(x+r,y-r,q)],lit(c,.5),.45); s.edge([(x+r,y-r+.2,q),(x+r,y+r,q),(x-r+.2,y+r,q)],lit(c,-.32))
def circuit(c,t,q,step,chip):
    """The colour of its tier c, since circuits of one tier can replace each other, and chips in that of their family: a processor, assembly, computer or mainframe. From ZPM on its lines and lamps glow in the colour of the tier's label, q."""
    line=lit(c,.4) if TIERS.index(t)<7 else shine(q)
    if step==0:   # one chip on its legs
        b=Boxes(-45,40,1,1.24); r=6.25
        for k in range(-2,3): a=k*2.3; [b.box(*p,PIN,.3) for p in ((-r-2,a-.6,0,-r,a+.6,.6),(a-.6,-r-2,0,a+.6,-r,.6),(r,a-.6,0,r+2,a+.6,.6),(a-.6,r,0,a+.6,r+2,.6))]
        b.box(-r,-r,0,r,r,1.6,c); b.chip(0,0,1.6,8,1.8,chip)
    elif step==1:   # a board with two, and pins along its front
        b=Boxes(-45,40,1,1.18); b.box(-10,-6.75,0,10,6.75,1.3,c); [b.wire([(-9.2,k),(9.2,k)],1.3,line,.7) for k in (-3,0,3)]
        [b.chip(k,0,1.3,7.2,2,chip) for k in (-4.8,4.8)]; [b.box(k-.8,4.85,1.3,k+.8,6.15,2.4,PIN,.4) for k in (-7,-3.4,3.4,7)]
    else:   # a flat case with a chip on top, and a cabinet full of them
        tall=step==3; x,y,z=(6.25,5.75,18.5) if tall else (8,7,7.5); b=Boxes(-45,28 if tall else 34,9.9 if tall else 4.1,1.13 if tall else 1.2); b.box(-x,-y,0,x,y,z,c)
        front=lambda l,o,r,u,c:b.face([(l,y,o),(r,y,o),(r,y,u),(l,y,u)],c); front(1.2-x,1.3,x-1.2,z-1.3,(34,37,45))
        for k in range(5 if tall else 2):
            o=2.6+k*2.95 if tall else 2.4+k*2.2; u=o+(1.6 if tall else 1.1); lamp=WHITE if k%2 else line
            if tall: front(2.1-x,o,1.6,u,chip); b.edge([(2.1-x,y,u-.1),(1.6,y,u-.1)],lit(chip,.5),.35); front(2.8,o,4.2,u,lamp)
            else: [front(a,o,a+2,u,chip) for a in (-5.8,-2.8,.2)]; front(4,o,5.6,u,lamp)
        for a in (-3.6,-1.2,1.2) if tall else (-4.8,-2.4,0,2.4): b.face([(x,a,2),(x,a+1.2,2),(x,a+1.2,z-2),(x,a,z-2)],lit(c,-.68))   # slots for air
        b.chip(0,0,z,6 if tall else 8.4,1.1,chip)
    return picture(b.i)
def board(c,n,printed):
    """Every step up has more lines, and a layer more every second step. Copper is darker on a light board, where gold is lost."""
    b=Boxes(-24,54,.4,1.17); z=1+n//2; x,y=10,8.5; c_=(130,244,234) if n>5 else (178,98,24) if sum(c)>520 else (255,214,96)
    for k in range(z): b.box(-x,-y,k,x,y,k+1,c if (z-1-k)%2==0 else lit(c,-.45),.38*(k==z-1),1.6)
    for m,much,far,wide in ((0,min(4,2+n//3),x-1.5,3.2),(1,(0,2,2,3,3,4,4)[n],y-1.5,2.8)) if printed else ():   # from the place of the chip to the sides, then to the front and back
        for k in range(much):
            a=(k-(much-1)/2)*1.35; e=a/1.35*wide; o=3.4; u=min(far,o+abs(e-a))
            for q in (-1,1): p=[(q*2.8,a),(q*o,a),(q*u,e),(q*far,e)]; p=[v[::-1] for v in p] if m else p; b.wire(p,z,c_); b.dot(*p[-1],z,.85,c_)
    if printed: r=2.7; b.edge([(-r,-r,z),(r,-r,z),(r,r,z),(-r,r,z),(-r,-r,z),(r,-r,z)],c_,.8)
    return picture(b.i)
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
