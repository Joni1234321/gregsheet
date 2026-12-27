"""The casings of multiblocks, which get better with their tier as those of machines do. The user picked all of this from pictures beside GregTech's own: the metal of the machine casing of that tier, a heavy edge around an assembled multiblock, and for what does something a painted inside in a frame that gets heavier.
In an assembled multiblock a casing has only the edges named in on, and C is where four of them leave a corner open. The corners of a wall are those of a loose casing (LDLib takes them from its picture), so whatever is at an edge must be on the loose one too."""
from PIL import ImageChops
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
