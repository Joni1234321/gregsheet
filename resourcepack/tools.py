"""The tools, drawn like the materials: a handle that keeps its colours, a head in the colour of its metal, and that head's shadows in the metal's second colour. Each has a handle in a clear colour of its own, so it is easy to find in a full tool belt.
A tool is drawn upright, its handle below and its head on top, u across and v along, from the middle: about 20 up and down, and less to the sides the further out. Then it leans the way GregTech's does, since the game turns it in the hand from there. The light comes from above, so the left of a tool is lit and its right is in the shade; A to E are the tones, from light to dark."""
import re
import files
from materials import *
A,B,C,D,E=.7,.34,.06,-.22,-.6; H=math.sqrt(.5)
RED,BLUE,YEL,GRN,DARK,GREY,GOLD,ORANGE=(206,58,50),(58,116,210),(238,180,44),(66,158,80),(62,67,79),(150,156,168),(226,184,80),(234,122,40); PURPLE,TEAL,PINK,STONE=(140,84,196),(40,164,160),(222,96,150),(168,172,180)
SIZE=.93
def at(u,v): u*=SIZE; v*=SIZE; return 15.5+(v+u)*H,15.5+(u-v)*H
def F(s,p,f):
    """A face with these corners; f is its tone, or f(u, v)."""
    poly(s,[at(*q) for q in p],(lambda x,y:f((x+y-31)*H/SIZE,(x-y)*H/SIZE)) if callable(f) else f)
def L(s,p,f,w=.6): line(s,[at(*q) for q in p],f,w)
def curve(*p,n=9):
    """A line through these points that bends smoothly; a point given twice is a corner."""
    o=[]
    for k in range(len(p)-1):
        a,b,c,d=p[max(0,k-1)],p[k],p[k+1],p[min(len(p)-1,k+2)]
        if b!=c: o+=[tuple(.5*(2*b[i]+(c[i]-a[i])*t+(2*a[i]-5*b[i]+4*c[i]-d[i])*t*t+(3*b[i]-a[i]-3*c[i]+d[i])*t**3) for i in (0,1)) for t in (q/n for q in range(n))]
    return o+[p[-1]]
def circle(u,v,r,n=40): return [(u+r*math.cos(TAU*k/n),v+r*math.sin(TAU*k/n)) for k in range(n)]
def hole(s,p): t={}; F(t,p,0); [s.pop(q) for q in t if q in s]
half=lambda a=B,b=D,at_=0.0:lambda u,v:a if u<at_ else b
def shaft(s,v0,v1,w=3.2,u=0.0,a=B,b=C,c=D): F(s,[(u-w/2,v0),(u-w/2,v1),(u+w/2,v1),(u+w/2,v0)],lambda q,v:a if q<u-w*.16 else b if q<u+w*.2 else c)
def grip(s,v0,v1,w=5.2,rings=3):
    """A thick grip with rounded ends and grooves around it."""
    h=w/2; F(s,[(-h+1,v0),(-h,v0+1.2),(-h,v1-1.2),(-h+1,v1),(h-1,v1),(h,v1-1.2),(h,v0+1.2),(h-1,v0)],lambda u,v:B if u<-w*.14 else C if u<w*.2 else D); g=(v1-v0)/(rings+1); [L(s,[(-h,v0+g*(k+1)),(h,v0+g*(k+1))],E,.7) for k in range(rings)]
def paint(*l):
    """Shapes in a colour each, one over the other."""
    o=Image.new('RGBA',(N,N))
    for f,c in l: s={}; f(s); o.alpha_composite(tint(flat(inside(s),'dull'),c,lit(c,-.6)))
    return o
inside=lambda s:{q:v for q,v in s.items() if 0<=q[0]<ALL and 0<=q[1]<ALL}
mirror=lambda i:i.transpose(Image.FLIP_LEFT_RIGHT)
# ---- heads, in the colour of the material
def axe(s):
    F(s,curve((3.6,6.6),(3.6,6.6),(3.6,13.2),(3.6,13.2),(-2.4,13),(-6.4,15.6),(-6.4,15.6),(-9.2,12.6),(-10.4,8.6),(-10,4.4),(-8.6,1.6),(-8.6,1.6),(-5.6,5.4),(-2.4,6.8),(3.6,6.6)),lambda u,v:D if u>1.9 else B if v>9.9 else C)
    e={}; F(e,curve((-6.4,15.6),(-6.4,15.6),(-9.2,12.6),(-10.4,8.6),(-10,4.4),(-8.6,1.6),(-8.6,1.6),(-7.4,5.4),(-7.6,9),(-6.9,12.4),(-6.4,15.6)),A); s.update(e)
def pickaxe(s):
    F(s,curve((-13.6,2),(-13.6,2),(-11,8.4),(-6.4,13),(0,14.8),(6.4,13),(11,8.4),(13.6,2),(13.6,2),(9.2,6.6),(5,9.4),(0,10.2),(-5,9.4),(-9.2,6.6),(-13.6,2)),lambda u,v:(B if v>12.4-.052*u*u else D) if u<5 else (C if v>12.4-.052*u*u else E))
    F(s,[(-2.7,9),(-2.7,15.8),(2.7,15.8),(2.7,9)],half(B,D)); L(s,[(-2.7,15.6),(2.7,15.6)],A)
def shovel(s):
    F(s,curve((-4.6,5.4),(-4.6,5.4),(-5.6,9),(-5.2,14),(-3,18),(0,20.4),(3,18),(5.2,14),(5.6,9),(4.6,5.4),(4.6,5.4),(-4.6,5.4)),half(B,D)); L(s,curve((-5.3,9),(-4.9,14),(-2.8,17.8),(0,20)),A,.8)
    F(s,[(-1.9,3),(-1.9,8),(0,13.4),(1.9,8),(1.9,3)],half(A,E))
def spade(s):
    F(s,[(-5.4,4.6),(-5.8,6),(-5.4,16.6),(5.4,16.6),(5.8,6),(5.4,4.6)],half(B,D)); L(s,[(-5.3,16.4),(5.3,16.4)],A,1); F(s,[(-1.9,2.6),(-1.9,8),(0,13),(1.9,8),(1.9,2.6)],half(A,E)); L(s,[(-5.4,5),(-2.2,5)],A); L(s,[(2.2,5),(5.4,5)],C)
def hoe(s):
    F(s,[(2.6,9.8),(2.6,14.4),(-8.6,14.4),(-11,12.2),(-11.6,5),(-7.8,5.4),(-7.2,9.8)],lambda u,v:B if v>12 or u<-9.6 else D); L(s,[(-11.5,5.2),(-7.9,5.6)],A,1.1); L(s,[(2.6,14.2),(-8.5,14.2),(-10.8,12.2)],A,.6); F(s,[(-2.4,8.8),(-2.4,15.2),(2.6,15.2),(2.6,8.8)],half(B,D))
def scythe(s):
    F(s,curve((3,11.6),(3,11.6),(2.6,15.4),(2.6,15.4),(-4,15.2),(-10,11.4),(-13.8,5.4),(-15,-2.4),(-15,-2.4),(-12,3.6),(-8,8),(-3,11),(3,11.6)),lambda u,v:B if v>15.9-.0085*(u-3)**2*(1+.032*abs(u)**1.18) else D)
    L(s,curve((2.6,11.7),(-3,11.1),(-8,8.1),(-12,3.7),(-14.8,-2)),A,.9); F(s,[(-1.8,10.4),(-1.8,16),(2.4,16),(2.4,10.4)],half(C,E,.2))
def hammer(s):
    F(s,[(-5.4,6.8),(-5.4,14),(4.6,14),(4.6,6.8)],lambda u,v:B if v>10.6 else D); F(s,[(-9.2,6),(-9.2,14.8),(-6.6,14.8),(-5.4,13.4),(-5.4,7.4),(-6.6,6)],lambda u,v:A if u<-7.8 else B if v>10.6 else C); F(s,[(4.6,6.8),(4.6,14),(9.4,11.6),(9.4,9.2)],lambda u,v:C if v>10.4 else E); L(s,[(-5.4,13.8),(4.6,13.8)],A,.6)
def mallet(s):
    F(s,[(-8.6,6.4),(-9.2,7.4),(-9.2,13.4),(-8.6,14.4),(8.6,14.4),(9.2,13.4),(9.2,7.4),(8.6,6.4)],lambda u,v:B if v>11.6 else C if v>8.8 else D); [F(s,[(q-1,6.2),(q-1,14.6),(q+1,14.6),(q+1,6.2)],lambda u,v:D if v>10 else E) for q in (-5.4,5.4)]
def mining(s):
    F(s,[(-6.4,5.4),(-6.4,14),(6.4,14),(6.4,5.4)],lambda u,v:B if v>11 else C if v>8 else D)
    for k in (-1,1): F(s,[(k*6.2,4.6),(k*6.2,14.8),(k*8.4,14),(k*9.2,12.4),(k*9.2,7),(k*8.4,5.4)],lambda u,v,k=k:(A if k<0 else C) if v>11 else (B if k<0 else D) if v>8 else (C if k<0 else E))
    F(s,[(-2.6,4.6),(-2.6,14.8),(2.6,14.8),(2.6,4.6)],half(C,E))
def sword(s):
    F(s,[(-2.9,-6),(-2.9,16),(0,20.6),(2.9,16),(2.9,-6)],half(B,D)); F(s,[(-.8,-6),(-.8,14),(.8,14),(.8,-6)],half(E,C)); L(s,[(-2.7,-6),(-2.7,16),(0,20.4)],A,.7)
def knife(s):
    F(s,curve((-2.8,-2),(-2.8,-2),(-3,8),(-2,14.6),(2,19.4),(2,19.4),(2.2,8),(2.2,-2),(2.2,-2),(-2.8,-2)),half(B,D,-.4)); L(s,curve((-2.7,-1),(-2.8,8),(-1.8,14.4),(1.8,19)),A,.9)
def cleaver(s):
    F(s,[(-7.8,.4),(-8,1.4),(-7.4,14.6),(-6.4,15.4),(2.8,16.4),(3,-1),(-.6,-1),(-1.2,.4)],lambda u,v:A if u<-6 else B if u<-.6 else C); L(s,[(-5.9,.6),(-5.6,15.2)],D,.6); L(s,[(2.8,-1),(2.6,16.2)],E,1); hole(s,circle(-1,12.6,1.5))
def file_(s):
    F(s,[(-2.7,.4),(-2.7,16.4),(-1.6,18.4),(1.6,18.4),(2.7,16.4),(2.7,.4)],half(B,C,-.9)); [L(s,[(-2.7,k*1.9+2),(2.7,k*1.9+4)],E,.55) for k in range(7)]; [L(s,[(-2.7,k*1.9+4),(2.7,k*1.9+2)],D,.45) for k in range(7)]; F(s,[(-1.3,-2),(-1.3,.8),(1.3,.8),(1.3,-2)],half(C,E))
def screwdriver(s): shaft(s,-1.4,15,2.6); F(s,[(-1.3,14.6),(-2.4,17.4),(-1.9,20),(1.9,20),(2.4,17.4),(1.3,14.6)],half(B,D)); L(s,[(-1.8,19.8),(1.8,19.8)],A,.8)
def saw(s):
    F(s,[(-4.4,-6),(-1.6,19),(1.8,19),(4.8,-6)],lambda u,v:B if u<-1.6+v*.02 else C); t=[]
    for k in range(11): v=-5+k*2.2; e=4.7-(v+6)*.12; t+=[(e-.6,v),(e+1.5,v+.5),(e-.75,v+2.2)]
    F(s,[(2,-5)]+t+[(1,19)],D); L(s,[(-4.2,-6),(-1.4,18.8)],A,.8); hole(s,circle(.1,16.4,.85))
def crowbar(s):
    c=[(0,9),(0,11)]+[(-4.4+4.4*math.cos(q),11+4.4*math.sin(q)) for q in (k*math.pi/14 for k in range(1,14))]+[(-8.8,10.6),(-9.4,7.4),(-10.4,4.6)]
    def tube(c,w):
        l,r_=[],[]
        for k,(u,v) in enumerate(c): (a,b),(d,e)=c[max(0,k-1)],c[min(len(c)-1,k+1)]; m=math.hypot(d-a,e-b); X,Y=(d-a)/m,(e-b)/m; h=w(k/(len(c)-1))/2; l.append((u-Y*h,v+X*h)); r_.append((u+Y*h,v-X*h))
        F(s,c+r_[::-1],B); F(s,c+l[::-1],D)
    tube(c,lambda t:3.4 if t<.8 else 3.4+(t-.8)*7); hole(s,[(-11.6,3.4),(-9.2,8),(-9.7,3.6)]); F(s,[(-1.7,-16),(-2.5,-20.4),(1.5,-20.4),(1.7,-16)],half(B,D)); L(s,[(-2.4,-20.2),(1.4,-20.2)],A,.8)
def plunger(s):
    F(s,curve((-2,4.6),(-2,4.6),(-2.4,6.6),(-6,9),(-6.8,12.8),(-6.8,12.8),(6.8,12.8),(6.8,12.8),(6,9),(2.4,6.6),(2,4.6),(2,4.6),(-2,4.6)),lambda u,v:B if u<-2.4 else C if u<2.6 else D); F(s,[(-7.5,12.4),(-7.5,14.4),(7.5,14.4),(7.5,12.4)],half(B,D,1)); L(s,[(-7.4,14.2),(7.4,14.2)],A,.6)
def wrench(s):
    shaft(s,-13,8,4.8); F(s,[(-1,-9),(-1,5.4),(1,5.4),(1,-9)],half(E,C)); F(s,circle(0,12.6,6.9),half(B,D)); hole(s,[(-2.6,12),(-1.4,10.4),(1.4,10.4),(2.6,12),(2.6,24),(-2.6,24)]); F(s,circle(0,-14.4,4.9),half(B,D)); hole(s,[(2.5*math.cos(TAU*k/6),-14.4+2.5*math.sin(TAU*k/6)) for k in range(6)]); L(s,curve((-6.6,12),(-5.6,16),(-2.8,18.6)),A,.8)
def jaws(s,top=18.4,pivot=3.0):
    for k in (-1,1): F(s,curve((k*.3,pivot),(k*.3,pivot),(k*4.4,pivot+2),(k*4.6,pivot+6.4),(k*2.4,top-2.4),(k*.35,top),(k*.35,top),(k*.35,pivot+7.4),(k*1.2,pivot+5.6),(k*.3,pivot)),B if k<0 else D)
    L(s,[(-.5,top-.4),(-.5,pivot+7.4)],A,.6); L(s,[(.5,top-.4),(.5,pivot+7.4)],E,.6); F(s,circle(0,pivot,3.7),half(B,D)); F(s,circle(0,pivot,1.5),E)
def pestle(s): bar(s,9.6,19.6,23.6,3.4,4.4,True); disc(s,24.6,3.6,3.4,lambda m,a,w:B if w>-.2 else D)
def bit(s):
    F(s,[(-4.4,3.6),(-4.4,6.4),(-3.6,8),(0,21.6),(3.6,8),(4.4,6.4),(4.4,3.6)],lambda u,v:D if (v+u*.9)%3.7<1.35 and v>7 else B if u<-.2 else C); F(s,[(-4.4,3.2),(-4.4,6),(4.4,6),(4.4,3.2)],half(B,D))
def chain(s):
    F(s,curve((-3.8,-3),(-3.8,-3),(-3.8,14.4),(-2.7,17.4),(0,18.6),(2.7,17.4),(3.8,14.4),(3.8,-3),(3.8,-3),(-3.8,-3)),half(B,C)); L(s,[(0,0),(0,13.4)],D,1.1)
    for u,v,a in [(k*3.9,v+(k>0),0 if k>0 else TAU/2) for k in (-1,1) for v in range(1,15,3)]+[(3.9*math.cos(a),14.6+3.9*math.sin(a),a) for a in (.6,1.57,2.54)]: F(s,[(u+math.cos(a)*q-math.sin(a)*w,v+math.sin(a)*q+math.cos(a)*w) for q,w in ((-.4,-1),(1.3,-.8),(1.3,.5),(-.4,1))],D)
def short_driver(s): shaft(s,4,14.6,2.4); F(s,[(-1.2,14),(-2.1,16.6),(-1.7,19),(1.7,19),(2.1,16.6),(1.2,14)],half(B,D)); L(s,[(-1.6,18.8),(1.6,18.8)],A,.8)
def small_wrench(s): shaft(s,1,10,3.6); F(s,circle(0,13,5.6),half(B,D)); hole(s,[(-2.1,12.6),(-1.1,11.2),(1.1,11.2),(2.1,12.6),(2.1,22),(-2.1,22)]); L(s,curve((-5.3,12.4),(-4.6,15.6),(-2.4,17.8)),A,.7)
def blade_(s):   # upright on the screen, as is the rest of a buzzsaw
    n,R,r_,x,y=14,11.4,9.1,12.6,18.4; poly(s,[(x+(R if k%2 else r_)*math.cos(TAU*(k/2+(.34 if k%2 else 0))/n),y+(R if k%2 else r_)*math.sin(TAU*(k/2+(.34 if k%2 else 0))/n)) for k in range(2*n)],lambda u,v:B if u+v<x+y else C)
    for R,f in ((3.8,lambda u,v:C if u+v<x+y else D),(1.5,E)): poly(s,[(x+R*math.cos(q*TAU/30),y+R*math.sin(q*TAU/30)) for q in range(30)],f)
# ---- handles, in their own colours
stick=lambda s:(shaft(s,-20,15.4,3.2),F(s,[(-2.1,-20.4),(-2.1,-17.6),(2.1,-17.6),(2.1,-20.4)],half(C,E)))
def dee(s): shaft(s,-12,9,3.0)
def deegrip(s): F(s,[(-5.6,-18.8),(-5.6,-16.4),(-1.8,-11),(1.8,-11),(5.6,-16.4),(5.6,-18.8)],half(B,D)); hole(s,[(-3,-16.4),(-.8,-13),(.8,-13),(3,-16.4)])
def guard(s): F(s,[(-7.4,-6.4),(-7.4,-4.6),(-6.4,-3.8),(6.4,-3.8),(7.4,-4.6),(7.4,-6.4),(6,-7.2),(-6,-7.2)],lambda u,v:B if u<0 and v>-5.6 else C if u<0 or v>-5.6 else D); F(s,circle(0,-17.8,2.7),half(B,D))
def legs(s):
    for k in (-1,1): c=curve((k*1.4,1),(k*4.6,-4.4),(k*5.4,-11),(k*3.6,-18.4)); w=2.0; F(s,[(u-w,v) for u,v in c]+[(u+w,v) for u,v in c[::-1]],lambda u,v,k=k:B if u<k*4.4-.2 else D)
def legtips(s): [F(s,[(k*1-1.7,2),(k*1+1.7,2),(k*2.6+1.8,-2.6),(k*2.6-1.8,-2.6)],D if k>0 else C) for k in (-1,1)]
def sawgrip(s):
    F(s,curve((-5,-4.4),(-5,-4.4),(5.4,-4.4),(5.4,-4.4),(6.4,-9),(5,-14.4),(1.4,-17),(-3.4,-16),(-3.4,-16),(-4.2,-10),(-5,-4.4)),half(B,D,.6)); hole(s,curve((-1.8,-8),(-1.8,-8),(2.8,-8),(2.8,-8),(2.6,-12),(.6,-13.6),(-1.4,-13),(-1.4,-13),(-1.8,-8))); [F(s,circle(u,-6.2,.7),E) for u in (-2.6,3)]
def bowl(s):
    poly(s,[(3.4,15.4),(4,20.4),(7.4,25.2),(11,27),(20,27),(23.6,25.2),(27,20.4),(27.6,15.4)],lambda x,y:B if x<10 else C if x<20 else D); poly(s,[(10,27),(9,29.4),(22,29.4),(21,27)],lambda x,y:C if x<15 else E); s.update({(i,j):E for i,x in PTS for j,y in PTS if ((x-16)/12.4)**2+((y-15.6)/3.3)**2<=1}); s.update({(i,j):A if x<20 else C for i,x in PTS for j,y in PTS if ((x-16)/12.4)**2+((y-15.6)/3.3)**2<=1<((x-16)/11)**2+((y-15.9)/2.5)**2})
# electric ones: the motor lies along the tool, the grip hangs down from it with the battery under it. Drawn leaning to the left
def motor(s): F(s,[(-4.8,-9.6),(-5.4,-8.4),(-5.4,2.6),(-4.4,4),(4.4,4),(5.4,2.6),(5.4,-8.4),(4.8,-9.6)],lambda u,v:B if u<-2.4 else C if u<2 else D); [L(s,[(-3,-8.2+k*1.9),(1.6,-8.2+k*1.9)],E,.8) for k in range(3)]
def slab_(s,u,v,a,b,f): F(s,[(u+H*(a*p+b*q),v+H*(a*p-b*q)) for p,q in ((-1,-1),(1,-1),(1,1),(-1,1))],f)   # a box that hangs straight down from there: half its width and height on the screen
def pistol(s): slab_(s,4,-7,2.5,5.4,lambda u,v:C if u+v>-3.6 else D); slab_(s,4.4,-1.2,1,1.4,E)
def pack_(s): slab_(s,7.4,-10.6,4.8,2.1,lambda u,v:B if u-v<17.4 else D)
def cover(s): F(s,[(-5.6,-5.6),(-6,-4.6),(-6,2.4),(-4.6,4.4),(4.6,4.4),(6,2.4),(6,-4.6),(5.6,-5.6)],lambda u,v:B if u<-2 else C if u<2.4 else D); L(s,[(-6,-3.6),(6,-3.6)],E,.9)
def engine(s):   # the body of a chainsaw, that hides the motor; upright on the screen
    poly(s,[(5.6,13.4),(8,11),(17,11),(21.4,15.4),(21.4,20.4),(19,22.4),(8,22.4),(5.6,20)],lambda x,y:B if y<14.6 else C if y<19 else D); [line(s,[(8,q),(13,q)],E,.8) for q in (16,18)]; line(s,[(6,14.6),(21,14.6)],A,.5)
def hood(s): c=lambda R,a,b:[(12.6+R*math.cos(q),18.4+R*math.sin(q)) for q in (a+(b-a)*k/24 for k in range(25))]; poly(s,c(13.8,-3.3,.1)+c(5,.1,-3.3),lambda x,y:B if x+y<21 else C if y<14 else D)   # over the blade of a buzzsaw
def sawmotor(s): poly(s,[(19,9),(28,9),(30.4,11.4),(30.4,21),(28,23),(19,23)],lambda x,y:B if y<12 else C if y<18 else D); [line(s,[(27,q),(29.4,q)],E,.8) for q in (14,16,18)]
def sawgrip_(s): bar(s,11.4,4.6,25.4,1.6,3.6); poly(s,[(22.6,2),(26.8,1),(28,9.6),(24,9.6)],D); poly(s,[(9.8,4),(13,3.4),(12,8),(9.6,8)],D)
def sawpack(s): poly(s,[(23.4,22),(30.6,22),(30.6,27.4),(23.4,27.4)],lambda x,y:B if y<24.6 else D)
def yoke(s): F(s,[(-4.6,-2.6),(-5.2,-1.4),(-5.2,4.4),(-3.6,6),(3.6,6),(5.2,4.4),(5.2,-1.4),(4.6,-2.6)],lambda u,v:B if u<-1.6 else C if u<2 else D)
def tongs(s): [F(s,[(k*4.2-1.7,0),(k*4.2+1.7,0),(k*3.6+1.7,-16.4),(k*3.6+1,-18),(k*3.6-1,-18),(k*3.6-1.7,-16.4)],lambda u,v,k=k:C if u<k*3.9-.3 else E) for k in (-1,1)]
# ---- which picture is what, by its name in GregTech
POLES='axe','pickaxe','hoe','mallet'   # share a handle in GregTech, but have their own here, so pack.py gives them models
g=lambda *a:lambda s:grip(s,*a)
rod=lambda *a:lambda s:shaft(s,*a)
rivets=lambda *v:lambda s:[F(s,circle(0,q,.8),A) for q in v]
pole=lambda c:((stick,c),(g(-20,-8.6,4.6,3),DARK))
def peg(s): F(s,[(.6,-5),(.6,-2.4),(6.2,-2.4),(6.2,-5)],lambda u,v:B if v>-3.6 else D)
def grooves(s): [F(s,[(u-.3,-16.6),(u-.3,-4),(u+.3,-4),(u+.3,-16.6)],D) for u in (-.9,1.5)]
def handles(hull):
    """What each tool is held by; hull gives the colour of a tier."""
    return dict(handle_axe=paint(*pole(RED)),handle_pickaxe=paint(*pole(BLUE)),handle_hoe=paint(*pole(GRN)),
        handle_mallet=paint((rod(-20,15.4,3.6),TEAL),(g(-20,-9,4.8,2),DARK)),handle_hammer=paint((rod(-19.6,15.6,3.4),YEL),(g(-20,-9,4.4,2),DARK)),handle_shovel=paint(*pole(YEL)),handle_scythe=paint(*pole(PURPLE),(peg,DARK)),
        spade_handle=paint((dee,ORANGE),(deegrip,DARK)),mining_hammer_handle=paint((rod(-19,16.6,3.8),RED),(g(-20.4,-10,4.8,2),DARK)),handle_file=paint((g(-19.4,-1.6,5.6,2),BLUE)),handle_screwdriver=paint((g(-19.6,-1,6.4,0),ORANGE),(grooves,ORANGE)),handle_saw=mirror(paint((sawgrip,GRN))),
        handle_crowbar=paint((rod(-16.4,9.4,3.4),RED)),handle_plunger=paint((rod(-20,7,3),YEL)),knife_base=paint((g(-18.6,-1.6,4.8,0),TEAL),(rivets(-14.4,-6),GREY)),butchery_knife_base=paint((g(-19,-.6,4.6,0),PINK),(rivets(-14.6,-5),GREY)),sword_base=paint((g(-16.4,-6,4,3),RED),(guard,GOLD)),
        wire_cutter_base=paint((legtips,GREY),(legs,RED)),mortar_base=paint((bowl,STONE)),handle_buzzsaw=paint((sawgrip_,DARK),(sawmotor,GREY),(sawpack,YEL),(hood,YEL)),handle_electric_screwdriver=mirror(paint((g(-19,3,6.6,0),DARK),(g(-1,5,6,0),YEL))),drill_body=mirror(paint((cover,YEL))),chainsaw_body=paint((engine,RED)),
        **{f'electric_wirecutter_base{n}':mirror(paint((tongs,DARK),(yoke,hull(t)))) for n,t in (('','LV'),('_hv','HV'),('_iv','IV'))},**{f'power_unit_{t.lower()}':mirror(paint((pistol,DARK),(pack_,hull(t)),(motor,hull(t)))) for t in ('LV','MV','HV','EV','IV')})
HEADS=dict(axe=axe,pickaxe=pickaxe,shovel=shovel,spade=spade,hoe=hoe,scythe=scythe,hammer=hammer,mallet=mallet,mining_hammer_head=mining,sword=sword,knife=knife,butchery_knife=cleaver,file=file_,screwdriver=screwdriver,saw=saw,crowbar=crowbar,plunger=plunger,wrench=wrench,wire_cutter=jaws,mortar=pestle,
    drill=bit,chainsaw=chain,wrench_electric=small_wrench,screwdriver_short=short_driver,electric_wirecutter_head=lambda s:jaws(s,18.4,6.4),buzzsaw_tool=blade_,
    turbine=lambda s:(disc(s,16,16,15.6,lambda m,a,w:None if m<4 else .75 if (q:=(a*12+m*.02)%1)<.14 else .3 if q<.6 else -.3),disc(s,16,16,6,lambda m,a,w:.1 if m>4.4 else -.75 if m<1.9 else .35)))
def heads():
    """Name to picture: the head, and its shadows, which are its overlay in GregTech."""
    r={}
    for n,f in HEADS.items():
        s={}; f(s); a,b=((mirror if n in ('saw','drill','wrench_electric','screwdriver_short','electric_wirecutter_head') else lambda i:i)(i) for i in flat(inside(s))[:2])
        r[n]=a; r[{'mining_hammer_head':'mining_hammer','screwdriver_short':'screwdriver'}.get(n,n)+'_overlay']=b
    return r
def wheel(n,r,r2,hole):
    """A gear, drawn eight times as large and then made small, so that its teeth are all alike."""
    m=Image.new('L',(256,256),0); d=ImageDraw.Draw(m); at=lambda q,b:(128+8*q*math.cos(b),128+8*q*math.sin(b)); w=math.pi/n*.62
    for a in range(n): b=2*math.pi*a/n; d.polygon([at(r-1,b-w*1.25),at(r2,b-w*.8),at(r2,b+w*.8),at(r-1,b+w*1.25)],fill=255)
    for q,c in ((r,255),(hole,0)): d.ellipse((128-8*q,128-8*q,128+8*q,128+8*q),fill=c)
    return m.resize((32,32),Image.BOX).point(lambda v:255*(v>127))
def hollow(m):
    """The hollow in a mold."""
    i=Image.new('L',(32,32),0); d=ImageDraw.Draw(i); r=lambda *a,f=255:d.rectangle(a,fill=f); e=lambda *a,f=255:d.ellipse(a,fill=f); p=lambda *a,f=255:d.polygon(a,fill=f)
    if m.endswith('_pipe'):
        a,b=dict(tiny=(3,1),small=(5,2),normal=(7,4),large=(9,6),huge=(11,8))[m[:-5]]; r(16-a,16-a,15+a,15+a); r(16-b,16-b,15+b,15+b,f=0)
    elif m=='anvil': r(6,8,25,13); p((3,8),(8,8),(8,13)); r(12,14,19,19); r(8,20,23,24)
    elif m=='ball': e(6,6,25,25)
    elif m=='block': r(7,7,24,24)
    elif m=='bottle': r(13,4,18,8); p((13,9),(18,9),(23,15),(8,15)); r(8,15,23,26)
    elif m=='cylinder': e(8,4,23,11); r(8,8,23,23); e(8,20,23,27); d.arc((8,4,23,11),0,180,fill=0)
    elif m=='gear': return wheel(8,8.5,13,4)
    elif m=='small_gear': return wheel(6,5.5,9,2)
    elif m=='rotor':
        for a in range(4): b=math.pi/2*a; p(*[(15.5+q*math.cos(b+s),15.5+q*math.sin(b+s)) for q,s in ((3,-.5),(12.5,-.12),(12.5,.62),(4,.9))])
        e(11,11,20,20); e(14,14,17,17,f=0)
    elif m=='ingot': p((9,10),(22,10),(27,22),(4,22))
    elif m=='nugget': p((13,11),(18,11),(21,15),(20,20),(12,21),(10,16))
    elif m=='plate': r(4,12,27,19)
    elif m=='foil': r(4,15,27,16)
    elif m=='name': [r(6,y,x,y+2) for y,x in ((8,25),(14,21),(20,24))]
    elif m=='pill': d.line((11,20,20,11),fill=255,width=8); e(6,16,14,25); e(17,6,25,15); d.line((13,12,19,18),fill=0)
    elif m=='bolt': r(10,8,21,12); r(14,13,17,24)
    elif m=='cell': d.rounded_rectangle((9,5,22,26),3,fill=255); d.rounded_rectangle((12,8,19,23),2,fill=0)
    elif m=='ring': e(5,5,26,26); e(9,9,22,22,f=0)
    elif m=='rod': d.line((8,23,23,8),fill=255,width=5)
    elif m=='wire': [e(x,y,x+5,y+5) for x,y in ((7,7),(19,7),(7,19),(19,19),(13,13))]
    return i
def mold(m,c):
    """A mold: casting is blue, since a fluid runs in, and extruding orange, since items go in. The hollow is dark, with light on its lower edge."""
    i=none(); d=ImageDraw.Draw(i); d.rounded_rectangle((1,1,30,30),4,fill=mix(c,(0,0,0),.5)); d.rounded_rectangle((1,1,29,29),4,fill=mix(c,(255,255,255),.45))
    for y in range(2,30): d.line((2+(y in(2,29)),y,29-(y in(2,29)),y),fill=mix(mix(c,(255,255,255),.14),mix(c,(0,0,0),.12),(y-2)/27))
    s=hollow(m); light=Image.new('L',(32,32),0); light.paste(s,(1,1)); stamp(i,light,(0,0),mix(c,(255,255,255),.6)); stamp(i,s,(0,0),mix(c,(0,0,0),.82)); return i
def place(p):
    for n,i in {**handles(p.hull),**heads()}.items():
        f='gtceu:item/tools/'+n
        if p.has(f) or n[7:] in POLES: p.put(f,i)
    for n in POLES:
        f=files.at('gtceu:item/tools/'+n,'models','.json'); p.zip.writestr(f,re.sub(r'tools/handle\w*','tools/handle_'+n,p.gregtech.read(f).decode()))
    for f in p.names:
        m=re.fullmatch(r'assets/gtceu/textures/item/(\w+)_(casting|extruder)_mold\.png',f)
        if m and hollow(m[1]).getbbox(): p.put(f,mold(m[1],(92,148,214) if m[2]=='casting' else (232,138,58)))
    p.put('gtceu:item/empty_mold',mold('',(140,146,156)))
