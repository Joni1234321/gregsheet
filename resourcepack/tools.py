"""The tools, 32 x 32. A tool is a handle that keeps its colours, a head in the colour of its metal and that head's shadows in the metal's second colour. The hand tools have grips in clear colours, so they are easy to find in a full tool belt.
Each points the way GregTech's does, since the game turns it in the hand from there."""
from materials import *
from tiers import edged
WOOD,RED,BLUE,YEL,GRN,DARK,GREY=(150,104,58),(206,62,54),(62,118,206),(232,176,48),(76,160,84),(60,65,76),(150,156,168)
def paint(*l):
    """Shapes in a colour each, as one picture."""
    o=Image.new('RGBA',(32,32))
    for f,c in l:
        s={}; f(s); a,b,_=layers({q:v for q,v in s.items() if 0<=q[0]<32 and 0<=q[1]<32},'dull')
        for i,k in ((a,c),(b,lit(c,-.6))): *z,al=i.split(); o.alpha_composite(Image.merge('RGBA',[q.point(lambda v,m=m:v*m//255) for q,m in zip(z,k)]+[al]))
    return o
rod=lambda *a:lambda s:bar(s,*a)
stick=((rod(4,28,24,8,3.8),WOOD),)
def swing(s,r,w,a,b,x=11,y=21,edge=1.8):
    """A curved head around the end of a handle, from one angle to another, thin at its ends."""
    m,h=(a+b)/2,(b-a)/2
    for Y in range(32):
        for X in range(32):
            d=math.hypot(X+.5-x,Y+.5-y); t=(math.atan2(Y+.5-y,X+.5-x)-m)/h
            if abs(t)<1 and r+edge*abs(t)<=d<r+w-edge*abs(t): s[X,Y]=max(-.6,.9-.42*(d-r-.2))
def hammer(s): poly(s,[(12,6),(17,1),(30,14),(25,19)],lambda x,y:max(-.7,min(.9,.75-.117*(x+y-17) if x+y<34 else -.4))); poly(s,[(12,6),(17,1),(19,3),(14,8)],.6)
def mallet(s): poly(s,[(11,8),(18,1),(30,13),(23,20)],lambda x,y:max(-.6,min(.7,.6-.07*(x+y-19)))); line(s,[(14,11),(21,4)],-.5); line(s,[(20,17),(27,10)],-.5)
def saw(s):
    poly(s,[(9,17),(26,1),(30,4),(15,24)],lambda x,y:.4-.05*(x+y-27)); [s.pop(q) for q in [(x,y) for x,y in s if (x+1,y+1) not in s and (x-y)%4<2]]; line(s,[(9,17),(26,1)],.9)
    t={(31-x,y):f for (x,y),f in s.items()}; s.clear(); s.update(t)
def crowbar(s): swing(s,5,3.6,-3.3,.35,23,13,.3); bar(s,4,29,17.5,12.5,4)
def teeth(s): bar(s,13,19,28.5,3.5,9,False,lambda t,l:(-.9 if int(l)%3==0 else .3) if abs(t)>.7 else -.05); bar(s,14,18,26,6,1.6,False,lambda t,l:-.9)
def mirror(f):
    def g(s): f(s); t={(31-x,y):v for (x,y),v in s.items()}; s.clear(); s.update(t)
    return g
HEADS=dict(axe=lambda s:(poly(s,[(14,5),(20,1),(27,9),(20,17),(17,14),(12,16),(11,10)],lambda x,y:.5-.05*(x+y-18)),line(s,[(14,5),(11,10),(12,16)],.95)),butchery_knife=lambda s:(poly(s,[(9,17),(12,8),(21,1),(29,6),(27,14),(18,21),(14,20)],lambda x,y:.35+(.3 if (x-y)%17<3 else 0)),line(s,[(12,8),(21,1)],.95),line(s,[(18,21),(27,14)],.8)),
    hammer=hammer,mallet=mallet,file=lambda s:bar(s,14,18,28,4,6.4,True,lambda q,l:.4 if int(l+q*2)%3==0 else -.3 if int(l+q*2)%3==1 else 0),screwdriver=lambda s:(bar(s,14,18,27,5,3),poly(s,[(25,5),(28,2),(30,4),(27,7)],.6)),saw=saw,crowbar=crowbar,
    knife=lambda s:(poly(s,[(12,16),(26,2),(30,1),(29,6),(17,21)],lambda x,y:.75 if x+y<31 else .05 if (x+y)%7 else .3),line(s,[(12,16),(26,2),(30,1)],.95)),sword=lambda s:(poly(s,[(10,18),(26,2),(30,1),(29,6),(14,22)],lambda x,y:.8 if x+y<31 else -.25),line(s,[(12,20),(28,4)],.1)),
    hoe=lambda s:(poly(s,[(12,5),(22,2),(28,8),(25,13),(21,8),(14,9)],lambda x,y:.6-.06*(x+y-18)),line(s,[(12,5),(22,2)],.95)),pickaxe=lambda s:swing(s,13,5.4,-2.04,.47),scythe=lambda s:swing(s,14,5.4,-2.5,-.45,14,23,2.2),shovel=lambda s:poly(s,[(17,10),(22,3),(29,1),(30,9),(22,15)],lambda x,y:max(-.6,min(.85,.8-.085*(x+y-24)))),
    spade=lambda s:poly(s,[(16,9),(23,1),(31,8),(23,16)],lambda x,y:max(-.6,min(.85,.7-.07*(x+y-23)))),plunger=lambda s:(poly(s,[(17,5),(22,1),(31,11),(26,15),(18,14)],lambda x,y:max(-.6,.7-.07*(x+y-21))),line(s,[(22,1),(31,11)],.8)),
    mortar=lambda s:(bar(s,11,16,25,2,4.6),bar(s,11,16,13,14,6)),mining_hammer_head=lambda s:(hammer(s),poly(s,[(9,9),(12,6),(18,12),(15,15)],.2),line(s,[(14,8),(25,19)],-.7)),wrench=lambda s:(bar(s,8,24,22,10,5),disc(s,23.5,8.5,7,lambda m,a,w:None if m>1.2 and abs((a-.875+.5)%1-.5)*TAU*m<2.7 else .55*w+.15),disc(s,7,25,4.6,lambda m,a,w:.6*w+.1,1.9)),
    wire_cutter=lambda s:(poly(s,[(17,15),(20,6),(25,1),(27,3),(23,12)],.5),poly(s,[(17,16),(23,12),(30,6),(31,9),(25,15)],-.1),disc(s,17,15.5,4,lambda m,a,w:-.7 if m<1.4 else .6*w)),electric_wirecutter_head=mirror(lambda s:(poly(s,[(17,14),(20,5),(25,0),(27,2),(23,11)],.5),poly(s,[(17,15),(23,11),(30,5),(31,8),(25,14)],-.1),disc(s,17,14.5,4,lambda m,a,w:-.7 if m<1.4 else .6*w))),
    screwdriver_short=mirror(lambda s:(bar(s,18,12,27,3,3),poly(s,[(25,3),(28,0),(30,2),(27,5)],.6))),drill=mirror(lambda s:cone(s,18,14,31,0,5.5)),chainsaw=teeth,wrench_electric=mirror(lambda s:(bar(s,17,15,24,8,3.4),disc(s,25,6.5,5.4,lambda m,a,w:None if m>1 and abs((a-.875+.5)%1-.5)*TAU*m<2.2 else .55*w+.15))),
    buzzsaw_tool=lambda s:(gear(s,14,14.8,11.6,2.6,sharp=1),[s.pop(q) for q in [(x,y) for x,y in s if x-y>4]]),buzzsaw=lambda s:SHAPES['tool_head_buzz_saw'](s),turbine=lambda s:(disc(s,16,16,15.6,lambda m,a,w:None if m<4 else .75 if (q:=(a*12+m*.02)%1)<.14 else .45-q*1.1),disc(s,16,16,6,lambda m,a,w:.8*w+.1 if m>4.4 else -.75 if m<1.9 else .35)))
def body(s): poly(s,[(7,12),(13,7),(22,14),(25,21),(20,25),(10,21)],lambda x,y:.42-.055*(x+y-19)); line(s,[(9,17),(19,23)],-.5)
def unit(c):
    """The motor and grip that drills, chainsaws and electric wrenches share, with a battery in the colour of its tier."""
    o=paint((rod(12,20,9,29,5.4),DARK),(lambda s:poly(s,[(20,20),(27,17),(30,23),(23,27)],lambda x,y:.4-.05*(x+y-37)),c),(body,GREY)); d=ImageDraw.Draw(o); d.line((13,24,15,24),fill=(255,96,70)); [d.line((x,y,x+4,y+2),fill=(40,43,51)) for x,y in ((14,12),(15,15))]; return o
def cased(s): poly(s,[(9,11),(13,8),(21,14),(23,19),(18,22),(10,17)],lambda x,y:.5-.06*(x+y-20))
def pliers(c): return paint((rod(13,15,28,24,5),c),(rod(14,17,20,31,5),c),(rod(12,14,17,19,8),DARK))
def handles(hull):
    """What each tool is held by; hull gives the colour of a tier."""
    drive=paint((rod(13,13,26,26,7.4,True),DARK),(rod(13,13,17,17,8.4),YEL),(rod(25,25,28,28,7),GRN))
    return dict(handle=paint(*stick),handle_hammer=paint((rod(5,27,20,12,4.4),WOOD)),handle_shovel=paint((rod(4,28,20,12,3.8),WOOD),(rod(2,26,6,30,4),WOOD)),spade_handle=paint((rod(6,26,20,12,3.8),WOOD),(rod(1,25,7,31,4.2),RED)),mining_hammer_handle=paint((rod(3,29,21,11,4.6),WOOD),(rod(3,29,8,24,5.4),RED)),
        handle_scythe=paint((rod(3,30,26,7,3.8),WOOD),(rod(13,20,18,25,3.8),WOOD)),handle_file=paint((rod(4,28,14,18,6),BLUE)),handle_screwdriver=paint((rod(4,28,14,18,7),RED)),handle_saw=paint((mirror(rod(4,28,12,20,7)),GRN)),handle_crowbar=paint((rod(6,27,13,18,5),(214,218,226))),handle_plunger=paint((rod(4,29,20,11,3.6),YEL)),
        knife_base=paint((rod(4,28,13,19,6),DARK)),butchery_knife_base=paint((rod(4,28,12,20,6),WOOD)),sword_base=paint((rod(4,28,11,21,5),RED),(rod(7,16,16,25,4),(226,186,84)),(lambda s:disc(s,4,28,3.2,lambda m,a,w:.5*w),(226,186,84))),wire_cutter_base=paint((rod(14,15,3,20,4.6),RED),(rod(17,18,12,29,4.6),RED)),
        mortar_base=paint((lambda s:(poly(s,[(3,15),(28,15),(24,27),(8,27)],lambda x,y:.5-.045*(x-3)),s.update({(x,y):-.75+.03*x for x in range(3,29) for y in range(12,19) if ((x-15.5)/12.4)**2+((y-15)/3.2)**2<=1}),line(s,[(9,28),(23,28)],-.3)),(168,172,180))),
        handle_buzzsaw=paint((rod(10,8,28,28,6.4),DARK),(rod(13,3,24,10,5),YEL),(rod(20,18,28,27,7),GREY)),handle_electric_screwdriver=drive,electric_wirecutter_base=pliers(RED),electric_wirecutter_base_hv=pliers(YEL),electric_wirecutter_base_iv=pliers(BLUE),
        drill_body=paint((cased,YEL)),chainsaw_body=paint((cased,RED)),**{f'power_unit_{t}':unit(hull(t.upper())) for t in ('lv','mv','hv','ev','iv')})
def heads():
    """Name to picture: the head, and its shadows, which are its overlay in GregTech."""
    r={}
    for n,f in HEADS.items():
        s={}; f(s); a,b,_=layers({q:v for q,v in s.items() if 0<=q[0]<32 and 0<=q[1]<32}); r[n]=a; r[{'mining_hammer_head':'mining_hammer','screwdriver_short':'screwdriver'}.get(n,n)+'_overlay']=b
    return r
