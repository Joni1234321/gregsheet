"""The fluids of GregTech, as they are seen in tanks, drums, pipes, buckets and on the board: every kind has a look of its own, which the user picked over one calm wave of light for all and over flat bands.
A molten metal has a dark crust with glowing cracks, a gas is mist, oil is black with a sheen, a liquid has light playing in it and bubbles, and a plasma flickers. 32 x 32, and after 32 pictures each is back where it began."""
import math,random
from PIL import Image
from basics import *
from files import P
S=32; clamp=lambda v,a=0.,b=1.:max(a,min(b,v)); wrap=lambda d:(d+S/2)%S-S/2
def noise(seed,step):
    """Soft noise that goes on beyond the edges; at(x, y) with y as far down as you like."""
    r=random.Random(seed); n=S//step; g=[[r.random() for _ in range(n)] for _ in range(n)]; soft=lambda t:t*t*(3-2*t)
    def at(x,y): x,y=x/step,y/step; i,j=math.floor(x),math.floor(y); u,v=soft(x-i),soft(y-j); a=lambda p,q:g[q%n][p%n]; return (a(i,j)*(1-u)+a(i+1,j)*u)*(1-v)+(a(i,j+1)*(1-u)+a(i+1,j+1)*u)*v
    return at
# Each is a function of the moment t (0 to 1) that gives one of the place: how light it is there (1 is the fluid's own colour, less is darker, 2 is white), a colour to mix in, and how much of it.
def molten():
    r=random.Random(3); at=[(r.random()*S,r.random()*S) for _ in range(9)]; rough=noise(5,8)
    def moment(t):
        now=[(x+1.6*math.sin(TAU*(t+k/9)),y+t*S) for k,(x,y) in enumerate(at)]
        def light(x,y):
            a,b=sorted(math.hypot(wrap(x-u),wrap(y-v)) for u,v in now)[:2]; e=b-a; hot=clamp(1-e/2.8)**.7
            return max(.34+.26*rough(x,y-t*S)+.42*clamp(1-e/5)**2,1.1*hot,1.62*clamp(1-e/1.3)**.5),(118,40,24),.42*(1-hot)
        return light
    return moment
def gas():
    big,small=noise(2,8),noise(6,4)
    def moment(t):
        def light(x,y): u,v=x+3*math.sin(TAU*(y/S+t)),y+2*math.sin(TAU*x/S); m=.68*big(u,v-t*S)+.32*small(u,v-2*t*S); return .55+.55*clamp((m-.22)*1.7)+.8*clamp((m-.58)*2.6),WHITE,0
        return light
    return moment
def oil(shine=1.):
    big=noise(11,16); small=noise(8,8)
    def moment(t):
        def light(x,y):
            u,v=x+5*math.sin(TAU*(y/S+t)),y-t*S+4*math.sin(TAU*(x/S-t)); m=big(u,v)+.30*small(u,v); w=TAU*m*1.5; s=math.sin(w); edge=clamp((math.sin(w+.9)-.9)*9)
            return .75+.35*big(x,y-t*S),*((mix((104,94,122),(210,204,226),clamp((s-.93)*14)),shine*clamp((s-.82)*5,0,.8)) if s>.82 else ((124,80,40),shine*.4*edge))
        return light
    return moment
def liquid():
    r=random.Random(6); drops=[(r.randrange(S),r.random(),r.choice((1,1,2))) for _ in range(7)]; one,two=noise(7,16),noise(9,8)
    def moment(t):
        now=[(x,round((p-t*s)*S)%S) for x,p,s in drops]
        def light(x,y):
            for u,v in now:
                if (x-u)%S<2 and (y-v)%S<2: return 1.85 if x==u and y==v else 1.5,WHITE,0
            u=x+3*math.sin(TAU*(y/S+t)); m=.6*one(u,y-t*S)+.4*two(x,y+t*S); return .84+.34*m+.40*clamp(1-min(abs(m-.40),abs(m-.62))*22),WHITE,0
        return light
    return moment
def plasma():
    r=random.Random(9); at=[(r.random()*S,r.random()*S) for _ in range(6)]; cloud=noise(3,16)
    def moment(t):
        now=[(x+3*math.sin(TAU*(t+k/6)),y+3*math.cos(TAU*(t*(1+k%2)+k/6))+t*S) for k,(x,y) in enumerate(at)]
        def light(x,y):
            u,v=x+1.5*math.sin(TAU*(2*y/S+2*t)),y+1.5*math.sin(TAU*(2*x/S-t)); a,b=sorted(math.hypot(wrap(u-p),wrap(v-q)) for p,q in now)[:2]; e=b-a; glow=clamp(1-e/6)**2
            return .55+.35*cloud(x,y+t*S)+.8*glow+1.1*clamp(1.6-e),(112,58,176),.75*clamp(1-glow*1.5)
        return light
    return moment
def film(kind,c=None,shine=1.):
    """The pictures of one kind under each other, in a colour of its own, or in greys for the game to give them the fluid's."""
    moment=kind(shine) if kind is oil else kind(); o=Image.new('RGB',(S,S*S)); p=o.load()
    for k in range(S):
        light=moment(k/S)
        for y in range(S):
            for x in range(S):
                v,other,much=light(x,y)
                if c is None: q=(255*(.82*v if v<1 else min(1,.82+.30*(v-1))),)*3
                else: q=tuple(a*v for a in c) if v<1 else mix(c,WHITE,min(1,v-1)*.8)
                p[x,k*S+y]=tuple(round(clamp(a,0,255)) for a in (mix(q,other,much) if much else q))
    return o
GASES='air chlorine deuterium fluorine helium helium_3 hydrogen_sulfide krypton natural_gas refinery_gas steam sulfuric_gas tritium'.split()
METALS='blaze enriched_naquadah naquadah naquadria'.split()
OILS=dict(oil=(30,27,34),oil_heavy=(20,18,23),oil_medium=(27,24,29),oil_light=(44,34,28))
def place(p):
    """Those the game colours, and the ones GregTech has in a colour of their own. UU-Matter, potions and what Monifactory drew itself keep their pictures."""
    def add(f,kind,c=None,shine=1.): i=film(kind,c,shine); i.putalpha({gas:205,liquid:235}.get(kind,255)); p.put(f,i,{'animation':{'frametime':2}})
    for n,kind in (('dull/molten',molten),('dull/gas',gas),('dull/liquid',liquid),('dull/plasma',plasma),('fluid/liquid',liquid)): add('material_sets/'+n,kind)
    for n in [f[len(P):-4] for f in p.names if f.startswith(P+'fluids/fluid.') and f.endswith('.png')]:
        q=n[13:]; kind=plasma if q.endswith('plasma') else gas if q in GASES else molten if q in METALS else oil if q in OILS else liquid
        if q not in('uu_matter','uuamplifier','potion'): add(n,kind,OILS.get(q) or mean(p.gregtech.read(P+n+'.png')),.6 if q=='oil_heavy' else 1.)
