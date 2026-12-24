"""What is inside a machine or multiblock: a painted room behind the window in its front, 64 x 64, with the machine's parts at work in it. pack.py puts it on the casing.
picture(name,k) is one of the N pictures of a round, still(name) the machine at rest: no fire, sparks, bubbles or beams, and what is hot has gone dull.
A drawing is a function named as the machine, which gets k from 0 to N-1; whatever moves must be back where it was at N, or the picture jumps once a round."""
from PIL import Image,ImageChops,ImageDraw
import colorsys,math,random,functools
N=24
X0,Y0,X1,Y1=14,12,49,45   # the opening; put() draws nothing outside it
x0,y0,x1,y1=20,17,43,39   # the back wall, further away
WHITE,BLACK,STEEL,IRON,DARK,HOT,COPPER=(255,255,255),(0,0,0),(150,156,168),(142,148,160),(70,74,84),(255,150,50),(226,128,72); TAU=2*math.pi
REST=False   # the machine stands still
mix=lambda a,b,t:tuple(round(x+(y-x)*t) for x,y in zip(a,b))
lit=lambda c,f:mix(c,WHITE,min(1,f)) if f>0 else mix(c,BLACK,min(1,-f))
hot=lambda c:mix(c,(98,90,92),.62) if REST else c
wave=lambda t,a=0:.5-.5*math.cos(TAU*(t+a))
new=lambda:Image.new('RGBA',(64,64),(0,0,0,0))
def put(i,x,y,c):
    if X0<=x<=X1 and Y0<=y<=Y1: i.putpixel((x,y),tuple(max(0,min(255,round(v))) for v in c[:3])+(255,))
@functools.lru_cache(None)
def empty(tint,glow):
    """A box seen from the front: back wall, floor, ceiling and two sides, darker the further in, with light of the machine's colour on it."""
    i=new()
    for y in range(Y0,Y1+1):
        for x in range(X0,X1+1):
            l=(x-X0)/(x0-X0); r=(X1-x)/(X1-x1); t=(y-Y0)/(y0-Y0); b=(Y1-y)/(Y1-y1); m=min(l,r,t,b)
            if m>=1:
                c=(44,48,57); c=lit(c,-.22*(y-y0)/(y1-y0)); c=lit(c,-.35) if x in (27,36) else lit(c,.10) if x in (28,37) else c
                if y==y0 or x==x0: c=lit(c,-.4)
                c=mix(c,tint,(.10+glow)*max(0,1-math.hypot(x-31.5,y-29)/17))
            else:
                base=(84,90,102) if m==b else (30,33,39) if m==t else (52,56,66) if m==l else (64,69,80); c=lit(base,-.45*m)
                if m==b: c=mix(c,tint,(.10+glow)*.8);
            put(i,x,y,c)
    return i
def room(tint,glow=.0): return empty(tint,0 if REST else round(glow,2)).copy()
def shadow(i,cx,cy,rx,ry,f=.5):
    for y in range(64):
        for x in range(64):
            q=((x-cx)/rx)**2+((y-cy)/ry)**2
            if q<1 and i.getpixel((x,y))[3]: put(i,x,y,lit(i.getpixel((x,y)),-f*(1-q)))
def wheel(i,cx,cy,r,c,turn,teeth=0,deep=0,saw=False,spokes=0,hub=2.2):
    """A round part lit from the top left, that turns by turn of a whole round."""
    R=r+deep
    for y in range(int(cy-R)-1,int(cy+R)+3):
        for x in range(int(cx-R)-1,int(cx+R)+3):
            u,v=x-cx,y-cy; q=math.hypot(u,v); a=math.atan2(v,u)/(2*math.pi)-turn; e=r
            if teeth: s=(a*teeth)%1; e=r+deep*(s if saw else 1 if s<.5 else 0)
            if q>e: continue
            f=-(u+v)/(q+1)*.20*(q/r)
            if q>e-1.1: f+=.22 if u+v<0 else -.34
            k=c
            if spokes and hub+1<q<r-1.6 and (a*spokes)%1<.34: f-=.34
            if q<hub: k=lit(c,-.55) if q<hub-1 else lit(c,.35)
            put(i,x,y,lit(k,f))
def spark(i,x,y,c):
    if not REST: put(i,round(x),round(y),c)
def press(t): return (t/.2)**2 if t<.2 else 1 if t<.42 else 1-(t-.42)/.28 if t<.7 else 0
def box(i,a,b,c,d,q,g=.10):
    a,b,c,d=map(round,(a,b,c,d))
    for y in range(b,d+1):
        for x in range(a,c+1): put(i,x,y,lit(q,.34 if y==b else -.34 if y==d else .16 if x==a else -.24 if x==c else g*(1-2*(y-b)/max(1,d-b))))
def vcyl(i,a,b,c,d,q):
    a,b,c,d=map(round,(a,b,c,d))
    for x in range(a,c+1):
        f=.42-1.05*abs((x-a+.5)/(c-a+1)-.3)
        for y in range(b,d+1): put(i,x,y,lit(q,f-(.2 if y==d else 0)))
def hcyl(i,a,b,c,d,q):
    a,b,c,d=map(round,(a,b,c,d))
    for y in range(b,d+1):
        f=.42-1.05*abs((y-b+.5)/(d-b+1)-.3)
        for x in range(a,c+1): put(i,x,y,lit(q,f))
def ln(i,a,b,c,d,q,w=1):
    n=max(1,round(max(abs(c-a),abs(d-b))))
    for s in range(n+1):
        x,y=round(a+(c-a)*s/n),round(b+(d-b)*s/n)
        for u in range(w):
            for v in range(w): put(i,x+u,y+v,q)
def glow(i,cx,cy,r,q,f):
    if REST: return
    for y in range(max(Y0,int(cy-r)),min(Y1,int(cy+r))+1):
        for x in range(max(X0,int(cx-r)),min(X1,int(cx+r))+1):
            m=1-math.hypot(x-cx,y-cy)/r
            if m>0: put(i,x,y,mix(i.getpixel((x,y)),q,f*m))
def rise(i,n,a,b,top,low,q,t,seed=1,big=.35,f=.55):
    """n bubbles on their way up."""
    if REST: return
    r=random.Random(seed)
    for _ in range(n):
        x,p,v=r.uniform(a,b),(t*r.randint(1,2)+r.random())%1,r.random(); y=low-p*(low-top); x+=math.sin(TAU*(p+v))*.8; spark(i,x,y,lit(q,f))
        if v<big: spark(i,x+1,y,lit(q,f*.7)); spark(i,x,y+1,lit(q,f*.5)); spark(i,x+1,y+1,lit(q,f*.3))
def fluid(i,a,b,c,d,q,t,inside=None):
    """A liquid with a moving surface; inside says how wide it is on a row."""
    for x in range(a,c+1):
        s=b+round(.7*math.sin(x*.75+TAU*t))
        for y in range(s,d+1):
            if inside and not inside(x,y): continue
            put(i,x,y,lit(q,.5 if y==s else .22 if y==s+1 else .05-.42*(y-b)/max(1,d-b)))
def vessel(i,a,b,c,d,level,q,t):
    """A glass tank with metal at its top and bottom."""
    for y in range(b,d+1):
        for x in range(a,c+1): put(i,x,y,mix(i.getpixel((x,y)) if X0<=x<=X1 and Y0<=y<=Y1 else BLACK,(12,16,22),.45))
    fluid(i,a+1,level,c-1,d,q,t)
def rim(i,a,b,c,d):
    for y in range(b,d+1): put(i,a,y,(150,170,186)); put(i,c,y,(96,112,126)); put(i,a+2,y,mix(i.getpixel((min(max(a+2,X0),X1),min(max(y,Y0),Y1))),WHITE,.28))
    box(i,a-1,b-2,c+1,b,IRON); box(i,a-1,d,c+1,d+2,IRON)
def flame(i,cx,low,w,h,t,s=0):
    if REST: return
    for x in range(int(cx-w),int(cx+w)+1):
        m=max(0,1-((x-cx)/(w+.5))**2)**.6; H=h*m*(.78+.22*math.sin(TAU*(2*t+s)+x*1.7))+1.2*m*math.sin(TAU*(3*t-s)+x*2.9)
        for y in range(int(low-H),low+1):
            u=(low-y)/max(1,H)
            if 0<=u<=1: put(i,x,y,mix((255,238,150),(255,150,40),u*1.8) if u<.55 else mix((255,150,40),(206,60,18),(u-.55)*2.2))
def arc(i,a,b,c,d,seed,q=(150,200,255)):
    if REST: return
    r=random.Random(seed); x,y=a,b; n=5
    for s in range(1,n+1):
        u,v=a+(c-a)*s/n+(r.uniform(-2.6,2.6) if s<n else 0),b+(d-b)*s/n; ln(i,x+1,y,u+1,v,mix(q,BLACK,.25)); ln(i,x,y,u,v,mix(q,WHITE,.75)); x,y=u,v
def belt(i,y,k,step=.75):
    for x in range(X0,X1+1): put(i,x,y,(112,118,130)); put(i,x,y+1,(58,62,71) if (x-int(k*step))%6 else (150,156,168)); put(i,x,y+2,(34,37,43))
    for x in (18,27,36,45): wheel(i,x,y+4,2,(104,110,122),0,hub=.8)
def lump(i,x,y,q,s=4,n=0):
    for v in range(s):
        for u in range(s):
            if s>2 and u in (0,s-1) and v in (0,s-1): continue
            put(i,round(x+u),round(y+v),lit(q,(.34 if u+v<s-1 else -.28 if u+v>s else .02)))
def ingot(i,cx,y,w,h,q):
    for v in range(h):
        a=v//2
        for x in range(round(cx-w/2)-a,round(cx+w/2)+a): put(i,x,y+v,lit(q,.42 if v<2 else -.26 if v==h-1 or x>cx+w/2 else 0))
def dust(i,cx,y,w,h,q,seed=2):
    r=random.Random(seed)
    for x in range(round(cx-w),round(cx+w)+1):
        H=round(h*math.exp(-((x-cx)/(w*.62))**2)+.6*r.random())
        for v in range(H): put(i,x,y-v,lit(q,.34 if v==H-1 else r.uniform(-.3,.12)))
def steam(i,n,cx,low,high,t,seed=4,q=(205,214,224)):
    if REST: return
    r=random.Random(seed)
    for _ in range(n):
        p,x=(t+r.random())%1,cx+r.uniform(-1.5,1.5); y=low-p*(low-high); x+=math.sin(TAU*(p+r.random()))*(1+2*p)
        for u,v in ((0,0),(1,0),(0,1),(1,1)):
            X,Y=round(x+u),round(y+v)
            if X0<=X<=X1 and Y0<=Y<=Y1: put(i,X,Y,mix(i.getpixel((X,Y)),q,.62*(1-p)))
def rocky(i,a,b,c,d,q,seed=6,dy=0,h=12):
    r=random.Random(seed); n={(x,y):r.random() for x in range(40) for y in range(h)}
    for y in range(b,d+1):
        for x in range(a,c+1): v=n[(x-a)//2%40,((y+dy)//2)%h]; put(i,x,y,lit(q,(-.34 if v<.22 else .2 if v>.78 else .1*(v-.5))+(.2 if y==b else -.2 if y==d or x==c else 0)))
def slide(t,a=.76): return 0 if t<a else round(36*wave((t-a)/(1-a)/2))   # how far the belt has carried what is done; the next one comes 36 behind
def bender(k):
    t=k/N; i=room((255,208,64)); c=(255,204,70)
    shadow(i,31.5,42,17,3)
    path=lambda x:27.5+5.0*math.exp(-((x-31.5)/6.2)**2)
    for x in range(X0,X1+1):
        y=round(path(x)); m=(x-k*.75)%6<1
        for d,f in ((0,.45),(1,.05),(2,-.42)): put(i,x,y+d,lit(c,f-(.22 if m else 0)))
    wheel(i,31.5,22.5,7,STEEL,-t*.5,spokes=4)
    for x in (21.5,41.5): wheel(i,x,37,6,STEEL,t*.5,spokes=4)
    return i
def cutter(k):
    t=k/N; q=(120,214,255); i=room(q); r=random.Random(3)
    wheel(i,31.5,30,10.5,(188,196,208),t*8/12,teeth=12,deep=2.6,saw=True,spokes=3,hub=2.8)
    X=X0-16+round(k*(52/N))
    for y in range(35,41):   # the block being cut
        for x in range(X,X+16):
            f=.34 if y==35 else -.30 if y==40 else .02; f-=.2 if x==X+15 else 0
            put(i,x,y,lit((226,128,72),f if not (y<38 and abs(x-31.5)<1) else -.6))
    for y in range(41,46):
        for x in range(X0,X1+1): put(i,x,y,lit((96,102,115),.30 if y==41 else -.06*(y-41)))
    if X<33 and X+16>31:
        for n in range(9):
            p=(t*4+n*.137)%1; a=r.uniform(-2.7,-1.9); s=r.uniform(9,17); spark(i,31+math.cos(a)*s*p,35+math.sin(a)*s*p+14*p*p,mix((255,248,200),(255,120,30),p))
    return i
def electric_furnace(k):
    t=k/N; i=room((255,120,30),.30+.08*math.sin(2*math.pi*t))
    for n,y in enumerate((19,24,29)):
        g=.5+.5*math.sin(2*math.pi*(t-n*.16)); c=hot(mix((236,84,20),(255,190,84),g))
        for x in range(18,46):
            Y=y+round(1.3*math.sin(x*1.25))
            for d in (-1,2): p=i.getpixel((x,Y+d)); put(i,x,Y+d,mix(p,c,.35))
            put(i,x,Y,lit(c,.35)); put(i,x,Y+1,c)
    for x in range(X0,X1+1):   # the grate
        for y in (41,42): put(i,x,y,lit((92,84,84),.25 if y==41 else -.3))
        if x%5<2: put(i,x,43,(48,42,44)); put(i,x,44,(48,42,44))
    h=min(1,t/.7); c=mix((150,132,126),(255,176,70),h) if t<.86 else mix((255,176,70),(150,132,126),(t-.86)/.14)
    for y in range(34,41):   # an ingot that heats up
        a=(y-34)//2
        for x in range(25-a,39+a): put(i,x,y,lit(c,.42 if y<36 else -.22 if x>36+a or y==40 else 0))
    for n in range(5):
        p=(t+n*.21)%1; spark(i,18+n*6.6+math.sin(2*math.pi*(p+n*.3))*1.5,40-p*25,mix((255,220,120),(150,50,20),p))
    return i
def macerator(k):
    t=k/N; i=room((255,92,80)); r=random.Random(8); ore=(224,98,74)
    for n in range(0 if REST else 4):   # lumps fall in
        p=(t+n*.25)%1; x=26+[1,8,4,10][n]; y=8+p*17
        for v in range(4):
            for u in range(4):
                if (u in (0,3)) and (v in (0,3)): continue
                put(i,round(x+u),round(y+v),lit(ore if (u+v+n)%3 else STEEL,.3 if u+v<3 else -.25))
    wheel(i,22.5,29,7,(142,148,160),t*4/8,teeth=8,deep=2.8,hub=2.6); wheel(i,40.5,29,7,(142,148,160),.5/8-t*4/8,teeth=8,deep=2.8,hub=2.6)
    for n in range(16):   # and dust comes out
        p=(t*2+r.random())%1; x=31.5+r.uniform(-3.5,3.5)*(.5+p); spark(i,x,33+p*9,lit(ore,r.uniform(-.2,.45)))
    for x in range(20,44):
        h=round(4.2*math.exp(-((x-31.5)/6.5)**2)+.4*((x*7)%3))
        for y in range(45-h,46): put(i,x,y,lit(ore,(.32 if y==45-h else -.12)+(.12 if (x*5+y*3)%4==0 else 0)))
    return i
def alloy_smelter(k):
    t=k/N; i=room((255,150,60),.22)
    for n,(cx,q) in enumerate(((21,COPPER),(42,(214,222,234)))):
        s=1 if n==0 else -1
        for y in range(9): [put(i,x,16+y,lit((136,130,138),(.3 if x<cx-3+y//3 else -.3 if x>cx+3-y//3 else .06)-.04*y)) for x in range(cx-6+y//3,cx+7-y//3)]
        ln(i,cx-5,15,cx+5,15,mix(q,WHITE,.35)); ln(i,cx-5,16,cx+5,16,q); x=cx+s*6
        for y in range(16,37 if not REST else 16): f=.4 if (y-k*2)%8<2 else 0; put(i,x,y,lit(q,f+.15)); put(i,x+1,y,lit(q,f-.12))
        ln(i,cx+s*5,16,x,16,q)
    box(i,20,35,43,43,(84,80,86)); glow(i,31.5,34,13,(255,150,50),.5)
    for x in range(22,42): y=36+(1 if math.sin(x*.8+TAU*t)>.5 else 0); [put(i,x,v,lit(hot(HOT),.45 if v==y else .1)) for v in range(y,39)]
    return i
def arc_furnace(k):
    t=k/N; i=room((255,190,120),.25+.12*(k//2%3)/2); box(i,16,36,47,43,(86,82,88))
    for x in range(18,46): y=36+(1 if math.sin(x*.9-TAU*t)>.4 else 0); [put(i,x,v,lit(hot((255,164,60)),.5 if v==y else .1)) for v in range(y,40)]
    for n,x in enumerate((19,30,41)):
        vcyl(i,x,12,x+4,25,(84,87,97)); [put(i,x+u,25-v,hot(mix((255,226,150),(210,80,30),v/3))) for u in range(5) for v in range(3)]
        arc(i,x+2,26,x+2+random.Random(k//2+n*9).uniform(-3,3),36,k//2*7+n); glow(i,x+2,31,8,(190,215,255),.35)
    return i
def assembler(k):
    t=k/N; i=room((110,150,255),.08); o=slide(t); belt(i,40,o,1); placed=t>.5
    for x,full in ((31+o,placed),(31-36+o,False)):
        box(i,x-9,34,x+9,39,(118,128,150)); box(i,x-3,32,x+3,34,(60,64,74))
        if full: box(i,x-3,29,x+3,33,HOT)
    box(i,14,13,49,16,DARK); X=31-14*(wave(min(1,max(0,(t-.6)/.4)))); L=8*wave(t/.66) if t<.66 else 0; box(i,X-4,14,X+4,18,(104,120,176)); vcyl(i,X-1,18,X+1,22+L*.55,IRON); y=round(21+L*.55); box(i,X-5,y,X+5,y+2,IRON); box(i,X-5,y+2,X-4,y+6,IRON); box(i,X+4,y+2,X+5,y+6,IRON)
    if not placed: box(i,X-3,y+3,X+3,y+7,HOT)
    return i
def autoclave(k):
    t=k/N; q=(70,170,250); i=room(q,.12); vessel(i,17,16,46,40,20,q,t); s=4+7*min(1,t/.8) if t<.92 else 11-7*(t-.92)/.08; ln(i,31,14,31,round(30-s),(190,196,206))
    for y in range(18,41):
        for x in range(18,46):
            u,v=x-31.5,y-30
            if abs(u)*1.5+abs(v)<s: put(i,x,y,lit((206,130,255),(.5 if u<0 and v<0 else .16 if v<0 else -.05 if u<0 else -.3)+(.2 if abs(u)<.6 else 0)))
    rise(i,9,19,44,21,39,q,t); rim(i,17,16,46,40); return i
def block_breaker(k):
    t=k/N; i=room((190,190,200)); shake=k%2 if t<.85 else 0; rocky(i,29,22,46,41,(134,138,146))
    r=random.Random(12); n=int(t/.85*4)
    for m in range(min(4,n+1)):
        x,y=29,31
        for _ in range(6): u,v=x+r.randint(1,4),y+r.randint(-3,3)*(1 if m%2 else -1); ln(i,x,y,min(u,45),min(max(v,23),40),(42,44,50)); x,y=min(u,45),min(max(v,23),40)
    hcyl(i,14,26,20-1+shake,36,(228,170,60))
    for x in range(20,30):
        h=5.4*(1-(x-20)/10)
        for y in range(round(31-h),round(31+h)+1): put(i,x+shake,y,lit(IRON,(.3 if (x+y-k*2)%5<2 else -.25)-.03*(y-31)))
    for m in range(8): p=(t*3+r.random())%1; a=r.uniform(1.9,4.2); spark(i,29+math.cos(a)*p*11,31+math.sin(a)*p*11+8*p*p,lit((150,154,162),r.uniform(-.2,.4)))
    return i
def brewery(k):
    t=k/N; q=(246,176,56); i=room(q,.12); flame(i,31.5,45,7,6,t); inn=lambda x,y:math.hypot(x-31.5,y-30.5)<9.6
    for y in range(20,41):
        for x in range(21,43):
            if math.hypot(x-31.5,y-30.5)<10.6: put(i,x,y,(150,170,186) if not inn(x,y) else (34,38,46))
    fluid(i,21,26,42,40,q,t,inn); [put(i,x,y,(255,244,214) if (x+y)%3 else (236,214,166)) for y in (25,26,27) for x in range(22,42) if inn(x,y) and y>=25+.8*math.sin(x+TAU*t)]
    rise(i,9,25,38,28,38,q,t); [put(i,x,y,(150,170,186) if x in (28,35) else (44,49,58)) for y in range(14,22) for x in range(28,36)]; box(i,27,13,36,15,IRON); steam(i,5,31,20,12,t); [put(i,25+n//3,27-n//2+4,mix(i.getpixel((25+n//3,31-n//2)),WHITE,.6)) for n in range(6)]; return i
def canner(k):
    t=k/N; q=(80,214,120); i=room(q,.08); o=0 if t<.6 else round(16*wave((t-.6)/.8)); belt(i,40,o,1); d=round(5*press(min(1,t/.86)))
    for n in (-2,-1,0,1,2):
        x=31+n*16+o; full=n>0 or n==0 and t>.45; vcyl(i,x-5,28,x+5,39,(196,202,212)); box(i,x-5,32,x+5,36,q if full else (112,120,132)); ln(i,x-4,28,x+4,28,mix(q,WHITE,.3) if full else (40,44,52))
    vcyl(i,28,12,34,18+d,IRON); vcyl(i,30,18+d,32,22+d,DARK)
    if .12<t<.45 and not REST: ln(i,31,23+d,31,28,lit(q,.4))
    return i
def drum(i,cx,cy,R,t,qs,m,back):
    """A round drum with m tubes that spin and leave a trail."""
    for y in range(int(cy-R)-1,int(cy+R)+2):
        for x in range(int(cx-R)-1,int(cx+R)+2):
            u,v=x-cx,y-cy; q=math.hypot(u,v)
            if q>R: continue
            if q>R-2.2: put(i,x,y,lit(IRON,-(u+v)/(q+1)*.3)); continue
            c=lit(back,-.3+.3*q/R); a=(math.atan2(v,u)/TAU-t)%1*m; 
            if R*.36<q<R*.80: c=mix(c,qs[int(a+1)%m%len(qs)],max(0,(a%1)-.12)**1.6)
            put(i,x,y,c)
    for n in range(m): a=TAU*(t+n/m); X,Y=cx+math.cos(a)*R*.58,cy+math.sin(a)*R*.58; wheel(i,X,Y,2.7,qs[n%len(qs)],0,hub=1)
    wheel(i,cx,cy,3,(176,182,194),t,hub=1.4)
def centrifuge(k): i=room((232,110,255),.10); drum(i,31.5,28.5,14,k/N*4/3,((236,110,255),(90,200,255)),6,(52,44,66)); return i
def chemical_bath(k):
    t=k/N; q=(44,206,196); i=room(q,.12); d=round(13*wave(t)); hot=(190,120,90); y=16+d
    ln(i,31,12,31,y,(170,176,188)); ln(i,31,y,25,y+4,(170,176,188)); ln(i,31,y,38,y+4,(170,176,188)); box(i,24,y+4,39,y+11,COPPER if t>.5 else (150,110,96))
    if t>.55: [spark(i,x,y+12+(t*4+x*.31)%1*8,lit(q,.5)) for x in (25,29,33,38)]
    for x in range(17,47):
        s=30+round(.8*math.sin(x*.7+TAU*t)); [put(i,x,v,mix(i.getpixel((x,v)),lit(q,.4 if v==s else -.02*(v-30)),1 if v==s else .72)) for v in range(s,43)]
    rise(i,9,19,44,31,41,q,t); [put(i,x,v,(150,170,186) if x==16 else (96,112,126)) for x in (16,47) for v in range(26,43)]; box(i,15,42,48,44,IRON); return i
def chemical_reactor(k):
    t=k/N; q=(76,220,112); i=room(q,.16); half=lambda y:3.5 if y<21 else 3.5+(y-21)*.47; inn=lambda x,y:abs(x-31.5)<half(y)
    for n,(x,c) in enumerate(((17,(80,150,255)),(43,(255,214,70)))): vcyl(i,x,12,x+3,17,IRON); s=1 if n==0 else -1; ln(i,x+(3 if n==0 else 0),17,31 if n==0 else 32,20,IRON,2)
    for y in range(18,43):
        for x in range(14,50):
            if abs(x-31.5)<half(y)+1.2: put(i,x,y,(158,178,194) if not inn(x,y) else (32,37,44))
    for y in range(20,20 if REST else 29): put(i,31,y,(80,150,255) if (y-k)%4<2 else (32,37,44)); put(i,33,y,(255,214,70) if (y-k+2)%4<2 else (32,37,44))
    fluid(i,17,28,46,41,q,t,inn); rise(i,11,24,39,29,40,q,t,big=.6); ln(i,17,42,46,42,(158,178,194)); [put(i,29-n//2,24+n*2,(214,226,236)) for n in range(7)]; steam(i,4,31,18,12,t,q=(150,240,170)); return i
def circuit_assembler(k):
    t=k/N; i=room((110,150,255),.10)
    for y in range(29,43):
        a=round(20-(y-29)*.32); b=63-a
        for x in range(a,b+1): put(i,x,y,lit((34,140,78),.3 if y==29 else -.4 if y>40 else -.2 if (x*2+y)%11==0 else 0))
    for x,y in ((22,32),(36,31),(20,38),(41,36)): ln(i,x,y,x+4,y,(240,200,90)); ln(i,x+4,y,x+4,y+2,(240,200,90))
    p=((25,33),(37,35),(28,38)); n=int(t*3)%3; f=t*3%1
    for m,(x,y) in enumerate(p):
        if m<n or m==n and f>.45: box(i,x-3,y-2,x+3,y+1,(40,42,50)); [put(i,x+u,y+2,(226,200,130)) for u in (-2,0,2)]
    (a,b),(c,d)=p[(n-1)%3],p[n]; e=min(1,f/.35); e=e*e*(3-2*e); X,Y=a+(c-a)*e,b+(d-b)*e; h=0 if .4<f<.8 else 4; box(i,14,13,49,15,DARK); box(i,X-4,14,X+4,19,(104,120,176)); vcyl(i,X-1,19,X+1,Y-7-h,IRON); vcyl(i,X,Y-7-h,X,Y-3-h,(220,190,110))
    if h==0: glow(i,X,Y-1,8,(140,200,255),.7); [spark(i,X+math.cos(s*2.1+k)*3*(1+k%2),Y-2-abs(math.sin(s*2.1+k))*5,(225,240,255)) for s in range(5)]
    else:
        if f<.45: box(i,X-3,Y-7,X+3,Y-4,(40,42,50))
    return i
def compressor(k):
    t=k/N; i=room((255,208,64)); d=round(12*press(t)); o=slide(t)
    for x,done in ((31+o,t>.2),(31-36+o,False)):
        h=max(4,18-d-3) if not done else 4
        if done: box(i,x-9,40-h,x+9,39,(255,204,70))
        else: dust(i,x,39,9,min(11,34-(20+d)+4),(255,204,70))
    box(i,17,40,46,45,(96,102,115)); vcyl(i,28,12,35,21+d,(176,182,194)); box(i,20,20+d,43,23+d,(118,124,137)); box(i,22,23+d,41,24+d,DARK)
    if .2<t<.3: [spark(i,31+s*(11+30*(t-.2)*3),38-abs(s)*2,(255,240,190)) for s in (-1,-.9,.9,1)]
    return i
def distillery(k):
    t=k/N; q=(190,96,240); i=room(q,.10); flame(i,23,45,4,5,t); inn=lambda x,y:math.hypot(x-23,y-33)<6.3
    for y in range(25,42):
        for x in range(14,32):
            if math.hypot(x-23,y-33)<7.4: put(i,x,y,(158,178,194) if not inn(x,y) else (32,37,44))
    fluid(i,16,32,30,40,q,t,inn); rise(i,6,19,27,33,38,q,t); path=[(23,y) for y in range(26,17,-1)]+[(x,17) for x in range(23,41)]+[(40,y) for y in range(18,28)]
    for x,y in path: put(i,x-1,y,(150,160,174)) if y>17 else put(i,x,y-1,(196,204,216)); put(i,x+1,y,(96,104,118)) if y>17 else put(i,x,y+1,(96,104,118))
    for n,(x,y) in enumerate(path): put(i,x,y,mix((50,44,62),lit(q,.4),1 if (n-k*1.5)%9<3 else .35))
    spark(i,40,28+(t*3%1)*7,lit((110,200,255),.4)); spark(i,40,29+(t*3%1)*7,(110,200,255)); fluid(i,36,36,45,42,(110,200,255),t); [put(i,x,y,(158,178,194)) for x in (35,46) for y in range(31,43)]; ln(i,35,43,46,43,(158,178,194)); return i
def electrolyzer(k):
    t=k/N; q=(74,140,250); i=room(q,.14); vessel(i,16,20,47,41,24,q,t)
    for x,c in ((21,(255,86,70)),(38,(70,200,255))): vcyl(i,x,16,x+4,38,(186,192,204)); box(i,x-1,13,x+5,17,c); rise(i,10,x-3,x+7,25,38,mix(q,c,.35),t,seed=x,f=.7)
    rim(i,16,20,47,41); box(i,21,14,25,18,(255,86,70)); box(i,38,14,42,18,(70,200,255))
    if k//2%3!=1: arc(i,27,16,37,16+random.Random(k//2).uniform(-1,2),k//2,(200,170,255))
    return i
def electromagnetic_separator(k):
    t=k/N; i=room((255,90,80)); belt(i,40,k); r=random.Random(5)
    for y in range(12,31):
        for x in range(18,46):
            u,v=x-31.5,y-22; R=math.hypot(u,min(0,v)); a=abs(u) if v>0 else R
            if 5.2<a<11.5: put(i,x,y,lit((226,54,48) if y<26 else (212,218,228),(.26 if a>10.4 and u<0 else -.3 if a>10.4 else .12*(-u/11))))
    for n in range(7): x=(n*36/7+k*.75*2)%36+14; lump(i,x,37,(150,118,84),3)
    for n in range(0 if REST else 8): p=(t+n/8)%1; a=22.5 if n%2 else 40; x=a+(r.uniform(-4,4))*(1-p)*1.6; y=37-6*p-2*p*p; lump(i,x,y,(120,170,230),2)
    for s in range(3):
        f=0 if REST else .55*(1-((t*2+s/3)%1)); R=3+7*((t*2+s/3)%1)
        for x in range(20,44):
            for a in (23,40):
                if abs(math.hypot(x-a,0)-R)<.5: y=round(32+R*.4); put(i,x,y,mix(i.getpixel((x,y)),(150,200,255),f))
    return i
def extractor(k):
    t=k/N; q=(255,150,60); i=room((64,196,255),.08); s=round(6*press(t)); w=9-s*.8
    for y in range(20,35):
        for x in range(20,44):
            u,v=(x-31.5)/w,(y-27.5)/(6+s*.25)
            if u*u+v*v<1: put(i,x,y,lit(q,-.32*(u+v)))
    hcyl(i,14,25,17+s,30,(176,182,194)); box(i,17+s,18,20+s,36,(118,124,137)); hcyl(i,46-s,25,49,30,(176,182,194)); box(i,43-s,18,46-s,36,(118,124,137))
    if .1<t<.85: [spark(i,x,34+((t*4+x*.37)%1)*5+v,lit(q,.35-v*.3)) for x in (28,31,35) for v in (0,1)]
    fluid(i,21,40,42,43,q,t); [put(i,x,y,IRON) for x in (20,43) for y in range(38,45)]; box(i,20,43,43,45,IRON); return i
def extruder(k):
    t=k/N; i=room((255,140,50),.14); p=t/.85 if t<.85 else 1-(t-.85)/.15; x=round(15+11*p); box(i,14,17,36,21,(104,110,122)); box(i,14,36,36,40,(104,110,122))
    for y in range(22,36): [put(i,u,y,lit(hot(mix((255,120,40),(255,226,130),(u-x)/16)),.12-.03*abs(y-29))) for u in range(x,34)]
    hcyl(i,14,26,x-3,32,(176,182,194)); box(i,x-3,22,x,35,(130,136,150)); box(i,34,16,38,41,(92,98,112))
    for u in range(34,50): [put(i,u,y,lit(hot(mix((255,226,130),(255,120,40),(u-34)/15)),(.35 if y==27 else -.3 if y==31 else .05)+(.18 if (u-k)%6==0 else 0))) for y in range(27,32)]
    glow(i,36,29,12,(255,150,60),.3); [vcyl(i,a,41,a+3,45,DARK) for a in (17,31,43)]; return i
def fermenter(k):
    t=k/N; q=(158,176,52); i=room(q,.10); vessel(i,18,18,45,41,23,q,t); r=random.Random(9)
    for _ in range(26): x,y,a=r.uniform(20,43),r.uniform(27,40),r.random(); spark(i,x+math.sin(TAU*(t+a))*1.6,y+math.cos(TAU*(t+a))*1.2,lit((116,122,36),r.uniform(-.3,.2)))
    [put(i,x,y,lit((232,226,176),-.2 if (x*3+y*5+k//4)%5==0 else .1)) for x in range(19,45) for y in range(21,25) if y>21+math.sin(x*.9+TAU*t)*.9]; rise(i,12,21,42,25,39,q,t,seed=7,big=.7); rim(i,18,18,45,41); vcyl(i,29,12,34,15,COPPER); steam(i,3,31,15,12,t); return i
def fluid_heater(k):
    t=k/N; i=room((255,110,60),.16); path=[]; rows=(16,24,32,40)
    for n,y in enumerate(rows):
        l=[(x,y) for x in range(18,46)]; path+=l if n%2==0 else l[::-1]
        if n<3: path+=[(45 if n%2==0 else 18,v) for v in range(y+1,rows[n+1])]
    for x in range(19,45):
        for y in (20,28,36): g=.5+.5*math.sin(TAU*(t*1-x*.02-y*.1)); Y=y+(1 if x%4<2 else 0); put(i,x,Y,hot(mix((220,70,20),(255,206,100),g))); put(i,x,Y+1,hot(mix((120,40,18),(200,90,30),g)))
    for x,y in path: [put(i,x+u,y+v,(168,176,190) if u+v<0 else (92,98,110)) for u in (-2,2) for v in (-2,-1,0,1,2)]; [put(i,x+u,y+v,(168,176,190) if v<0 else (92,98,110)) for v in (-2,2) for u in (-1,0,1)]
    for n,(x,y) in enumerate(path):
        c=mix((60,140,255),(255,92,50),n/len(path)); c=lit(c,.45 if (n-k*2)%12<3 else 0); [put(i,x+u,y+v,lit(c,.12 if v<0 else -.18 if v>0 else 0)) for u in (-1,0,1) for v in (-1,0,1)]
    return i
def fluid_solidifier(k):
    t=k/N; i=room((255,150,60),.12*(1-t)); o=slide(t); belt(i,42,o,1)
    for x,v in ((31+o,t),(31-36+o,0)):
        box(i,x-12,31,x+12,41,(110,116,130)); h=min(1,max(0,(v-.08)/.36)); c=mix((255,166,60),(150,178,214),min(1,max(0,(v-.46)/.26))); [put(i,u,y,(34,36,42)) for y in range(31,39) for u in range(x-8,x+9)]
        for y in range(39-round(7*h),39): [put(i,u,y,lit(c,.42 if y==39-round(7*h) else -.03*(y-32))) for u in range(x-8,x+9)]
    vcyl(i,27,12,36,18,(92,88,96)); vcyl(i,29,18,34,21,DARK)
    if t<.46: [put(i,u,y,lit(HOT,(.4 if (y-k*2)%7<2 else .1)-(.2 if u==32 else 0))) for y in range(21,round(38-7*min(1,max(0,(t-.08)/.36)))+1) for u in (31,32)]; glow(i,31.5,32,11,(255,150,50),.35)
    elif t<.8: steam(i,5,31,31,20,t*2)
    return i
def forge_hammer(k):
    t=k/N*2%1; i=room((255,170,70),.08); d=round(12*press(t)); [ln(i,24-(y>40)*2,y,39+(y>40)*2,y,lit((92,98,112),-.05*(y-38))) for y in range(38,46)]; box(i,18,35,45,39,(118,124,137)); ingot(i,31.5,31+(1 if .18<t<.45 else 0),12,4,hot(lit((255,140,46),.25 if .2<t<.5 else 0)))
    vcyl(i,29,12,34,14+d,(150,120,84)); box(i,22,11+d,41,18+d,(150,156,168)); box(i,24,18+d,39,19+d,DARK)
    if .18<t<.62:
        p=(t-.18)/.44; r=random.Random(int(k/N*2)); glow(i,31.5,32,12*(1-p)+1,(255,220,150),.6*(1-p))
        for _ in range(14): a=r.uniform(-3.1,-.05); s=r.uniform(10,20); spark(i,31.5+math.cos(a)*(6+s*p),32+math.sin(a)*s*p*.8+15*p*p,mix((255,250,205),(255,110,24),p))
    return i
def forming_press(k):
    t=k/N; q=(96,160,255); i=room(q,.08); d=round(9*press(t)); o=slide(t); [vcyl(i,x,12,x+3,42,(176,182,194)) for x in (16,44)]
    teeth=lambda x:3 if (x-22)%8<4 else 0
    for x,done in ((31+o,t>.2),(31-36+o,False)):
        for u in range(x-9,x+10):
            if done: h=teeth(u-o); [put(i,u,y,lit(q,.42 if y==33+h else 0 if y<36+h else -.3)) for y in range(33+h,37+h)]
            else: [put(i,u,y,lit(q,.42 if y==31 else 0 if y<33 else -.3)) for y in range(31,34)]
    for x in range(20,44): [put(i,x,y,lit((104,110,122),.3 if y==37+teeth(x) and not (t>.2 and o==0) else -.02*(y-37))) for y in range(37+teeth(x),45)]
    box(i,15,13+d,48,19+d,(118,124,137)); [put(i,x,y+d,lit((130,136,150),-.35 if y==20+teeth(x) else -.05)) for x in range(20,44) for y in range(20,21+teeth(x))]; vcyl(i,27,12,36,13+d,(176,182,194)); box(i,15,43,48,45,DARK); return i
def fan(i,cx,cy,R,n,t,q,twist=.05,hub=3,w=.55):
    for y in range(int(cy-R)-1,int(cy+R)+2):
        for x in range(int(cx-R)-1,int(cx+R)+2):
            u,v=x-cx,y-cy; r=math.hypot(u,v)
            if r>R: continue
            if r>R-1.7: put(i,x,y,lit((118,124,137),-(u+v)/(r+1)*.35)); continue
            a=((math.atan2(v,u)/TAU-t)*n+r*twist)%1
            put(i,x,y,lit(q,.36-.95*a/w) if a<w else mix((26,29,35),q,.10+.22*max(0,(a-.8)*3)))
    wheel(i,cx,cy,hub,lit(q,-.1),0,hub=1.2)
def gas_collector(k):
    t=k/N; q=(170,214,244); i=room(q,.08); fan(i,31.5,28.5,14.6,5,t*8/5,q,.04); r=random.Random(3)
    for _ in range(0 if REST else 12):
        a,p=r.uniform(0,TAU),(t*2+r.random())%1
        for s in range(3): R=20-15*p+s*1.3; X,Y=round(31.5+math.cos(a+p)*R),round(28.5+math.sin(a+p)*R); X0<=X<=X1 and Y0<=Y<=Y1 and put(i,X,Y,mix(i.getpixel((X,Y)),WHITE,.75-.2*s))
    return i
def air_scrubber(k):
    t=k/N; i=room((120,220,190),.08); r=random.Random(8); fan(i,41.5,28.5,7.6,4,t*1.5,(150,216,206),.06,2)
    for y in range(14,44):
        for x in range(26,32): put(i,x,y,lit((226,228,220),-.45 if (x+y)%3==0 else -.08 if x>28 else .1))
        if r.random()<.5: put(i,25,y,(120,88,52)); put(i,26,y,(150,116,76))
    box(i,24,12,33,14,IRON); box(i,24,43,33,45,IRON)
    for _ in range(0 if REST else 16): p,y,s=(t+r.random())%1,r.uniform(15,42),r.random(); X=14+p*11; lump(i,X,y+math.sin(TAU*(p+s)),lit((136,98,56),r.uniform(-.2,.25)),2 if s>.4 else 1)
    for _ in range(0 if REST else 9): p,y=(t*2+r.random())%1,r.uniform(15,42); X=33+p*16; [X+u<=X1 and put(i,round(X+u),round(y),mix(i.getpixel((min(X1,round(X+u)),round(y))),(170,240,255),.7-.2*u)) for u in range(3)]
    return i
def laser_engraver(k):
    t=k/N; i=room((255,60,60),.10); p=1-abs(2*t-1); X=round(20+22*p)
    for x in range(16,48):
        for y in range(37,43):
            if ((x-31.5)/16)**2+((y-39.5)/3.4)**2<1: put(i,x,y,lit((150,120,206),(.3 if y<39 else -.12)+.16*math.sin(x*.5+y)))
    [put(i,x,39+(x%3==0),(255,240,200) if abs(x-X)<4 else (255,150,70)) for x in range(20,X+1) if x%4!=3]
    box(i,14,13,49,15,DARK); box(i,X-5,14,X+5,21,(150,156,168)); box(i,X-3,21,X+3,24,DARK); put(i,X,24,(255,120,110)); glow(i,X,39,10,(255,90,70),.65)
    for y in range(25,25 if REST else 40): put(i,X-1,y,mix(i.getpixel((max(X0,X-1),y)),(255,50,50),.7)); put(i,X,y,(255,214,206)); put(i,X+1,y,mix(i.getpixel((min(X1,X+1),y)),(255,50,50),.7))
    r=random.Random(k)
    for _ in range(6): a=r.uniform(-2.9,-.2); s=r.uniform(2,8); spark(i,X+math.cos(a)*s,38+math.sin(a)*s,mix((255,244,200),(255,120,60),s/8))
    return i
def lathe(k):
    t=k/N; i=room((255,208,64)); p=t/.84 if t<.84 else 1-(t-.84)/.16; X=round(41-18*p); q=(150,158,174)
    for x in range(20,45):
        h=3 if x>X else 6
        for y in range(26-h,27+h): f=.45-1.0*abs((y-26+h)/(2*h+1)-.3)*1.1; put(i,x,y,lit(q,f+(.16 if (y+k*2+x//9)%7==0 else 0)))
    box(i,14,17,19,35,(104,110,122)); [box(i,18,y,21,y+3,(150,156,168)) for y in ((18+k*2)%14+17,(25+k*2)%14+17)]; vcyl(i,45,20,49,42,(104,110,122)); [put(i,45-u,26+v,lit(IRON,.2)) for u in range(3) for v in range(-u//2,2-u//2)]
    box(i,14,41,49,45,(84,90,102)); box(i,X-3,36,X+5,41,(118,124,137)); [ln(i,X,34-n+3,X+3,34-n+3,lit((255,206,90),.2 if n%2 else 0)) for n in range(5)]
    if t<.84:
        r=random.Random(4)
        for _ in range(9): a,b=(t*4+r.random())%1,r.uniform(-1.9,-.6); spark(i,X+math.cos(b)*10*a,32+math.sin(b)*8*a+16*a*a,lit((255,214,120),.3*(1-a)))
    return i
def miner(k):
    t=k/N; i=room((255,170,60)); r=random.Random(5); rocky(i,14,27,49,45,(124,112,104),dy=k,h=12); ore=[(r.randint(14,48),r.randint(0,23),c) for c in ((90,220,255),(255,96,80),(255,206,72))*3]
    for x,y,c in ore: Y=27+(y-k)%24; lump(i,x,Y,c,3) if Y>27 else None
    for y in range(27,43): h=max(0,7.6-max(0,y-32)*.7); [put(i,x,y,(24,22,24)) for x in range(round(31.5-h),round(31.5+h)+1)]
    vcyl(i,29,12,34,24,(176,182,194)); box(i,26,20,37,25,(228,170,60))
    for y in range(26,43):
        h=6.2 if y<32 else 6.2-(y-32)*.62; [put(i,x,y,lit(IRON,(.34 if (x+y*2-k*2)%8<3 else -.22)-.03*(x-31))) for x in range(round(31.5-h),round(31.5+h)+1)]
    for _ in range(12): p,a=(t*3+r.random())%1,r.choice((-1,1)); spark(i,31.5+a*(7+9*p*r.uniform(.5,1)),27-12*p+16*p*p,lit((150,136,124),r.uniform(-.2,.4)))
    return i
def mixer(k):
    t=k/N; A,B=(70,222,120),(70,170,255); i=room(A,.12); vessel(i,17,18,46,41,22,A,t)
    for y in range(22,42):
        for x in range(18,46):
            s=22+round(1.6*((x-31.5)/14)**2*-1+1.2)
            if y>=s: f=.5+.5*math.sin((x-31.5)*.34*math.cos(y*.13)+y*.42+TAU*t*2); put(i,x,y,lit(mix(A,B,round(f*4)/4),.45 if y==s else .08-.02*(y-22)))
    vcyl(i,30,12,33,38,(196,202,212))
    for y,a in ((29,0),(36,.25)):
        w=12*math.cos(TAU*(t+a)); b=sorted((31.5-w,31.5+w)); [put(i,x,y+v,lit((206,212,222),(.25 if v==0 else -.2)+(.15 if (x-31.5)*w>0 else -.1))) for x in range(round(b[0]),round(b[1])+1) for v in range(3)]
    rise(i,7,20,43,24,40,A,t); rim(i,17,18,46,41); return i
def ore_washer(k):
    t=k/N; q=(70,170,250); i=room(q,.10); r=random.Random(6); s=round(math.sin(TAU*t*4)); box(i,14,13,49,16,(90,130,190))
    for x in (19,31,43):
        box(i,x-1,16,x+2,18,IRON)
        for n in range(9): p=(t*4+n/9)%1; [spark(i,x+.5+(n%3-1)*p*5,18+p*13+v,lit(q,.55-.3*v)) for v in (0,1)]
    for n in range(7): j=n*5; x=16+(j+k*1.25*36/30)%36; lump(i,x-2,30+(n%2)-abs(math.sin(TAU*(t*4+n*.3)))*2,((206,110,76),(150,118,84),(206,110,76))[n%3],4)
    for x in range(15,49): put(i,x,34+s*(x%2),(176,182,194)); put(i,x,35,(104,110,122) if x%3 else (30,33,39))
    [spark(i,16+n*3,36+(t*4+n*.37)%1*4,(150,120,96) if n%3==0 else lit(q,.4)) for n in range(11)]; fluid(i,15,40,48,45,mix(q,(120,96,80),.25),t); return i
def packer(k):
    t=k/N; q=(200,146,88); i=room(q,.05); o=slide(t); belt(i,42,o,1); f=min(1,max(0,(t-.42)/.2))
    for n,c in enumerate(((255,206,72),(90,200,255))):
        p=t/.2-n*.9
        if 0<=p<=1 and not REST: lump(i,28+n*3,12+20*p*p,c,5)
    for x,s in ((31+o,f),(31-36+o,0)):
        box(i,x-9,31,x+9,41,q); ln(i,x-8,31,x+8,31,(70,48,30) if s<1 else lit(q,.35)); box(i,x-2,35,x+2,38,(236,226,206))
        for m in (-1,1): a=(1-s)*2.2; X,Y=x+m*9,31; ln(i,X,Y,X-m*8*math.cos(a),Y-8*math.sin(a),lit(q,.25)); ln(i,X,Y-1,X-m*8*math.cos(a),Y-1-8*math.sin(a),lit(q,.1))
        if s>=1: ln(i,x-1,31,x-1,34,(236,214,150),2); ln(i,x-9,30,x+9,30,(236,214,150))
    return i
def polarizer(k):
    t=k/N; i=room((150,130,255),.08)
    for m in (-1,1):
        for R in (8,13):
            for s in range(80):
                a=math.pi*s/79; x,y=round(31.5-math.cos(a)*(R+4)),round(28.5+m*(5+math.sin(a)*R*.85)); f=((s/79*3-t*2)%1)
                if X0<=x<=X1 and Y0<=y<=Y1: put(i,x,y,mix(room((150,130,255),.08).getpixel((x,y)),mix((255,100,90),(90,150,255),s/79),.12 if REST else .35+.6*(f>.7)))
    for x in range(15,49): [put(i,x,y,lit((232,64,56) if x<32 else (64,120,240),.42-1.05*abs((y-25.5)/7-.3))) for y in range(26,32)]
    for x in range(20,45,4):
        g=.5+.5*math.sin(TAU*(t*2-x*.05))
        for y in range(22,36): X=x+round(1.6*math.sin((y-22)/13*math.pi)); put(i,X,y,lit(mix(COPPER,(255,214,130),g*.6),.35-.055*abs(y-26))); put(i,X+1,y,lit(COPPER,-.4))
    return i
def rock_crusher(k):
    t=k/N; i=room((255,120,40),.10); r=random.Random(7); h=round(13*min(1,t/.6)); o=0 if t<.78 else round(16*((t-.78)/.22)**2)
    if h: rocky(i,25,43-h+o,38,43+o,(132,136,144),seed=3) if 43-h+o<=45 else None
    for a,b,q,z in ((14,24,(255,122,30),1),(39,49,(64,140,250),-1)):
        for x in range(a,b+1):
            m=(b-x if z<0 else x-a); s=17+m//4
            for y in range(s,44): f=math.sin(x*.9+(y-k*(1 if z>0 else 2))*TAU/12+math.sin(x)); put(i,x,y,lit(q,.5 if y==s else .3 if f>.6 else -.22 if f<-.6 else 0))
        box(i,a,12,b,16,DARK)
    steam(i,9,31.5,40-h+2,14,t*2%1,seed=5); glow(i,24,34,8,(255,170,60),.35); return i
def scanner(k):
    t=k/N; q=(80,240,130); i=room(q,.08); box(i,20,40,43,44,(104,110,122)); box(i,24,38,39,40,DARK); Y=round(16+21*wave(t))
    for y in range(17,38):
        for x in range(21,43):
            u,v=x-31.5,y-27; w=8.5 if v<-3 else 8.5*(1-(v+3)/13.5); top=v<-3
            if v>=-8 and abs(u)<(w if not top else 5+(v+8)*.75): put(i,x,y,lit((110,190,255),(.45 if top and u<2 else .1 if u<-w*.35 else .28 if abs(u)<w*.35 else -.3)))
    for x in range(16,16 if REST else 48): [put(i,x,Y+v,mix(i.getpixel((x,min(Y1,Y+v))),q,f)) for v,f in ((-3,.12),(-2,.22),(-1,.42),(0,1),(1,.35))]
    for x,y,u,v in ((16,15,1,1),(47,15,-1,1),(16,37,1,-1),(47,37,-1,-1)): ln(i,x,y,x+4*u,y,(190,250,210)); ln(i,x,y,x,y+4*v,(190,250,210))
    for x in (14,48): box(i,x,Y-2,x+1,Y+2,IRON)
    return i
def sifter(k):
    t=k/N; q=(214,178,120); i=room(q,.05); r=random.Random(4); s=round(1.3*math.sin(TAU*t*6)); ys=(20,28,36)
    for n in range(40): p,x,b=(t*2+r.random())%1,r.uniform(19,44),r.randint(0,2); a=ys[b]+3; spark(i,x,a+p*6,lit((q,(236,216,170),(190,140,90))[n%3],r.uniform(-.1,.35)))
    for n,y in enumerate(ys):
        for x in range(17+s,47+s): put(i,x,y+1,(176,182,194) if x%2 else (60,64,74)); put(i,x,y+2,(92,98,110) if x%2 else (34,37,43))
        box(i,15+s,y-2,17+s,y+3,IRON); box(i,46+s,y-2,48+s,y+3,IRON)
        for m in range((7,8,10)[n]): z=(5,3,2)[n]; x=18+s+m*(28-z)/((7,8,10)[n]-1); lump(i,x,y+1-z-abs(math.sin(TAU*(t*6+m*.37)))*(1.6),((158,120,84),(196,152,98),(232,206,150))[n],z)
    dust(i,31.5,45,15,4,(236,216,170)); return i
def thermal_centrifuge(k):
    t=k/N; i=room((255,120,40),.22+.05*math.sin(TAU*t)); vcyl(i,30,12,33,18,(176,182,194))
    for y in range(17,41):
        h=7+(y-17)*.22 if y<38 else 12-(y-37)*1.5
        for x in range(round(31.5-h),round(31.5+h)+1):
            a=math.asin(max(-1,min(1,(x-31.5)/(h+.4))))/math.pi; s=((a+t*2)*3)%1; c=mix((214,96,40),(255,196,96),(y-17)/24); put(i,x,y,lit(c if s<.42 else (130,124,132),.34-.95*abs(a+.12)-(.22 if y in (17,39,40) else 0)+(.3 if y in (18,28) else 0)))
    for x in (15,45):
        for y in range(15,43,5): g=.5+.5*math.sin(TAU*(t-y*.05)); c=hot(mix((226,76,20),(255,214,110),g)); ln(i,x,y,x+3,y+1,c); ln(i,x,y+1,x+3,y+2,lit(c,-.25)); glow(i,x+1.5,y+1,6,c,.30)
    box(i,24,41,39,45,(92,98,112)); return i
def wiremill(k):
    t=k/N; q=COPPER; i=room(q,.06)
    for x in range(14,41):
        h=3 if x<22 else 1; y=26; [put(i,x,v,lit(q,(.4 if v==y-h+(h>1) else -.3 if v==y+h-1 else .05)+(.2 if (x-k)%6==0 else 0))) for v in range(y-h+(h>1),y+h)] if h>1 else [put(i,x,v,lit(q,(.35 if v==25 else -.15)+(.25 if (x-k)%6==0 else 0))) for v in (25,26)]
    wheel(i,22,18.5,6,IRON,-t*.5,spokes=4); wheel(i,22,33,6,IRON,t*.5,spokes=4)
    for y in range(20,44):
        for x in range(28,50):
            r=math.hypot(x-40,y-34)
            if r<9.4: c=(118,124,137) if r>8.3 else q; f=-(x-40+y-34)/(r+1)*.25; put(i,x,y,lit(c,f+(.22 if r>3 and int(r)%2 else -.1)+(.2 if r>3 and ((math.atan2(y-34,x-40)/TAU-t)*3)%1<.14 else 0)))
    wheel(i,40,34,3.4,(176,182,194),t,spokes=3,hub=1.2); box(i,34,43,46,45,DARK); return i
def coal(k):
    t=k/N; i=room((255,130,40),.30+.05*math.sin(TAU*t*2)); [flame(i,x,40,w,h,t,s) for x,w,h,s in ((21,6,15,.1),(42,6,16,.6),(31.5,8,24,.35))]
    for n,(x,y) in enumerate(((15,39),(20,37),(25,39),(29,36),(34,38),(39,36),(44,39),(18,41),(31,40),(38,40))): lump(i,x,y,(62,54,56),6); glow(i,x+3,y+2,4,(255,110,30),.35+.3*math.sin(TAU*(t+n*.23)))
    [box(i,x,43,x+2,45,(104,98,100)) for x in range(14,50,5)]; rise(i,8,18,45,13,34,(255,180,80),t,big=0); return i
def lava(k):
    t=k/N; q=(255,112,24) if not REST else (178,88,40); i=room(q,.35)
    for x in range(X0,X1+1):
        s=24+round(1.1*math.sin(x*.4+TAU*t))
        for y in range(s,Y1+1): f=math.sin(x*.42+2.2*math.sin(y*.35+TAU*t))+math.sin(y*.55-x*.2-TAU*t); put(i,x,y,(255,240,160) if y==s else mix(q,(255,214,90),min(1,(f-.7)*1.2)) if f>.7 else mix(q,(176,40,14),min(1,(-f-.5)*.9)) if f<-.5 else q)
    for x,a in ((21,0),(33,.4),(43,.7)):
        p=(t+a)%1
        if p<.6: wheel(i,x,26-p*2,1+p*4,(255,176,70),0,hub=0)
        elif p<.85: [spark(i,x+math.cos(b)*14*(p-.6)*1.6,23+math.sin(b)*20*(p-.6)+60*(p-.6)**2,(255,214,110)) for b in (-2.6,-2,-1.57,-1.1,-.5)]
    steam(i,5,31,23,12,t,q=(120,90,80)); return i
def combustion(k):
    t=k/N*2%1; i=room((255,150,60),.06); a=TAU*t; cx,cy=31.5,38; X,Y=cx+5*math.sin(a),cy-4.6*math.cos(a); P=round(Y-14); box(i,19,12,44,14,(118,124,137)); [box(i,x,13,x+3,33,(104,110,122)) for x in (19,41)]
    f=0 if REST else max(0,1-t*2.6)
    for y in range(15,P): [put(i,x,y,mix((36,38,45),mix((255,244,180),(255,120,30),min(1,abs(x-31.5)/9+.2)),f if f>.05 else 0)) for x in range(23,41)]
    if f>.3: glow(i,31.5,18,14,(255,190,80),.5*f)
    wheel(i,cx,cy,7,(92,98,112),t,hub=2); ln(i,31,P+5,X,Y,(196,202,212),2); wheel(i,X,Y,2,(214,218,226),0,hub=.8); box(i,23,P,40,P+6,(186,192,204)); [ln(i,23,P+v,40,P+v,(80,84,95)) for v in (2,4)]; box(i,29,12,34,14,(240,214,120)); return i
def combustion_top(k):
    """Straight down the same cylinder, in step with the sides: the piston comes up, the fuel burns under the spark plug, and it goes down into the dark."""
    t=k/N*2%1; cx,cy,R=31.5,28.5,13; i=new(); box(i,X0,Y0,X1,Y1,(104,110,122),.06); up=wave(t,.5); r=R-1-4*(1-up); f=0 if REST else max(0,1-t*2.6)
    for y in range(Y0,Y1+1):
        for x in range(X0,X1+1):
            u,v=x-cx,y-cy; q=math.hypot(u,v); l=-(u+v)/(q+1)
            if q>R+1.6: continue
            if q>R: put(i,x,y,lit(mix(COPPER,IRON,.35),l*.3-.12))
            elif q>r: put(i,x,y,mix(lit((74,78,90),-l*.22-.8*(R-q)/(R-r+1)*(1-up)),(255,130,40),.7*f))
            else:
                c=lit((186,192,204),l*.16-.5*(1-up)+(.2 if q>r-1.1 and l>0 else -.3 if q>r-1.1 else -.22 if abs(q-r*.62)<.55 else 0)); put(i,x,y,mix(c,mix((255,246,190),(255,120,30),min(1,q/r*1.05)),min(1,f*1.25)))
    if f>.3: glow(i,cx,cy,19,(255,190,80),.45*f)
    for x in (17,46):
        for y in (15,42): wheel(i,x,y,2.2,(176,182,194),0,hub=1)
    ln(i,31,Y0,31,25,(150,58,48),2); wheel(i,cx,cy,3.4,(240,214,120),0,hub=1.8); return i
def turbine(k,q,s):
    t=k/N; i=room(q,.12); fan(i,31.5,28.5,15.6,9,t*2/3,q,.09,4,.62); r=random.Random(2)
    for _ in range(0 if REST else 14):
        a,p,R=r.uniform(0,TAU),(t*2+r.random())%1,r.uniform(6,14)
        for u in range(4): X,Y=round(31.5+math.cos(a+p*3-u*.12)*R),round(28.5+math.sin(a+p*3-u*.12)*R); put(i,X,Y,mix(i.getpixel((X,Y)),s,(.8-.2*u)*math.sin(math.pi*p)))
    return i
steam_turbine=lambda k:turbine(k,(150,196,232),WHITE); gas_turbine=lambda k:turbine(k,(240,132,54),(255,240,150))
def blades(i,cy,h,R,n,t,q):
    """A wheel of blades on an upright shaft, seen from the side, with a rim above and below them: those in front run to the left, as the wheel in the top turns."""
    for y in range(cy-h,cy+h+1):
        for x in range(X0,X1+1):
            u=(x-31.5)/R
            if abs(u)>1: continue
            v=math.asin(u); a=((v/TAU+t)*n+(y-cy)*.07)%1; rim=h>1 and abs(y-cy)==h
            put(i,x,y,lit(lit(q,.3 if y<cy else -.32) if rim else lit(q,.42-.95*a/.6) if a<.6 else mix((26,29,35),q,.12),-.6*(1-math.cos(v))))
def housing(i,wide,q):
    """The cut-open wall around the wheels, as far from the shaft as wide says for each height, lit along its edge."""
    for y in range(Y0,Y1+1):
        for x in range(X0,X1+1):
            e=abs(x-31.5)-wide(y)
            if e>0: put(i,x,y,lit(q,(.34 if x<31.5 else -.3) if e<=1 else (.02 if x<31.5 else -.14)-(.2 if (y-Y0)%8==7 else 0)))
def steam_turbine_side(k):
    """Steam comes in at the top and spreads on its way down, so every wheel is wider than the one above; fixed rings between them turn it back into the blades."""
    t=k/N; q=(150,196,232); i=room(q,.12); wide=lambda y:7+(y-Y0)*.31; vcyl(i,29,12,34,45,(176,182,194))
    for y in (20,29,38): [put(i,x,y+v,lit((88,96,112),(.25,-.2)[v]-.5*(abs(x-31.5)/wide(y))**2)) for x in range(X0,X1+1) if 5<abs(x-31.5)<wide(y) for v in (0,1)]
    r=random.Random(4)
    for _ in range(0 if REST else 34):
        p,a=(t+r.random())%1,r.uniform(-1,1); y=Y0+p*33; X=round(31.5+a*(wide(y)-2))
        for u in range(4): Y=round(y-u); X0<=X<=X1 and Y0<=Y<=Y1 and abs(X-31.5)<wide(Y)-1 and put(i,X,Y,mix(i.getpixel((X,Y)),WHITE,(.85-.2*u)*(1-.5*p)))
    for n,y in enumerate((15,24,33,42)): blades(i,y,3 if n>1 else 2,wide(y)-1,(6,9,9,12)[n],t*2/3,(166,200,228))
    housing(i,wide,(104,112,128)); return i
def gas_turbine_side(k):
    """Air is pressed together by smaller and smaller wheels, burns around the shaft, and drives the wheels below."""
    t=k/N; q=(240,132,54); i=room(q,.12); vcyl(i,29,12,34,45,(176,182,194)); wide=lambda y:16-(y-Y0)*.42 if y<24 else 11 if y<34 else 11+(y-34)*.42
    for y,n in ((14,12),(18,12),(22,9)): blades(i,y,1,wide(y)-1.2,n,t*2/3,(186,200,220))
    for x,h,o in ((23.5,9,0),(27,7,.4),(36,7,.7),(39.5,9,.2)): flame(i,x,34,3,h,t,o)
    glow(i,31.5,30,13,(255,170,70),.55+.1*math.sin(TAU*2*t))
    for y,n,w in ((37,9,.55),(43,12,.25)): blades(i,y,2,wide(y)-1.2,n,t*2/3,hot(mix((206,200,204),(255,128,50),w)))
    housing(i,wide,(108,106,116)); return i
def framed(inner):
    """The frame around it, the shadow it throws inwards, and light on the glass."""
    o=new(); d=ImageDraw.Draw(o); d.rounded_rectangle((10,8,53,49),4,fill=(24,26,31)); d.line((14,50,49,50),fill=(255,255,255,90)); d.line((14,7,49,7),fill=(0,0,0,110))
    d.rounded_rectangle((11,9,52,48),3,outline=(92,98,110)); d.line((14,9,49,9),fill=(140,147,160)); d.rounded_rectangle((12,10,51,47),2,fill=(16,18,22)); o.alpha_composite(inner); p=o.load()
    for y in range(Y0,Y1+1):
        for x in range(X0,X1+1):
            c=p[x,y][:3]; e=min(y-Y0,x-X0)
            if e<3: c=mix(c,BLACK,(.55,.34,.16)[e])
            if 0<=(x+y-42)<5 and y<34 or x+y==50 and y<30: c=mix(c,WHITE,.10)
            p[x,y]=c+(255,)
    for x,y in ((X0,Y0),(X1,Y0),(X0,Y1),(X1,Y1)): p[x,y]=(16,18,22,255)
    return o
def zigzag(i,a,b,y,t,o=0):
    """A heating coil across, whose glow runs through it."""
    for x in range(a,b+1): c=hot(mix((226,76,20),(255,206,100),.5+.5*math.sin(TAU*(t-o)+x*.12))); Y=y+(1 if x%4<2 else 0); put(i,x,Y,lit(c,.3)); put(i,x,Y+1,lit(c,-.25))
def melt(i,a,b,c,d,t,q=(255,164,60)):
    """Molten metal with a bright surface."""
    for x in range(a,c+1): y=b+(1 if math.sin(x*.9+TAU*t)>.4 else 0); [put(i,x,v,lit(hot(q),.55 if v==y else .12)) for v in range(y,d+1)]
def bricks(i,c,hollow=None):
    """A brick wall over the whole opening, but for what is hollow."""
    for y in range(Y0,Y1+1):
        for x in range(X0,X1+1):
            if hollow and hollow(x,y): put(i,x,y,(26,20,20)); continue
            m=(x-X0+(y-Y0)//5%2*5)%10; e=(y-Y0)%5; edge=hollow and any(hollow(x+u,y+v) for u,v in ((1,0),(-1,0),(0,1),(0,-1))); put(i,x,y,lit(c,.28 if edge else -.38 if e==4 or m==9 else .16 if e==0 or m==0 else .02*((x*7+y*3)%5-2)))
def assembly_line(k):
    t=k/N; i=room((110,150,255),.10); belt(i,40,k,.5); box(i,14,13,49,15,DARK); d=round(6*press((t+.72)%1))
    for n in range(-1,4):
        x=14+n*12+round(k*.5); box(i,x-4,37,x+4,39,(118,128,150))
        if x>=20: box(i,x-3,34,x+3,37,(255,150,50))
        if x>=32: box(i,x-1,32,x+1,34,(90,220,255))
        if x>=44: put(i,x-3,35,(80,240,130)); put(i,x+3,35,(80,240,130))
    for x,c in ((20,(255,150,50)),(32,(90,220,255)),(44,(80,240,130))):
        box(i,x-3,14,x+3,18,(104,120,176)); vcyl(i,x-1,18,x+1,21+d,IRON); box(i,x-2,21+d,x+2,23+d,c); vcyl(i,x,23+d,x,25+d,(214,220,230))
        if d>4: glow(i,x,32,6,c,.6); [spark(i,x+math.cos(a+k)*4,31-abs(math.sin(a+k))*4,lit(c,.6)) for a in (0,1.3,2.6,4)]
    return i
def coke_oven(k):
    t=k/N; i=room((255,120,40),.2); arch=lambda x,y:abs(x-31.5)<12 and (y>=27 or math.hypot(x-31.5,(y-27)*1.05)<12); bricks(i,(170,112,80),arch); glow(i,31.5,42,15,(255,110,30),.75+.12*math.sin(TAU*t*2))
    [flame(i,x,42,4,h,t,s) for x,h,s in ((25,8,.1),(32,12,.45),(38,8,.8))]
    for n,(x,y) in enumerate(((20,41),(25,42),(29,40),(33,42),(37,40),(23,39),(39,42))): lump(i,x,y,(54,46,48),5); glow(i,x+2,y+2,4,(255,100,26),.4+.3*math.sin(TAU*(t+n*.29)))
    steam(i,8,31,32,17,t,q=(120,104,100)); return i
def cracking_unit(k):
    t=k/N; i=room((255,150,70),.10); hcyl(i,14,20,49,21,IRON); hcyl(i,14,39,49,40,IRON)
    for h in (0,.5):
        p=(t+h)%1
        for b in range(4):
            x=10+p*62-b*6; y=30 if x<31 else 30+(-1 if b<2 else 1)*min(6,(x-31)*.6); q=(255,176,70) if x<31 else (96,226,140) if b<2 else (90,190,255)
            if b%2==0 or x<31: ln(i,x-4,y,x-2,y,(206,212,222))
            wheel(i,x,y,2.6,q,0,hub=0)
    for y in range(14,45,5): g=.5+.5*math.sin(TAU*(t*2-y*.04)); c=hot(mix((226,76,20),(255,214,110),g)); ln(i,27,y+2,30,y,c,2); ln(i,30,y,36,y+2,lit(c,.2),2); glow(i,31.5,y+1,6,c,.28)
    return i
def data_bank(k):
    i=room((90,210,255),.10); r=random.Random(3)
    for a in (15,27,39):
        box(i,a-1,13,a+10,45,(62,68,82))
        for y in range(15,43,5):
            box(i,a+1,y,a+8,y+3,(34,38,48))
            for n in range(3): c,s,p=r.choice(((90,220,255),(80,240,130),(80,240,130),(255,190,70))),r.randrange(24),r.choice((6,8,12)); put(i,a+2+n*2,y+1,c if (k+s)%p<p//2 and not REST else lit(c,-.7))
            ln(i,a+2,y+2,a+7,y+2,(70,150,190) if (k//2+r.randrange(12))%6<2 and not REST else (48,54,66))
    return i
def distillation_tower(k):
    t=k/N; i=room((255,190,90),.08); box(i,20,12,43,45,(150,158,172),.02)
    for y in range(12,46):
        for x in range(23,41): put(i,x,y,(30,33,40))
    for n,(y,q) in enumerate(((18,(255,240,160)),(24,(255,206,84)),(30,(244,150,50)),(36,(190,92,44)),(43,(96,66,70)))):
        for x in range(23,41): s=y-3+(1 if math.sin(x*.8+TAU*(t+n*.2))>.5 else 0); [put(i,x,v,lit(q,.4 if v==s else 0)) for v in range(s,y)]; put(i,x,y,IRON if x%4 else (60,64,74))
        s=1 if n%2 else -1; a,b=(44,49) if s>0 else (14,19); hcyl(i,a,y-3,b,y-1,lit(q,-.1)); X=(k+n*5)%6; put(i,(a+X) if s>0 else b-X,y-2,lit(q,.6))
    for n in range(4): rise(i,4,24,39,14+n*6,20+n*6,(230,220,200),t,seed=n+2,big=.3)
    return i
def ebf(k):
    t=k/N; i=room((255,140,50),.28+.05*math.sin(TAU*t))
    for n,y in enumerate((14,19,24)): c=hot(mix((236,92,24),(255,214,120),.5+.5*math.sin(TAU*(t-n*.2)))); hcyl(i,14,y,49,y+2,c)
    for y in range(29,44):
        a=round((y-29)*.32)
        for x in range(19+a,45-a): put(i,x,y,lit((104,96,102),.3 if x<21+a else -.35 if x>42-a or y==43 else .02))
    melt(i,22,30,41,32,t,(255,190,84)); glow(i,31.5,29,13,(255,190,90),.55); rise(i,12,22,41,15,30,(255,214,120),t,big=.15); box(i,16,43,47,45,DARK); return i
def evaporation_plant(k):
    t=k/N; q=(70,206,214); i=room(q,.10); r=random.Random(5)
    for n,(a,b,y) in enumerate(((14,25,24),(26,37,31),(38,49,38))):
        c=mix(q,(214,240,236),n*.36); box(i,a,y+2,b,45,(176,150,112)); [put(i,x,v,lit(c,.5 if v==y+(math.sin(x*.8+TAU*t)>.4) else .05)) for x in range(a,b+1) for v in range(y+(math.sin(x*.8+TAU*t)>.4),y+4)]
        if n<2: [put(i,b+1,v,lit(c,.5 if (v-k)%4<2 else .1)) for v in range(y+1,y+8)]
        [put(i,r.randint(a+1,b-1),y+4,WHITE) for _ in range(2+n*4)]; steam(i,4+n,(a+b)/2,y-1,y-14,t,seed=n+3); steam(i,3,(a+b)/2+3,y-1,y-12,(t+.4)%1,seed=n+8)
    return i
def drilling_rig(k):
    t=k/N; i=room((255,190,90),.05); rocky(i,14,23,49,45,(146,112,82),seed=4); [put(i,x,y,lit((96,170,84),.2 if y==22 else -.1)) for x in range(X0,X1+1) for y in (22,23)]
    for y in range(33,46):
        for x in range(X0,X1+1):
            v=((x-31.5)/15)**2+((y-39.5)/5.4)**2
            if v<1.15: put(i,x,y,(70,50,40) if v>1 else lit((44,34,54),.5 if math.sin(x*.6+y*.9+TAU*t)>.86 else .02))
    for s in (-1,1): ln(i,31.5+s*9,22,31.5+s*2,12,(228,170,60)); ln(i,31.5+s*7,19,31.5-s*4,15,(170,124,44))
    vcyl(i,29,12,34,40,(150,158,172))
    for y in range(14,40): c=(44,34,54) if (y+k)%6<4 else (150,104,190); put(i,31,y,c); put(i,32,y,lit(c,-.2))
    rise(i,6,22,41,36,43,(150,104,190),t); wheel(i,31.5,22,4,(228,170,60),t*.5,spokes=4,hub=1); return i
def fusion_reactor(k):
    t=k/N; i=room((150,110,255),.16); cx,cy=31.5,28.5
    for y in range(Y0,Y1+1):
        for x in range(X0,X1+1):
            u,v=x-cx,y-cy; R=math.hypot(u,v); a=math.atan2(v,u); f=1-abs(R-10)/4.4
            if f>0:
                s=.5+.5*math.sin(a*3-TAU*t*2+R*.7); c=mix(mix((70,40,190),(236,90,255),s),WHITE,max(0,f-.45)*1.5*(.55+.45*s)); put(i,x,y,mix((26,22,44),c,min(1,f*2.4)) if not REST else lit((70,62,104),-.3+f*.4))
            elif 14.4<R<16.6: put(i,x,y,lit((150,156,170) if (a/TAU*8)%1<.62 else (62,66,78),-(u+v)/(R+1)*.3))
            elif R<5.6: put(i,x,y,lit((62,66,80),-(u+v)/(R+1)*.3 if R>4 else -.4))
    glow(i,cx,cy,6,(190,130,255),.5); [spark(i,cx+math.cos(TAU*(t*2+n/5)-s*.12)*(9+n%3),cy+math.sin(TAU*(t*2+n/5)-s*.12)*(9+n%3),lit((220,190,255),.8-s*.25)) for n in range(5) for s in range(4)]; return i
def hpca(k):
    t=k/N; q=(90,226,240); i=room(q,.10); at=[(x,y) for y in (14,25,36) for x in (15,27,39)]; [put(i,x,y,(28,58,52)) for x in range(X0,X1+1) for y in range(Y0,Y1+1)]
    for n,y in enumerate((18,29,40)):
        for x in range(X0,X1+1): put(i,x,y,lit(q,.4) if (x-k+n*7)%12<3 and not REST else (44,112,104)); put(i,x,y+2,lit(q,.2) if (x+k+n*5)%12<2 and not REST else (44,112,104))
    for n,(x,y) in enumerate(at):
        box(i,x,y,x+9,y+8,(50,54,66))
        if n%4==0: wheel(i,x+4.5,y+4,3.6,(30,33,40),0,hub=0); wheel(i,x+4.5,y+4,3.4,(150,160,176),t*1.5,teeth=4,deep=0,spokes=4,hub=1); [put(i,round(x+4.5+math.cos(TAU*(t*1.5+a/4))*b),round(y+4+math.sin(TAU*(t*1.5+a/4))*b),(214,222,234)) for a in range(4) for b in (1.5,2.5,3.3)]
        else: g=.5+.5*math.sin(TAU*(t+n*.23)); box(i,x+3,y+2,x+6,y+6,mix((36,92,104),q,g if not REST else .1)); glow(i,x+4.5,y+4,6,q,.4*g)
    return i
def implosion_compressor(k):
    t=k/N; i=room((255,150,60),.10+.3*max(0,1-t*5)); shadow(i,31.5,43,12,2.5)
    for y in range(18,42):
        for x in range(20,44):
            u,v=abs(x-31.5),y-26; w=8 if v<0 else 8*(1-v/12)
            if v>=-6 and u<(w if v>=0 else 8+v*.6): put(i,x,y,lit((110,226,240),.5 if v<0 and x<31 else .2 if v<0 else -.05 if x<28 else .3 if x<35 else -.3))
    for x in (14,44):
        box(i,x,30,x+5,41,(214,60,48)); box(i,x,34,x+5,36,(236,226,206)); ln(i,x+2,29,x+3,27,(200,190,170))
        spark(i,x+3,26-(k%2),(255,240,160)); spark(i,x+2+k%3,25,(255,160,60))
    for h in (0,.5):
        p=(t*2+h)%1; R=19*(1-p)+4
        for a in range(150):
            X,Y=round(31.5+math.cos(a/150*TAU)*R),round(28.5+math.sin(a/150*TAU)*R)
            if X0<=X<=X1 and Y0<=Y<=Y1 and not REST: put(i,X,Y,mix(i.getpixel((X,Y)),mix((255,110,30),(255,250,210),p),.35+.6*p))
    f=max(0,1-(t*2%1)*4); glow(i,31.5,28,16,(255,246,214),.85*f) if f else None; return i
def multi_furnace(k):
    t=k/N; i=room((255,120,30),.24)
    for n,y in enumerate((13,24,35)):
        zigzag(i,15,48,y,t,n*.33); glow(i,31.5,y+2,16,(255,120,40),.22); ln(i,X0,y+9,X1,y+9,(112,104,108)); ln(i,X0,y+10,X1,y+10,(48,42,44))
        for m,x in enumerate((20,31,42)): h=wave(t,n*.33+m*.1); c=hot(mix((150,132,126),(255,176,70),h)); [put(i,u,v,lit(c,.4 if v==y+5 else -.25 if v==y+8 or u==x+4 else 0)) for v in range(y+5,y+9) for u in range(x-3-(v-y-5)//2,x+4+(v-y-5)//2)]
    return i
def tank(k):
    t=k/N; q=(60,150,246); i=room(q,.14); s=round(4*math.sin(TAU*t)); vessel(i,15,14,48,43,25+s,q,t); [put(i,x,y,mix(i.getpixel((x,y)),(30,60,160),.35)) for y in range(27+s,43) for x in range(16,48) if math.sin(x*.33+y*.5+TAU*t)>.55]; rise(i,10,18,45,27+s,41,q,t,big=.6); rim(i,15,14,48,43)
    box(i,42,18,45,40,(40,44,54)); [put(i,x,y,(255,206,72) if y>=26+s else (24,27,34)) for x in (43,44) for y in range(19,40)]; [put(i,46,y,(220,226,236)) for y in range(20,40,4)]; return i
def network_switch(k):
    t=k/N; q=(80,240,190); i=room(q,.10); c=(31.5,28.5); at=((18,17),(45,17),(16,31),(47,31),(23,42),(40,42),(31.5,15)); [ln(i,*c,x,y,(52,96,98)) for x,y in at]; [ln(i,*at[a],*at[b],(42,70,80)) for a,b in ((0,2),(1,3),(2,4),(3,5),(0,6),(6,1))]
    for n,(x,y) in enumerate(at):
        for h in (0,.5): p=(t+n*.17+h)%1; p=p if n%2 else 1-p; X,Y=c[0]+(x-c[0])*p,c[1]+(y-c[1])*p; w=lit(q if n%3 else (255,206,90),.4); [spark(i,X+u,Y+v,w) for u in (0,1) for v in (0,1)]
    for n,(x,y) in enumerate(at): box(i,x-3,y-3,x+3,y+3,(62,68,84)); g=(k//3+n*3)%8<4 and not REST; box(i,x-1,y-1,x+1,y+1,q if g else (34,84,76))
    box(i,26,23,37,34,(76,84,102)); box(i,28,25,35,32,(34,40,52)); [put(i,x,y,lit(q,.3) if (x*3+y*5+k//2)%12<5 and not REST else (40,96,88)) for x in (29,31,32,34) for y in (26,28,29,31)]; glow(i,31.5,28.5,10,q,.3); return i
def power_substation(k):
    t=k/N; q=(255,214,64); i=room(q,.10)
    for n,x in enumerate((15,27,39)):
        box(i,x,24,x+9,44,(74,80,94)); vcyl(i,x+3,17,x+6,23,(206,150,110)); [ln(i,x+2,y,x+7,y,(236,190,150)) for y in (18,21)]; wheel(i,x+4.5,15,2.2,(196,204,216),0,hub=0)
        for m in range(4): on=REST or (t*4+n*1.33)%4>=3-m; y=26+m*4; box(i,x+2,y,x+7,y+2,(mix((255,120,50),(110,236,110),(3-m)/3) if on else (44,48,58)))
    a=k//2%3; b=((15,27),(27,39),(15,39))[a]; arc(i,b[0]+5,14,b[1]+4,14+(a==2),k//2,(150,190,255)); glow(i,(b[0]+b[1])/2+5,15,9,(170,200,255),.35); return i
def primitive_blast_furnace(k):
    t=k/N; i=room((255,120,40),.1); r=random.Random(3); shaft=lambda x,y:abs(x-31.5)<5+(y-Y0)*.24 and y<43; bricks(i,(196,160,120),shaft)
    for y in range(Y0,43):
        for x in range(15,49):
            if shaft(x,y): f=(y-Y0)/31; w=(y-k//2)//3%4; v=((x*5+w*7)%11)/11; c=mix((62,54,56) if w%2 else (170,120,96),(255,130,36) if not REST else (90,74,70),max(0,min(1,f*1.7-.35))); put(i,x,y,lit(c,(v-.5)*.35))
    glow(i,31.5,34,14,(255,150,50),.55+.12*math.sin(TAU*2*t)); melt(i,21,39,42,42,t,(255,200,96)); rise(i,8,26,37,14,32,(255,200,110),t,big=0); [put(i,x,y,lit(hot((255,180,70)),.3 if (x+k)%4<2 else 0)) for x in range(41,50) for y in (42,43)]; return i
def primitive_pump(k):
    t=k/N; q=(70,160,250); i=room((190,140,90),.08); d=round(5*wave(t)); [put(i,x,y,lit((150,108,68),(-.35 if x%7==0 else .06)-.1*((y//9+x//7)%2))) for x in range(X0,X1+1) for y in range(Y0,Y1+1)]
    fluid(i,14,39,49,45,q,t); vcyl(i,24,22,32,45,(128,134,148)); box(i,22,20,34,22,(150,156,170)); vcyl(i,27,13+d,29,21,(206,212,222)); ln(i,16,19-d//2+2,28,14+d,(176,120,70),2); wheel(i,28,14+d,1.6,DARK,0,hub=0); hcyl(i,33,25,40,28,(128,134,148)); box(i,38,28,41,30,(128,134,148))
    if not REST: [put(i,x,y,lit(q,(.5 if (y-k*2)%6<2 else .15)-(.2 if x==40 else 0))) for x in (39,40) for y in range(31,37)]
    box(i,35,35,45,45,(176,124,74)); ln(i,35,38,45,38,(96,98,108)); ln(i,35,42,45,42,(96,98,108)); ln(i,36,35,44,35,lit(q,.45)); [spark(i,39+math.cos(a+k)*4,34-abs(math.sin(a+k))*3,lit(q,.6)) for a in (0,2,4)]; return i
def pyrolyse_oven(k):
    t=k/N; i=room((255,110,50),.20); vcyl(i,29,12,34,17,DARK); [box(i,x,41,x+2,45,(92,86,90)) for x in range(16,48,6)]; [flame(i,x,44,4,h,t,s) for x,h,s in ((20,11,0),(27,8,.3),(35,9,.6),(43,11,.85))]
    for n,(x,y) in enumerate(((21,36),(31.5,36),(42,36),(26,28),(37,28))):
        wheel(i,x,y,5.2,(112,76,50),0,hub=0); wheel(i,x,y,3.9,(206,156,100),0,hub=0); wheel(i,x,y,2.3,(150,104,64),0,hub=0); put(i,round(x),round(y),(206,156,100)); glow(i,x,y+4,5,(255,90,26),.5+.3*math.sin(TAU*(t+n*.21)))
    steam(i,12,31.5,25,14,t,q=(96,84,92)); return i
def research_station(k):
    t=k/N; q=(196,120,255); i=room(q,.14); box(i,23,42,40,45,(76,82,98)); box(i,27,40,36,42,DARK); cx,cy,R=31.5,26,10.5
    if not REST: [put(i,x,y,mix(i.getpixel((x,y)),q,.30*(1-abs(x-cx)/(3+(40-y)*.7)))) for y in range(26,40) for x in range(X0,X1+1) if abs(x-cx)<3+(40-y)*.7]
    for b in range(-60,61,30) if not REST else (): [put(i,round(cx+math.cos(math.radians(b))*R*math.sin(a/40*TAU)),round(cy+math.sin(math.radians(b))*R+math.cos(a/40*TAU)*math.cos(math.radians(b))*2),lit(q,.35) if math.cos(a/40*TAU)>0 else lit(q,-.5)) for a in range(40)]
    for l in range(0 if REST else 6): [put(i,round(cx+math.cos(b/16*math.pi)*R*math.sin(TAU*(t/6+l/6))),round(cy+math.sin(b/16*math.pi)*R),lit((120,220,255),.25) if math.cos(TAU*(t/6+l/6))>0 else (60,84,140)) for b in range(-8,9)]
    glow(i,cx,cy,8,(230,200,255),.55+.2*math.sin(TAU*t)); box(i,30,24,33,28,(255,236,170))
    for x,s in ((14,1),(47,-1)): y=20+round(6*wave(t,.5*(s<0))); box(i,x,13,x+2,43,(76,82,98)); box(i,x-1,y,x+3,y+3,(150,158,174)); [put(i,x+(3 if s>0 else -1)+s*n,y+1,mix((255,90,110),(60,40,60),n/5)) for n in range(1,5) if not REST]
    return i
def tank_valve(k):
    t=k/N; q=(70,170,250); i=room(q,.10); hcyl(i,14,21,49,37,(140,146,160)); [box(i,x,18,x+3,40,(112,118,132)) for x in (16,44)]
    for x in range(20,44):
        for y in range(25,34): put(i,x,y,lit(q,.4 if y==25 else .25 if math.sin(x*.5+y-TAU*t*2)>.6 else -.03*(y-25)))
    a0=t*.5
    for y in range(15,43):
        for x in range(17,47):
            u,v=x-31.5,y-28.5; r=math.hypot(u,v); a=(math.atan2(v,u)/TAU-a0)*4%1
            if 9.6<r<12.6 or r<10 and min(a,1-a)*r*TAU/4<1.3: put(i,x,y,lit((226,62,50),-(u+v)/(r+1)*.32+(.12 if r>11.4 else 0)))
            elif 12.6<=r<13.6 and u+v>4: put(i,x,y,lit(i.getpixel((x,y)),-.4))
    wheel(i,31.5,28.5,3,(196,202,214),t*.5,hub=1.2); return i
def freezer(k):
    t=k/N; q=(130,214,255); i=room(q,.16); o=slide(t); r=random.Random(6); belt(i,41,o,1)
    for x,v in ((31+o,min(1,t/.6)),(31-36+o,0)): c=mix((255,140,50),(150,214,250),v); ingot(i,x,33,13,7,c); glow(i,x,35,11,(255,140,50),.4*(1-v)) if v<1 else None; [put(i,x-7+n*3,33+n%3,WHITE) for n in range(5) if v>.35+n*.1]
    for n,x in enumerate(range(15,49,4)): h=(6,3,8,4,5,9,3,6,4)[n]; [put(i,x+u,12+v,lit((190,232,255),.4 if u==0 else -.1)) for v in range(h) for u in range(3) if u<=2-v*3//h]
    for n in range(14):
        p,x=(t+r.random())%1,r.uniform(15,48); X,Y=x+math.sin(TAU*(p+n*.3))*1.5,20+p*21; spark(i,X,Y,WHITE)
        if n%2==0: [spark(i,X+u,Y+v,(170,220,250)) for u,v in ((1,0),(-1,0),(0,1),(0,-1))]
    if not REST: [put(i,x,y,mix(i.getpixel((x,y)),(214,240,255),(.42-.09*(45-y))*(.7+.3*math.sin(x*.4+TAU*t)))) for x in range(X0,X1+1) for y in range(41,46)]
    return i
def processing_array(k):
    t=k/N; i=room((110,150,255),.08)
    for n,(x,y,q) in enumerate(((14,12,(255,206,72)),(32,12,(76,220,112)),(14,29,(255,120,50)),(32,29,(90,190,255)))):
        box(i,x,y,x+17,y+16,(92,98,114)); box(i,x+2,y+2,x+15,y+14,(28,31,38)); cx,cy=x+8.5,y+8
        if n==0: wheel(i,cx,cy,4,q,t*2/8,teeth=8,deep=1.7,hub=1.5)
        elif n==1: fluid(i,x+4,y+6,x+13,y+13,q,t); rise(i,5,x+5,x+12,y+7,y+12,q,t,big=0)
        elif n==2: [zigzag(i,x+4,x+13,y+v,t,v*.05) for v in (4,8,11)]
        else: d=round(4*press(t)); vcyl(i,cx-1,y+2,cx+2,y+4+d,IRON); box(i,x+4,y+4+d,x+13,y+6+d,(150,158,172)); box(i,x+5,y+11,x+12,y+13,q)
        put(i,x+15,y+1,(80,240,130) if (k//3+n*2)%8<5 and not REST else (40,80,56))
    return i
def gear(k):
    t=k/N; i=room((255,190,90),.08); wheel(i,24,32,8.4,(214,164,78),t*2/12,teeth=12,deep=2.4,spokes=4,hub=2.4); wheel(i,40.5,22.6,5.8,(160,168,182),.5/8-t*2/8,teeth=8,deep=2.4,spokes=4,hub=1.8); wheel(i,43,38.5,4.2,COPPER,.3-t*2/6,teeth=6,deep=2.2,hub=1.4); return i
def boiler(k):
    t=k/N; q=(80,170,246); i=room((255,140,50),.18); [flame(i,x,45,5,h,t,s) for x,h,s in ((19,13,.1),(27,16,.4),(36,16,.7),(44,13,.95))]
    for x in (17,24,31,38,45): [put(i,x+u,y,(176,150,120) if u==-1 else (96,80,70) if u==2 else lit(q,.55 if (y+k+x)%7<2 and not REST else 0)) for u in (-1,0,1,2) for y in range(24,42)]
    [put(i,x,42,(150,126,100)) for x in range(16,48)]; vessel(i,15,14,48,24,18,q,t); rise(i,10,17,46,19,23,q,t); rim(i,15,14,48,24); vcyl(i,29,12,34,14,IRON); steam(i,8,31,18,12,t); steam(i,6,22,18,14,t,seed=9); return i
def solar(k):
    """Seen from above, for its window is in its top."""
    t=k/N; q=(255,214,90); i=room(q,.20); cx,cy=31.5,20
    for y in range(20,45) if not REST else ():
        for x in range(X0,X1+1):
            w=4+(y-19)*.75
            if abs(x-cx)<w: put(i,x,y,mix(i.getpixel((x,y)),q,.34*(1-abs(x-cx)/w)*(.8+.2*math.sin(TAU*t+x*.5))))
    for x in range(X0,X1+1):
        s=round(40-abs(x-cx)/17.5*6)
        for y in range(s,s+6): put(i,x,y,lit((58,108,214),.45 if y==s else .55 if (x+y-int(k*1.5))%36<3 and not REST else -.35 if (x-14)%6==5 or y==s+3 else .05))
    for x in range(X0,X1+1):
        for y in range(28,34): put(i,x,y,lit(mix((70,160,250),(255,110,50),0 if REST else (x-14)/35),.42-1.05*abs((y-27.5)/6-.3)+(.22 if (x-k)%6==0 else 0)))
    for x in (14,47): box(i,x,26,x+2,35,IRON)
    glow(i,cx,cy,13,q,.45)
    for y in range(Y0,28):
        for x in range(20,44):
            R=math.hypot(x-cx,y-cy); a=((math.atan2(y-cy,x-cx)/TAU-t/8)*8)%1
            if R<4.7: put(i,x,y,lit(hot((255,224,110)),.35-(x-cx+y-cy)*.05))
            elif 5.6<R<9 and a<.5*(1-(R-5.6)/4) and not REST: put(i,x,y,(255,206,80))
    steam(i,7,43,27,13,t); return i
def cell(i,x,y,w,h,q,on=0,level=None,shine=None):
    """A battery: a cap, a steel body, and a strip in it that lights up, or bars for how full it is (level, up to 1) with a shine that goes up them once a round."""
    m=x+(w-1)/2; box(i,m-(w>4)*1.4,y-2,m+(w>4)*1.4,y,(196,204,216)); vcyl(i,x,y,x+w-1,y+h-1,(92,100,118))
    for v in range(y+3,y+h-2):
        c=mix((34,38,48),q,.35) if on<=0 else lit(q,.35*on)
        if level is not None:
            d=y+h-3-v; c=q if (level>=1 or d<level*(h-6)) and (h<12 or d%4!=3) else mix((34,38,48),q,0 if shine is None else .2)
            if shine is not None and c==q and abs(d-shine*(level*(h-6)+6))<1.1: c=lit(q,.5)
        for u in range(x+2,x+w-2) if w>4 else (x+1,): put(i,u,v,c)
    ln(i,x,y+h-1,x+w-1,y+h-1,(54,58,70))
def busbar(i,y,k=None):
    """A copper bar; with k, charge runs along it to the middle."""
    for x in range(X0,X1+1):
        for v in range(3): put(i,x,y+v,lit(ENERGY,.35) if k is not None and (abs(x-31.5)+k*.75)%9<2.4 else lit(COPPER,(.3,-.05,-.35)[v]))
places=lambda w,h,cols,rows,gap:[(c,r,round(32-(cols*w+(cols-1)*gap)/2)+c*(w+gap),16+r*13,w,h) for r in range(rows) for c in range(cols)]
BUFFERS={'4':places(7,22,4,1,2),'8':places(7,10,4,2,2),'16':places(3,10,8,2,1)}   # column, row and box of each battery
CHARGE=((255,206,60),(255,72,56),(255,150,44),(255,206,60),(96,226,110))   # an empty battery's (not seen), and those for up to a quarter, a half, three quarters and more
def battery_buffer(k,much,level=None):
    """As many batteries as fit in it, lighting up in turn: GregTech never tells the game how many there are or how full.
    Gregsheet knows, and puts the window together from pictures with all batteries at one level: 0 to 4, or -1 for slots with none. It cuts them between the batteries (CompatGregtechBatteries.Cut has where), so what lies beside them is the same in all."""
    i=room(ENERGY,.12); cols=8 if much=='16' else 4
    for c,r,x,y,w,h in BUFFERS[much]:
        if level is None: on=max(0,math.sin(TAU*(k/N-c/cols-r*.5))); cell(i,x,y,w,h,ENERGY,on); glow(i,x+w/2,y+h/2,w+2,ENERGY,.22*on)
        elif level<0: m,o=x+w//2,w>4; box(i,x,y+h-2,x+w-1,y+h-1,(58,62,74)); box(i,m-o,y+h-3,m+o,y+h-3,COPPER); box(i,m-o,y-2,m+o,y-2,COPPER)
        else: cell(i,x,y,w,h,CHARGE[level],level=level/4,shine=k/N if level else None)
    busbar(i,41,None if level is not None else k); return i
battery_buffer_4,battery_buffer_8,battery_buffer_16=(functools.partial(battery_buffer,much=n) for n in BUFFERS)
def charger(k,full=False):
    t=k/N; i=room((90,220,255),.12)
    for c in range(4): cell(i,15+c*9,17,7,20,(96,226,110),level=0 if REST else 1 if full else (min(1,t/.72) if t<.84 else (1-t)/.16)*(.8+.07*c)+.1); put(i,18+c*9,40,(40,80,96) if REST or not full and (k//3+c)%4==0 else (90,220,255))
    busbar(i,41); return i
charger_full=functools.partial(charger,full=True)
def transformer(k):
    """An iron core with a thick and a thin coil; the flux runs round in the core."""
    t=k/N; i=room((255,170,90),.10)
    for y in range(14,44):
        for x in range(17,47):
            if 24<=x<=39 and 21<=y<=36: continue
            put(i,x,y,lit((120,128,144),(.26 if y==14 or x==17 or y==37 and 24<=x<=39 or x==40 and 21<=y<=36 else -.32 if y==43 or x==46 else 0)-.14*((y if y<21 or y>36 else x)%2)))
    path=[(x,17) for x in range(20,44)]+[(43,y) for y in range(18,41)]+[(x,40) for x in range(42,19,-1)]+[(20,y) for y in range(39,17,-1)]; half=len(path)/2
    for n,(x,y) in enumerate(path): f=(n-k*half/N)%half; f<7 and put(i,x,y,mix(i.getpixel((x,y)),(150,210,255),.85*(1-f/7)))
    for a,b,turn,late,q in ((14,26,4,0,(236,150,60)),(37,49,2,.4,(214,104,52))):
        for y in range(20,38):
            for x in range(a,b+1): m=(y-20)%turn; put(i,x,y,lit(q,(.38 if m==0 else -.34 if m==turn-1 else 0)-.06*abs(x-(a+b)/2)+.28*max(0,math.sin(TAU*(t*2-(y-20)/18-late)))))
    return i
def diode(k):
    """Its symbol in glass, and the current that only gets through one way."""
    i=room((255,110,90),.10); at=k*1.5%12
    for x in range(X0,X1+1): [put(i,x,27+v,lit(ENERGY,.4) if (x-k*1.5)%12<4 else lit(COPPER,(.3,.1,-.1,-.35)[v])) for v in range(4)]
    for y in range(17,41):
        for x in range(19,45): put(i,x,y,mix(i.getpixel((x,y)),(150,190,214),.62 if x in (19,44) or y in (17,40) else .16))
    for y in range(19,39):
        for x in range(23,36):
            if abs(y-28.5)<=(35.5-x)*.78: put(i,x,y,lit((228,66,54),.3-.03*(y-19)+.3*(abs(x-24-at)<2)))
    box(i,36,18,39,39,(206,214,226)); glow(i,38,28.5,11,(255,226,130),.6*max(0,1-at/6)); [put(i,x,20,mix(i.getpixel((x,20)),WHITE,.5)) for x in range(21,34)]; return i
def converter(k,amps,out):
    """Energy comes in from the left in as many wires as amps, and a turning drum makes the other kind of it, which leaves to the right: FE is red, EU yellow. The tier's flanges lie on the ends of the drum (tiers.py)."""
    a,b=(FLUX,ENERGY) if out=='eu' else (ENERGY,FLUX); i=room(mix(a,b,.5),.12); pitch,thick={1:(0,7),4:(7,4),8:(4,2),16:(2,1),64:(1,1)}[amps]; amps=min(amps,32); top=29-((amps-1)*pitch+thick)/2
    for c in range(amps):
        for v in range(thick):
            for x in range(X0,X1+1): q=a if x<32 else b; put(i,x,round(top+c*pitch)+v,lit(q,.35-.3*v/thick) if (x-k*1.5+c*5)%12<4 else lit(mix(q,(26,22,26),.55),.25-.5*v/thick))
    for y in range(13,46):
        h=(y-29)/16.5; turn=(math.asin(h)*8/math.pi+k/N*4)%2<1
        for x in range(23,41): q=mix(a,b,min(1,max(0,(x-27)/9))); put(i,x,y,lit(lit(q,.30) if turn else mix(q,(30,24,28),.62),.12*(y<26)-.55*(1-math.sqrt(1-h*h))))
    glow(i,31.5,29,15,mix(a,b,.5),.16+.05*math.sin(TAU*k/N)); return i
ENERGY,FLUX=(255,206,60),(255,74,58); DIGITS={'F':'111100110100100','E':'111100110100111','1':'010110010010111','2':'111001111100111','4':'101101111001001','6':'111100111101111','8':'111101111101111'}
def amps(o,text,way,cx,cy,r,dot):
    """Where energy comes out a yellow disc, where it goes in a yellow ring, both with how many amps go through. For FE they are red."""
    p=o.load(); w=(len(text)*4-1)*dot; colour=FLUX if text=='FE' else ENERGY
    for y in range(64):
        for x in range(64):
            q=math.hypot(x-cx,y-cy)
            if q<r+1.2: p[x,y]=(20,22,27,255)
            if q<r: p[x,y]=(lit(colour,.35-.4*(y-cy+r)/r) if way=='out' or q>r-2.2 else (30,33,40))+(255,)
    for n,c in enumerate(text):
        for b,z in enumerate(DIGITS[c]):
            if z=='1': [p.__setitem__((round(cx-w/2+.5)+n*4*dot+b%3*dot+u,round(cy-2.5*dot+.1)+b//3*dot+v),((26,28,34) if way=='out' else colour)+(255,)) for u in range(dot) for v in range(dot)]
    return o
badge=lambda text,way:amps(new(),text,way,49,49,8.5,1)   # small, over the corner of the window
def socket(text,way):
    """For the other sides, where cables connect: a steel ring with four bolts around the contact. As the wall and what glows on it."""
    o=new(); p=o.load(); c=31.5
    for y in range(64):
        for x in range(64):
            u,v=x-c,y-c; q=math.hypot(u,v)
            if q<17.5: p[x,y]=lit((112,120,136),-.5 if q>16.4 else -(u+v)/(q+1)*.3)+(255,)
    for a in (45,135,225,315): x,y=(round(c+f(math.radians(a))*14.6) for f in (math.cos,math.sin)); p[x,y]=(214,220,230,255); p[x+1,y+1]=(50,54,64,255)
    g=amps(new(),text,way,c,c,11.4,2); o.alpha_composite(g); return o,g
# Monifactory's own multiblocks, and the machines of MoniLabs
def hue(h,l=1.0): return tuple(round(v*255) for v in colorsys.hsv_to_rgb(h%1,.62*min(1,2-l),1 if l>=1 else l))
def ring(i,cx,cy,rx,ry,c,wide=1.0,f=1.0):
    """An ellipse this wide, over what is there."""
    for y in range(int(cy-ry-3),int(cy+ry+4)):
        for x in range(int(cx-rx-3),int(cx+rx+4)):
            if X0<=x<=X1 and Y0<=y<=Y1:
                q=math.hypot((x-cx)/rx,(y-cy)/ry); m=1-abs(q-1)*min(rx,ry)/wide
                if m>0: put(i,x,y,mix(i.getpixel((x,y)),c,min(1,f*m*1.5)))
FACES=dict(creeper=('........','........','.##..##.','.##..##.','...##...','..####..','..####..','..#..#..'),skull=('........','........','........','.##..##.','.##..##.','...##...','........','.######.'),ender=('........','........','........','........','###..###','........','........','........'))
def simulation(k):
    """A mob as a hologram, the next one after half a round."""
    t=k/N; q=(70,236,222); i=room(q,.16); face=FACES['creeper' if t<.5 else 'skull']; swap=k%(N//2) in (0,N//2-1); r=random.Random(k)
    for x in (15,46): [put(i,x+u,y,lit(q,.3) if r.random()<.45 and not REST else (34,78,80)) for y in range(15,38,3) for u in (0,1,2)]
    box(i,20,42,43,45,DARK); box(i,24,40,39,42,(104,112,126)); [put(i,x,40,hot(lit(q,.6))) for x in range(27,37)]
    if REST: return i
    for y in range(33,40): w=4+(40-y)*.8; [put(i,x,y,mix(i.getpixel((x,y)),q,.10+.03*(y-32))) for x in range(round(31.5-w),round(32.5+w))]
    line=14+(t*2%1)*20
    for y in range(18):
        o=r.randint(-3,3) if swap else 0; near=max(0,1-abs(14+y-line)/2.5)
        for x in range(18):
            X,Y=23+x+o,14+y; dark=face[min(7,y*8//18)][min(7,x*8//18)]=='#'; edge=x in (0,17) or y in (0,17)
            if X0<=X<=X1: put(i,X,Y,mix(i.getpixel((X,Y)),(6,34,38) if dark else lit(q,.55*near),.88 if dark else min(1,(.72 if edge else .50 if y%2 else .36)+.4*near)))
    glow(i,31.5,23,17,q,.16); return i
def loot(k):
    """A printer that builds its loot from the bottom up, line by line."""
    t=k/N; q=(255,150,50); i=room(q,.14); up=min(1,t/.75); done=max(0,(t-.75)/.25); low=39; high=round(low-21*up); X=round(31.5+11*math.sin(TAU*t*3))
    box(i,18,40,45,42,(104,110,124)); box(i,21,42,42,45,DARK); [vcyl(i,x,14,x+1,40,(118,124,138)) for x in (16,46)]
    for y in range(17,40):
        for x in range(18,46):
            u,v=abs(x-31.5)/11,abs(y-28)/11.5; s=u**.62+v**.62
            if s<1 and (y>=high or REST and y>30): put(i,x,y,lit((250,240,196) if s<.62 else (236,206,120),(.35 if x+y<59 else -.16)+(.35*math.sin(done*math.pi) if done else 0)))
            elif s<1 and (x+y)%4==0 and not REST: put(i,x,y,mix(i.getpixel((x,y)),q,.35))
    Y=max(16,high-5) if not REST and up<1 else 15
    box(i,14,Y-2,49,Y-1,(120,126,140)); box(i,X-3,Y-3,X+3,Y,(156,162,176)); box(i,X-1,Y+1,X+1,Y+2,DARK)
    if up<1 and not REST: [put(i,x,high,lit(q,.5 if abs(x-X)<3 else 0)) for x in range(21,43) if (abs(x-31.5)/11)**.62+(abs(high-28)/11.5)**.62<1.1]; ln(i,X,Y+3,X,high,(255,230,170)); glow(i,X,high,8,q,.6)
    elif done: glow(i,31.5,28,18*done+4,(255,236,170),.55*math.sin(done*math.pi))
    return i
def reconstructor(k):
    """Two beams that turn round each other make another material of what is between them."""
    t=k/N; a,b=(226,58,50),(96,206,255); i=room((110,130,255),.12); f=min(1,max(0,(t-.15)/.6)); c=mix(a,b,f); on=.08<t<.86 and not REST; o=slide(t,.86); belt(i,41,o,1)
    for s in (1,-1):
        e=31.5-s*17.5; box(i,min(e,e+s*6),21,max(e,e+s*6),35,(112,118,134)); [box(i,min(e+s*u,e+s*(u+1)),19,max(e+s*u,e+s*(u+1)),37,hot((90,140,255))) for u in (1,4)]; x=round(e+s*7); box(i,min(x,x+s),26,max(x,x+s),30,(214,222,236))
    if on:
        for x in [*range(23,28),*range(37,41)]:
            for n,q in enumerate(((120,170,255),(255,110,190))): y=28+2.6*math.sin(TAU*(t*3+x*.07+n/2)); put(i,x,round(y),lit(q,.35)); put(i,x,round(y)+1,q)
            put(i,x,28,WHITE)
    for x,q in ((31.5+o,c if o==0 else b),(31.5-36+o,a)):
        for y in range(19,38):
            for X in range(math.floor(x-7),math.ceil(x+7)+1):
                u,v=X-x,y-28; d=abs(u)/(6.2-.3*max(0,v))+max(0,abs(v)-4)/5.2
                if d<=1: put(i,X,y,lit(q,(.42 if u+v*.4<-1.5 else -.24 if u>2.5 else .06)+(.25 if abs(u+1.5)<.8 else 0)))
    if on: glow(i,31.5,28,13,mix(c,WHITE,.4),.35+.2*math.sin(TAU*t*3))
    if o: [box(i,31.5-s*17.5 if s>0 else 43,21,20 if s>0 else 49,35,(112,118,134)) for s in (1,-1)]; [box(i,x,19,x+1,37,(90,140,255)) for x in (15,18,44,47)]
    return i
def collider(k):
    """Matter and antimatter run round a ring against each other and meet in front, twice a round."""
    t=k/N; p=(t*2)%1; q=(206,96,255); i=room(q,.12); cx,cy,rx,ry=31.5,27.5,14.5,9
    ring(i,cx,cy+2.5,rx,ry,(20,22,28),3.4); ring(i,cx,cy,rx,ry,(118,124,140),3.0); ring(i,cx,cy-.6,rx,ry,(46,42,66),1.5)
    for n in range(10):
        a=TAU*(n+.5)/10; x,y=cx+math.cos(a)*rx,cy+math.sin(a)*ry; box(i,x-1.5,y-3,x+1.5,y+2,(196,72,60) if n%2 else (74,104,206))
    for s,c in ((1,(150,226,255)),(-1,q)):
        for n in range(7): a=math.pi/2+s*TAU*(p-n*.022)/1; spark(i,cx+math.cos(a)*rx,cy-.6+math.sin(a)*ry,lit(c,.8-n*.13)); n<3 and spark(i,cx+math.cos(a)*rx,cy+.4+math.sin(a)*ry,lit(c,.5-n*.1))
    f=max(0,1-min(p,1-p)*5); X,Y=cx,cy+ry
    if f>0 and not REST:
        glow(i,X,Y,16*f+3,(240,190,255),.85*f); r=random.Random(k)
        for n in range(11): a=TAU*n/11+r.random()*.4; l=(4+r.random()*8)*(1.2-f*.5); ln(i,X+math.cos(a)*2,Y+math.sin(a)*2,X+math.cos(a)*l,Y+math.sin(a)*l*.8,WHITE if n%3==0 else q if n%2 else (150,226,255))
    box(i,29,14,34,18,(104,110,126)); put(i,31,16,hot(q)); put(i,32,16,hot(q)); return i
def greenhouse(k):
    """What grows under the lamp is cut and grows again."""
    t=k/N; i=room((206,120,255),.12); g=min(1,t/.78); cut=max(0,(t-.80)/.20)
    for y in range(Y0,40): [put(i,x,y,mix(i.getpixel((x,y)),(150,196,206),.16)) for x in range(X0,X1+1)]
    box(i,16,12,47,14,(96,102,116)); [put(i,x,15,hot((236,176,255)) if not REST else (92,84,104)) for x in range(18,46)]
    if not REST:
        for y in range(16,40): [put(i,x,y,mix(i.getpixel((x,y)),(216,120,255),.20*(1-(y-16)/30))) for x in range(X0+max(0,3-(y-16)//4),X1-max(0,3-(y-16)//4)+1)]
    box(i,15,39,48,45,(134,92,60)); [put(i,x,y,lit((78,52,38),.2*((x*5+y*3)%4-1.5)/1.5)) for x in range(16,48) for y in (39,40)]
    for n,(x,c) in enumerate(((20,(255,206,72)),(28,(236,74,66)),(36,(255,206,72)),(44,(236,74,66)))):
        h=(18*g*(.86+.14*((n*7)%3)/2) if not cut else 2) if not REST else 9; sway=math.sin(TAU*t+n)*.8 if not REST else 0
        for v in range(round(h)): X=round(x+sway*v/18); put(i,X,38-v,(72,170,62)); put(i,X+1,38-v,(44,120,46))
        for v in range(3,round(h)-1,4): X=round(x+sway*v/18); [put(i,X+s*u+(s>0),38-v-(u>2),lit((96,204,74),.2 if s<0 else -.15)) for s in (1,-1) for u in range(1,1+round(min(3,(h-v)*.5)))]
        if h>11: X=round(x+sway); [put(i,X+u,38-round(h)-w,lit(c,.4 if u+w<1 else -.1)) for u in (-1,0,1,2) for w in (-1,0,1,2) if (u,w) not in ((-1,-1),(2,-1),(-1,2),(2,2))]
        if cut and not REST: Y=22-round(9*cut); [put(i,x+u,Y+w,lit(c,.4 if u+w<1 else -.1)) for u in (-1,0,1,2) for w in (-1,0,1,2)]; ln(i,x-3,36,x+4,36,mix((255,255,255),(150,200,255),cut)) if cut<.4 else None
    r=random.Random(3); [spark(i,r.uniform(16,47),16+((t*2+r.random())%1)*21,(130,200,255)) for _ in range(9)]; return i
def naquadah_reactor(k):
    """Fuel rods in a pool that shines by itself; they go up and down in turn."""
    t=k/N; q=(126,255,120); i=room(q,.22); fluid(i,X0,21,X1,Y1,(22,92,62) if not REST else (26,58,50),t)
    for n,x in enumerate((18,25,32,39)):
        d=round(2.5*math.sin(TAU*(t+n/4))) if not REST else 0; hcyl(i,x+1,12,x+4,14+d,(120,126,140)); vcyl(i,x,15+d,x+5,18+d,(150,156,170))
        for y in range(19+d,42+d):
            for X in range(x+1,x+5): e=.5+.5*math.sin(TAU*(t*2+n*.31)-y*.35); put(i,X,y,mix((44,58,54),lit(q,.5 if X in (x+2,x+3) else 0),.45+.5*e) if not REST else lit((58,74,68),.2 if X==x+2 else -.1))
        [box(i,x,y+d,x+5,y+1+d,(74,80,90)) for y in (25,33)]
    if not REST:
        for y in range(21,Y1+1): [put(i,x,y,mix(i.getpixel((x,y)),(120,255,190),.10+.10*math.sin(x*.5+TAU*t+y*.3))) for x in range(X0,X1+1)]
        [glow(i,x+2.5,30,9,q,.30) for x in (18,25,32,39)]
    rise(i,12,X0,X1,22,44,(170,255,200),t,seed=5); return i
def naquadah_refinery(k):
    """Two fractions run from their tanks into one vessel, where they are stirred into fuel."""
    t=k/N; a,b,c=(126,190,78),(66,116,104),(196,255,96); i=room(c,.12)
    for x,q,l in ((15,a,16),(39,b,18)): vessel(i,x,14,x+9,24,l+round(math.sin(TAU*t)*.8),q,t); rim(i,x,14,x+9,24); vcyl(i,x+4,27,x+5,30,IRON); s=1 if x<30 else -1; hcyl(i,min(x+4,x+4+s*8),30,max(x+5,x+5+s*8),31,IRON)
    for x,q in ((22,a),(41-1,b)): [spark(i,x+(1 if x<30 else -1)*4,31+((t*3+n/3)%1)*4,q) for n in range(3)]
    for y in range(29,45):
        for x in range(20,44):
            u,v=(x-31.5)/11.5,(y-37)/8.2; R=math.hypot(u,v)
            if R>1: continue
            if R>.84: put(i,x,y,lit((140,146,160),-(u+v)*.35)); continue
            w=.5+.5*math.sin(math.atan2(v,u)*2-TAU*t*2+R*5); put(i,x,y,mix(mix((40,66,44),b,.4),hot(c) if not REST else (92,110,70),w*(1-R*.5)))
    glow(i,31.5,37,9,c,.35); box(i,30,25,33,33,(150,156,170)); put(i,31,28,hot(c)); put(i,32,28,hot(c)); return i
def quintessence(k):
    """Souls and experience whirl into what stands in the middle."""
    t=k/N; q=(156,255,84); i=room((120,236,190),.14); cx,cy=31.5,28.5
    for y in range(Y0,Y1+1):
        for x in range(X0,X1+1):
            u,v=x-cx,y-cy; R=math.hypot(u,v)
            if 15<R<17.4: put(i,x,y,lit((128,112,96) if (math.atan2(v,u)/TAU*12-t*3)%1<.6 else (62,54,52),-(u+v)/(R+1)*.35))
            elif R<15 and not REST: s=.5+.5*math.sin(math.atan2(v,u)*3+R*.55+TAU*t*2); put(i,x,y,mix(i.getpixel((x,y)),mix((40,150,140),q,s),.30*s))
    for n in range(14):
        p=(t+n/14)%1; a=TAU*(n*.27+p*1.6); R=14*(1-p)+3; x,y=cx+math.cos(a)*R,cy+math.sin(a)*R; c=q if n%3 else (120,236,255)
        if p<.93: spark(i,x,y,lit(c,.6)); spark(i,x+1,y,c); spark(i,x,y+1,c); spark(i,x+1,y+1,lit(c,-.35))
    for y in range(21,37):
        for x in range(27,37):
            u,v=abs(x-31.5),y-21; w=1.6 if v<3 else 2+min(2.4,(v-3)*.8) if v<12 else 4.4
            if u<=w: put(i,x,y,(150,104,66) if v<2 else mix((52,120,116),lit(q,.25),.35+.4*wave(t*2,y*.06) if not REST else .1) if v>5 else (176,206,214)); u>w-1 and v>2 and put(i,x,y,(186,216,222) if x<31 else (112,140,150))
    glow(i,cx,cy,11,q,.38); return i
def discharger(k):
    """Two towers charge up, then let go of everything at once."""
    t=k/N; q=(120,190,255); i=room(q,.10+.25*max(0,1-abs(t-.8)*8)); e=min(1,t/.7); big=.72<t<.92 and not REST; box(i,14,43,49,45,(84,90,104))
    for x in (19,44):
        vcyl(i,x-2,24,x+2,42,(120,84,62)); [ln(i,x-3,y,x+3,y+1,mix((150,90,60),hot((150,220,255)),1 if not REST and (42-y)/18<e else 0)) for y in range(26,42,3)]
        wheel(i,x-.5 if x>30 else x,19.5,5,mix((168,176,192),q,.5*e if not REST else 0),0,hub=0); glow(i,x,19.5,9,q,.5*e)
    c=(255,214,120) if big else mix((70,76,92),q,.3+.3*e if not REST else 0); box(i,27,32,36,41,(104,110,126)); box(i,29,34,34,39,c); box(i,30,41,33,43,DARK)
    if big: [arc(i,x,20,31+s,33,k*5+x+s,(150,200,255)) for x in (22,41) for s in (-1,1)]; arc(i,24,18,39,18,k*7,(220,200,255)); glow(i,31.5,35,15,(200,226,255),.75)
    elif e>.2 and not REST: [arc(i,x,18,x+(-3 if x>30 else 3)*e,26+k%3,k*3+x) for x in (19,44) if (k+x)%2]
    return i
def omnic(k):
    """All elements at once: eight colours whirl together into one nugget."""
    t=k/N; i=room((230,226,255),.10); cx,cy=31.5,28.5; R=14 if t<.35 else 14*(1-((t-.35)/.4)**2) if t<.75 else 0; f=max(0,1-abs(t-.77)*9)
    for n in range(8): a=TAU*n/8; x,y=cx+math.cos(a)*15,cy+math.sin(a)*15; ln(i,cx+math.cos(a)*12,cy+math.sin(a)*12,x,y,(74,80,96)); box(i,x-1.5,y-1.5,x+1.5,y+1.5,(112,118,134))
    c=WHITE if t>.72 else (120,126,142)
    for n in range(8):
        a=TAU*(n/8+t*1.5+(.9*((t-.35)/.4)**2 if .35<t<.75 else 0)); q=hue(n/8)
        if REST: x,y=cx+math.cos(TAU*n/8)*10,cy+math.sin(TAU*n/8)*10; lump(i,x-1.5,y-1.5,mix(q,(90,92,100),.5),4)
        elif R>2: x,y=cx+math.cos(a)*R*.76,cy+math.sin(a)*R*.76; [spark(i,cx+math.cos(a-s*.13)*R*.76,cy+math.sin(a-s*.13)*R*.76,lit(q,-.12*s)) for s in range(1,5)]; lump(i,x-1.5,y-1.5,q,4)
    if t>=.72 and not REST:
        for y in range(23,35):
            for x in range(24,40):
                u,v=(x-cx)/7,(y-cy)/5
                if abs(u)**2.4+abs(v)**2.4<1: put(i,x,y,lit(hue((x+y)/30-t*2),(.45 if u+v<-.4 else -.2 if u+v>.7 else .12)+.5*f))
        glow(i,cx,cy,8+14*f,WHITE,.25+.6*f)
    else: glow(i,cx,cy,8,WHITE,.25+.3*t)
    return i
def manipulator(k):
    """A drop of antimatter that no wall may touch, held by magnets; it comes apart and together."""
    t=k/N; q=(196,70,255); i=room(q,.14); cx,cy=31.5,28.5; d=5.2*wave(t) if not REST else 0
    for s,c in ((1,(214,64,58)),(-1,(70,110,224))):
        y=cy-s*13; box(i,24,min(y,y+s*4),39,max(y,y+s*4),(108,114,130)); box(i,27,min(y+s*3,y+s*6),36,max(y+s*3,y+s*6),c); x=cx-s*15; box(i,min(x,x+s*3),24,max(x,x+s*3),33,(108,114,130)); box(i,min(x+s*3,x+s*4),26,max(x+s*3,x+s*4),31,c)
    for n in range(3): ring(i,cx,cy,10.5-n*2.4,5.6+n*.9,mix(q,WHITE,.2),.9,(.35+.35*math.sin(TAU*(t*2-n/3))) if not REST else .12)
    for y in range(20,38):
        for x in range(20,45):
            m=sum(1/(1e-3+((x-cx-s*d)/4.6)**2+((y-cy-math.sin(TAU*t+s)*.8)/4.6)**2) for s in (1,-1))/2*(1.35 if d>2 else 1.0)
            if m>1: put(i,x,y,(8,4,14) if m>1.9 else mix((60,16,96),lit(q,.4),min(1,(1.9-m)*1.3)) if not REST else (52,44,64))
    for s in (1,-1): glow(i,cx+s*d,cy,9,q,.42); spark(i,cx+s*d-1,cy-2,(236,200,255))
    r=random.Random(8); [spark(i,cx+math.cos(a)*R,cy+math.sin(a)*R*.7,lit(q,.4)) for n in range(9) for a,R in ((TAU*(r.random()+t*r.choice((1,-1))),r.uniform(6,11)),)]; return i
def superassembler(k):
    """Its line comes out of one gate and goes into the other."""
    t=k/N; i=room((120,110,255),.12); belt(i,38,k,.75); q=(230,190,90)
    for n in range(3):
        x=X0-4+(n+t)*15; done=x>32; box(i,x-5,34,x+4,37,(48,108,74)); box(i,x-2,32,x+1,34,(52,56,68) if done else (168,174,188)); done and not REST and put(i,round(x-1),32,(110,240,255))
    d=3*press((t+.65)%1); vcyl(i,30,12,33,18+round(d),(130,136,150)); box(i,27,18+d,36,22+d,(168,174,190)); box(i,30,23+d,33,25+d,q); [spark(i,31.5+math.cos(a)*s,30+math.sin(a)*s*.6,(255,232,150)) for n in range(6) for a,s in ((n*1.05+k,1+k%4*1.6),)] if d>1.8 else None
    for c,s in ((X0+2.5,1),(X1-2.5,-1)):
        for y in range(16,45):
            for x in range(int(c-7),int(c+8)):
                u,v=(x-c)/5.4,(y-30)/14; R=math.hypot(u,v)
                if R>1: continue
                w=.5+.5*math.sin(math.atan2(v,u)*2-s*TAU*t*2+R*6); put(i,x,y,lit((116,122,140),.2 if u*s<0 else -.25) if R>.84 else mix((34,18,72),(150,110,255) if s>0 else (90,190,255),w*(1.1-R)) if not REST else lit((46,42,62),w*.12))
        glow(i,c,30,11,(140,110,255) if s>0 else (90,180,255),.40)
    return i
def prism(k):
    """White light goes in, and every colour comes out."""
    t=k/N; i=room((236,230,255),.08); tri=lambda x,y:17<=y<=38 and abs(x-31.5)<=(y-16)*.56
    if not REST:
        for x in range(X0,30): y=34-(x-X0)*.26; [put(i,x,round(y)+v,mix(i.getpixel((x,max(Y0,min(Y1,round(y)+v)))),WHITE,.95 if v==0 else .4)) for v in (-1,0,1)]
        for x in range(33,X1+1):
            for y in range(Y0,Y1+1):
                f=(y-27-(x-33)*.08)/(1.5+(x-33)*.62)
                if -1<f<1: put(i,x,y,mix(i.getpixel((x,y)),hue((f+1)*.40,1.0),.62+.25*math.sin(TAU*(t*2)-x*.5)))
    for y in range(16,40):
        for x in range(18,46):
            if not tri(x,y): continue
            edge=not tri(x-2,y) or not tri(x+2,y) or y>36; c=hue(.55+(x+y)*.012+t,1.2); put(i,x,y,(lit((206,216,236),.3) if x<31 else (150,160,190)) if edge else mix(i.getpixel((x,y)),mix(c,WHITE,.35),.42 if not REST else .15))
    box(i,18,39,45,41,(112,118,134)); box(i,24,42,39,45,DARK); glow(i,31.5,29,10,WHITE,.28); return i
def sculk_vat(k):
    """Sculk that is fed with experience: spots light up on it and souls rise. It works best half full."""
    t=k/N; q=(70,240,230); i=room(q,.26); r=random.Random(11); vessel(i,17,15,46,42,28+round(1.4*math.sin(TAU*t)) if not REST else 29,(14,74,92) if not REST else (14,52,64),t)
    for n in range(20):
        x,y,p=r.randint(18,43),r.randint(32,40),r.random(); g=wave(t*2,p)**2 if not REST else .08; [put(i,x+u,y+v,mix((18,90,106),lit(q,.35),g*(1 if u+v<2 else .75))) for u in (0,1) for v in (0,1)]
    for x in (22,31,40):
        for v in range(6): put(i,round(x+math.sin(TAU*t+v*.5)*v*.25),30-v,mix((18,92,104),lit(q,.3),v/6 if not REST else .1))
    if not REST:
        for n in range(4):
            p=(t+n/4)%1; x=round(21+n*7+math.sin(TAU*(p+n*.3))*1.6); y=round(26-p*10)
            for v,row in enumerate(('.##.','#oo#','####','.#.#')): [spark(i,x+u,y+v,mix(i.getpixel((x+u,max(Y0,y+v))),(10,60,72) if s=='o' else (176,255,255),min(1,1.6*(1-p)))) for u,s in enumerate(row) if s!='.']
        glow(i,31.5,35,17,q,.30)
    rim(i,17,15,46,42); return i
@functools.lru_cache(None)
def eight():
    """A tube through a lying eight, by pixel: how far along it (0 to 1), how far from its middle and to which side, and whether it is the part that passes in front."""
    way=[(s/360,31.5+14*math.sin(TAU*s/360),28.5+11*math.sin(2*TAU*s/360)) for s in range(360)]; o={}
    for y in range(Y0,Y1+1):
        for x in range(X0,X1+1):
            near=lambda l:min(((math.hypot(x-X,y-Y),s,X,Y) for s,X,Y in l)); d,s,X,Y=near(way); front=near([p for p in way if math.cos(TAU*p[0])>.3])
            if front[0]<=4.4 and math.cos(TAU*front[1])>.33: d,s,X,Y=front   # not at its ends, where it goes on into the part behind
            if d<=4.4: u,v=math.cos(TAU*s)*14,2*math.cos(2*TAU*s)*11; o[x,y]=s,(d if u*(y-Y)-v*(x-X)>0 else -d),math.cos(TAU*s)>0,-(x-X+y-Y)/(d+1)
    return o
def helix(k):
    """Two plasmas twist round each other through a lying eight, as in the Helical Fusion Reactor."""
    t=k/N; i=room((150,110,255),.16)
    for (x,y),(s,d,front,light) in eight().items():
        if abs(d)>2.9: put(i,x,y,lit((136,142,160) if (s*20)%1<.72 else (70,76,92),light*.32-(0 if front else .18)-(.3 if abs(d)>3.9 else 0))); continue
        w=.5+.5*math.sin(TAU*(s*4-t)+d*.9); c=mix((92,70,255),(244,96,255),w); core=(1-(d/3.2)**2)*(.45+.55*math.sin(TAU*(s*3-t*2))**2)
        put(i,x,y,lit(mix(c,(150,226,255),max(0,.45-w)*1.6),.62*core-(.04 if front else .24)) if not REST else lit((64,58,96),.18*(1-abs(d)/2.9)-(0 if front else .2)))
    glow(i,31.5,28.5,10,(210,150,255),.28); return i
def crystal(i,cx,cy,w,h,t,q):
    """A long crystal with six sides that turns."""
    for y in range(round(cy-h),round(cy+h)+1):
        m=min(1,(h-abs(y-cy))/(h*.42))*w
        for x in range(round(cx-m),round(cx+m)+1):
            u=max(-1,min(1,(x-cx)/max(1,m))); s=((math.asin(u)/math.pi+.5)*3+t*6)%1; n=int((math.asin(u)/math.pi+.5)*3+t*6)%2; put(i,x,y,lit(q,(.38 if n else -.05)-.35*abs(u+.25)+(.35 if s<.12 else 0)-(.18 if y>cy+h*.58 else -.12 if y<cy-h*.58 else 0)))
def lapotronic(k):
    t=k/N; q=(74,110,255) if not REST else (62,76,136); i=room((90,130,255),.16)
    for y,s in ((12,1),(45,-1)): box(i,21,min(y,y+s*3),42,max(y,y+s*3),(196,166,84)); box(i,26,min(y+s*4,y+s*6),37,max(y+s*4,y+s*6),(120,126,142))
    for x in (16,46): [box(i,x-1,y,x+2,y+3,hot((70,120,255)) if (y//5+k//4)%3==0 and not REST else (52,58,78)) for y in range(16,42,5)]
    crystal(i,31.5,28.5+math.sin(TAU*t)*.6,6.4,9.5,t/3,q); glow(i,31.5,28.5,15,(90,140,255),.42)
    if not REST: [arc(i,31.5+s*3,18 if s*(1-2*(k%2))>0 else 39,31.5+s*r,24 if s*(1-2*(k%2))>0 else 33,k*3+s,(150,190,255)) for s in (1,-1) for r in (8+k%3,)]; arc(i,19,20+k%14,25,26,k*5); arc(i,45,38-k%14,38,30,k*5+1)
    return i
def lapotronic_top(k):
    """The crystal from above, between four poles."""
    t=k/N; q=(74,110,255) if not REST else (62,76,136); i=room((90,130,255),.18); cx,cy=31.5,28.5
    for y in range(Y0,Y1+1):
        for x in range(X0,X1+1):
            u,v=x-cx,y-cy; R=math.hypot(u,v); a=(math.atan2(v,u)/TAU-t/3)*6; e=8.8*math.cos(math.pi/6)/math.cos((a%1-.5)*TAU/6)
            if R<e: put(i,x,y,lit(q,(.42 if int(a%6)%2 else -.02)-(u+v)/(R+1)*.16+(.35 if R<2.2 else .25 if (a%1)<.10 else 0)-(.3 if R>e-1.2 else 0)))
            elif 14.6<R<16.4: put(i,x,y,lit((196,166,84),-(u+v)/(R+1)*.35))
    for n in range(4): a=TAU*(n/4+.125); x,y=cx+math.cos(a)*14.5,cy+math.sin(a)*14.5; wheel(i,x,y,3,(176,184,200),0,hub=0); glow(i,x,y,6,(120,170,255),.5); (n+k//2)%2 and arc(i,x,y,cx+math.cos(a)*7,cy+math.sin(a)*7,k*4+n,(150,190,255))
    glow(i,cx,cy,13,(90,140,255),.36); return i
plasma_turbine=lambda k:turbine(k,(176,104,250),(244,214,255))
SLOW=set('helix simulation loot reconstructor collider greenhouse naquadah_reactor naquadah_refinery quintessence discharger omnic manipulator superassembler prism sculk_vat lapotronic lapotronic_top solar assembly_line coke_oven cracking_unit distillation_tower evaporation_plant multi_furnace tank primitive_pump pyrolyse_oven research_station freezer processing_array power_substation network_switch data_bank primitive_blast_furnace ebf fusion_reactor tank_valve assembler autoclave canner chemical_bath circuit_assembler compressor forming_press fluid_solidifier packer scanner laser_engraver lathe rock_crusher fermenter block_breaker electric_furnace extractor extruder alloy_smelter lava brewery distillery fluid_heater'.split())   # a round takes two seconds and a half, for the others half that
AT=dict(simulation=6,loot=14,reconstructor=10,collider=9,greenhouse=17,discharger=19,omnic=10,manipulator=9,superassembler=10,charger=12,freezer=16,cracking_unit=6,primitive_pump=12,cutter=10,canner=12,combustion=4,combustion_top=4,fluid_solidifier=18,rock_crusher=15,circuit_assembler=22,laser_engraver=12,autoclave=14,lathe=8,assembler=14,block_breaker=8)   # where in its round a machine rests, when its start would show too little
def picture(name,k,**how): return ImageChops.offset(framed(globals()[name](k,**how)),0,3)   # into the middle of the block
def icon(name): return picture(name,{**AT,'combustion':1,'combustion_top':1,'fluid_solidifier':7}.get(name,4))   # for the inventory: at work, at a moment that shows what it does
def still(name):
    global REST; REST=True; i=picture(name,AT.get(name,0)); REST=False; return i
