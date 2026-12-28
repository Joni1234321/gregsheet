"""Monifactory's own things: money, stars, heavy plating, energy cores, naquadah fuel and what is made of colours; and the sensor hatches of its mod MoniLabs. Its Microverse is in microverse.py."""
from shapes import *
# ---- money and stars
COINS=dict(penny=(196,92,206),nickel=(246,140,50),quarter=(60,170,250),dollar=None)
def coin(name):
    """Monifactory's own money: the rim has the colour it always had, and a gem more for every step up."""
    n,c=list(COINS).index(name),COINS[name]; i=new(); p=i.load(); inner=(150,60,164)
    for y in range(32):
        for x in range(32):
            u,v=x-15.5,y-15.5; m=math.hypot(u,v); w=-(u+v)/(m*1.42+.1); a=math.atan2(v,u)/TAU; q=c or rainbow(a)
            if m<14.6: p[x,y]=(lit(q,w*.5-(.25 if m>13.4 and a*28%1<.5 else 0)) if m>11.8 else lit(inner,-.45) if m>11 else lit(inner,.2-.014*(x+y-16)))+(255,)
    d=ImageDraw.Draw(i)
    for s,q in ((1,lit(inner,-.6)),(0,(250,232,252))): d.rectangle((9+s,10+s,10+s,20+s),fill=q); d.rectangle((20+s,10+s,21+s,20+s),fill=q); d.line((11+s,11+s,15+s,16+s),fill=q,width=2); d.line((19+s,11+s,15+s,16+s),fill=q,width=2)
    for z in range(n+1): a=(z-n/2)*.5-math.pi/2; x,y=round(15+12.7*math.cos(a)),round(15+12.7*math.sin(a)); d.rectangle((x,y,x+1,y+1),fill=(255,250,220)); d.point((x+1,y+1),fill=(210,180,120))
    return edged(i)
def star(name,k):
    """In 8 pictures: a Quantum Star with 4 rays that twinkle, a Gravi Star with 8, the Heart Of A Universe, whose colours stream outwards, and a neutron star, whose two beams turn."""
    i=new(); d=ImageDraw.Draw(i); t=k/8; m={'quantum':4,'gravi':8}.get(name); c=dict(quantum=(200,206,224),gravi=(70,140,230),heart=(255,110,190),neutron=(150,190,255))[name]; w=1+.1*math.sin(TAU*t)
    for x in range(32):
        for y in range(32):
            u,v=x-15.5,y-15.5; r=math.hypot(u,v); q=None
            if m:
                a=math.atan2(u,-v)/TAU*m; ray=lambda s:(abs(((a+s)%1)-.5)*2)**2.2
                if r<max(4+10.5*w*ray(0),3.5+(6 if m>4 else 0)*(2-w)*ray(.5)): q=mix(WHITE,lit(c,.1-(u+v)/60),min(1,max(0,r-1.5)/6))
            elif name=='neutron':
                e=math.hypot(u*.93+v*.37,(v*.93-u*.37)*3); b=abs((math.atan2(v,u)/math.pi-t+.5)%1-.5)*math.pi*r
                if r<6.2: q=mix(WHITE,c,max(0,r-2)/4.5)
                elif b<1.7*(1-r/18)+.3 and r<15: q=mix(WHITE,(160,110,255),r/15)
                elif 9<e<13.5: q=mix((255,170,90),c,(e-9)/4.5)
            else:
                X,Y=u/11.5,(1.2-v)/11.5; f=(X*X+Y*Y-1)**3-X*X*Y**3
                if f<0: q=mix(rainbow(min(1,(-f)**.33)*.9+.1+t),WHITE,max(0,1-r/6))
            if q: i.putpixel((x,y),q+(255,))
    if name=='heart': r=random.Random(4); [d.point((r.randint(8,23),r.randint(9,20)),fill=WHITE) for _ in range(9)]
    return edged(i)
def treasure(p):
    for n in COINS: p.put('kubejs:item/coins/monimoney/'+n,coin(n))
    I='gtceu:item/'
    for n,f in dict(quantum=I+'quantum_star',gravi=I+'gravi_star',heart='kubejs:item/heart_of_a_universe',neutron='kubejs:item/quasi_stable_neutron_star').items():
        p.put(f,film([star(n,k) for k in range(8)]),moves(4))
# ---- heavy plating and energy cores
PLATING=dict(eternium=((214,70,70),(255,226,120)),neutronium=((228,230,240),(200,110,255)),omnic_matrix=((150,24,48),(70,230,250)),infinity=(None,WHITE),monium=((60,100,190),(130,220,255)))
def plating(name,k=0):
    """Plates on each other, one more for every step, 2 to 6. In 12 pictures the marks on top breathe, and infinity runs through all colours."""
    c,a=PLATING[name]; m=2+list(PLATING).index(name); i=new(); d=ImageDraw.Draw(i); s=4 if m<5 else 3; a=mix(a,c or WHITE,.3-.3*math.cos(TAU*k/12)); top=16-(m-1)*s*.45
    for n in range(m):
        t=top+(m-1-n)*s*.9
        for y in range(32):
            for x in range(32):
                u,v=x-15.5,(y-t)*2; q=c or rainbow((x+y)/44+k/12)
                if abs(u)+abs(v)<13.5: i.putpixel((x,y),lit(q,.32-.02*(u+v))+(255,))
                elif abs(u)<13.5 and t<y<=t+(13.5-abs(u))/2+2.4: i.putpixel((x,y),lit(q,-.35 if u>0 else -.12)+(255,))
    t=round(top); d.line((11,t,20,t),fill=a); d.rectangle((15,t-2,16,t+2),fill=a); [d.rectangle((x,t,x+1,t),fill=a) for x in (6,24)]; return edged(i)
CORES=dict(bathyal=((40,140,150),(90,240,230),4),abyssal=((50,110,200),(110,190,255),6),hadal=((120,70,210),(200,140,255),8))
def core(name,k=None):
    """An eye in dark metal, with two arms more for every step. Without k empty, with k, of 8, only the light that is in a charged one, which runs outwards."""
    c,q,arms=CORES[name]; i=new(); d=ImageDraw.Draw(i); on=k is not None; dim=(60,72,84); at=[(math.cos(a),math.sin(a)) for a in [n*TAU/arms+TAU/8 for n in range(arms)]]
    for x,y in at:
        if not on: d.line((15.5+8*x,15.5+8*y,15.5+13*x,15.5+13*y),fill=(24,40,48),width=4)
        for r in range(9,15): f=max(0,math.cos(TAU*((r-9)/9-(k or 0)/8))); w=1.6 if r>12 else .6; X,Y=15.5+r*.97*x,15.5+r*.97*y; d.ellipse((X-w,Y-w,X+w,Y+w),fill=mix(q,WHITE,.6*f) if on else dim)
    for y in range(32):
        for x in range(32):
            u,v=x-15.5,y-15.5; m=math.hypot(u,v)
            if m<10 and not on: i.putpixel((x,y),(lit((22,44,54),-(u+v)/(m*1.42+.1)*.4) if m>7.6 else mix((8,14,20),c,.5-m/18))+(255,))
            elif 5<m<7.6 and on: i.putpixel((x,y),c+(round(90*(7.6-m)/2.6),))
    d.ellipse((9.5,12,21.5,19),fill=q if on else dim); r=(2.4,2.8,3.2)[arms//2-2]; d.ellipse((15.5-r,15.5-r,15.5+r,15.5+r),fill=(8,14,20)); d.point((14,14),fill=WHITE if on else (120,132,146)); return i if on else edged(i)
def steps(p):
    for n in PLATING: p.put('kubejs:item/heavy_plating/'+n,film([plating(n,k) for k in range(12)]),moves(4 if n=='infinity' else 6))
    # GregTech's lightning is one for all; ours has the arms of its core
    for n in CORES:
        f=f'kubejs:item/sculk/core/{n}_energy_core'; p.put(f,core(n)); p.put(f+'_lit',film([core(n,k) for k in range(8)]),moves(3))
        p.model(f'kubejs:item/{n}_energy_core',flat(f,f+'_lit'))
# ---- naquadah fuel
def pellet(c,glow=None):
    """Of naquadah fuel, with a hole; ready for a rod it has glowing lines."""
    i=new(); d=ImageDraw.Draw(i)
    for x in range(8,24): t=round(3*(1-math.sqrt(1-((x-15.5)/8)**2))); d.line((x,8+t,x,24-t),fill=lit(c,.5*math.cos(((x-7.5)/16-.28)*math.pi*1.25)-.1))
    d.ellipse((8,6,23,12),fill=lit(c,.35)); d.ellipse((12,8,19,10),fill=glow or lit(c,-.35)); glow and [d.line((8,y,23,y),fill=mix(c,glow,.7)) for y in (15,19)]; return edged(i)
RODS=dict(empty_fuel_rod=None,naquadah_fuel_rod=(70,150,90),hot_naquadah_fuel_rod=(255,170,60),hot_depleted_naquadah_fuel_rod=(230,90,40),depleted_naquadah_fuel_rod=(98,82,60))
def rod(name,k=0):
    """A glass rod with what is in it: four pellets, green and fresh, glowing hot (k, of 8, breathes) or used up, with holes."""
    c=RODS[name]; hot,spent='hot' in name,'depleted' in name; i=new(); d=ImageDraw.Draw(i)
    for x in range(10,22): f=.55*math.cos(((x-9.5)/12-.28)*math.pi*1.25)-.14; [d.line((x,a,x,b),fill=lit((176,184,198),f)) for a,b in ((2,6),(25,29))]; d.line((x,7,x,24),fill=lit((44,50,62),f*.6))
    for y in range(8,24,4) if c else ():
        z=y//4-2; [d.line((x,y,x,y+2),fill=lit(mix(c,WHITE,.5*(1-abs(x-15.5)/5)*hot),.35*math.cos(((x-11.5)/8-.28)*math.pi*1.25)-.05)) for x in range(12,20)]
        if spent: d.point((13+z*2%6,y+1),fill=lit(c,-.55)); d.point((17-z%3,y+2),fill=lit(c,-.6))
        elif not hot: d.point((13,y+1),fill=(170,255,180))
    [d.line((x,7,x,24),fill=(120,132,150)) for x in (10,21)]; d.rectangle((13,0,18,1),fill=(120,126,140)); c or d.line((12,8,12,23),fill=(230,240,250)); i=edged(i)
    if hot: g=new(); [g.putpixel((x,y),c+(round((105+30*math.cos(TAU*k/8))*max(0,1-math.hypot(max(0,abs(x-15.5)-6),max(0,abs(y-15.5)-8))/7)),)) for x in range(32) for y in range(32)]; g.alpha_composite(i); return g
    return i
def fuel(p):
    f='kubejs:item/lines/naquadah_fuel/'
    for n in RODS:
        l=[rod(n,k) for k in range(8 if 'hot' in n else 1)]; p.put(f+n,film(l),moves(4) if l[1:] else None)
        if n[0]!='e': p.model('kubejs:item/'+n,flat(f+n))
    for n,c,g in (('unsintered_naquadah_fuel_pellet',(92,84,96),None),('naquadah_fuel_pellet',(58,64,62),(90,210,110)),
        ('depleted_naquadah_fuel_pellet',(104,88,64),None)):
        p.put(f+n,pellet(c,g)); p.model('kubejs:item/'+n,flat(f+n))
# ---- Prismatic Cores and Chromatic Capacitors
HUES=dict(red=(255,50,40),orange=(255,146,40),yellow=(255,230,50),lime=(170,250,50),green=(60,235,70),teal=(40,240,160),cyan=(60,230,250),azure=(50,160,255),blue=(60,90,255),indigo=(140,80,255),magenta=(255,60,230),rose=(255,60,140))
STEPS='red yellow green cyan blue magenta orange lime teal azure indigo rose'.split()   # in which the rays of the core light up
def prism(n,k=0):
    """A Prismatic Core: a colour wheel with n of its 12 rays lit; the full one is a white star, whose rays grow and shrink in 8 pictures."""
    i=new(); d=ImageDraw.Draw(i); lamps=STEPS[:n]
    for z,h in enumerate(HUES):
        a=z*TAU/12-TAU/4; r,R,w=(6.5,14.6,.2) if z%2==0 else (8.5,12.6,.14); c=HUES[h] if h in lamps else (58,62,74); at=lambda r,b:(15.5+r*math.cos(b),15.5+r*math.sin(b)); d.polygon((at(r,a),at((r+R)/2,a-w),at(R,a),at((r+R)/2,a+w)),fill=c); d.line((*at(r+1,a),*at(R-1.5,a)),fill=lit(c,.5 if h in lamps else .12))
    for y in range(9,23):
        for x in range(9,23):
            u,v=x-15.5,y-15.5; m=math.hypot(u,v); q=(70,74,86) if not n else HUES[lamps[-1]] if n<6 else mix(WHITE,rainbow(math.atan2(v,u)/TAU),m/5.6*(.9 if n<12 else .45))
            if m<5.6: i.putpixel((x,y),(lit((110,116,130),-(u+v)/9) if m>4.4 and n<12 else mix(q,WHITE,max(0,.7-m/5)) if n else q)+(255,))
    if n==12: r=11+2.5*math.cos(TAU*k/8); d.line((15.5-r,15.5,15.5+r,15.5),fill=WHITE); d.line((15.5,15.5-r,15.5,15.5+r),fill=WHITE)
    return edged(i)
def chroma(name,k=0):
    """A Chromatic Capacitor: light of one colour behind glass, which streams upwards in 8 pictures."""
    c=HUES.get(name); i=new(); d=ImageDraw.Draw(i)
    for x in range(9,23): f=.55*math.cos(((x-8.5)/14-.28)*math.pi*1.25)-.14; [d.line((x,a,x,b),fill=lit(STEEL,f)) for a,b in ((3,7),(24,28))]; d.line((x,8,x,23),fill=lit((34,38,48),f*.5))
    if c: [i.putpixel((x,y),mix(lit(c,-.35),mix(c,WHITE,.55*f),f*(.55+.45*math.sin(TAU*(y/8+k/8)+x*.6)))+(255,)) for x in range(11,21) for y in range(9,23) for f in (1-abs(x-15.5)/5.5,)]
    [d.line((x,8,x,23),fill=(150,160,176)) for x in (9,22)]; d.line((11,9,11,22),fill=mix(c or (90,96,110),WHITE,.7)); [d.rectangle((x,y,x+1,y+2),fill=GOLD) for x in (12,18) for y in (0,29)]; return edged(i)
def colours(p):
    f='kubejs:item/lines/prismac/'
    for k,n in enumerate('0_blank 1_red 2_yellow 3_green 4_cyan 5_blue 6_prismatic 7_orange 8_lime 9_teal a_azure b_indigo'.split()):
        p.put(f'{f}infinity/core/{n}_core',prism(k))
    p.put(f+'infinity/core/c_supercritical_prismatic_core',film([prism(12,m) for m in range(8)]),moves(3))
    p.put(f+'capacitor/chromatic_capacitor_empty',chroma('empty'))
    for n in ('red','yellow','green','cyan','blue','magenta'): p.put(f'{f}capacitor/chromatic_capacitor_{n}',film([chroma(n,k) for k in range(8)]),moves(3))
# ---- the sensor hatches of MoniLabs: a round dial, and what it shows
def dial(marks=False):
    i=new(64); d=ImageDraw.Draw(i); ball(d,31.5,31.5,22,(24,26,33)); ball(d,31.5,31.5,20.5,(120,126,140)); d.arc((11,11,52,52),180,280,fill=(196,202,214)); ball(d,31.5,31.5,18,(12,14,20)); marks and [d.rectangle((3,v,8,v+1),fill=(150,156,170)) for v in (46,37,27,16)]; return i
def in_dial(i,f,r=18):
    p=i.load()
    for x in range(64):
        for y in range(64):
            u,v=x-31.5,y-31.5; m=math.hypot(u,v)
            if m<r: c=f(u,v,m); p[x,y]=c+(255,) if c else p[x,y]
def reads(kind,l,k=0):
    """The light on a dial: l is how full the experience is (0 to 3), how stable the microverse is (0 to 3), which kind of microverse it is or which of 12 colours; k, of 8, moves it."""
    i=new(64); d=ImageDraw.Draw(i); t=k/8
    if kind=='xp':
        q=(130,240,60); top=31.5-17.5+(33,24,14,3.5)[l]; in_dial(i,lambda u,v,m:None if v+31.5<top+1.2*math.sin(u*.5+TAU*t) else lit(q,.4-.9*(v+18)/36)); d.rectangle((3,(46,37,27,16)[l],8,(47,38,28,17)[l]),fill=q)
        for s,x in enumerate((26,36,30,38,23)):
            y=48-((t+s*.37)%1)*36
            if y>top+2: ball(d,x,y,1.5,lit(q,.6))
    elif kind=='stability':
        q=((255,60,50),(255,140,50),(255,210,80),(90,232,140))[l]; n=(10,6,3,0)[l]; g=.12*math.sin(TAU*t); ball(d,31.5,31.5,11,lit(q,-.35+g)); ball(d,30.5,30.5,8.5,lit(q,g)); ball(d,28,28,3,lit(q,.6)); r=random.Random(8+(k//4 if l==0 else 0))
        for z in range(n):
            a=z*TAU/n+.4; x,y=31.5,31.5
            for s in range(4): u,v=x+4.2*math.cos(a),y+4.2*math.sin(a); d.line((x,y,u,v),fill=(30,8,12) if s<3 else q,width=2 if s<2 else 1); x,y=u,v; a+=r.uniform(-.7,.7)
        [d.rectangle((18+z*8,54,22+z*8,57),fill=q if z<=l else (44,40,56)) for z in range(4)]
    elif kind=='type':
        q=dict(none=(70,74,90),normal=(120,130,255),hostile=(255,130,60),shattered=(90,220,255),corrupted=(230,70,230))[l]; in_dial(i,lambda u,v,m:mix((8,8,16),q,.28-.01*m)); r=random.Random(l)
        if l=='none': d.rectangle((24,30,39,33),fill=(110,116,130)); return i
        if l=='hostile':
            for z in range(8): a=(z+t)*TAU/8; at=lambda r,b:(31.5+r*math.cos(b),31.5+r*math.sin(b)); poly(d,q,at(8,a-.3),at(14+2*(z%2),a),at(8,a+.3))
        if l=='corrupted': [d.rectangle((x,y,x+3,y+3),fill=q if r.random()<.6 else (8,8,16)) for x in range(18,45,4) for y in range(18,45,4) if math.hypot(x-30,y-30)<14 and (r.random()+(k//2)*.25)%1<.6]; ball(d,31.5,31.5,6,q); return i
        ball(d,31.5,31.5,9,q); ball(d,29.5,29.5,5,lit(q,.4))
        if l=='normal': in_dial(i,lambda u,v,m:lit(q,-.35) if m<9 and abs(v-2)<1.4 and (u/18+t)%1<.55 else None)
        if l=='shattered':
            [d.line(z,fill=(8,8,16),width=2) for z in ((31,20,29,31),(29,31,36,43),(29,31,20,34),(31,25,43,27))]
            for z in range(4): a=z*TAU/4+.6; m=12.5+1.5*math.sin(TAU*(t+z*.25)); x,y=31.5+m*math.cos(a),31.5+m*math.sin(a); poly(d,lit(q,.2),(x-2,y),(x+1,y-2),(x+2,y+2))
    else:
        h=list(HUES.values()); on=l>=0; i.alpha_composite(dial()); d=ImageDraw.Draw(i); in_dial(i,lambda u,v,m:None if m<11 else lit(h[int((math.atan2(u,-v)/TAU*12+.5)%12)],0 if on else -.6))
        if on: a=l*TAU/12-TAU/4; at=lambda r,b:(31.5+r*math.cos(b),31.5+r*math.sin(b)); ball(d,31.5,31.5,7,h[l]); ball(d,29.5,29.5,2.5,lit(h[l],.6)); poly(d,WHITE,at(17,a),at(8,a-.5),at(8,a+.5))
        else: d.rectangle((27,30,36,32),fill=(110,116,130))
    return i
def drain(k=None):
    """The hatch that lets experience out: a funnel, and with k, of 8, the drops that fall from it."""
    if k is None: i=dial(); d=ImageDraw.Draw(i); poly(d,(120,126,140),(20,21),(43,21),(35,32),(35,37),(28,37),(28,32)); d.line((20,21,43,21),fill=(196,202,214)); return i
    i=new(64); d=ImageDraw.Draw(i); q=(130,240,60); d.rectangle((24,19,39,20),fill=q)
    for s in (0,.5): y=39+((k/8+s)%1)*8; ball(d,31.5,y,1.8,q); d.point((31,y-1),fill=WHITE)
    return i
def sensors(p):
    f='monilabs:block/overlay/machine/'; p.put(f+'exp_hatch_draining_base',drain())
    p.put(f+'exp_hatch_draining_emissive',film([drain(k) for k in range(8)]),moves(3))
    for n in ('exp_sensor','stability_hatch','type_hatch'): p.put(f'{f}{n}_base',dial(n[0]=='e'))
    for n,q,l in (('exp_sensor','xp',range(4)),('stability_hatch','stability',range(4)),('type_hatch','type',('normal','hostile','shattered','corrupted'))):
        for m in l: p.put(f'{f}{n}_overlay_{m}',film([reads(q,m,k) for k in range(8)]),moves(4))
    p.put(f+'type_hatch_overlay_none',reads('type','none'))
    for k in range(13): p.put(f'{f}overlay_chroma_sensor_{k}',reads('chroma',k-1))
def place(p): treasure(p); steps(p); fuel(p); colours(p); sensors(p)
