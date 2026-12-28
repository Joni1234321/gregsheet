"""The casings of multiblocks, which get better with their tier as those of machines do. The user picked all of this from pictures beside GregTech's own: the metal of the machine casing of that tier, a heavy edge around an assembled multiblock, and for what does something a painted inside in a frame that gets heavier.
In an assembled multiblock a casing has only the edges named in on, and C is where four of them leave a corner open. The corners of a wall are those of a loose casing (LDLib takes them from its picture), so whatever is at an edge must be on the loose one too."""
import re
from files import P,at
from tiers import *
from insides import wheel,flame,glow,box,vcyl,lump
import insides
STEEL2,DARK2=(150,156,168),(74,80,92)
# the two colours of each casing. The user found one colour for all of it a downgrade from GregTech, whose bronze has gold around brown bricks. PAIRS: the metal of the edge, and the inside.
PAIRS=dict(bronze_plated_bricks=((190,138,68),(126,82,60)),solid_steel=((138,130,120),(74,75,80)),frost_proof=((214,228,236),(112,172,204)),clean_stainless_steel=((118,126,146),(196,197,212)),inert_ptfe=((138,130,120),(52,54,60)),stainless_evaporation=((204,112,70),(196,197,211)),
    stable_titanium=((104,88,130),(186,148,198)),robust_tungstensteel=((168,180,200),(92,108,146)),blank=((128,132,140),(190,194,196)),high_temperature_smelting=((158,98,70),(56,56,58)),industrial_steam=((140,84,54),(214,166,90)),large_scale_assembling=((84,84,112),(146,146,172)),
    laser_safe_engraving=((132,78,114),(92,2,32)),nonconducting=((188,180,162),(72,72,76)),stress_proof=((118,118,120),(48,58,80)))
# and those with one strong colour: only the blocks on the corners and the straps are of the second metal, or a loose casing and a controller, of which the edge is almost all one sees, would lose their colour
STRONG=dict(heatproof=((196,188,132),(96,140,108)),sturdy_hsse=((196,164,98),(98,84,124)),sturdy_hsse_green=((196,164,98),(64,112,70)),palladium_substation=((122,118,136),(214,164,204)),atomic=((128,132,150),(66,42,84)),corrosion_proof=((190,162,96),(94,92,70)),
    reaction_safe_mixing=((150,160,172),(52,80,116)),secure_maceration=((150,160,172),(32,68,112)),shock_proof_cutting=((128,128,134),(158,42,42)),sifter=((178,192,180),(30,124,80)),vibration_safe=((74,80,80),(44,122,82)),watertight=((190,146,84),(40,74,82)))
INSIDE={n:i for n,(e,i) in (PAIRS|STRONG).items()}
def rim(c):
    """The two metals of the edge around a casing that is c inside: its bars, and its corners and straps. A casing without a pair of its own gets steel with a hint of its colour."""
    return next(((e,e) for e,i in PAIRS.values() if i==c),None) or (lit(c,-.2),next((e for e,i in STRONG.values() if i==c),None) or mix(STEEL2,c,.25))
def side(x,y,on):
    """How far a pixel is from the outside of the wall, and on which side."""
    h,v=(x,'L') if x<16 else (31-x,'R'),(y,'T') if y<16 else (31-y,'B')
    return max(h,v) if on=='C' else min([q for q in (h,v) if q[1] in on],default=(99,''))
ROOM=[(x,y) for y in range(32) for x in range(32)]
def tone(i,x,y,f): i.putpixel((x,y),lit(i.getpixel((x,y))[:3],f)+(255,))
EDGE=(5,5,5,5,6,6,6,6,6)   # how wide the edge is at each tier
def frame(i,m,n,on=ALL,q=None):
    """The edge, in the two metals of rim(): riveted strips up to MV, a polished one, from EV a raised frame, and from ZPM lines that glow in the colour of the tier's label q. Straps hold it where two blocks of an assembled multiblock meet, and a block sits on each corner."""
    c,k=m; w=EDGE[n]; o=skin(c,.24,.05,on); high=(.10,.10,.10,.15,.17,.17,.17,.17,.17)[n]
    for x,y in ROOM:
        e,s=side(x,y,on)
        if e<2: i.putpixel((x,y),o.getpixel((x,y)))
        elif e<w: i.putpixel((x,y),lit(c,high-(.03*(e-2) if n>2 else 0)+(.05 if s in 'LT' else -.03))+(255,))
        elif e==w: i.putpixel((x,y),lit(c,-.42 if s in 'LT' or n<3 else .3)+(255,))
        elif e==w+1: tone(i,x,y,(.16 if s in 'LT' else 0) if n<3 else -.22 if s in 'LT' else 0)
    for x,y in ROOM:   # straps
        e,s=side(x,y,on); a=x if s in ('T','B') else y; a=min(a,31-a)
        if on in ('LR','TB') and e<=w and a<3: i.putpixel((x,y),lit(k,-.45 if a==2 and (x if s in ('T','B') else y)<16 else .5 if a==2 else -.35 if e==w and s in 'LT' or e==0 and s in 'RB' else .5 if e==0 else high+.16)+(255,))
    more=((15,),(15,),(9,21),(9,15,21),(8,22),(8,15,22),(8,15,22))[n] if n<7 else ()   # bolts along the edge
    for s,at in (('L',lambda v:(2,v)),('R',lambda v:(28,v)),('T',lambda v:(v,2)),('B',lambda v:(v,28))):
        if s in on: [bolt(i,*at(v),c) for v in more if on!=ALL or v==15]
    if n>6:
        for x,y in ROOM:
            e,s=side(x,y,on); a=x if s in ('T','B') else y
            if s and (n>7 or s in 'TB') and e in (3,4) and (on in ('LR','TB') and 3<=a<=28 or 11<=a<=20): i.putpixel((x,y),(shine(q) if e==3 else lit(c,-.3))+(255,))
    [cap(i,k,n,x,y,q) for x,a in ((0,'L'),(29-w,'R')) for y,b in ((0,'T'),(29-w,'B')) if a in on and b in on]
    return i
def cap(i,c,n,x,y,q=None):
    """The block on a corner of the edge, a little wider than the bars that end at it, as on GregTech's own casings (the user wanted it instead of one long bar): with a bolt up to MV, polished, raised, and from ZPM with a light in it."""
    d=ImageDraw.Draw(i); w=EDGE[n]+2; f=lit(c,.2 if n<3 else .26)
    d.rectangle((x-1,y-1,x+w+1,y+w+1),fill=lit(c,-.55)); d.rectangle((x,y,x+w,y+w),fill=f); d.line((x,y,x+w,y),fill=lit(c,.6)); d.line((x,y,x,y+w),fill=lit(c,.5)); d.line((x+1,y+w,x+w,y+w),fill=lit(c,-.28)); d.line((x+w,y+1,x+w,y+w),fill=lit(c,-.2))
    if n<3: bolt(i,x+w//2,y+w//2,c)
    elif n==3: [d.point((x+u,y+w-u+k),fill=lit(c,.5)) for u in range(1,w) for k in (0,1) if 0<w-u+k<w]
    elif n<6: d.rectangle((x+2,y+2,x+w-2,y+w-2),fill=lit(c,.36 if n==4 else .1)); d.line((x+2,y+w-2,x+w-2,y+w-2),fill=lit(c,-.1)); d.line((x+w-2,y+2,x+w-2,y+w-2),fill=lit(c,-.05)); d.line((x+2,y+2,x+w-2,y+2),fill=lit(c,.65)); d.line((x+2,y+2,x+2,y+w-2),fill=lit(c,.55))
    else: d.rectangle((x+2,y+2,x+w-2,y+w-2),fill=lit(c,-.35)); d.rectangle((x+3,y+3,x+w-2,y+w-2),fill=lit(c,.42)); d.rectangle((x+3,y+3,x+w-3,y+w-3),fill=shine(q) if n>6 and q else lit(c,.3))
def metal(i,n,on):
    """The metal of the machines of that tier (surface() in tiers.py), so that it runs on from block to block: plates, rivets, polished steel, slats, armour and quilting."""
    r=random.Random(5); spot={(x,y):r.uniform(-1,1) for x in range(11) for y in range(11)}; inner=EDGE[n]+1
    for x,y in ROOM:
        f=(.6*r.uniform(-1,1)+.5*spot[x//3,y//3])*.045 if n<3 else 0; e=side(x,y,on)[0]
        if e<inner: continue
        if n==0: v,u=y%8,(x+8*(y//8%2))%16; f=-.32 if v==7 or u==15 else .22 if v==0 or u==0 else f
        if n in (1,2):
            v=(y+16*(x<16))%32 if n==1 else y%16; f=-.3 if x%16==15 or v==15 else .16 if x%16==0 or v==(16 if n==1 else 0) else f
            at=lambda x,y:x%16 in (2,12) and y%8 in (4,) if n==1 else x%16 in (2,12) and y%16 in (2,7,12) or x%16==7 and y%16 in (2,12); f=.42 if at(x,y) else -.3 if at(x-1,y-1) else f
        elif n==3: f={4:.14,5:.3,6:.34,7:.34,8:.3,9:.14,13:.2,14:.2}.get((x+y+9)%32,0)
        elif n==4: v=y%8; f=.45 if v==4 and x%16 in (2,13) else (.36,.16,.08,.04,0,-.06,-.14,-.46)[v]
        elif n==5: u,v=x%8,y%8; f=-.46 if 0 in (u,v) or e<8 else .44 if u+v<4 and 1 in (u,v) else .26 if 1 in (u,v) else -.24 if 7 in (u,v) else .07
        elif n==6: a,b=(x+y+9)%16,(x-y+8)%16; f=-.28 if 0 in (a,b) else .5 if a==1 or b==15 else .12-.012*b
        tone(i,x,y,f)
def knob(x,y):
    """Where a pixel of a fusion casing is, seen from the nearest corner of its block: how far to the right and down (both also without their sign), and how far out on the knob that sits where four casings meet."""
    u,v=(x+.5 if x<16 else x-31.5),(y+.5 if y<16 else y-31.5); a,b=abs(u),abs(v); return u,v,a,b,max(a,b,(a+b)*.64)
def fusion(c,n,on=ALL,q=None):
    """A fusion casing: a pale woven sheet in a wide frame, with a knob of four parts where four casings meet, as GregTech draws it (the user liked that more than a round lamp on every block). From MK II the middle of a knob has a light in the colour of the tier's label q."""
    i=skin(c,.24,.05,on)
    for x,y in ROOM:
        e,s=side(x,y,on); u,v,a,b,m=knob(x,y); k,h=(x+y)%8,(x-y)%8; along=x if s in ('T','B') else y
        if on=='' and m<12:
            if m>10.8: p=lit(c,-.62)
            elif max(a,b)<5 and a+b<6.6: p=lit(c,-.6) if a+b>5.6 or max(a,b)>4 else shine(q) if q and a+b<3.1 else lit(c,.3-.05*(u+v))
            elif min(a,b)<1: p=lit(c,-.72)
            else: g,j=u-math.copysign(5.8,u),v-math.copysign(5.8,v); o=math.hypot(g,j); p=lit(c,.75 if math.hypot(g+1.4,j+1.4)<1.2 else .26-.05*(g+j) if o<3.6 else .04-.055*(g+j) if o<5 else -.3-.02*(g+j))
        elif e<11: p=lit(c,-.5 if along%16 in (7,8) and e<10.5 else .3 if e==7 and s in 'LT' or e==10 and s in 'RB' else -.3 if e==10 or e==7 else .02 if along%16 in (6,9) else -.04)
        elif e==11: p=lit(c,-.62)
        else: p=lit((206,208,212),(.7,.5,.2,0,-.18,-.28,-.1,.35)[k]-(.16 if h in (0,1) else 0)-(.24 if e==12 and s in 'LT' or on=='' and m<13.2 and u+v>0 else 0))
        i.putpixel((x,y),p+(255,))
    return frame(i,(c,c),n,on,q)
def seams(i,c,dim,on):
    """What shines on a fusion casing at work: the middle of each knob, and a line from there along the seams between the casings to the next one. The user picked such lines over lights alone and a line around the edge."""
    g=Image.new('RGBA',(32,32)); c=mix(c,(0,0,0),dim); core=mix(c,WHITE,.6*(1-dim))
    for x,y in ROOM:
        u,v,a,b,m=knob(x,y); e=side(x,y,on)[0]; w=min(a if 'L' not in on else 99,b if 'T' not in on else 99); middle=on=='' and max(a,b)<4 and a+b<5.6
        if e<12 or on==ALL: continue
        p=mix(core,c,(a+b)/6) if middle else core if w<1 else c if w<2 and m>12 else mix(i.getpixel((x,y))[:3],c,.45 if w<3 or max(a,b)<6 else .2) if w<4 or on=='' and max(a,b)<8 else None
        if p: g.putpixel((x,y),tuple(p)+(255,))
    return g
# the tier of each plain casing, the tier of each metal and the casing made of it, and the steps of what does something
SOLID=dict(bronze_plated_bricks=0,solid_steel=1,heatproof=1,frost_proof=2,clean_stainless_steel=3,inert_ptfe=3,stainless_evaporation=3,stable_titanium=4,robust_tungstensteel=5,sturdy_hsse=6,sturdy_hsse_green=6,palladium_substation=6)
METALS=dict(bronze=(0,'bronze_plated_bricks'),steel=(1,'solid_steel'),stainless_steel=(3,'clean_stainless_steel'),polytetrafluoroethylene=(3,'inert_ptfe'),titanium=(4,'stable_titanium'),tungstensteel=(5,'robust_tungstensteel'))
STEPS=dict(gear=('gearbox/machine_casing_gearbox','bronze steel stainless_steel titanium tungstensteel'),pipe=('pipe/machine_casing_pipe','bronze steel polytetrafluoroethylene titanium tungstensteel'),
    fire=('firebox/machine_casing_firebox','bronze steel titanium tungstensteel'),turbine=('mechanic/machine_casing_turbine','steel stainless_steel titanium tungstensteel'))
def solid(c,n,on=ALL):
    """A plain casing of tier n. Bronze ones are bricks."""
    i=skin(c,.24,.05,on); metal(i,n,on); return frame(i,rim(c),n,on)
def view(draw,run):
    """What is inside a casing, 64 x 64, through a hole larger than that of a machine: it uses the same tools, so their edges move for a moment."""
    old=[getattr(insides,k) for k in ('X0','Y0','X1','Y1','x0','y0','x1','y1','REST')]; new=(12,12,51,51,18,18,45,45,False)
    def put(l): [setattr(insides,k,v) for k,v in zip(('X0','Y0','X1','Y1','x0','y0','x1','y1','REST'),l)]
    put(new); i=insides.empty.__wrapped__((255,110,30) if run else (200,190,180),.5 if run else .04); draw(i); put(old); return i
def gears(i,k,c):
    """One gear, a pair, three with one behind, four in front of a large one, and a planetary gear."""
    if k==0: wheel(i,31.5,31.5,14,c,0,10,4,spokes=5,hub=3.5)
    elif k==1: wheel(i,25,25.5,10,c,0,10,3,spokes=5,hub=3); wheel(i,41.5,41,6.5,insides.COPPER,.05,7,3,hub=2.4)
    elif k==2: wheel(i,42,22,6.5,DARK2,0,8,2.5); wheel(i,22.5,22.5,8,c,0,8,3,spokes=4,hub=2.6); wheel(i,38,36,7.5,insides.COPPER,.06,8,3,hub=2.6); wheel(i,20,42.5,6,c,.1,8,2.5,hub=2)
    elif k==3: wheel(i,31.5,31.5,17,DARK2,0,16,2,spokes=6,hub=3); [wheel(i,x,y,7,c if x==y else insides.COPPER,0 if x==y else .06,8,2.8,hub=2.4) for x in (21.5,41.5) for y in (21.5,41.5)]
    else:
        for y in range(12,52):
            for x in range(12,52):
                u,v=x-31.5,y-31.5; m=math.hypot(u,v)
                if m>(16.2 if math.atan2(v,u)/TAU*28%1<.5 else 17.9): insides.put(i,x,y,lit((112,120,138),-.45 if m<18.6 else .22 if u+v<0 and m<20 else -.004*(u+v)))
        [wheel(i,31.5+11.2*math.cos(TAU*j/4),31.5+11.2*math.sin(TAU*j/4),4.4,c,0,8,1.8,hub=1.7) for j in range(4)]; wheel(i,31.5,31.5,5.2,insides.COPPER,0,8,1.8,hub=2.2)
def fire(i,k,run,t):
    """A wood fire, a bed of coal, three gas burners and a white-hot chamber; cold when it does not run."""
    if k==0:
        box(i,16,45,47,48,(96,62,40)); box(i,20,41,43,44,(112,72,46)); [flame(i,x,42,8,h,t,s) for x,h,s in ((24,20,.1),(33,25,.5),(41,18,.8)) if run]
    elif k==1:
        [lump(i,14+j*4,46-j%2*2,(255,120,40) if run and j%3==0 else (52,50,54)) for j in range(9)]; [flame(i,x,45,8,h,t,s) for x,h,s in ((18,20,.1),(26,27,.4),(34,25,.7),(42,28,.2),(47,18,.6)) if run]
    elif k==2:
        for x in (20,31.5,43): vcyl(i,x-3,43,x+3,51,STEEL); box(i,x-4,41,x+4,43,lit(STEEL,.1))
        if run:
            g=insides.new(); [flame(g,x,41,9,25,t,s) for x,s in ((20,.1),(31.5,.45),(43,.8))]; r,g_,b,a=g.split(); i.alpha_composite(Image.merge('RGBA',(b.point(lambda v:min(255,round(v*1.1+20))),g_,r,a))); [glow(i,x,39,5,(190,230,255),.5) for x in (20,31.5,43)]
    else:
        for y in range(12,52):
            for x in range(12,52):
                u,v=x-31.5,y-31.5; m=math.hypot(u,v); a=math.atan2(v,u)/TAU
                if m>17: insides.put(i,x,y,lit((92,98,114),(.3 if u+v<0 else -.3) if m<18.6 else -.12+.12*(int(a*16+16)%2)))
                elif run: insides.put(i,x,y,mix(mix((255,250,228),(255,190,70),min(1,m/10)),(236,92,26),max(0,m/17-.35)*1.3*(.5+.5*math.sin(TAU*(3*a+m*.07-t)))))
                else: insides.put(i,x,y,lit((70,52,46),-.5+.45*(m/17)**3-.012*(u+v)*m/17))
        [insides.put(i,round(31.5+17*math.cos(a))+u,round(31.5+17*math.sin(a))+v,lit(insides.COPPER,.2-.2*(u+v))) for j in range(8) for a in (TAU*(j+.5)/8,) for u in (-1,0,1) for v in (-1,0,1)]
def windowed(c,n,k,kind,on=ALL,run=False,t=0):
    """A gearbox or a firebox: its inside in the frame that a machine of that tier has around its window."""
    m=rim(c); e=m[0]; i=frame(skin(c,.24,.05,on),m,n,on); d=ImageDraw.Draw(i); d.rectangle((5,5,26,26),fill=lit(c,-.45)); metal_=c if min(c)>90 else (132,136,146)
    i,_=front(i,i,TIERS[n],WHITE,(9,9,54,54)); i.alpha_composite(view((lambda v:gears(v,k,metal_)) if kind=='gear' else lambda v:fire(v,k,run,t),run)); d=ImageDraw.Draw(i)
    for x in ((24,38),(21,31,41))[k] if kind=='fire' and k<2 else (): d.rectangle((x,12,x+1,51),fill=lit(e,-.05)); d.line((x+2,12,x+2,51),fill=lit(e,-.6)); d.line((x,12,x,51),fill=lit(e,.35))
    if n>3: i.alpha_composite(corners(TIERS[n]))
    return i
def burning(c,n,k,t):
    """Only what a lit firebox has over a cold one, for the layer that shines."""
    cold,i=windowed(c,n,k,'fire'),windowed(c,n,k,'fire',run=True,t=t); i.putalpha(ImageChops.difference(i.convert('RGB'),cold.convert('RGB')).convert('L').point(lambda v:255*(v>10))); return i
def corners(t):
    """The brackets of the frame lie over the inside."""
    g=Image.new('RGBA',(64,64)); front(g,g.copy(),t,WHITE,(9,9,54,54)); return g
def mouth(c,n,k,kind,inner,on=ALL):
    """The mouth of a pipe or a turbine casing, in a ring with more bolts at every step. A pipe is plain, lined, with a flap, with water around it, and hot; a turbine has more blades, and then a second ring of them."""
    m=rim(c); e=m[0]; i=frame(skin(c,.24,.05,on),m,n,on).resize((64,64),0); d=ImageDraw.Draw(i); R=(21,21,21.5,21.5,22)[k+(kind=='turbine')]; hole=R-7.4; dark=(18,20,25)
    if kind=='pipe':
        much=(0,4,6,8,12)[k]
        def inside(u,v,m,s):
            z=m/hole; f=lit(c,-.92+.42*z*z-.22*s*z)
            if k==1: return lit(STEEL,-.35) if .62<z<.72 else f
            if k==2: return lit(STEEL,.2 if u<0 else -.3) if abs(u)<1.6 else lit((214,220,226),-.0086*(u+v)) if abs(u*.94+v*.34)<hole*.42 and m<hole-1 else f
            if k==3: return lit((120,190,235),.2-.03*(u+v)) if m>hole-3 else lit(c,-.3) if m>hole-4.4 else f
            if k==4: return lit(insides.COPPER,-.02*(u+v)) if m>hole-2 or hole-5<m<hole-3.4 else dark if m>hole-6 else lit((255,170,70),.5-m*.08) if m<hole-8 else lit(insides.COPPER,.2)
            return f
    else:
        much,blades,twist,hub=((4,8,.05,3.6),(6,12,.06,3.8),(8,16,.07,4.2),(12,20,.06,4.4))[k]
        def inside(u,v,m,s):
            if m<hub: return lit((196,202,212),.5-.13*m-.05*(u+v))
            if k==3 and 7.6<m<9: return lit(STEEL,.3 if u+v<0 else -.25)
            a=(math.atan2(v,u)/TAU*(10 if k==3 and m<9 else blades)+m*twist)%1; return lit(inner,.38-.62*a-.02*(u+v)) if a<.68 else dark
    for y in range(64):
        for x in range(64):
            u,v=x-31.5,y-31.5; m=math.hypot(u,v); s=-(u+v)/(m+.1)*.7
            if m<=R+.8: i.putpixel((x,y),(lit(e,.4*s) if m>R-1 else lit(e,.2+.16*s*(1 if m>R-3 else .6)) if m>R-6 else lit(e,-.45*s-.1) if m>hole else inside(u,v,m,s))+(255,))
    for j in range(much): a=TAU*(j+.5)/much; x,y=round(31.5+(R-3.4)*math.cos(a)),round(31.5+(R-3.4)*math.sin(a)); d.rectangle((x-1,y-1,x+1,y+1),fill=lit(e,.2)); d.line((x-1,y-1,x,y-1),fill=lit(e,.75)); d.line((x-1,y+2,x+1,y+2),fill=lit(e,-.5)); d.point((x+1,y+1),fill=lit(e,-.3))
    return i
def clamps(i,c,k,on):
    """What holds a heating coil: more clamps on the rails above and below with every step, at some a bar across, and at the corners of the multiblock its edge goes on as a post, behind which the tube runs around the corner (the user wanted the edge on coils too)."""
    st=mix(STEEL2,c,.25); d=ImageDraw.Draw(i); much,w=((0,0),(1,6),(2,4),(2,6),(4,3),(4,4),(4,4),(4,5))[k]
    def piece(a,b,u,v): d.rectangle((a,b,u,v),fill=st); d.line((a,b,u,b),fill=lit(st,.45)); d.line((a,b,a,v),fill=lit(st,.3)); d.line((u,b,u,v),fill=lit(st,-.4)); d.line((a,v,u,v),fill=lit(st,-.4))
    for j in range(much): x=round(32*j/much+16/much-w/2); [piece(x,y,x+w-1,y+4) for y,s in ((0,'T'),(27,'B')) if s in on]
    if k in (3,5,6,7):
        h=2 if k<6 else 3; y=15; d.rectangle((0,y,31,y+h-1),fill=st); d.line((0,y,31,y),fill=lit(st,.45)); d.line((0,y+h-1,31,y+h-1),fill=lit(st,-.4))
        if k==7: [d.point((x,y+1),fill=WHITE) for x in (3,11,19,27)]
    if 'L' in on: n=min(k+1,6); p,w=frame(skin(st,.24,.05,'LR'),(st,st),n,'LR'),EDGE[n]+1; [i.paste(p.crop((x,0,x+w,32)),(x,0)) for x in (0,32-w)]
    return i
# ---- what is on them
# what is on the casings of the large multiblocks, which are all of about one tier: a shape of their own in the heavy edge of the others; wall() says what the letters mean
WALL=dict(atomic='f11 E5',blank='E5',corrosion_proof='r9 r15 r21 E5',high_temperature_smelting='h15 v15 E5',industrial_steam='i9 E1',large_scale_assembling='o9 E5',laser_safe_engraving='w7 E5',nonconducting='r8 r12 r16 r20 E5',reaction_safe_mixing='o9 o12 E5',
    secure_maceration='v15 i9 E5',shock_proof_cutting='x E5',sifter='d E5',stress_proof='+ E5',vibration_safe='8 E5',watertight='h11 h20 E5')
# the casings that do something: what is on them, their colour (a number, or the casing it is taken from) and the colour inside
IRON,DARK,CORE=(150,153,160),(24,26,31),(120,224,236)
METAL={m:INSIDE[p] for m,(n,p) in METALS.items()}
WORKS={'pipe/machine_casing_grate':('E1 l',METAL['steel'],DARK),'mechanic/machine_casing_assembly_control':('h11 h20 E1',METAL['steel'],DARK),'mechanic/machine_casing_assembly_line':('E1 G',METAL['steel'],(112,126,178)),
    'pipe/machine_casing_engine_intake':('E4 F',METAL['titanium'],(196,164,210)),'pipe/machine_casing_extreme_engine_intake':('E5 F',METAL['tungstensteel'],(150,168,196)),'unique/crushing_wheels':('E5 T',(40,74,120),IRON),'unique/slicing_blades':('E5 S',(158,38,38),(196,200,208)),
    'unique/heat_vent':('E5 u',(70,70,72),DARK),'unique/electrolytic_cell':('h15 E5 q8',(74,77,84),(44,47,53)),'cleanroom/plascrete':('',(222,227,229),DARK),'cleanroom/filter_casing':('s',(214,220,222),DARK),'cleanroom/sterilizing_filter_casing':('s',(214,220,222),(176,72,232)),
    'solid/machine_coke_bricks':('n',None,DARK),'solid/machine_primitive_bricks':('n',None,DARK),'hpca/computer_heat_vent_side':('E5 s',(198,192,187),DARK),'hpca/computer_heat_vent_top_bot':('E5',(198,192,187),DARK),'hpca/high_power_casing':('w8 f11 E5',(198,192,187),CORE)}
WORKS.update({f'hpca/{a}computer_casing/{f}':(q,(198,192,187),CORE) for a,q in (('','f9 E5'),('advanced_','E6 C')) for f in ('front','back','side','top','bottom')})
# Monifactory's own; their colours are those of the mod's pictures
OWN={'monilabs:block/casing/'+n:q for n,q in dict(bioalloy='E5 q8',bioalloy_fusion='E6 q8',cryolobus='8 E5',eltz='x E6 q9',energetic_titanium='E6 q8',energetic_titanium_active='E6 q8',lapotronic_tungstensteel='E6 q8',lapotronic_tungstensteel_active='E6 q8',microverse='f9 E5',netherite='i9 E6').items()}
OWN.update({f'kubejs:block/casing/{n}/casing':q for n,q in dict(biosculk='o8 E5',cryococcus='h15 o8 E5',dark_steel='h15 v15 E5',soularium='h15 v15 i11 E5').items()})
OWN.update({'monilabs:block/casing/chromodynamic/chromodynamic_conduction_casing'+n:'z E5' for n in ('','_azure','_blue','_cyan','_green','_indigo','_lime','_magenta','_orange','_pink','_red','_teal','_yellow')})
# glass: the colour of its frame, what the pane is filled with, and what else it has: a second line inside, or plates with bolts in the corners
GLASS={'gtceu:block/casings/transparent/'+n:q for n,q in dict(cleanroom_glass=((222,227,229),(0,0,0,0),''),tempered_glass=((206,222,208),(218,238,224,76),''),laminated_glass=((116,119,118),(0,0,0,0),'line'),fusion_glass=((108,116,130),(0,0,0,0),'plates')).items()}
GLASS.update({'kubejs:block/lines/prism/'+n:(c,(0,0,0,0),'') for n,c in dict(red_aligned_glass=(186,70,64),green_aligned_glass=(74,156,68),blue_aligned_glass=(78,90,190),lyso_ce_glass=(146,146,166)).items()})
# batteries: how many cells, the tier, and the colour of the charge
BATTERY=dict(empty_tier_i=(1,'',DARK),empty_tier_ii=(2,'',DARK),empty_tier_iii=(3,'',DARK),ev_lapotronic=(1,'EV',(204,136,236)),iv_lapotronic=(1,'IV',(110,160,255)),luv_lapotronic=(2,'LuV',(255,92,240)),zpm_lapotronic=(2,'ZPM',(88,226,216)),uv_lapotronic=(3,'UV',(84,222,96)),uhv_ultimate=(3,'UHV',(255,84,64)))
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
def panel_light(c,on,burns=True):
    """One soft light in a thin steel frame around all the lamps that are joined. The user picked it over a strip of light through their middle and a neon line around the outside."""
    i=skin((74,80,92),.25,.05,on); far=.30+.42*max(c)/255; a,b=(lit(c,-.12),lit(c,far)) if burns else (lit(c,-.66),lit(c,-.46))
    for y in range(32):
        for x in range(32):
            d=min([v for s,v in (('L',x),('R',31-x),('T',y),('B',31-y)) if s in on]+[math.hypot(min(x,31-x)+1,min(y,31-y)+1) if on=='C' else 40]); f=min(1,(d-4)/11)
            if d>=3: i.putpixel((x,y),(lit(c,-.42 if burns else -.8) if d<4 else mix(a,b,f*f*(3-2*f)))+(255,))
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
                if v>0: p[x,y]=lit(ice,.75*small[y][x]+.25*big[y][x])+(round(255*min(.72,.08+v)),)
        for f in ferns:
            for x,y,s in f[:round(len(f)*min(1,g*1.15))]:
                if 0<=x<192 and 0<=y<192: c=p[x,y]; p[x,y]=mix(c[:3],(255,255,255),s)+(max(c[3],round(255*s)),)
        o.paste(i,(k%8*192,k//8*192))
    return o
def flames(k):
    """Fire behind the bars of a heat vent (fireboxes have their own below), k from 0 to 1 and round again."""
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
    """A multiblock's casing: E the edge of a casing of that tier (frame) in its own metal (rim), after what runs on under it and before a window; h v a seam across or down, r a rib, f a sunken square, w a square in the metal inside, o a round and 8 an eight-sided dent, x a cross brace, + a slot, d holes, n bricks,
    b bolts in the corners, B bolts beside the seam, i bolts further in, q a round light, s l slots across or down, u bars, C a chip, z a wire, c battery cells, dark ones empty;
    and behind a window G a gear, S a saw blade, T two rollers, F a fan, which turn.
    In an assembled multiblock the casing has only the edges named in on: seams, ribs, bricks and sunken squares go on into the next one, and the edge and bolts stay at the outside."""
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
        if k=='h': u,v=2*l,31-2*r; d.line((u,n,v,n),fill=D); d.line((u,n+1,v,n+1),fill=L)
        elif k=='v': d.line((n,2*t,n,31-2*b),fill=D); d.line((n+1,2*t,n+1,31-2*b),fill=L)
        elif k=='r': u,v=5*t,31-5*b; d.line((n,u,n,v),fill=L); d.line((n+1,u,n+1,v),fill=mix(c,(0,0,0),.05)); d.line((n+2,u,n+2,v),fill=D)
        elif k in 'fw': panel(n,inner if k=='w' else S)
        elif k=='o': ring(n,S)
        elif k=='8': dent(lambda b,fill:d.polygon([(b[0]+5,b[1]),(b[2]-5,b[1]),(b[2],b[1]+5),(b[2],b[3]-5),(b[2]-5,b[3]),(b[0]+5,b[3]),(b[0],b[3]-5),(b[0],b[1]+5)],fill=fill),6,S)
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
        elif k=='E': frame(i,rim(c),n,on)
        elif k=='b': bolts(i,c,on=on)
        elif k=='q': ring(n,inner); d.ellipse((n+2,n+2,29-n,29-n),fill=mix(inner,(255,255,255),.12)); d.ellipse((n+3,n+3,n+5,n+5),fill=mix(inner,(255,255,255),.55))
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
        elif k=='i': [bolt(i,x,y,c) for x in (n,29-n) for y in (n,29-n)]
        else: [bolt(i,x,y,c) for x,s in ((2,l),(28,r)) if s for y in (11,18)]
    if set('fw')&set(parts):   # the plain ones show faintly where one plate ends
        if not r: d.line((31,2*t,31,31-2*b),fill=mix(i.getpixel((31,15))[:3],(0,0,0),.10))
        if not b: d.line((2*l,31,31-2*r,31),fill=mix(i.getpixel((15,31))[:3],(0,0,0),.10))
    return i
# Every coil block's own colour, as far apart as they go
COILS=dict(cupronickel=(236,124,48),kanthal=(246,208,60),nichrome=(246,132,186),rtm_alloy=(62,104,246),hssg=(76,196,92),naquadah=(74,78,90),trinium=(168,78,238),tritanium=(228,34,34),
    molybdenum_disilicide=(150,98,58),tungstensteel=(48,200,208),superconductor=(240,243,248))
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
# ---- where they go
def heating(p,name,c,m,hot):
    """A heating coil in its clamps, or what glows of it: its wire where no clamp lies over it."""
    k=min(7,[*HOT].index(m)) if m in HOT else 3; t=heat(HOT.get(m,4500)); q=IRON if m=='omnic' else c
    def shine(dim,on): i=coil(c,t,dim,on); i.paste((0,0,0,0),(0,0),clamps(none(),q,k,on).getchannel('A')); return i
    if hot: p.casing(name,lambda on:[shine(0,on),shine(.2,on)],moves(24,True))
    else: p.casing(name,lambda on:[clamps(coil(c,on=on),q,k,on)])
def plain(p):
    """The casings that do nothing: steam machines with bolts, and multiblocks each with its own shapes. And the heating coils."""
    for n in p.names:
        if not n.startswith(P+'casings/') or not n.endswith('.png') or '_ctm' in n: continue
        n=n[len(P):-4]
        if (m:=re.fullmatch(r'casings/(solid/machine_casing_|gcym/|steam/)([\w/]+?)(_casing)?',n)) and not m[2].startswith('bricked'):
            c=INSIDE[m[2]] if m[2] in INSIDE else p.colour(n); inner=p.colour(n,.35)
            if m[1]=='steam/': p.put(n,wall(c,'b',inner))
            else: p.casing(n,lambda on:[solid(c,SOLID[m[2]],on) if m[2] in SOLID else wall(c,WALL[m[2]],inner,on=on)])
        if (m:=re.fullmatch(r'(casings/coils/machine_coil_(\w+?))(_bloom)?',n)) and p.has(m[1]): heating(p,n,COILS[m[2]],m[2],m[3])
    for q in ('','_bloom'): heating(p,'kubejs:block/coil/omnic_matrix/coil'+q,[COILS[k] for k in ('tritanium','kanthal','hssg','rtm_alloy')],'omnic',q)
    for m in ('bronze','steel'):
        f=f'casings/steam/bricked_{m}/'; b=wall(p.colour('casings/solid/machine_coke_bricks'),'n',DARK); c=p.colour(f'casings/steam/{m}/side')
        p.put(f+'bottom',b); p.put(f+'top',wall(c,'b',DARK))
        i=wall(c,'b B',DARK); i.paste(b.crop((0,16,32,32)),(0,16)); d=ImageDraw.Draw(i); d.line((0,14,31,14),fill=mix(c,BLACK,.27))
        d.line((0,15,31,15),fill=mix(c,BLACK,.5))
        p.put(f+'side',i); p.put(f+'side_machine',panels(i,11,13))
    i=none(); d=ImageDraw.Draw(i); d.rounded_rectangle((9,5,22,24),2,fill=(92,97,107)); d.rounded_rectangle((11,7,20,22),1,fill=(20,23,29))
    for l,c in (((11,5,20,5),(140,146,156)),((11,24,20,24),(52,56,64)),((13,12,16,9),(96,108,124)),((13,14,18,9),(62,70,82))): d.line(l,fill=c)
    p.put('casings/hermetic_casing/hermetic_casing_overlay',i)
def working(p):
    """The casings that do something: pipes, gearboxes, fireboxes, fans, computers and the like, and what moves or shines while they run."""
    for kind,(f,l) in STEPS.items():
        for k,m in enumerate(l.split()):
            name=f'casings/{f}_{m}'; n,c=METALS[m][0],METAL[m]; inner=p.colour(name,.35,1.3,1.15) if k else (128,134,146)
            p.casing(name,lambda on:[mouth(c,n,k,kind,inner,on) if kind in ('pipe','turbine') else windowed(c,n,k,kind,on)])
            if kind=='fire': p.put(name+'_bloom',film([burning(c,n,k,j/8) for j in range(8)]),moves(3))
    for n,(parts,c,q) in WORKS.items():
        n='casings/'+n; c=c or p.colour(n)
        if p.has(n): p.casing(n,lambda on:[wall(c,parts,q,on=on)])
    for n in ('pipe/machine_casing_engine_intake','pipe/machine_casing_extreme_engine_intake','unique/crushing_wheels','unique/slicing_blades'):
        parts,c,q=WORKS[n]; p.casing(f'casings/{n}_active',lambda on:[wall(c,parts,q,-k/5,on) for k in range(5)],moves(2))
    n='mechanic/machine_casing_assembly_line'; parts,c,q=WORKS[n]; l=[none() for _ in range(5)]
    for k,i in enumerate(l): i.paste(wall(c,parts,q,-k/5).crop((6,6,25,25)),(6,6))
    p.put(f'casings/{n}_bloom',film(l),moves(3)); p.put('casings/unique/heat_vent_bloom',film([flames(k/8) for k in range(8)]),moves(3))
    n='unique/electrolytic_cell'; parts,c,_=WORKS[n]
    p.casing(f'casings/{n}_active',lambda on:[wall(c,parts,q,on=on) for q in ((226,214,84),(84,206,214))],moves(20,True))
    for n,(cells,t,q) in BATTERY.items():
        c=p.hull(t) if t else IRON; l=[bolts(wall(c,f'c{cells}',e),c) for e in ((q,mix(q,BLACK,.22)) if t else (q,))]
        p.put(f'casings/battery/{n}/side',film(l),moves(40,True) if t else None); p.put(f'casings/battery/{n}/top',wall(c,'o6 q11 b',q if t else (104,108,116)))
def fusing(p):
    """The casings and coils of a fusion reactor."""
    F='casings/fusion/'; c=mix(p.colour(F+'superconducting_coil'),(150,176,206),.5)
    p.casing(F+'fusion_coil',lambda on:[coil((150,152,160),on=on,shape=transformer)])
    p.casing(F+'superconducting_coil',lambda on:[coil(c,on=on,shape=transformer)])
    for n,q in (('fusion_coil',(214,196,255)),('superconducting_coil',(150,214,255))):
        p.casing(f'{F}{n}_bloom',lambda on:[coil((88,116,104),q,dim,on,transformer) for dim in (0,.2)],moves(24,True))
    for m,t,c in (('','LuV',(124,128,152)),('_mk2','ZPM',(142,139,108)),('_mk3','UV',(88,116,104))):
        draw=lambda on:fusion(c,TIERS.index(t),on,LABEL[t] if m else None); light=BATTERY[t.lower()+'_lapotronic'][2]
        p.casing(F+'fusion_casing'+m,lambda on:[draw(on)])
        p.casing(F+f'fusion_casing{m}_bloom',lambda on:[seams(draw(on),light,dim,on) for dim in (0,.25)],moves(24,True))
def others(p):
    """Monifactory's own casings, lamps, glass and warning signs."""
    for n,parts in OWN.items():
        b=p.monilabs.read(at(n)) if n.startswith('monilabs') else p.monifactory(n); c,q=rich(mean(b)),rich(mean(b,.35),1.3,1.1)
        if parts[0]=='z':
            c=(62,65,71)
            q=(122,126,134) if n.endswith('casing') else max(Image.open(io.BytesIO(b)).convert('RGB').getdata(),key=lambda q:(max(q)-min(q),sum(q)))
        lamp='q' in parts or parts[0]=='z'; bright=c if lamp else mix(c,WHITE,.1),mix(q,WHITE,.35) if '_active' in n else mix(q,BLACK,.3)
        if PULSE.search(n): p.casing(n,lambda on:[wall(c,parts,q,on=on),wall(bright[0],parts,bright[1],on=on)],moves(30,True))
        else: p.casing(n,lambda on:[wall(c,parts,q,on=on)])
    for f in p.names:
        if not re.fullmatch(P+r'lamps/[a-z]+(_[a-z]+)?_borderless\.png',f) or '_off_' in f: continue
        n=f[len(P):-len('_borderless.png')]; c=(255,146,40) if n.endswith('orange') else mean(p.gregtech.read(f))
        p.glow(n+'_borderless',panel_light(c,''),panel_light(c,''))
        p.put(n+'_off_borderless',panel_light(c,'',False)); p.casing(n+'_off',lambda on:[panel_light(c,on,False)])
        for q in ('','_emissive'): p.casing(n+q,lambda on:[panel_light(c,on)])
    for n,q in GLASS.items(): i,o=glass(*q); p.put(n,i,{'ldlib':{'connection':n+'_ctm'}}); p.put(n+'_ctm',o)
    # MoniLabs' prism glass goes round the rainbow
    for n,strong in (('monilabs:block/prismac/prism_frame',.25),('monilabs:block/prismac/prism_frame_active',.6)):
        l=[glass(tuple(round(v*255) for v in colorsys.hsv_to_rgb(k/8,strong,.76)),(0,0,0,0),'') for k in range(8)]
        p.put(n,film([i for i,_ in l]),{**moves(10,True),'ldlib':{'connection':n+'_ctm'}}); p.put(n+'_ctm',film([o for _,o in l]),moves(10,True))
    for m in WARN: p.put('casings/signs/machine_casing_'+m,warn(m,METAL['steel']))
    for k,q in dict(a=(True,8),b=(False,8),c=(True,24),d=(False,24)).items(): p.put('casings/signs/machine_casing_stripes_'+k,stripes(*q))
def place(p): plain(p); working(p); fusing(p); others(p); p.put('gregsheet:scene/frost',frost())
