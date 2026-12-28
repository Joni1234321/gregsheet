"""Sophisticated Storage and Sophisticated Backpacks: barrels, chests, shulker boxes and backpacks, and their upgrades. The drawers of Functional Storage are in drawers.py."""
import itertools,re
from shapes import *
N,BAGS='sophisticatedstorage:','sophisticatedbackpacks:'
# ---- barrels, chests and shulker boxes: finer wood, and metal that lies over any wood or dye; and what brings one to the next metal
METALS=dict(basic=(176,134,82),iron=(214,140,70),gold=(128,134,146),diamond=(120,184,226),netherite=(216,222,236))   # in Monifactory wood, bronze, steel, aluminium and stainless steel
def planks(w,h,c,down=True,seed=4):
    """Boards with their grain, from top to bottom or across."""
    i=new(1).resize((w,h)); d=ImageDraw.Draw(i); r=random.Random(seed); line=lambda a,b,u,v,q:d.line((a,b,u,v) if down else (b,a,v,u),fill=q); W,H=(w,h) if down else (h,w)
    for a in range(0,W,8):
        q=lit(c,r.uniform(-.12,.12)); d.rectangle((a,0,a+7,H-1) if down else (0,a,H-1,a+7),fill=q); line(a,0,a,H-1,lit(q,.22)); line(a+7,0,a+7,H-1,lit(q,-.4))
        for _ in range(H//9): x,y=r.randint(a+1,a+6),r.randint(2,max(3,H-6)); line(x,y,x,min(H-1,y+4),lit(q,-.14))
    return i
def fittings(d,w,h,name,corners,rims,x=0,y=0):
    """The metal on one side: a plate on every corner of the block, from steel along its edges, from aluminium down them as well. corners are pairs of 0 and 1, rims some of TBLR."""
    n,c=list(METALS).index(name),METALS[name]; g=(0,12,15,18,20)[n]; u,v=x+w-1,y+h-1
    for k,z,least in (('T',(x,y,u,y+3),2),('B',(x,v-3,u,v),2),('L',(x,y,x+3,v),3),('R',(u-3,y,u,v),3)): k in rims and n>=least and rbox(d,*z,c,.45)
    for a,b in corners:
        X,Y=(x,u)[a],(y,v)[b]; s,t=1-2*a,1-2*b; m=min(g,h-1); p=((X,Y),(X+s*g,Y),(X+s*g,Y+t*min(5,m)),(X+s*5,Y+t*m),(X,Y+t*m)); d.polygon(p,fill=c); d.line((*p[2],*p[3]),fill=lit(c,-.4)); d.line((*p[0],*p[1]),fill=lit(c,-.35 if b else .4)); d.rectangle((X+s*3-1,Y+t*3-1,X+s*3+1,Y+t*3+1),fill=lit(c,.65))
ALL4=[(a,b) for a in (0,1) for b in (0,1)]
def hoops(d,c,n=0): [(rbox(d,0,y,63,y+7,c,.45),[d.rectangle((x,y+3,x+1,y+4),fill=lit(c,.6)) for x in range(3,63,(16,12,10,8,6)[n])]) for y in (12,44)]
def barrel(face,c):
    """Of plain wood: its side with two iron hoops, its bottom, or the lid, shut or open."""
    i=planks(64,64,c,face=='side'); d=ImageDraw.Draw(i)
    if face=='side': hoops(d,(70,68,72)); return i
    frame(d,64,64,lit(c,.08 if 'top' in face else -.1)); p=i.load()
    for y in range(4,60):
        for x in range(4,60):
            m=math.hypot(x-31.5,y-31.5)
            if face=='top_open' and m<24: p[x,y]=lit(c,-.86+.14*max(0,m-14)/10)+(255,)
            elif 'top' in face and m>=(24 if face=='top_open' else 27): p[x,y]=lit(p[x,y][:3],-.28)+(255,)
            if 'top' in face and abs(m-(24 if face=='top_open' else 27))<.8: p[x,y]=lit(c,-.5)+(255,)
    if face=='top': handle(d)
    return i
def handle(d): d.rectangle((11,31,20,40),fill=(44,46,54)); rbox(d,12,32,19,39,(150,156,168),.5); d.rectangle((14,34,17,37),fill=(60,64,74))
def barrel_metal(name,side):
    """What a metal adds to a barrel: its hoops in that metal, and from steel a lock with a lamp more for every step."""
    n,c=list(METALS).index(name),METALS[name]; i=new(64); d=ImageDraw.Draw(i); side and hoops(d,c,n); side and n>2 and rbox(d,0,29,63,34,c,.45); fittings(d,64,64,name,ALL4,'TBLR')
    if side and n>1:
        k=(0,0,7,9,12)[n]; rbox(d,32-k,32-k,31+k,31+k,c,.45); d.rectangle((34-k,34-k,29+k,29+k),fill=lit(c,-.55))
        for a in range(n-1): x=round(32+(a-(n-2)/2)*6); d.rectangle((x-2,30,x+1,33),fill=GOLD if n>3 else lit(c,.5))
    return i
# A chest unfolded, in pixels of its 64 x 64 picture: x, y, width, height, corners, rims, and straps on the front, the back and the lid. It lies upside down there. Of a double chest only the outer end has metal.
def chest_sides(half):
    x=(0,14,28,42,56) if not half else (0,14,29,43,58); ends={'':'LR','left_':'','right_':'LR'}[half],{'':'LR','left_':'R','right_':'L'}[half],{'':'LR','left_':'LR','right_':''}[half],{'':'LR','left_':'L','right_':'R'}[half]; cap={'':'LR','left_':'R','right_':'L'}[half]
    at=lambda e,rows:[('LR'.index(k),b) for k in e for b in rows]; w=x[2]-x[1]; l=[(x[2],0,w,14,at(cap,(0,1)),'TB'+cap,True),(x[1],19,w,14,at(cap,(0,1)),'TB'+cap,False)]
    for k in range(4): l+=[(x[k],14,x[k+1]-x[k],5,at(ends[k],(1,)),'B'+ends[k],k%2==1),(x[k],33,x[k+1]-x[k],10,at(ends[k],(0,)),'T'+ends[k],k%2==1)]
    return [s for s in l if s[4] or s[6]]
SHULKER=[(16,0,16,16,ALL4,'TBLR',False),(32,28,16,16,ALL4,'TBLR',False),*((x,16,16,12,[(0,0),(1,0)],'TLR',False) for x in range(0,64,16)),*((x,44,16,8,[(0,1),(1,1)],'BLR',False) for x in range(0,64,16))]
def unfolded_metal(name,sides,old):
    """The metal on a chest or shulker box, 256 x 256. old is the picture it had: its latch stays, in the new metal."""
    n,c=list(METALS).index(name),METALS[name]; i=new(256); d=ImageDraw.Draw(i)
    for x,y,w,h,corners,rims,straps in sides:
        o=new(1).resize((w*4,h*4)); e=ImageDraw.Draw(o); s=(0,0,0,6,9)[n]
        if straps and s: [(rbox(e,round(w*4*f-s/2),0,round(w*4*f+s/2),h*4-1,c,.45),[e.rectangle((round(w*4*f)-1,b,round(w*4*f),b+1),fill=lit(c,.6)) for b in range(5,h*4-3,10)]) for f in (.27,.73)]
        fittings(e,w*4,h*4,name,corners,rims); i.alpha_composite(o,(x*4,y*4))
    latch=old.convert('RGBA').resize((256,256),0).crop((0,0,24,20)) if sides is not SHULKER else None
    if latch: q=latch.load(); [q.__setitem__((x,y),lit(c,(q[x,y][0]-190)/170)+(255,)) for x in range(24) for y in range(20) if q[x,y][3]]; i.paste(latch,(0,0)); n>1 and [d.rectangle((x+3,9,x+4,12),fill=GOLD) for x in (4,16) if latch.getpixel((x+7,9))[3]]
    return i
def chest_wood(old,half,c=None):
    """The outside of a chest in finer boards, its inside as it was."""
    i=old.convert('RGBA').resize((256,256),0)
    for x,y,w,h,*_ in ((*s,0) for s in ([(z[0],z[1],z[2],z[3]) for z in chest_sides(half)]+[(0,14,14,5),(0,33,14,10)]*(half!='left_')+[(29,14,14,5),(29,33,14,10)]*(half=='left_'))):
        q=c or old.convert('RGB').crop((x+3,y+1,x+w-3,y+h-1)).resize((1,1),Image.BOX).getpixel((0,0)); o=planks(w*4,h*4,q,False,x+y); frame(ImageDraw.Draw(o),w*4,h*4,lit(q,-.42)); i.paste(o,(x*4,y*4))
    return i
def under(i,old): o=i.copy(); o.putalpha(old.convert('RGBA').getchannel('A').resize(i.size,0)); return o   # only where the old picture had something
def step_up(a,b):
    """From one metal, below, to another, above, with an arrow for every step."""
    l=list(METALS); c,q=METALS[a],METALS[b]; m=l.index(b)-l.index(a); i=new(); d=ImageDraw.Draw(i); rbox(d,3,3,28,15,q,.4); rbox(d,3,16,28,28,c,.4); d.rectangle((7,7,24,24),fill=(58,42,28)); low=16-(5*m+2)/2+5*(m-1)
    for z in range(m):
        y=round(low-z*5); k=lit(mix(c,q,(z+1)/m),.12)
        for w in range(7): [(d.point((x,y+w-1),fill=lit(k,.5)),d.line((x,y+w,x,y+w+1),fill=k),d.point((x,y+w+2),fill=(26,18,12))) for x in (15-w,16+w) if y+w<24]
    [d.rectangle((x,4,x+1,5),fill=GOLD if b=='netherite' else lit(q,.6)) for x in (4,26)]; return edged(i)
def first_step():
    """From a chest of the game itself to one with upgrades."""
    i=new(); d=ImageDraw.Draw(i); c=METALS['basic']; rbox(d,3,3,28,28,c,.4); d.rectangle((7,7,24,24),fill=(58,42,28)); d.polygon(((15.5,8),(23,16),(18,16),(18,23),(13,23),(13,16),(8,16)),fill=(226,60,50)); d.line((15,8,8,15),fill=(255,150,130)); return edged(i)
def boxes(p):
    S=p.jar('sophisticatedstorage'); was=lambda n:p.picture(S,N+n)
    sides=('side','top','top_open','bottom'); halves=('','left_','right_')
    for n in 'acacia bamboo birch cherry crimson dark_oak jungle mangrove oak spruce warped'.split():
        c=lit(mean(S.read(at(f'{N}block/{n}_barrel_bottom'))),.1)
        for k in sides: p.put(f'{N}block/{n}_barrel_{k}',barrel(k,c))
        for h in halves: f=f'entity/chest/{h}{n}'; p.put(N+f,chest_wood(was(f),h))
    for q in ('main','accent'):   # what the dye colours: the boards and their rim
        for k in sides:
            f=f"block/barrel_{k.removesuffix('_open')}_tintable_{q}"+'_open'*(k=='top_open')
            if (k,q)!=('top_open','accent'): p.put(N+f,under(barrel(k,(222,226,234)),was(f)))
        for h in halves: f=f'entity/chest/{h}tintable_{q}'; p.put(N+f,under(chest_wood(was(f),h,(222,226,234)),was(f)))
    i=new(64); hoops(ImageDraw.Draw(i),(70,68,72)); p.put(N+'block/barrel_metal_bands',i); i=new(64); handle(ImageDraw.Draw(i))
    p.put(N+'block/barrel_handle',i)
    box=was('entity/shulker_box/no_tint').convert('RGBA')
    [box.alpha_composite(was('entity/shulker_box/tintable_'+q).convert('RGBA')) for q in ('main','accent')]
    full=box.getchannel('A').point(lambda v:255*(v>0)).resize((256,256),0)
    for n in list(METALS)[1:]:
        for k in ('side','top','bottom'): p.put(f'{N}block/{n}_barrel_{k}',barrel_metal(n,k=='side'))
        for h in halves: f=f'entity/chest/{h}{n}_tier'; p.put(N+f,unfolded_metal(n,chest_sides(h),was(f)))
        m=unfolded_metal(n,SHULKER,box); m.putalpha(ImageChops.multiply(m.getchannel('A'),full)); p.put(f'{N}entity/shulker_box/{n}_tier',m)
    for a,b in itertools.combinations(METALS,2): p.put(f'{N}item/{a}_to_{b}_tier_upgrade',step_up(a,b))
    p.put(N+'item/basic_tier_upgrade',first_step())
# ---- backpacks, which get more metal with every step
PACKS=dict(leather=(150,92,60),copper=(120,112,136),iron=(206,214,216),gold=(255,210,90),diamond=(255,120,50),netherite=(50,170,160))   # in Monifactory leather, leadstone, hardened, reinforced, signalum and resonant
def fitting(name,shape,w,h):
    """A piece of metal on a backpack, or None while its step has none. Every step has more: buckles, a lock, plates on the lower and the upper corners, a rim along the lid and lights."""
    n,c=list(PACKS).index(name),PACKS[name]
    if n<dict(strap=0,buckle=0,lock=1,low=2,top=3,rim=4,light=5)[shape]: return
    i=new(1).resize((w,h)); d=ImageDraw.Draw(i)
    if shape=='light': d.rectangle((0,0,w-1,h-1),fill=(150,255,240)); d.rectangle((0,0,w-1,0),fill=WHITE); return i
    rbox(d,0,0,w-1,h-1,c if shape!='strap' or n else lit((168,112,74),-.12),.4)
    if shape=='strap' and n==5: d.line((w//2,1,w//2,h-2) if h>=w else (1,h//2,w-2,h//2),fill=(110,240,220))
    if shape=='strap' and 1<n<5: [d.point(z,fill=lit(c,.65)) for z in ([(w//2,y) for y in range(3,h-2,6)] if h>=w else [(x,h//2) for x in range(3,w-2,6)])]
    if shape=='buckle' and h>5: d.rectangle((1,h//2-2,w-2,h//2+1),fill=lit(c,-.55)); n>2 and d.rectangle((1,h//2-1,w-2,h//2),fill=GOLD if n>3 else WHITE)
    if shape=='lock' and min(w,h)>9: d.rectangle((3,3,w-4,h-4),fill=lit(c,-.55)); n>1 and d.rectangle((5,5,w-6,h-6),fill=(0,0,(206,226,236),(255,250,220),(255,230,120),(150,255,240))[n])
    if shape in ('low','top') and min(w,h)>8: d.rectangle((w//2-1,h//2-1,w//2,h//2),fill=lit(c,.6)); d.rectangle((w//2,h//2+1,w//2+1,h//2+1),fill=lit(c,-.5))
    return i
PIECES=[('low',(2.8,0,4.8),(4.6,1.8,6.6)),('low',(11.4,0,4.8),(13.2,1.8,6.6)),('low',(2.8,0,9.4),(4.6,1.8,11.2)),('low',(11.4,0,9.4),(13.2,1.8,11.2)),   # what we add to the model of a backpack
    ('top',(3.1,11.8,4.6),(4.6,13.4,6.2)),('top',(11.4,11.8,4.6),(12.9,13.4,6.2)),('top',(3.1,11.8,9.3),(4.6,13.4,10.9)),('top',(11.4,11.8,9.3),(12.9,13.4,10.9)),
    ('rim',(5.5,8.1,4.6),(10.5,9.4,4.9)),('lock',(6.75,2.5,2.7),(9.25,5.4,3.02)),('light',(7.6,10.2,4.65),(8.4,12.4,4.8))]
def backpack_model(j):
    """Its model with our pieces, whose pictures lie in the empty right half of the clips; and where each picture is drawn: what it is, x, y, width and height of 128."""
    at,l,x,y=[],[],64,24
    for e in j['elements']:   # straps and buckles, where they are
        for f in e['faces'].values():
            a,b,u,v=f['uv']
            if f['texture']=='#clips' and a!=u: at.append(('buckle' if min(b,v)>=7 and max(a,u)<=1 else 'strap',*(round(8*z) for z in (min(a,u),min(b,v),abs(u-a),abs(v-b)))))
    size={}
    for shape,p,q in PIECES:
        faces={}
        for f,(w,h) in dict(north=(0,1),south=(0,1),east=(2,1),west=(2,1),up=(0,2),down=(0,2)).items():
            s=(shape,*(max(2,round(8*(q[z]-p[z]))) for z in (w,h)))
            if s not in size:
                if x+s[1]>128: x,y=64,y+24
                size[s]=(x,y); at.append((shape,x,y,*s[1:])); x+=s[1]
            a,b=size[s]; faces[f]={'uv':[a/8,b/8,(a+s[1])/8,(b+s[2])/8],'texture':'#clips'}
        l.append({'from':p,'to':q,'faces':faces,**({'forge_data':{'block_light':15,'sky_light':15}} if shape=='light' else {})})
    return {**j,'elements':j['elements']+l},at+[('strap',48,0,20,4),('strap',48,4,32,4),('strap',48,12,8,4),('buckle',0,64,4,8),('buckle',4,64,4,8)]
def clips(name,at):
    i=new(128)
    for shape,x,y,w,h in at: o=fitting(name,shape,w,h); o and i.paste(o,(x,y))
    return i
def worn_clips(old):
    """On your back all steps share one picture, with three rows for each: they get the metals they have here."""
    i=old.convert('RGBA'); p=i.load()
    for n,c in enumerate(PACKS.values()):
        for x in range(28):
            for y in range(29+3*n,32+3*n):
                if n and p[x,y][3]: p[x,y]=lit(c,.35-.35*(31+3*n-y)-(.25 if x>13 else 0))+(255,)
    return i
def backpacks(p):
    B=p.jar('sophisticatedbackpacks'); f=BAGS+'block/backpack_base'; j,places=backpack_model(p.read(f,B)); p.model(f,j)
    p.put(BAGS+'entity/backpack',worn_clips(p.picture(B,BAGS+'entity/backpack')))
    for n in PACKS: p.put(f'{BAGS}block/{n}_clips',clips(n,places))
# ---- their upgrades: a clear sign on wood or leather. What is Advanced or works by itself has a gold frame and lights
S,CHEST=(206,212,222),(176,120,66)
def flame(d,c,q): poly(d,c,(15.5,6),(21,14),(20,21),(11,21),(10,14)); poly(d,q,(15.5,11),(18.5,16),(17.5,21),(13.5,21),(12.5,16)); d.rectangle((9,22,22,23),fill=S)
def drop(d,c): ball(d,15.5,17.5,5.6,c); poly(d,c,(15.5,6),(10.6,15.5),(20.4,15.5)); d.arc((12,14,19,21),120,200,fill=lit(c,.7))
def flask(d,c): d.rectangle((14,6,17,11),fill=(210,230,244)); d.rectangle((13,5,18,6),fill=(150,104,60)); ball(d,15.5,17,6.4,(210,230,244)); d.chord((10,11.5,21,22.5),0,180,fill=c); d.point((13,14),fill=WHITE)
def arrow(d,c,x,y,up): s=-1 if up else 1; poly(d,c,(x,y+4*s),(x-4.5,y-s),(x+4.5,y-s)); d.rectangle((x-1,min(y-s,y-5*s),x+1,max(y-s,y-5*s)),fill=c)
def chest(d,y=17): rbox(d,8,y,23,24,CHEST,.45); d.line((8,y+3,23,y+3),fill=lit(CHEST,-.5)); d.rectangle((15,y+2,16,y+4),fill=GOLD)
def loops(d,c): [d.arc((x,11,x+9,20),0,360,fill=c,width=2) for x in (6,16)]; d.rectangle((14,14,17,17),fill=c)
def ingot(d,x,y,c): poly(d,c,(x+2,y),(x+10,y),(x+12,y+4),(x,y+4)); d.line((x+2,y,x+10,y),fill=lit(c,.5))
def handle_of(d,*l): d.line(l,fill=(146,100,58),width=2)
SIGNS=dict(
    pickup=lambda d:(arrow(d,(120,232,120),15.5,11,False),d.line((9,15,9,22),fill=S,width=2),d.line((22,15,22,22),fill=S,width=2),d.rectangle((9,21,23,23),fill=S)),
    filter=lambda d:(poly(d,(120,190,255),(8,8),(23,8),(17,16),(17,23),(14,21),(14,16)),d.line((8,8,23,8),fill=(200,228,255))),
    magnet=lambda d:(d.arc((8,6,23,21),180,360,fill=(232,60,52),width=4),[(d.rectangle((x,13,x+3,18),fill=(232,60,52)),d.rectangle((x,18,x+3,22),fill=WHITE)) for x in (8,20)]),
    feeding=lambda d:(ball(d,14.5,13.5,6,(196,104,56)),ball(d,12.5,11.5,2.5,(236,160,100)),d.line((18,18,23,23),fill=(244,236,220),width=2),ball(d,23.5,22,1.4,(244,236,220)),ball(d,22,23.5,1.4,(244,236,220))),
    compacting=lambda d:([rbox(d,*z,S,.4) for z in ((8,7,23,9),(8,22,23,24))],poly(d,(255,170,60),(15.5,14),(12,10),(19,10)),poly(d,(255,170,60),(15.5,17),(12,21),(19,21)),[rbox(d,x,14,x+2,17,(255,210,90)) for x in (9,20)]),
    compression=lambda d:([poly(d,(255,170,60),(15.5-3*a,15.5-3*b),(15.5-8*a,15.5-4*b),(15.5-4*a,15.5-8*b)) for a in (-1,1) for b in (-1,1)],rbox(d,13,13,18,18,(255,210,90),.45)),
    void=lambda d:([ball(d,15.5,15.5,r,z) for r,z in ((8.5,(120,60,190)),(7,(50,20,90)),(5,(20,8,40)),(2,(4,2,10)))],d.arc((9,9,22,22),200,320,fill=(220,170,255))),
    jukebox=lambda d:([ball(d,15.5,15.5,r,z) for r,z in ((8.5,(20,22,28)),(6.5,(44,48,58)),(3.5,(232,70,60)),(1,WHITE))],d.arc((9,9,22,22),200,260,fill=(150,156,168))),
    alchemy=lambda d:flask(d,(230,80,200)),
    pump=lambda d:drop(d,FLUIDS),
    xp_pump=lambda d:(drop(d,(120,226,60)),d.point((15,17),fill=(236,255,170))),
    hopper=lambda d:(poly(d,(104,110,124),(8,8),(23,8),(20,16),(11,16)),d.rectangle((13,16,18,19),fill=(84,90,104)),d.rectangle((14,20,17,23),fill=(104,110,124)),d.line((8,8,23,8),fill=S),d.rectangle((11,9,20,10),fill=(40,44,54))),
    smelting=lambda d:flame(d,(255,130,40),(255,220,100)),
    blasting=lambda d:(flame(d,(70,140,255),(206,236,255)),ingot(d,9,20,(255,170,80))),
    smoking=lambda d:(flame(d,(196,92,40),(255,170,70)),[ball(d,x,y,z,(196,198,204)) for x,y,z in ((9,14,1.6),(10,9,2.2),(22,12,1.6),(21,7,2.2))]),
    crafting=lambda d:[rbox(d,8+x*5,8+y*5,12+x*5,12+y*5,(206,150,80) if (x+y)%2==0 else (120,84,50),.4) for x in range(3) for y in range(3)],
    stonecutter=lambda d:(rbox(d,8,17,23,24,(130,134,142),.4),[poly(d,S,*((15.5+r*math.cos(a+b),13+r*math.sin(a+b)) for r,b in ((4,-.3),(7.5,0),(4,.3)))) for a in (z*TAU/8 for z in range(8))],ball(d,15.5,13,5,S),ball(d,15.5,13,1.5,(70,74,84)),d.rectangle((14,18,17,24),fill=(70,74,84))),
    anvil=lambda d:(poly(d,(96,100,112),(7,9),(24,9),(22,14),(18,15),(18,19),(22,23),(9,23),(13,19),(13,15),(9,14)),d.line((7,9,24,9),fill=(170,176,190)),d.line((9,23,22,23),fill=(60,64,74))),
    smithing=lambda d:(handle_of(d,10,21,19,12),poly(d,S,(15,9),(18,6),(24,12),(21,15)),ingot(d,9,20,(120,220,230))),
    battery=lambda d:(rbox(d,10,8,21,24,(70,76,90),.4),d.rectangle((13,6,18,7),fill=S),poly(d,(255,220,70),(17,10),(12,17),(15,17),(14,22),(19,15),(16,15))),
    tank=lambda d:(rbox(d,9,7,22,24,S,.4),d.rectangle((11,9,20,22),fill=(30,40,54)),d.rectangle((11,14,20,22),fill=FLUIDS),d.line((11,14,20,14),fill=(190,226,255)),d.line((12,10,12,20),fill=(226,240,250))),
    refill=lambda d:(rbox(d,8,15,23,24,(60,64,76),.3),rbox(d,11,17,14,22,(255,210,90),.45),rbox(d,17,17,20,22,(255,210,90),.45),d.rectangle((14,6,17,13),fill=(120,232,120)),d.rectangle((12,8,19,11),fill=(120,232,120))),
    restock=lambda d:(chest(d),arrow(d,(120,232,120),15.5,10,True)),
    deposit=lambda d:(chest(d),arrow(d,ITEMS,15.5,11,False)),
    tool_swapper=lambda d:(handle_of(d,9,22,19,12),d.arc((11,6,25,20),265,365,fill=S,width=3),handle_of(d,22,22,19,19),d.line((9,9,18,18),fill=(120,220,230),width=3),d.line((15,20,20,15),fill=GOLD,width=2)),
    everlasting=lambda d:(poly(d,GOLD,(15.5,6),(23,9),(22,17),(15.5,24),(9,17),(8,9)),poly(d,(60,110,200),(15.5,9),(20.5,11),(20,16),(15.5,21),(11,16),(10.5,11)),d.line((13,14,15,17),fill=WHITE,width=2),d.line((15,17,19,12),fill=WHITE,width=2)),
    inception=lambda d:[rbox(d,z,z+1,31-z,31-z,q,.45) for z,q in ((7,(168,112,74)),(10,(206,146,96)),(13,(255,196,130)))],
    infinity=lambda d:loops(d,(255,90,70)),survival_infinity=lambda d:loops(d,(200,130,255)),
    alchemy_bench=lambda d:flask(d,(90,220,110)),
    botanist_workbench=lambda d:(poly(d,(80,200,90),(8,22),(9,12),(16,7),(24,7),(23,15),(18,21)),d.line((8,23,20,11),fill=(200,250,190))),
    carpenters_table=lambda d:([rbox(d,8,y,23,y+4,(206,150,80),.4) for y in (13,19)],poly(d,S,(8,7),(20,7),(20,11),(8,11)),[d.point((x,12),fill=S) for x in range(8,20,2)],d.rectangle((20,6,24,11),fill=(146,100,58))),
    glassblower=lambda d:(rbox(d,8,8,23,23,(190,230,244),.4),d.rectangle((10,10,21,21),fill=(110,190,226)),d.line((11,16,16,11),fill=WHITE,width=2),d.line((13,20,20,13),fill=WHITE)),
    loom_table=lambda d:[d.rectangle((8+x*4,8+y*4,11+x*4,11+y*4),fill=((230,70,70),(255,210,80),(80,160,240))[(x+y)%3]) for x in range(4) for y in range(4)],
    mason_table=lambda d:(d.rectangle((8,8,23,23),fill=(96,70,64)),[d.rectangle((max(8,x),y,min(23,x+6),y+3),fill=(196,96,76)) for y,s in ((8,0),(13,4),(18,0)) for x in range(8-s,24,8)]),
    tinkering_table=lambda d:([poly(d,S,*((15.5+r*math.cos(a+b),15.5+r*math.sin(a+b)) for r,b in ((6,-.3),(9,-.18),(9,.18),(6,.3)))) for a in (z*TAU/8 for z in range(8))],ball(d,15.5,15.5,6.5,S),ball(d,15.5,15.5,3,(236,54,46))),
    upgrade_base=lambda d:[(ball(d,x,y,1.6,(70,74,84)),d.point((x,y),fill=S)) for x in (9,22) for y in (9,22)],
    **{f'stack_downgrade_tier_{n}':lambda d,n=n:(rbox(d,9,7,22,13,(186,132,82),.45),d.rectangle((14,7,17,13),fill=(238,212,150)),[poly(d,(236,70,60),(x,22),(x-2,17),(x+2,17)) for x in ((15,),(11,19),(9,15,21))[n-1]]) for n in (1,2,3)})
def upgrade(name,wood):
    best=name.startswith(('advanced_','auto_')) or 'infinity' in name; q=(96,72,42) if wood else (112,48,30); i=new(); d=ImageDraw.Draw(i); rbox(d,3,3,28,28,GOLD if best else (150,156,168),.45); d.rectangle((5,5,26,26),fill=lit(q,-.35)); d.rectangle((6,6,25,25),fill=q); [d.line((6,y,25,y),fill=lit(q,-.2)) for y in ((12,19) if wood else ())]
    if not wood: [d.point((x,y),fill=lit(q,.4)) for z in range(7,26,3) for x,y in ((z,6),(z,25),(6,z),(25,z))]
    best and [d.rectangle((x,y,x+1,y+1),fill=(120,240,255)) for x in (4,26) for y in (4,26)]; SIGNS[name.removeprefix('advanced_').removeprefix('auto_')](d); return edged(i)
STACKS=dict(starter_tier=(0,(206,112,76)),tier_1=(1,(255,216,130)),tier_1_plus=(1,(206,112,76)),tier_2=(2,(236,240,246)),tier_3=(3,(120,140,220)),tier_4=(4,(70,180,190)),tier_5=(5,(70,74,86)),omega_tier=(6,(236,50,56)))   # boxes, and the metal it is made with
def stack_upgrade(name,wood):
    """Of Sophisticated Backpacks, on leather, and Sophisticated Storage, on wood: a box more for every step."""
    m,c=STACKS[name]; i=new(); d=ImageDraw.Draw(i); q=(96,72,42) if wood else (112,48,30); rbox(d,3,3,28,28,c,.4); d.rectangle((5,5,26,26),fill=q); [d.line((5,y,26,y),fill=lit(q,-.25)) for y in ((10,16,22) if wood else ())]
    if not wood: [d.point((x,y),fill=lit(q,.4)) for z in range(6,27,3) for x,y in ((z,6),(z,25),(6,z),(25,z))]
    s,at=((7,[(12,13)]),(11,[(10,11)]),(8,[(7,12),(16,12)]),(8,[(7,16),(16,16),(12,7)]),(8,[(7,16),(16,16),(7,7),(16,7)]),(6,[(6,18),(13,18),(20,18),(9,11),(16,11)]),(6,[(6,18),(13,18),(20,18),(9,11),(16,11),(13,4)]))[m]
    for x,y in at: rbox(d,x,y,x+s,y+s,(186,132,82),.45) if s>6 else rbox(d,x-(m>4),y,x+s-1-(m>4),y+s,(186,132,82),.45); a=x+s//2-(m>4); d.rectangle((a-(s>6),y,a+1,y+s),fill=(238,212,150))
    if name=='tier_1_plus': d.rectangle((23,7,24,12),fill=WHITE); d.rectangle((21,9,26,10),fill=WHITE)
    return edged(i)
def upgrades(p):
    for mod in ('sophisticatedstorage','sophisticatedbackpacks'):
        for f in p.jar(mod).namelist():
            m=re.fullmatch(rf'assets/{mod}/textures/item/(?:chipped/)?(\w+)\.png',f); n=m and (m[1] if m[1]=='upgrade_base' else m[1].removesuffix('_upgrade'))
            if n and n.removeprefix('advanced_').removeprefix('auto_') in SIGNS: p.put(f,upgrade(n,mod=='sophisticatedstorage'))
    for n in STACKS:
        if n not in ('tier_1_plus','tier_5'): p.put(f'{BAGS}item/stack_upgrade_{n}',stack_upgrade(n,False))
        if n!='starter_tier': p.put(f'{N}item/stack_upgrade_{n}',stack_upgrade(n,True))
def place(p): boxes(p); backpacks(p); upgrades(p)
