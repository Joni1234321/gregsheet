"""Buckets: the empty one, which Forge and GregTech fill with every fluid, those of Minecraft, Ad Astra, steam and Ender Tanks, and the ones with an animal in them, which Quark shows in the animal's own colours.
All are 80 x 80 and drawn with what materials.py has; the animals sit in the water, which hides what is below curve()."""
from basics import *
from materials import N,K,ALL,PTS,canvas,small,mask,over,layers,tint,light,poly,line,relief,bar,ball,ring
def bucket(c1=(222,226,234),c2=(96,106,130)):
    """A bucket, where its fluid goes (the game puts the fluid's own picture there) and the light on that fluid. A gas has it upside down, as in GregTech."""
    s,f={},{}; bar(s,16,27.4,16,9,lambda l:15.4+l*.36+(1.1 if l>17.2 else .7 if 11.6<l<13 or l<1 else 0),face=lambda m,a:.75-.5*abs(a-.5) if m>.9 else -.62-.5*math.cos(a*TAU)*(m>.6),k=.38,f=lambda q,l:.55*math.exp(-((q+.42)/.17)**2)-.5*max(0,q)**1.6-.18*(q<-.8))
    for j,y in PTS:
        for i,x in PTS:
            u,v=(x-16.5)/10,(y-10.3)/3.5; m=math.hypot(u,v)
            if m<1 and (x-16.5)**2/10.3**2+(y-9.5)**2/3.9**2<1: f[i,j]=.1-.75*max(0,m-.8)/.2*(v<0)+(.75 if .52<m<.68 and u<-.1 and v<.1 else 0)-.12*u
    for x,y,w in ((20.6,18.6,3.6),(24.2,14.4,2.6)):   # it runs over the edge
        for j,b in PTS:
            for i,a in PTS:
                q=(a-x)/(w/2+(.9*max(0,1-(b-11.6)/2.2) if b>10.8 else 9)); r=max(0,b-y)/(w/2)
                if 11.4<b and q*q+r*r<1: f[i,j]=light(q,-r,math.sqrt(1-q*q-r*r))*.9
    hole=small(mask(f)).point(lambda v:255*(v>127)); fluid,shade,c=Image.new('RGBA',(N,N)),canvas(),canvas(); fluid.paste(WHITE,(0,0),hole); p=shade.load()
    for q,l in f.items(): p[q]=(255,255,255,round(255*min(.85,l*.75))) if l>0 else (0,0,20,round(255*min(.6,-l*.7)))
    shade=small(shade); cover=Image.new('RGBA',(N,N)); cover.paste(shade,(0,0),hole); return tint(layers(s),c1,c2),fluid,cover
BASE,FLUID,COVER=bucket(); GOES=FLUID.getchannel('A')
def full(a,b,base=BASE,seed=5):
    """With a fluid of two colours."""
    r=random.Random(seed); i=Image.new('RGBA',(16,16)); i.putdata([mix(a,b,r.random()**2)+(255,) for _ in range(256)]); q=base.copy(); q.paste(i.resize((N,N),Image.BICUBIC),(0,0),GOES); q.alpha_composite(COVER); return q
WATER=full((44,92,226),(74,132,250))
def stack(*l): o=l[0].copy(); [o.alpha_composite(i) for i in l[1:]]; return o
def skin(s,c):
    """A part of an animal with a dark edge around it, in one colour or c(x, y)."""
    o=canvas(); o.paste((34,28,36,255),(0,0),mask(s).filter(ImageFilter.GaussianBlur(2.4)).point(lambda v:255*(v>10))); p=o.load()
    for (i,j),v in s.items(): p[i,j]=lit(c(i/K,j/K) if callable(c) else c,max(-.7,min(.8,v*.9)))+(255,)
    return small(o)
def marks(*l):
    """What is painted on it: dots (x, y, radius, colour) and lines ([points], width, colour)."""
    o=canvas(); d=ImageDraw.Draw(o)
    for q in l:
        if len(q)==4: x,y,r,c=q; d.ellipse(((x-r)*K,(y-r)*K,(x+r)*K,(y+r)*K),fill=c)
        else: d.line([(x*K,y*K) for x,y in q[0]],fill=q[2],width=round(q[1]*K),joint='curve')
    return small(o)
INK=(22,18,26)
eye=lambda x,y,r=1.5:((x,y,r,(250,250,252)),(x-.15*r,y+.05*r,r*.66,INK),(x-.4*r,y-.3*r,r*.26,WHITE))
bead=lambda x,y,r=1.1:((x,y,r,INK),(x-.3*r,y-.35*r,r*.34,WHITE))
def egg(s,x,y,a,b,turn=0.0,f=0.0):
    C,S=math.cos(turn),math.sin(turn)
    for j,v in PTS:
        for i,u in PTS:
            p,q=((u-x)*C+(v-y)*S)/a,((v-y)*C-(u-x)*S)/b
            if (m:=p*p+q*q)<1: s[i,j]=f+light(p*C-q*S,-p*S-q*C,math.sqrt(1-m))
def trunk(s,x,u,mid,half):
    """The body of a fish from x to u: how high its middle runs and how thick it is, from 0 at the head to 1 at the tail."""
    for i,a in PTS:
        if 0<(t:=(a-x)/(u-x))<1:
            h,m,d=half(t),mid(t),(half(min(1,t+.02))-half(max(0,t-.02)))/(.04*(u-x))
            for j,b in PTS:
                if abs(q:=(b-m)/h)<1: s[i,j]=light(-d,-q,math.sqrt(1-q*q))
curve=lambda x:10.4+2.1*math.sqrt(max(0,1-((x-16.5)/10)**2))   # where the water meets an animal
def wet(i):
    o=i.copy(); p=o.load(); [p.__setitem__((x,y),(0,0,0,0)) for x in range(N) for y in range(N) if y*32/N>curve(x*32/N)]; return o
def swim(x,u,*l,water=WATER,foam=(206,228,255)): return stack(water,marks(([(q/4,curve(q/4)+.2) for q in range(round(x*4),round(u*4))],.9,(*foam,235))),*map(wet,l))
fade=lambda a,b,y,h:lambda x,q:mix(a,b,max(0,min(1,(q-y)/h)))
fins=lambda *l:(s:={},[(poly(s,p,lambda x,y:.12+.3*math.sin((x*.5+y)*3)),relief(s,.4)) for p in l])[0]
def fish(back,belly,fin,H=4.9,top=((9,3.4),(13,.6),(19,1.2),(22.5,4.4)),tail=((24.4,6),(30.6,1.4),(29.2,6.2),(30.4,11),(24.4,8))):
    """Fins, body, and what is on top: fin, gill, mouth and eye."""
    b={}; trunk(b,3.6,26,lambda t:6.9-.5*math.sin(t*3),lambda t:H*(math.sqrt(1-((.36-t)/.36)**2)+.001 if t<.36 else 1-.74*((t-.36)/.64)**1.5))
    return skin(fins(top,tail),fin),skin(b,fade(back,belly,3.4,6)),stack(skin(fins([(12.4,7.6),(16.8,7),(17.2,9.6),(14.4,10.2)]),fin),marks(([(10.8,3.6),(11.9,6),(11.6,8.6),(10.6,10.4)],.45,lit(back,-.45)),([(3.8,8.2),(6.2,8.4)],.5,INK),*eye(7.4,5.4)))
TALL=dict(H=4.9,top=((8,4),(12.4,.5),(20.6,.5),(25,3.6),(23,5)),tail=((24,5.6),(28.4,.9),(31,2.6),(29.6,6.4),(31,10),(28.4,11.6),(24,8.4)))
band=lambda *x:[([(q+.9,0),(q,4),(q,9),(q+.9,13)],w,WHITE) for q,w in x]
#  the patterns of tropical fish, small (a) and tall (b), in Quark's order: Kob, Sunstreak, Snooper, Dasher, Brinely, Spotty; Flopper, Stripey, Glitter, Blockfish, Betty, Clayfish
PATTERNS=dict(a=(band((14.5,3.6),(22.5,1.6)),band(*((x,.8) for x in (13,15.4,17.8,20.2,22.6))),band((10.6,2.6))+[([(17,6.6),(26,6.6)],1.4,WHITE)],[([(12.5,5.6),(18,5.6)],1.3,WHITE),([(16,8),(23,7.6)],1.3,WHITE)],[([(12,2),(17,6),(23.5,6)],1.6,WHITE),([(13,11),(17,8.6),(22,8)],1.1,WHITE)],[(x,y,r,WHITE) for x,y,r in ((13.4,4.4,1),(17.4,4.2,.8),(15.6,6.4,.9),(20,6,1),(18.4,8.4,.8),(23.4,6.8,.7))]),
    b=(band((13.4,2.8),(20.4,2.6)),band(*((x,1.2) for x in (12.8,16,19.2,22.4))),[(12.6+(k*3.7)%11,3.4+(k*2.3)%6.4,.55,WHITE) for k in range(14)],[([(18.4,0),(18.4,13)],9,WHITE)],[([(21.4,2),(25,6.8),(21.4,11.6)],2.6,WHITE)],[q for x in (13,17,21) for q in [([(x,2.6),(x+2.6,6.8),(x,11)],1,WHITE)]]))
def pattern(kind,n,body):
    """Only where the body is, with its light."""
    i=marks(*PATTERNS[kind][n]); a=body.convert('L').point(lambda v:min(255,v+20)); al=Image.composite(i.getchannel('A'),Image.new('L',(N,N)),body.getchannel('A').point(lambda v:255*(v>250))); al=Image.composite(al,Image.new('L',(N,N)),a.point(lambda v:255*(v>90))); return Image.merge('RGBA',(a,a,a,al))
def cod(): return swim(6,25,*fish((156,116,70),(242,222,184),(190,150,100)),marks(*((x,y,.45,(112,78,44)) for x,y in ((13.5,3.8),(16,4.6),(18.4,3.9),(20.6,5),(15,6),(22.6,5.8)))))
def salmon(): return swim(6,25,*fish((66,96,92),(206,92,78),(150,74,68)),marks(*((x,y,.42,(36,52,54)) for x,y in ((13.2,3.7),(15.4,4.6),(17.8,3.7),(19.8,4.8),(22,5.2)))))
def puffer():
    s={}; egg(s,16.5,6.6,8.8,6.2); spikes={}; [poly(spikes,[(16.5+8.2*math.cos(t-.1),6.6+5.7*math.sin(t-.1)),(16.5+10.9*math.cos(t),6.6+7.9*math.sin(t)),(16.5+8.2*math.cos(t+.1),6.6+5.7*math.sin(t+.1))],.1) for t in ring(16,.5) if math.sin(t)<.5 and abs(math.sin(t))>.25]
    return swim(8,25,skin(spikes,(246,206,110)),skin(fins([(8.6,5.4),(2.6,2.6),(1.8,6.8),(8.4,8.4)],[(24.4,5.4),(30.4,2.6),(31.2,6.8),(24.6,8.4)]),(118,178,214)),skin(s,fade((250,170,24),(255,244,214),5.6,4)),marks(*((x,y,r,(190,106,14)) for x,y,r in ((13,2.4,.8),(16.6,1.7,.7),(20,2.5,.8),(15,3.9,.5),(18.4,3.8,.5))),*eye(11.6,5.8,1.9),*eye(21.6,5.8,1.9),(16.5,8.3,1.3,(206,120,60)),(16.5,8.4,.7,(96,40,30))))
def axolotl(body,gill,paw):
    s={}; egg(s,16.5,6.8,8.8,5.3); g={}; [bar(g,16+d*x,y,16+d*u,v,lambda l:2.3-l*.1,False) for d in (-1,1) for x,y,u,v in ((6.6,3.6,11.4,.9),(7.6,6,14,4.9),(7.2,8.4,12.8,9.4))]; feet=[]
    for x in (11.4,21.4): f={}; egg(f,x,12.6,1.9,2.6); [egg(f,x+q,14.7+.5*(q==0),.8,1.2) for q in (-1.3,0,1.3)]; feet.append(skin(f,paw))
    return stack(swim(8,25,skin(g,gill),skin(s,fade(lit(body,.1),lit(body,-.06),3,7)),marks(*bead(10.6,6.8),*bead(22.4,6.8),([(13.6,8.3),(15,9),(16.5,9.2),(18,9),(19.4,8.3)],.5,lit(gill,-.35)),(10.4,8.8,.9,mix(body,gill,.45)),(22.6,8.8,.9,mix(body,gill,.45)))),*feet)
AXOLOTLS=dict(lucy=((255,204,230),(232,84,152),(250,178,214)),wild=((146,110,80),(92,64,46),(120,88,62)),gold=((255,216,84),(240,140,24),(252,196,52)),cyan=((230,246,255),(244,120,170),(176,228,244)),blue=((166,160,252),(226,128,60),(146,138,240)))
def tadpole():
    t={}; trunk(t,14,27,lambda t:8.6-1.3*math.sin(t*5.4),lambda t:2.1*(1-t)**.8+.25); s={}; egg(s,12.4,8.4,4.9,3.3)
    return stack(full((38,112,116),(64,152,140)),marks(([(12.4+5.6*math.cos(a),8.8+3.4*math.sin(a)) for a in ring(24)+[0]],.7,(190,236,224,200))),wet(skin(t,(126,88,58))),wet(skin(s,fade((122,84,54),(90,60,40),6,5))),marks(*bead(9.8,7.2,.95),*bead(13.2,6.6,.95)))
def crab(c):
    s={}; egg(s,16.5,8.2,8.2,4.9); stalk,claws={},{}; [egg(stalk,16.5+d*4,2.9,1.9,2.5) for d in (-1,1)]; legs={}; [bar(legs,16.5+x,11.6,16.5+x*1.14,15,1.5,False) for x in (-7.4,-4.6,4.6,7.4)]
    for d in (-1,1): bar(claws,16+d*8,8.4,16+d*11,7.4,2.6,False); egg(claws,16.5+d*11.4,5.6,3.7,4.4,d*.35); gap={}; poly(gap,[(16+d*11.6,6.2),(16+d*10.2,-.6),(16+d*13.6,-.2)],0); [claws.pop(q,None) for q in gap]
    return stack(swim(8,25,skin(stalk,c),skin(s,fade(lit(c,.08),lit(c,-.2),5,6)),marks(*bead(12.5,2.2,1),*bead(20.5,2.2,1),([(14,9.4),(16.5,10.1),(19,9.4)],.5,lit(c,-.6)),*((x,y,.6,lit(c,.35)) for x,y in ((13.4,5.8),(16.8,5),(19.8,6))))),skin(legs,lit(c,-.12)),skin(claws,c))
CRABS=dict(red=(222,66,40),blue=(74,112,196),green=(66,168,86))
def cold():
    """Cryo Fuel: ice on the bucket, icicles under its rim."""
    s={}; [poly(s,[(x-1.1,10+d),(x+1.1,10+d),(x+.1,10+d+h)],lambda a,b,x=x:.6 if a<x-.2 else -.22) for x,h,d in ((8.4,5.4,.6),(10.8,3.6,2.2),(13.2,6.4,3),(15.8,3.4,3.3),(24.8,6,.8))]
    a=BASE.getchannel('A'); ice=Image.new('RGBA',(N,N)); ice.paste((96,214,232),(0,0),a.point(lambda v:v*2//5)); return stack(full((58,204,206),(198,255,248),stack(BASE,ice),8),over(s,lambda x,y,v:lit((206,246,255),v)+(245,)))
def slime(water,body,core,shiny,up=0.0):
    """Quark's slime in a bucket. In a slime chunk it hops: up goes from -0.4, squashed, to 1."""
    top,wide=3.7-3.1*up,9.1-.8*up; s={}; mid,b=(top+16)/2,(16-top)/2
    for j,y in PTS:
        for i,x in PTS:
            u,v=(x-16.5)/wide,(y-mid)/b
            if (m:=u**4+v**4)<1: s[i,j]=light(u**3,-v**3,.35+math.sqrt(1-m))
    seen=lambda x,y:mix(body,core,.62*(abs(x-16.5)<wide*.62 and top+2.6<y)); d=marks(*((x,top+y+up*2,r,lit(body,.2)) for x,y,r in ((2.6,2.4,.8),(30,1.4,.7),(28.6,4.6,.5)))) if up>.2 else Image.new('RGBA',(N,N))
    face=[([(x,top+4.2),(x+q,top+5.4)],2.1,(255,176,48)) for x,q in ((11.2,2.6),(21.8,-2.6))]+[([(x,top+4.4),(x+q,top+5.3)],.8,(255,236,150)) for x,q in ((11.5,1.6),(21.5,-1.6))] if shiny else [([(x,top+3.6),(x,top+6.2)],2.8,(18,44,24)) for x in (12,21)]+[(x-.6,top+4.1,.5,WHITE) for x in (12,21)]+[([(17.4,top+8),(19,top+8)],1.3,(18,44,24))]
    return stack(swim(7.4,25.6,skin(s,seen),marks(([(10.4,top+1.5),(14.6,top+1.2)],.8,lit(body,.6)),*face),water=water,foam=lit(body,.35)),d)
SLIMES=dict(slime_in_a_bucket=(full((74,156,78),(126,212,116)),(124,212,112),(58,140,66),False),shiny_slime_in_a_bucket=(full((26,18,32),(52,40,60)),(44,34,52),(16,10,20),True))
def steam(n,c1,c2):
    """The hotter, the more of it: a bucket of a gas is upside down, and it comes out below."""
    r=random.Random(n+4); o=canvas()
    for y,x,R in sorted((25.6-(2+1.9*n)*abs(u)**1.6*r.random()+2.4*math.sqrt(1-u*u)*r.random(),16+10.6*u,r.uniform(2.4,3.9)) for u in (r.uniform(-1,1) for _ in range(20+6*n))):
        s={}; ball(s,x,y,R,.1,.42); m=mask(s).filter(ImageFilter.GaussianBlur(1.6)); puff=canvas(); p=puff.load(); q=(.5-(y-20)/9)*.5
        for (i,j),v in s.items(): p[i,j]=lit(c1,v+q) if v+q>0 else mix(c1,c2,min(1,-(v+q)*1.6))
        o.paste(puff,(0,0),m.point(lambda v:max(0,2*v-255)*15//16))
    up=canvas(); d=ImageDraw.Draw(up)
    for x,y,h in ((3.6,21,24),(28.6,21,26),(5.8,17,30),(26.8,17,32))[:n]:   # wisps that rise and thin out
        for k in range(h*4): t=k/h/4; a,b,R=x+1.5*math.sin(k*.11+x),y-k*.13,1.25*(1-t)+.25; d.ellipse(((a-R)*K,(b-R)*K,(a+R)*K,(b+R)*K),fill=(*lit(c1,.25),round(215*(1-t)**.7)))
    return stack(small(up.filter(ImageFilter.GaussianBlur(1.2))),BASE.rotate(180),small(o))
STEAMS=dict(steam=((228,232,240),(150,160,180)),steamier=((240,214,170),(184,142,92)),steamiest=((240,186,150),(182,108,80)),steamiester=((244,150,132),(182,62,54)))
def ender():
    """The Ender Bucket: dark, with stars in it. The game paints its three stones in the colours of its code; the ring says whose it is."""
    stars=marks(*((x,y,r,c) for x,y,r,c in ((10,9.6,.5,(120,240,210)),(13.4,7.8,.35,(190,150,255)),(15.6,10.6,.6,(90,210,190)),(18.4,8.4,.4,(230,255,250)),(21,10.4,.45,(170,120,250)),(23.4,8.8,.4,(120,240,210)),(12.4,11.6,.35,(230,255,250)),(19.4,12,.35,(120,240,210))))); o=dict(base=stack(bucket((92,78,134),(20,12,40))[0],stars))
    ring={}
    for j,y in PTS:
        for i,x in PTS:
            u=(x-16.5)/10.9
            if abs(u)<1 and 0<(t:=(y-11.4-4*math.sqrt(1-u*u))/2)<1: ring[i,j]=light(u,1-2*t,math.sqrt(1-u*u))+.1
    for n,c in dict(normal=(255,190,44),private=(110,232,240),team=(40,206,96)).items(): o[n]=skin(ring,c)
    for n in (1,2,3): s={}; egg(s,5.6+5.45*n,21.2-.5*(n!=2),2.1,2.4); o[f'band{n}']=skin(s,(244,244,248))
    return o
def buckets():
    """All of them, by the place they go to. "bucket_fluid" are the masks with which Forge fills the empty one. A list is a moving one."""
    m,q,a='assets/minecraft/textures/item/','assets/quark/textures/item/','assets/ad_astra/textures/item/'; r=random.Random(5); light=stack(FLUID,COVER)
    s={}; [ball(s,x,y,R,.12,.75) for y,x,R in sorted((10.4-5.4*(1-u*u)*r.random()+2.2*math.sqrt(1-u*u)*r.random(),16.5+9.4*u,r.uniform(1.5,2.9)) for u in (r.uniform(-1,1) for _ in range(90)))]; relief(s,1.2,.5)
    o={m+'bucket.png':BASE,m+'water_bucket.png':WATER,m+'lava_bucket.png':full((222,82,14),(255,188,56)),m+'milk_bucket.png':full((240,242,248),WHITE),m+'powder_snow_bucket.png':stack(BASE,tint(layers(s,'dull'),(244,252,255),(130,180,214))),
        **{f'assets/forge/textures/item/mask/bucket_{n}.png':i for n,i in dict(fluid=FLUID,fluid_drip=FLUID,light=COVER).items()},'assets/kubejs/textures/item/bucket.png':BASE,'assets/kubejs/textures/item/fluid.png':light,   # KubeJS has its own pair, for the pack's fluids
        a+'fuel_bucket.png':full((206,18,36),(255,84,72)),a+'oil_bucket.png':full((30,32,37),(70,76,86)),a+'cryo_fuel_bucket.png':cold(),a+'hydrogen_bucket.png':full((120,200,250),(206,240,255)).rotate(180),a+'oxygen_bucket.png':full((196,204,244),(242,246,255)).rotate(180),
        m+'cod_bucket.png':cod(),m+'salmon_bucket.png':salmon(),m+'pufferfish_bucket.png':puffer(),m+'tadpole_bucket.png':tadpole(),**{f'{q}axolotl_bucket_{n}.png':axolotl(*c) for n,c in AXOLOTLS.items()},**{f'{q}crab_bucket_{n}.png':crab(c) for n,c in CRABS.items()},
        **{f'assets/systeams/textures/item/{n}_bucket.png':steam(k+1,*c) for k,(n,c) in enumerate(STEAMS.items())},**{f'assets/endertanks/textures/item/bucket_{n}.png':i for n,i in ender().items()},
        **{f'{q}{n}.png':slime(*c) for n,c in SLIMES.items()},**{f'{q}{n}_excited.png':[slime(*c,.3-.7*math.cos(TAU*k/8)) for k in range(8)] for n,c in SLIMES.items()},q+'tropical_fish_bucket_base.png':swim(6,25)}
    o[m+'axolotl_bucket.png'],o[q+'crab_bucket.png']=o[q+'axolotl_bucket_lucy.png'],o[q+'crab_bucket_red.png']
    for k,l in (('a',{}),('b',TALL)):   # white, as the game gives them the colours of the fish
        i=wet(stack(*fish((236,236,240),WHITE,(206,206,214),**l))); o[f'{q}tropical_fish_bucket_{k}.png']=i; o.update({f'{q}tropical_fish_bucket_{k}_{n+1}.png':pattern(k,n,i) for n in range(6)})
    b=fish((240,104,20),(255,146,44),(236,98,18)); i=stack(*b); o[m+'tropical_fish_bucket.png']=stack(o[q+'tropical_fish_bucket_base.png'],wet(i),pattern('b',0,wet(stack(*fish((236,236,240),WHITE,(206,206,214)))))); return o
def place(p):
    for n,i in buckets().items(): p.put(n,*(film(i),moves(2,True)) if isinstance(i,list) else (i,))
    f='gtceu:item/bucket/bucket'; p.model(f,{**p.read(f),'textures':{'cover':'forge:item/mask/bucket_light'},'cover_is_mask':False})
