"""Draws the Greg Pictures resource pack. python pack.py <folder for the zip> <GregTech jar> <Monifactory's kubejs/assets>"""
import sys,site; sys.path.append(site.getusersitepackages())
from PIL import Image,ImageDraw,ImageFilter
import zipfile,io,re,json,math,os
OUT,G,KUBE=sys.argv[1],zipfile.ZipFile(sys.argv[2]),sys.argv[3]; P='assets/gtceu/textures/block/'
HEAT,CHEM,FLUID,SPLIT,BUILD,METAL,CRUSH=(255,138,40),(72,214,110),(64,196,255),(232,110,255),(110,150,255),(255,208,64),(255,92,80)
COL=dict(centrifuge=SPLIT,extractor=FLUID,assembler=BUILD,hatch=FLUID,circuit_assembler=BUILD,chemical_reactor=CHEM,macerator=CRUSH,electric_furnace=HEAT,
    electrolyzer=SPLIT,mixer=CHEM,bender=METAL,compressor=METAL,wiremill=METAL,lathe=METAL)
def sign(m):
    i=Image.new('L',(20,20),0); d=ImageDraw.Draw(i); r=lambda *a,f=255:d.rectangle(a,fill=f); p=lambda *a,f=255:d.polygon(a,fill=f)
    if m=='centrifuge':
        d.arc((1,1,18,18),195,320,255,3); d.arc((1,1,18,18),15,140,255,3); p((13,7),(19,7),(19,1)); p((0,12),(6,12),(0,18)); d.ellipse((7,7,12,12),fill=255)
    elif m=='extractor': p((9,0),(10,0),(16,10),(3,10)); d.ellipse((3,6,16,19),fill=255); r(6,12,7,15,f=0)
    elif m=='assembler': r(8,0,11,3); r(2,3,17,5); r(2,5,4,11); r(15,5,17,11); r(4,10,5,12); r(14,10,15,12); r(7,9,12,14); r(1,17,18,19)
    elif m=='circuit_assembler':
        r(4,4,15,15); r(8,8,11,11,f=0)
        for k in (5,9,13): r(k,0,k+1,2); r(k,17,k+1,19); r(0,k,2,k+1); r(17,k,19,k+1)
    elif m=='chemical_reactor': r(6,0,13,1); r(7,2,12,7); p((7,7),(12,7),(18,18),(1,18)); r(9,2,10,7,f=0); p((9,8),(10,8),(13,12),(6,12),f=0)
    elif m=='hatch': r(8,0,11,8); p((4,7),(15,7),(10,13),(9,13)); r(1,9,3,18); r(16,9,18,18); r(1,16,18,18)
    elif m=='macerator':
        r(0,1,19,4); r(0,15,19,18)
        for k in (0,7,14): p((k,4),(k+5,4),(k+3,9),(k+2,9))
        for k in (3,10): p((k,15),(k+6,15),(k+3,10))
    elif m=='electric_furnace': p((10,0),(13,5),(16,9),(16,14),(13,18),(6,18),(3,14),(3,9),(5,6),(7,9),(9,5)); p((10,10),(13,15),(11,18),(8,18),(6,15),f=0)
    elif m=='electrolyzer': p((12,0),(3,11),(9,11),(7,19),(16,8),(10,8))
    elif m=='mixer':
        for a in (90,210,330):
            x,y=9.5+5.5*math.cos(math.radians(a)),9.5-5.5*math.sin(math.radians(a)); d.ellipse((x-3.6,y-3.6,x+3.6,y+3.6),fill=255)
        r(8,8,11,11,f=0)
    elif m=='bender': d.line((1,8,9,17),255,4); d.line((10,17,18,8),255,4); r(8,0,11,5); p((5,5),(14,5),(10,11),(9,11))
    elif m=='compressor': r(0,8,19,11); r(8,0,11,2); p((5,2),(14,2),(10,6),(9,6)); r(8,17,11,19); p((9,13),(10,13),(14,17),(5,17))
    elif m=='wiremill':
        for k in (1,6,11): d.ellipse((k,4,k+7,15),outline=255,width=2)
        r(0,15,4,16); r(15,3,19,4)
    elif m=='lathe': r(0,3,4,13); r(5,6,19,10); p((11,12),(12,12),(16,19),(7,19))
    return i
mix=lambda a,b,t:tuple(round(x+(y-x)*t) for x,y in zip(a,b))
def solid(c,edge=0.28):
    """One flat colour with a light and a dark edge."""
    i=Image.new('RGBA',(32,32),c+(255,)); d=ImageDraw.Draw(i); L,D=mix(c,(255,255,255),edge),mix(c,(0,0,0),edge+.12)
    d.rectangle((0,0,31,1),fill=L); d.rectangle((0,0,1,31),fill=L); d.rectangle((0,30,31,31),fill=D); d.rectangle((30,0,31,31),fill=D); return i
def stamp(i,mask,at,c): i.paste(Image.new('RGBA',mask.size,c+(255,)),at,mask)
TIER=dict(LV=(128,134,142),MV=(92,142,170),HV=(168,160,196),EV=(150,96,168)); STRIPE=dict(LV=(150,166,186),MV=(255,146,32),HV=(255,214,40),EV=(120,120,120))
none=lambda:Image.new('RGBA',(32,32),(0,0,0,0))
def calm(m,t='LV'):
    """A: GT Revival's shapes drawn again with a flat casing, one light grey, one dark and one glowing colour."""
    i=plate(TIER[t],.2); g=none(); d=ImageDraw.Draw(i); e=ImageDraw.Draw(g); c=COL[m]; L,K,B=(222,227,233),(48,52,58),mix(c,(0,0,0),.12); D=mix(c,(0,0,0),.72)
    box=lambda *q:(d.rectangle(q,fill=L),d.rectangle((q[0]+1,q[1]+1,q[2]-1,q[3]-1),fill=D)); glow=lambda *q:e.rectangle(q,fill=B+(255,)); lit=lambda *q:d.rectangle(q,fill=L); dark=lambda *q:d.rectangle(q,fill=K)
    def tube(x,y,X,Y): d.rectangle((x-1,y-1,X+1,Y+1),fill=K); glow(x,y,X,Y)
    if m=='centrifuge':
        d.rounded_rectangle((2,8,29,23),7,fill=L); d.rounded_rectangle((3,9,28,22),6,fill=D)
        for x in (7,14,21): glow(x,10,x+3,21)
    elif m=='extractor': tube(7,4,12,18); tube(19,4,24,18); d.rounded_rectangle((4,21,27,28),3,fill=L); d.rounded_rectangle((5,22,26,27),2,fill=D); glow(8,24,23,25)
    elif m=='assembler': box(4,4,27,27); lit(14,5,17,9); lit(10,9,21,11); lit(10,11,12,16); lit(19,11,21,16); glow(13,17,18,22); lit(8,24,23,25)
    elif m=='hatch': dark(7,7,24,24); lit(8,8,23,23); d.rectangle((10,10,21,21),fill=D); glow(12,12,19,19)
    elif m=='circuit_assembler':
        box(4,15,27,27); glow(7,18,16,19); glow(15,18,16,24); glow(15,23,24,24); dark(17,4,26,12); glow(19,6,24,10); lit(6,6,12,7); lit(6,10,12,11)
    elif m=='chemical_reactor': tube(5,5,11,13); tube(20,5,26,13); lit(8,15,9,18); lit(22,15,23,18); lit(8,17,23,18); lit(15,18,16,20); tube(8,22,23,27)
    elif m=='macerator':
        box(4,4,27,27); glow(5,14,26,17)
        for x in (6,13,20): d.polygon([(x,5),(x+5,5),(x+3,13),(x+2,13)],fill=L)
        for x in (9,16): d.polygon([(x,26),(x+6,26),(x+3,18)],fill=L)
    elif m=='electric_furnace':
        d.rounded_rectangle((6,4,25,17),5,fill=L); d.rectangle((6,11,25,17),fill=L); d.rounded_rectangle((7,5,24,16),4,fill=D); e.polygon([(9,16),(10,11),(12,13),(15,7),(18,12),(20,10),(22,16)],fill=B+(255,)); dark(5,20,26,28)
        for y in (21,24,27): glow(6,y,25,y)
    elif m=='electrolyzer':
        for x in (4,10,18,24): tube(x,4,x+3,15)
        lit(5,18,26,19); lit(15,19,16,22); tube(11,22,20,27)
    elif m=='mixer':
        d.polygon([(4,5),(27,5),(22,27),(9,27)],fill=L); e.polygon([(6,10),(25,10),(21,25),(10,25)],fill=B+(255,)); d.rectangle((6,7,25,9),fill=D); e.rectangle((15,7,16,22),fill=L+(255,)); e.rectangle((11,14,20,15),fill=L+(255,)); e.rectangle((12,20,19,21),fill=L+(255,))
    elif m=='bender':
        for x,y in ((4,4),(18,4),(11,18)): d.ellipse((x,y,x+9,y+9),fill=L); d.ellipse((x+2,y+2,x+7,y+7),fill=K)
        e.line((2,15,10,15),fill=B+(255,),width=2); e.line((10,15,13,17),fill=B+(255,),width=2); e.line((18,17,21,15),fill=B+(255,),width=2); e.line((21,15,29,15),fill=B+(255,),width=2); glow(13,16,18,17)
    elif m=='compressor': box(4,6,27,25); lit(12,7,19,9); lit(8,9,23,12); lit(12,22,19,24); lit(8,19,23,22); glow(8,14,23,17)
    elif m=='wiremill':
        box(4,4,27,27); lit(9,6,22,8); lit(9,23,22,25)
        for y in range(10,22,3): glow(11,y,20,y+1)
    elif m=='lathe': box(3,8,28,22); lit(4,10,8,18); glow(9,12,23,15); d.polygon([(16,17),(19,17),(22,21),(13,21)],fill=L); lit(24,12,26,15)
    return i,g
def big(m,t='LV'):
    """C: a flat plate and nothing but a big sign with a dark edge."""
    i=plate(TIER[t]); g=none(); s=sign(m); wide=Image.new('L',(32,32),0); wide.paste(s,(6,6)); wide=wide.filter(ImageFilter.MaxFilter(5)); stamp(i,wide,(0,0),(28,30,34)); stamp(g,s,(6,6),COL[m]); return i,g
def colour(m,t='LV'):
    """D: the whole front in the colour of what the machine does, with a white sign."""
    i=plate(mix(TIER[t],(0,0,0),.35),.22); g=none(); d=ImageDraw.Draw(g); d.rectangle((4,4,27,27),fill=mix(COL[m],(0,0,0),.36)+(255,)); stamp(g,sign(m),(6,6),(255,255,255)); return i,g
def sign2(k):
    i=Image.new('L',(20,20),0); d=ImageDraw.Draw(i); r=lambda *a,f=255:d.rectangle(a,fill=f); p=lambda *a,f=255:d.polygon(a,fill=f)
    if k=='blast': return sign('electric_furnace')
    if k=='reactor': return sign('chemical_reactor')
    if k=='freezer':
        r(9,0,10,19); r(0,9,19,10); d.line((3,3,16,16),255,2); d.line((16,3,3,16),255,2)
        for a in ((6,1,9,4),(13,1,10,4),(6,18,9,15),(13,18,10,15),(1,6,4,9),(1,13,4,10),(18,6,15,9),(18,13,15,10)): d.line(a,255,2)
    elif k in('item_in','fluid_in'): return sign('hatch')
    elif k in('item_out','fluid_out'): r(8,5,11,13); p((4,6),(15,6),(10,0),(9,0)); r(1,9,3,18); r(16,9,18,18); r(1,16,18,18)
    elif k=='energy': return sign('electrolyzer')
    elif k=='maintenance': d.line((4,15,13,6),255,4); d.ellipse((9,1,18,10),fill=255); p((13,5),(19,-1),(19,5),f=0); r(14,0,19,4,f=0); d.ellipse((1,12,7,18),fill=255); r(3,14,4,15,f=0)
    elif k=='muffler':
        for y in (3,8,13): r(2,y,17,y+2)
    return i
LIGHTG,DARKG,ORANGE,BLUE,YELLOW=(216,222,229),(38,42,48),(255,138,36),(56,150,255),(255,210,56)
def hatch(col,k='pipe'):
    """The same in every style, as simple as GT Revival's: a square with arrows at the edges, a ring for energy, a wrench."""
    i=plate(col,.16); g=none(); d=ImageDraw.Draw(i); e=ImageDraw.Draw(g); kind,_,more=k.partition(' '); pale=min(col)>200; LIGHTG,YELLOW=((92,98,108),(224,160,0)) if pale else ((216,222,229),(255,210,56))
    if kind in('pipe','item_in','item_out','fluid_in','fluid_out'):
        d.rectangle((8,8,23,23),fill=(58,63,71)); d.rectangle((9,9,22,22),fill=LIGHTG); d.rectangle((11,11,20,20),fill=DARKG)
        if more=='4x': d.rectangle((15,11,16,20),fill=LIGHTG); d.rectangle((11,15,20,16),fill=LIGHTG)
        if more=='9x':
            for q in (13,17): d.rectangle((q,11,q+1,20),fill=LIGHTG); d.rectangle((11,q,20,q+1),fill=LIGHTG)
        if kind!='pipe':
            c=(ORANGE if 'item' in kind else BLUE)+(255,)
            for n in range(4):
                a=4+n if 'in' in kind.split('_')[1] else 7-n; l,r=12+n,19-n
                for q in ((l,a,r,a),(l,31-a,r,31-a),(a,l,a,r),(31-a,l,31-a,r)): e.rectangle(q,fill=c)
    elif kind in('energy','energy_out'):
        y=YELLOW+(255,); a=dict([('',10),('4A',8),('16A',6)])[more]; e.ellipse((a,a,31-a,31-a),fill=y)
        if kind=='energy': e.ellipse((a+3,a+3,28-a,28-a),fill=(0,0,0,0))
        if more and kind=='energy': e.rectangle((15,a+2,16,29-a),fill=y); e.rectangle((a+2,15,29-a,16),fill=y)
        if more=='16A': e.ellipse((12,12,19,19),fill=y)
    elif kind=='maintenance': s_=sign2('maintenance'); stamp(i,s_,(6,6),LIGHTG)
    elif kind=='muffler':
        d.ellipse((7,7,24,24),fill=LIGHTG); d.ellipse((9,9,22,22),fill=DARKG)
        for y in (12,15,18): d.rectangle((11,y,20,y),fill=LIGHTG)
    return i,g
ITEM,WATER,POWER,GREY=(255,150,48),(64,156,255),(255,214,64),(190,197,206)
KIND=dict(blast=HEAT,reactor=CHEM,freezer=(150,232,255),item_in=ITEM,item_out=ITEM,fluid_in=WATER,fluid_out=WATER,energy=POWER,maintenance=GREY,muffler=GREY)
TIER.update(ULV=(104,98,96),IV=(66,82,168),LuV=(206,209,217),ZPM=(52,55,61),UV=(58,120,80))
STRIPE.update(ULV=(255,85,85),LV=(119,136,153),MV=(255,140,0),HV=(255,215,0),EV=(105,105,105),IV=(65,105,225),LuV=(255,0,255),ZPM=(72,209,204),UV=(0,128,0))

W_,S_,D_,K_=(228,234,241),(164,174,188),(98,107,122),(30,33,39)
def pic(m):
    """A sign as a little picture of 16 x 16: steel parts in two greys and what the machine works on in its own colour."""
    i=Image.new('RGBA',(16,16),(0,0,0,0)); d=ImageDraw.Draw(i); R=lambda c,*q:d.rectangle(q,fill=c); E=lambda c,*q:d.ellipse(q,fill=c); T=lambda c,*q:d.polygon(q,fill=c)
    hi=lambda c:mix(c,(255,255,255),.5); lo=lambda c:mix(c,(0,0,0),.3)
    if m=='centrifuge':
        c=(236,104,255); E(W_,0,0,15,15); E((58,40,70),2,2,13,13)
        for q in ((6,2,9,5),(6,10,9,13),(2,6,5,9),(10,6,13,9)): R(c,*q)
        R(W_,6,6,9,9); R(D_,7,7,8,8)
    elif m=='extractor': c=(60,190,255); R(S_,1,0,14,1); R(W_,4,2,11,2); T(c,(7,4),(8,4),(12,10),(3,10)); E(c,3,6,12,15); R(hi(c),5,9,6,12); R(hi(c),6,13,7,13)
    elif m=='assembler': c=(92,140,255); R(D_,6,0,9,1); R(W_,2,2,13,4); R(W_,2,5,4,8); R(W_,11,5,13,8); R(S_,4,8,4,9); R(S_,11,8,11,9); R(c,5,7,10,12); R(hi(c),5,7,10,8); R(S_,0,14,15,15)
    elif m=='circuit_assembler':
        c,y=(38,160,92),(255,206,72)
        for k in (4,7,10): R(y,k,0,k+1,15); R(y,0,k,15,k+1)
        R(c,2,2,13,13); R((30,44,40),5,5,10,10); R(hi(c),6,6,7,7)
    elif m in('chemical_reactor','reactor'): c=(70,222,104); T(W_,(5,5),(10,5),(15,13),(15,15),(0,15),(0,13)); R(W_,5,0,10,1); R(W_,6,2,9,5); R((44,62,60),7,2,8,6); T((44,62,60),(7,6),(8,6),(11,10),(4,10)); T(c,(4,10),(11,10),(13,13),(13,13),(2,13)); R(hi(c),5,11,6,12); R(hi(c),9,11,9,11)
    elif m=='macerator':
        c=(255,86,70); R(S_,0,0,15,2); R(S_,0,13,15,15)
        for k in (0,6,11): T(W_,(k,3),(k+4,3),(k+2,6))
        for k in (3,8): T(W_,(k,12),(k+4,12),(k+2,9))
        R(c,3,7,6,8); R(hi(c),4,7,5,7); R(c,9,7,12,8); R(lo(c),11,8,12,8)
    elif m in('electric_furnace','blast'): c,y=(255,122,30),(255,214,70); T(c,(8,0),(11,4),(13,7),(13,11),(10,14),(5,14),(2,11),(2,7),(4,4),(5,7),(7,4)); T(y,(8,6),(10,9),(10,12),(8,14),(7,14),(5,12),(5,10)); R(S_,1,15,14,15); R((255,246,214),7,11,8,13)
    elif m=='electrolyzer': y=(255,214,56); R(S_,0,3,2,15); R(S_,13,3,15,15); R((255,86,86),0,0,2,3); R((80,150,255),13,0,15,3); T(y,(9,0),(4,8),(7,8),(5,15),(11,6),(8,6)); R((255,246,200),7,5,8,6)
    elif m=='mixer': c=(40,206,190); T(W_,(0,5),(15,5),(12,15),(3,15)); T(c,(2,7),(13,7),(11,13),(4,13)); R(D_,7,0,8,10); R(K_,4,10,11,11); R(hi(c),3,7,5,7)
    elif m=='bender': y=(255,208,56); T(S_,(3,0),(12,0),(8,6),(7,6)); R(W_,3,0,12,1); T(y,(0,5),(3,5),(7,10),(8,10),(12,5),(15,5),(15,7),(9,14),(6,14),(0,7)); d.line((0,5,2,5),fill=hi(y)); d.line((13,5,15,5),fill=hi(y))
    elif m=='compressor': c=(255,164,52); R(S_,1,0,14,1); R(W_,4,2,11,4); R(S_,1,14,14,15); R(W_,4,11,11,13); R(c,2,6,13,9); R(hi(c),2,6,13,6); R(lo(c),2,9,13,9)
    elif m=='wiremill':
        c=(236,134,84); R(W_,1,0,14,2); R(W_,1,13,14,15); R(c,3,3,12,12)
        for y in (5,8,11): R(lo(c),3,y,12,y)
        R(c,13,6,15,7)
    elif m=='lathe': c=(186,220,70); R(S_,0,2,3,12); R(W_,3,4,4,10); R(c,5,5,15,9); R(hi(c),5,5,15,6); R(lo(c),5,9,15,9); T(W_,(7,15),(13,15),(11,10),(9,10))
    elif m=='freezer':
        c=(120,216,255); w=(232,248,255); d.line((2,2,13,13),fill=c,width=2); d.line((13,2,2,13),fill=c,width=2); R(w,7,0,8,15); R(w,0,7,15,8); R(c,5,2,5,2); R(c,10,2,10,2); R(c,5,13,5,13); R(c,10,13,10,13); R(c,2,5,2,5); R(c,13,5,13,5); R(c,2,10,2,10); R(c,13,10,13,10); R((255,255,255),6,6,9,9)
    return i
def pic2(m):
    """The other machines and the multiblocks, drawn like pic(): 16 x 16, steel in greys and the thing the machine works on in its own colour."""
    i=Image.new('RGBA',(16,16),(0,0,0,0)); d=ImageDraw.Draw(i); R=lambda c,*q:d.rectangle(q,fill=c); E=lambda c,*q:d.ellipse(q,fill=c); T=lambda c,*q:d.polygon(q,fill=c); Ln=lambda c,w,*q:d.line(q,fill=c,width=w)
    hi=lambda c:mix(c,(255,255,255),.5); lo=lambda c:mix(c,(0,0,0),.35)
    F1,F2,F3=(255,122,30),(255,214,70),(255,246,214); BLUE_,GREEN_,RED_,PINK,TEAL,GOLD,COPPER,WOOD,BRICK,STONE=(70,160,255),(70,222,104),(255,86,70),(236,104,255),(40,206,190),(255,206,72),(236,134,84),(176,122,70),(196,96,72),(140,146,156)
    def flame(x,y,big=1):
        if big: T(F1,(x+4,y),(x+7,y+4),(x+8,y+7),(x+6,y+10),(x+2,y+10),(x,y+7),(x+1,y+3),(x+2,y+5)); T(F2,(x+4,y+5),(x+6,y+8),(x+5,y+10),(x+3,y+10),(x+2,y+8))
        else: T(F1,(x+2,y),(x+4,y+3),(x+3,y+5),(x+1,y+5),(x,y+3)); R(F2,x+2,y+3,x+2,y+5)
    def cog(c,x,y,r):
        E(c,x-r,y-r,x+r,y+r)
        for a in range(0,360,45): px,py=x+(r+1)*math.cos(math.radians(a)),y+(r+1)*math.sin(math.radians(a)); R(c,round(px-.6),round(py-.6),round(px+.6),round(py+.6))
    if m=='alloy_smelter': R(COPPER,1,0,6,3); R(S_,9,0,14,3); T(D_,(0,6),(15,6),(12,13),(3,13)); T(GOLD,(2,7),(13,7),(12,9),(3,9)); R(F1,3,14,4,15); R(F2,7,14,8,15); R(F1,11,14,12,15)
    elif m=='arc_furnace': R(S_,3,0,5,7); R(S_,10,0,12,7); T((190,225,255),(4,8),(7,10),(8,8),(11,8),(9,11),(8,10),(6,12)); T(D_,(0,10),(3,10),(4,13),(11,13),(12,10),(15,10),(13,15),(2,15)); R(F1,5,12,10,12)
    elif m=='autoclave': d.rounded_rectangle((0,3,15,13),4,fill=S_); d.rounded_rectangle((2,5,13,11),3,fill=(40,58,80)); T(PINK,(7,5),(8,5),(10,8),(8,11),(7,11),(5,8)); R(hi(PINK),7,6,7,8); R(D_,3,14,4,15); R(D_,11,14,12,15); R(W_,6,1,9,2)
    elif m=='block_breaker': T(S_,(4,0),(11,0),(8,8),(7,8)); R(W_,3,0,12,1); R(STONE,1,10,6,15); R(STONE,9,10,14,15); R(lo(STONE),7,11,8,15); R(hi(STONE),1,10,5,10); R(hi(STONE),10,10,14,10)
    elif m=='brewery': c=(214,140,255); R(WOOD,6,0,9,1); R(W_,6,2,9,5); E(W_,1,4,14,15); E((52,44,64),3,6,12,13); T(c,(3,9),(12,9),(12,11),(10,13),(5,13),(3,11)); R(hi(c),5,10,5,11); R(hi(c),9,7,9,7)
    elif m=='canner': R(S_,3,2,12,15); R(W_,3,2,12,3); R(W_,3,14,12,15); R(GREEN_,3,6,12,11); R(hi(GREEN_),4,7,5,10); R(D_,5,0,10,1)
    elif m=='chemical_bath': T(W_,(0,6),(15,6),(13,15),(2,15)); T(BLUE_,(2,8),(13,8),(12,13),(3,13)); R(COPPER,5,0,10,4); R(hi(COPPER),5,0,10,0); R(hi(BLUE_),3,8,6,8); R(hi(BLUE_),9,10,9,10)
    elif m=='cutter':
        cog(W_,7.5,6.5,5); E(S_,5,4,10,9); R(D_,7,6,8,7); R(WOOD,0,11,15,15); R(hi(WOOD),0,11,15,11); R(K_,7,11,8,14)
    elif m in('distillery','distillation_tower'):
        if m=='distillery': E(W_,0,5,9,15); E((60,48,44),2,7,7,13); T(COPPER,(2,10),(7,10),(7,12),(5,13),(3,13)); R(W_,3,1,5,5); Ln(W_,2,4,1,11,1); Ln(W_,2,12,1,12,7); T(BLUE_,(12,9),(14,12),(13,15),(11,15),(10,12))
        else:
            R(S_,4,0,11,15); R(W_,4,0,5,15)
            for y,c in ((2,(255,226,120)),(6,F1),(10,COPPER),(13,(110,70,60))): R(c,6,y,9,y+1); R(c,12,y,15,y+1)
            R(D_,1,13,3,15)
    elif m=='electromagnetic_separator': d.arc((1,0,14,13),180,360,fill=RED_,width=4); R(RED_,1,6,4,9); R(RED_,11,6,14,9); R(W_,1,10,4,12); R(W_,11,10,14,12); R(STONE,6,8,7,9); R(STONE,8,12,9,13); R(STONE,3,14,4,15); R(STONE,12,14,13,15)
    elif m=='extruder': R(S_,0,3,7,12); R(W_,0,3,7,4); T(D_,(8,4),(10,6),(10,9),(8,11)); R(F1,10,6,15,9); R(F2,10,6,15,7); R(D_,2,6,5,9)
    elif m=='fermenter': c=(150,200,60); R(S_,3,0,12,1); d.rounded_rectangle((1,2,14,15),3,fill=W_); d.rounded_rectangle((3,4,12,13),2,fill=(44,54,36)); R(c,3,8,12,13); R(hi(c),5,9,6,10); R(hi(c),9,11,10,12); R(hi(c),8,5,8,6)
    elif m=='fluid_heater': T(BLUE_,(7,0),(8,0),(12,6),(3,6)); E(BLUE_,3,2,12,10); R(hi(BLUE_),5,5,6,7); flame(0,10,0); flame(5,10,0); flame(10,10,0)
    elif m=='fluid_solidifier': c=(120,216,255); T(BLUE_,(4,0),(6,3),(5,6),(3,6),(2,3)); R(D_,9,0,10,4); T(D_,(7,4),(12,4),(10,6),(9,6)); R(S_,0,8,15,15); R(c,3,10,12,13); R(hi(c),3,10,12,10)
    elif m=='forge_hammer': R(S_,2,0,13,5); R(W_,2,0,13,1); R(D_,6,6,9,7); R(F1,4,9,11,10); R(F2,5,9,8,9); T(S_,(0,12),(15,12),(12,15),(3,15)); R(W_,0,12,15,12)
    elif m in('forming_press',): R(S_,0,0,15,3); R(W_,4,4,11,5); R(GOLD,1,8,14,10); R(K_,6,8,9,10); R(W_,0,12,15,12); R(S_,0,13,15,15); R(D_,1,4,2,7); R(D_,13,4,14,7)
    elif m in('gas_collector','air_scrubber'):
        up=m=='air_scrubber'; c=(206,214,224) if up else (186,224,255); E(c,0,3,6,9); E(c,3,0,11,8); E(c,8,2,15,9); R(c,3,6,12,9)
        q=GREEN_ if up else BLUE_; T(q,*(((7,10),(8,10),(12,13),(3,13)) if up else ((3,12),(12,12),(8,15),(7,15)))); R(q,*((6,13,9,15) if up else (6,11,9,12)))
    elif m=='miner': R(S_,3,0,12,3); R(W_,3,0,12,0); T(GOLD,(4,4),(11,4),(8,13),(7,13)); Ln(lo(GOLD),1,5,6,10,5); Ln(lo(GOLD),1,6,9,9,8); R(STONE,0,12,4,15); R(STONE,11,12,15,15); R(lo(STONE),5,14,10,15)
    elif m=='laser_engraver': R(S_,4,0,11,4); R(W_,4,0,11,1); R(D_,6,5,9,6); R(RED_,7,7,8,11); R(F3,7,10,8,11); R((70,80,130),0,12,15,15); R((130,150,220),0,12,15,12); R(RED_,6,12,9,12)
    elif m=='ore_washer': T(W_,(0,7),(15,7),(13,15),(2,15)); T(BLUE_,(2,9),(13,9),(12,13),(3,13)); T(COPPER,(4,4),(7,2),(11,3),(12,6),(9,8),(5,7)); R(hi(COPPER),6,3,8,4); R(BLUE_,2,1,3,3); R(BLUE_,13,0,14,2)
    elif m=='packer': T(WOOD,(0,5),(15,5),(15,15),(0,15)); R(hi(WOOD),0,5,15,6); T(lo(WOOD),(0,4),(3,1),(7,1),(7,4)); T(lo(WOOD),(8,4),(8,1),(12,1),(15,4)); R(W_,6,5,9,15); R(S_,6,9,9,15)
    elif m=='polarizer': R(RED_,0,3,7,12); R(BLUE_,8,3,15,12); R(W_,2,6,3,9); R(W_,4,6,5,7); R(W_,11,6,13,6); R(W_,11,8,13,9); R(W_,0,1,3,2); R(W_,12,1,15,2)
    elif m=='rock_crusher': T(STONE,(4,5),(9,3),(14,7),(13,13),(5,14),(1,10)); T(hi(STONE),(4,5),(9,3),(10,6),(5,8)); R(BLUE_,0,0,3,3); R(F1,12,0,15,3); R(F2,13,0,14,1)
    elif m in('scanner','research_station'): E(W_,0,0,11,11); E((34,60,90),2,2,9,9); Ln(S_,3,10,10,14,14); c=TEAL if m=='scanner' else PINK; R(c,3,5,8,6); R(hi(c),4,3,5,4)
    elif m=='sifter':
        R(S_,0,4,15,6); R(D_,0,7,15,8)
        for k in (1,4,7,10,13): R(W_,k,7,k+1,8)
        R(COPPER,2,1,5,3); R(COPPER,7,0,11,3); R(COPPER,3,11,4,12); R(COPPER,8,10,9,11); R(COPPER,12,12,13,13); R(COPPER,6,14,7,15)
    elif m=='thermal_centrifuge': E(W_,1,0,14,11); E((58,40,70),3,2,12,9); R(F1,6,2,9,4); R(F1,6,7,9,9); R(F1,3,4,5,7); R(F1,10,4,12,7); R(W_,6,5,9,6); flame(0,10,0); flame(5,10,0); flame(10,10,0)
    elif m=='coal': R(S_,1,0,14,4); R(W_,1,0,14,1); flame(4,5); T((52,54,62),(0,13),(4,11),(11,11),(15,13),(15,15),(0,15)); R((96,100,112),3,12,4,12)
    elif m=='lava': R(S_,1,0,14,4); R(W_,1,0,14,1); T(F1,(1,8),(4,6),(7,8),(10,6),(14,8),(14,15),(1,15)); R(F2,3,9,5,10); R(F2,9,11,12,12); R(F2,4,13,6,13)
    elif m=='solar':
        E(F2,4,4,11,11); E(F3,6,6,9,9)
        for q in ((7,0,8,2),(7,13,8,15),(0,7,2,8),(13,7,15,8),(2,2,3,3),(12,2,13,3),(2,12,3,13),(12,12,13,13)): R(F1,*q)
    elif m in('combustion',): R(S_,1,0,14,9); R((50,40,40),3,2,12,9); R(W_,3,5,12,7); R(F1,4,2,11,4); R(F2,6,2,9,3); Ln(D_,2,7,8,9,12); E(W_,6,10,12,15); R(D_,8,12,10,13)
    elif m in('steam_turbine','gas_turbine','plasma_turbine'):
        c=dict(steam_turbine=(196,226,244),gas_turbine=F1,plasma_turbine=(190,110,255))[m]
        for a in range(0,360,60):
            f=lambda r,o:(7.5+r*math.cos(math.radians(a+o)),7.5+r*math.sin(math.radians(a+o))); d.polygon([f(2,0),f(7.6,-14),f(7.6,22)],fill=c)
        E(W_,5,5,10,10); R(D_,7,7,8,8)
    elif m=='boiler': d.rounded_rectangle((1,0,14,9),3,fill=S_); R(W_,3,1,12,2); E(W_,5,3,10,8); R(RED_,7,5,9,6); flame(0,10,0); flame(5,10,0); flame(10,10,0)
    elif m=='assembly_line':
        R(D_,0,11,15,14)
        for k in (0,4,8,12): E(W_,k,11,k+3,14)
        R(BLUE_,0,6,3,10); R(GREEN_,6,6,9,10); R(GOLD,12,6,15,10); R(S_,6,0,9,2); R(W_,7,3,8,4); R(W_,4,2,5,4); R(W_,10,2,11,4)
    elif m=='cracking_unit': c=(255,150,60); E(c,0,5,5,10); E(c,10,0,15,5); E(c,10,10,15,15); Ln(S_,2,5,7,10,3); Ln(S_,2,5,8,10,12); T(F2,(8,4),(6,8),(8,8),(7,12),(10,7),(8,7))
    elif m=='data_bank':
        for y in (0,6,12): R(S_,0,y,15,y+3); R(D_,1,y+1,9,y+2); R(BLUE_,11,y+1,12,y+2); R(GREEN_,14,y+1,14,y+2)
    elif m=='evaporation_plant': E(F2,4,0,11,7); R(F3,6,2,9,5); R(W_,0,10,15,15); R(BLUE_,1,11,14,13); R(hi(BLUE_),2,11,6,11); R(S_,2,8,2,9); R(S_,7,8,8,9); R(S_,13,8,13,9)
    elif m=='drilling_rig': Ln(S_,2,7,0,1,14); Ln(S_,2,8,0,14,14); R(W_,4,8,11,9); R(D_,7,2,8,12); T((50,50,60),(7,11),(8,11),(11,15),(4,15)); R(BLUE_,6,14,9,15)
    elif m=='fusion_reactor': c=(120,170,255); E(S_,0,0,15,15); E(c,2,2,13,13); E((236,244,255),4,4,11,11); E((30,30,60),5,5,10,10); R(PINK,7,7,8,8)
    elif m=='hpca': c=PINK; R(S_,2,2,13,13); R((40,30,60),4,4,11,11); R(c,6,6,9,9); [R(GOLD,k,0,k,15) or R(GOLD,0,k,15,k) for k in ()]; [R(c,k,0,k+1,1) for k in (4,10)]; [R(c,k,14,k+1,15) for k in (4,10)]; [R(c,0,k,1,k+1) for k in (4,10)]; [R(c,14,k,15,k+1) for k in (4,10)]
    elif m=='implosion_compressor':
        for a in range(0,360,45): T(F1 if a%90 else F2,*[(7.5+r*math.cos(math.radians(a+o)),7.5+r*math.sin(math.radians(a+o))) for r,o in ((3,-30),(8,0),(3,30))])
        E(F3,5,5,10,10); E(RED_,6,6,9,9)
    elif m in('multi_furnace',): flame(0,0); flame(7,0); R(S_,0,12,15,15); R(W_,0,12,15,12)
    elif m=='tank': d.rounded_rectangle((2,0,13,15),2,fill=S_); R((34,54,80),4,2,11,13); R(BLUE_,4,6,11,13); R(hi(BLUE_),4,6,11,6); R(hi(BLUE_),5,8,5,11)
    elif m=='network_switch':
        for q in ((3,3,12,3),(3,12,12,12),(3,3,3,12),(12,3,12,12),(3,3,12,12)): Ln(S_,1,*q)
        for x,y,c in ((0,0,BLUE_),(11,0,GREEN_),(0,11,GOLD),(11,11,PINK)): E(c,x,y,x+4,y+4)
    elif m=='power_substation': R(S_,5,0,10,1); R(W_,2,2,13,15); R((40,44,54),4,4,11,13); T(F2,(9,4),(5,9),(7,9),(6,13),(10,8),(8,8))
    elif m=='primitive_blast_furnace':
        R(BRICK,0,0,15,15); [R(lo(BRICK),0,y,15,y) for y in (3,7,11)]; R((40,28,28),3,4,12,15); flame(4,4); R((255,246,214),7,13,8,14)
    elif m=='primitive_pump': R(S_,2,1,10,4); R(S_,8,1,11,8); R(W_,2,1,10,2); R(D_,4,0,7,0); T(BLUE_,(9,9),(10,9),(13,13),(11,15),(8,15),(6,13)); R(hi(BLUE_),8,12,8,13)
    elif m=='pyrolyse_oven': R(WOOD,1,0,14,4); E((222,180,120),11,0,15,4); R(lo(WOOD),2,2,9,2); flame(0,6); flame(7,6)
    elif m=='coke_oven': T((58,60,70),(3,5),(8,2),(13,5),(12,10),(5,10),(2,8)); T((110,114,128),(4,5),(8,3),(9,5),(6,7)); flame(0,10,0); flame(5,10,0); flame(10,10,0)
    elif m=='processing_array':
        for x,y,c in ((0,0,BLUE_),(9,0,GREEN_),(0,9,GOLD),(9,9,RED_)): R(S_,x,y,x+6,y+6); R(c,x+2,y+2,x+4,y+4)
    elif m=='tank_valve': E(RED_,1,1,14,14); E((40,30,34),4,4,11,11); R(RED_,7,2,8,13); R(RED_,2,7,13,8); E(W_,6,6,9,9)
    elif m=='ebf': flame(4,3); R(S_,0,0,15,1); R(S_,0,14,15,15); [R(COPPER,x,y,x+2,y+1) for x in (0,13) for y in (3,6,9,12)]; R(F1,5,12,10,13)
    elif m=='gear': cog(S_,7.5,7.5,6); E((40,44,54),4,4,11,11); E(BLUE_,6,6,9,9)
    else: return pic(m)
    return i
def shade(i,push=1.0):
    """Light from the top left: every patch of one colour goes from light to dark, with a dark right edge."""
    s=i.load(); o=i.copy(); p=o.load(); W,H=i.size
    def run(x,y,dx,dy):
        n=0
        while 0<=x+dx*(n+1)<W and 0<=y+dy*(n+1)<H and s[x+dx*(n+1),y+dy*(n+1)]==s[x,y]: n+=1
        return n
    for y in range(H):
        for x in range(W):
            if not s[x,y][3]: continue
            u,b,l,r=run(x,y,0,-1),run(x,y,0,1),run(x,y,-1,0),run(x,y,1,0); n,m_=u+b+1,l+r+1; f=0
            if n>=2: f+=(.5-u/(n-1))*(.62 if n>3 else .5 if n==3 else .36)
            if m_>=3: f+=.10 if l==0 else -.16 if r==0 else 0
            f*=push; c=s[x,y][:3]; p[x,y]=(mix(c,(255,255,255),min(.6,f)) if f>0 else mix(c,(0,0,0),min(.6,-f*1.15)))+(255,)
    return o
LAMP=(80,220,110)
def plated(name,lamp=True):
    """A picture on a sunken dark plate with its shadow; the lamp says idle, running or paused."""
    i,g=none(),none(); d=ImageDraw.Draw(i)
    d.rounded_rectangle((4,4,27,27),3,fill=(18,20,25))
    for y in range(6,27): d.line((6,y,26,y),fill=mix((48,52,61),(30,33,39),(y-6)/20))
    d.line((6,27,25,27),fill=(70,75,86)); d.line((27,6,27,25),fill=(60,65,75)); d.line((5,6,5,25),fill=(25,27,32)); d.line((6,5,25,5),fill=(22,24,29))
    s=pic2(name); a=s.getchannel('A').point(lambda v:255*(v>0)); i.paste(Image.new('RGBA',(16,16),(14,15,19,255)),(9,9),a); g.alpha_composite(shade(s),(8,8))
    if lamp: ImageDraw.Draw(g).rectangle((24,6,25,7),fill=LAMP)
    return i,g
def skin(c,edge=.28,soft=.09):
    """A casing: one colour, a little lighter at the top than at the bottom, with a light and a dark edge."""
    i=Image.new('RGBA',(32,32)); d=ImageDraw.Draw(i)
    for y in range(32): d.line((0,y,31,y),fill=mix(c,(255,255,255),soft*(1-y/15.5)) if y<16 else mix(c,(0,0,0),soft*1.3*(y/15.5-1)))
    L,D=mix(c,(255,255,255),edge),mix(c,(0,0,0),edge+.1)
    d.line((0,0,31,0),fill=L); d.line((0,0,0,31),fill=L); d.line((1,1,30,1),fill=mix(c,L,.5)); d.line((1,1,1,30),fill=mix(c,L,.5)); d.line((0,31,31,31),fill=D); d.line((31,0,31,31),fill=D); d.line((1,30,30,30),fill=mix(c,D,.5)); d.line((30,1,30,30),fill=mix(c,D,.5)); return i

plate=lambda c,edge=0:none()   # hatches are drawn on nothing; the casing below is its own picture
SAME='alloy_smelter arc_furnace assembler autoclave bender block_breaker brewery canner centrifuge chemical_bath chemical_reactor circuit_assembler compressor cutter distillery electric_furnace electrolyzer electromagnetic_separator extractor extruder fermenter fluid_heater fluid_solidifier forge_hammer forming_press gas_collector air_scrubber laser_engraver lathe macerator miner mixer ore_washer packer polarizer rock_crusher scanner sifter thermal_centrifuge wiremill'.split()
FRONTS={'machines/'+m:m for m in SAME}
FRONTS.update({'machines/furnace':'electric_furnace','machines/steam_miner':'miner','machines/high_pressure_steam_miner':'miner','generators/boiler/coal':'coal','generators/boiler/lava':'lava'})
FRONTS.update({'multiblock/'+a:b for a,b in dict(assembly_line='assembly_line',bedrock_ore_miner='miner',coke_oven='coke_oven',cracking_unit='cracking_unit',data_bank='data_bank',distillation_tower='distillation_tower',electric_blast_furnace='ebf',
    evaporation_plant='evaporation_plant',fluid_drilling_rig='drilling_rig',fusion_reactor='fusion_reactor',hpca='hpca',implosion_compressor='implosion_compressor',large_chemical_reactor='chemical_reactor',large_miner='miner',multi_furnace='multi_furnace',
    multiblock_tank='tank',network_switch='network_switch',power_substation='power_substation',primitive_blast_furnace='primitive_blast_furnace',primitive_pump='primitive_pump',pyrolyse_oven='pyrolyse_oven',research_station='research_station',
    steam_grinder='macerator',steam_oven='electric_furnace',tank_valve='tank_valve',vacuum_freezer='freezer',processing_array='processing_array',advanced_processing_array='processing_array',multiblock_workable='gear',blast_furnace='ebf').items()})
FRONTS.update({'multiblock/gcym/'+a:b for a,b in dict(blast_alloy_smelter='alloy_smelter',large_arc_smelter='arc_furnace',large_assembler='assembler',large_autoclave='autoclave',large_brewer='brewery',large_centrifuge='centrifuge',large_chemical_bath='chemical_bath',
    large_circuit_assembler='circuit_assembler',large_cutter='cutter',large_distillery='distillery',large_electrolyzer='electrolyzer',large_engraving_laser='laser_engraver',large_extractor='extractor',large_extruder='extruder',large_maceration_tower='macerator',
    large_material_press='forming_press',large_mixer='mixer',large_packer='packer',large_sifting_funnel='sifter',large_solidifier='fluid_solidifier',large_wiremill='wiremill',mega_blast_furnace='ebf',mega_vacuum_freezer='freezer').items()})
FRONTS.update({'multiblock/generator/'+a:b for a,b in dict(extreme_combustion_engine='combustion',large_combustion_engine='combustion',large_gas_turbine='gas_turbine',large_plasma_turbine='plasma_turbine',large_steam_turbine='steam_turbine',large_bronze_boiler='boiler',
    large_steel_boiler='boiler',large_titanium_boiler='boiler',large_tungstensteel_boiler='boiler').items()})
SIDES={'generators/combustion':'combustion','generators/steam_turbine':'steam_turbine','generators/gas_turbine':'gas_turbine'}
WALLS=dict(heatproof=(104,150,120),inert_ptfe=(66,71,80),frost_proof=(120,178,202)); RED,OFFC=(255,70,70),(92,99,109); clear=none()
TIER.update(ULV=(104,98,96),IV=(66,82,168),LuV=(206,209,217),ZPM=(52,55,61),UV=(58,120,80))
STRIPE.update(ULV=(255,85,85),LV=(119,136,153),MV=(255,140,0),HV=(255,215,0),EV=(105,105,105),IV=(65,105,225),LuV=(255,0,255),ZPM=(72,209,204),UV=(0,128,0),UHV=(139,0,0),UEV=(139,0,139),UIV=(0,0,205),UXV=(255,69,0),OpV=(220,20,60),MAX=(189,183,107))
def each(i,f):
    o=i.copy(); p=o.load()
    for y in range(o.height):
        for x in range(o.width):
            if p[x,y][3]: p[x,y]=tuple(f(p[x,y][:3]))+(255,)
    return o
over=lambda i,g:(lambda o:(o.alpha_composite(g),o)[1])(i.copy())
def mean(b): i=Image.open(io.BytesIO(b)).convert('RGB'); return i.crop((0,0,i.width,i.width)).resize((1,1),Image.BOX).getpixel((0,0))
def rich(c,colour=1.25,light=1.0): g=sum(c)/3; return tuple(max(0,min(255,round((g+(v-g)*colour)*light))) for v in c)
def pack(name,text):
    z=zipfile.ZipFile(f'{OUT}/{name}.zip','w',zipfile.ZIP_DEFLATED); done=set(); ns=G.namelist(); have=set(ns)
    def put(p,i,meta=None):
        b=io.BytesIO(); i.save(b,'PNG',optimize=True); z.writestr(P+p,b.getvalue()); done.add(p)
        if meta: z.writestr(P+p+'.mcmeta',json.dumps(meta))
    def fronts(folder,i,g,face='front'):
        """Idle glows with a grey lamp, running pulses with a green one, paused is grey with a red one. What GregTech has on the other sides is left out."""
        lamp=lambda c:each(g,lambda q:c if q==LAMP else q); idle,run,stop=lamp(OFFC),g,lamp(RED)
        light=each(run,lambda q:q if q==LAMP or max(q)-min(q)<50 else mix(q,(255,255,255),.32)); film=Image.new('RGBA',(32,64)); film.paste(run,(0,0)); film.paste(light,(0,32)); grey=each(stop,lambda q:q if q==RED else mix((sum(q)//3,)*3,(40,42,46),.45))
        a=f'{folder}/overlay_{face}'; put(a+'.png',over(i,idle)); put(a+'_emissive.png',idle); put(a+'_active.png',over(i,run))
        put(a+'_active_emissive.png',film,{'animation':{'frametime':16,'interpolate':True}}); put(a+'_paused.png',over(i,grey)); put(a+'_paused_emissive.png',clear)
        for n in ns:
            if n.startswith(P+folder+'/overlay_') and n.endswith('.png') and n[len(P):] not in done: put(n[len(P):],clear)
    for folder,m in FRONTS.items():
        if any(n.startswith(P+folder+'/overlay_front') for n in ns): fronts(folder,*plated(m))
    for folder,m in SIDES.items(): fronts(folder,*plated(m),'side')
    i,g=plated('solar'); fronts('generators/boiler/solar',i,g,'top')
    # casings: the tiers with a strip in the colour of our label, and flat walls for steam machines and multiblocks in their own colour
    for t,c in STRIPE.items():
        f=f'casings/voltage/{t.lower()}/'; k=os.path.join(KUBE,'gtceu/textures/block',f,'top.png')
        if P+f+'side.png' not in have and not os.path.exists(k): continue
        i=skin(TIER.get(t) or rich(mean(open(k,'rb').read() if os.path.exists(k) else G.read(P+f+'top.png')),1.4,1.1)); put(f+'top.png',i); put(f+'bottom.png',i); i=i.copy(); d=ImageDraw.Draw(i)
        for y,q in ((29,mix(c,(255,255,255),.25)),(30,c),(31,mix(c,(0,0,0),.3))): d.line((0,y,31,y),fill=q)
        put(f+'side.png',i)
    for n in ns:
        if not n.startswith(P+'casings/') or not n.endswith('.png') or '_ctm' in n: continue
        q=n[len(P):-4]
        if re.fullmatch(r'casings/(solid/machine_casing_\w+|gcym/\w+_casing|mechanic/machine_casing_turbine_\w+|steam/(bronze|steel)/\w+)',q): put(q+'.png',skin(WALLS.get(q.split('casing_')[-1]) or rich(mean(G.read(n))),.17,.05))
        m=re.fullmatch(r'(casings/coils/machine_coil_\w+?)(_bloom)?',q)
        if m and P+m[1]+'.png' in have:
            c=rich(mean(G.read(P+m[1]+'.png')),1.5,1.25); i=skin(mix(c,(30,30,34),.72),.16,.05); d=ImageDraw.Draw(i)
            for y in (5,12,19,26):
                b=mix(c,(255,255,255),.35) if m[2] else c
                for o,q_ in ((-1,mix(b,(255,255,255),.3)),(0,b),(1,mix(b,(0,0,0),.3)),(2,(18,18,21))): d.line((3,y+o,28,y+o),fill=q_)
            put(q+'.png',i,{'ldlib':{'emissive':True},'shimmer':{'bloom':True}} if m[2] else None)
    # hatches: simple, with a little shading
    H='overlay/machine/overlay_'; base=lambda k:shade(hatch((0,0,0),k)[0],.8); arrows=lambda k:shade(hatch((0,0,0),k)[1],.8)
    for k in ('pipe','pipe 4x','pipe 9x'): put(H+k.replace(' ','_')+'.png',base(k))
    for side in ('in','out'):
        put(H+f'pipe_{side}_emissive.png',clear); a,b=arrows('item_'+side),arrows('fluid_'+side); dual=b.copy(); dual.paste(a.crop((8,0,24,32)),(8,0))
        for n,i in (('item',a),('fluid',b),('dual',dual)): put(H+f'{n}_hatch_{side}put.png',i)
        for amp in ('1a','2a','4a','8a','16a','64a'):
            i=shade(over(*hatch((0,0,0),('energy' if side=='in' else 'energy_out')+{'1a':'','2a':' 4A','4a':' 4A'}.get(amp,' 16A'))),.8); put(H+f'energy_{amp}_{side}.png',i); put(H+f'energy_{amp}_{side}_emissive.png',i); put(H+f'energy_{amp}_tinted.png',clear)
    wrench=base('maintenance'); put(H+'maintenance.png',wrench); put(H+'maintenance_configurable.png',wrench); put(H+'muffler.png',base('muffler'))
    lamp=none(); ImageDraw.Draw(lamp).rectangle((5,5,9,9),fill=LAMP+(255,)); lamp=shade(lamp); put(H+'maintenance_full_auto.png',over(wrench,lamp)); put(H+'maintenance_full_auto_emissive.png',lamp)
    # models: the arrows of hatches glow, so does every machine that has no glowing picture in GregTech, and all turn grey when paused
    M='assets/gtceu/models/block/machine/'
    for n in ('hatch_machine_emissive','hatch_machine_emissive_color_ring'):
        j=json.loads(G.read(M+f'template/part/{n}.json'))
        for e in j['elements']:
            if any(f['texture']=='#overlay' for f in e['faces'].values()): e.update(forge_data={'block_light':15,'sky_light':15},shade=False)
        z.writestr(M+f'template/part/{n}.json',json.dumps(j))
    models=0; root='gtceu:block/'
    for n in ns:
        if not n.startswith(M) or not n.endswith('.json') or '/template/' in n: continue
        t=G.read(n).decode()
        if not any(f'{root}{f}/overlay_' in t for f in (*FRONTS,*SIDES,'generators/boiler/solar')): continue
        j=json.loads(t); before=json.dumps(j)
        # steam machines are built from parts, each with its own condition
        for k,v in [*j.get('variants',{}).items(),*((json.dumps(p.get('when','')),p.get('apply')) for p in j.get('multipart',[]))]:
            for v in v if isinstance(v,list) else [v]:
                if not isinstance(v,dict): continue
                q=v.get('model',{}).get('textures',{}) if isinstance(v.get('model'),dict) else {}
                for side in ('front','top','side'):
                    x=q.get('overlay_'+side,''); f=x[len(root):].rsplit('/',1)[0]
                    if not x.startswith(root) or not (side=='front' and f in FRONTS or f in SIDES or side=='top' and f=='generators/boiler/solar'): continue
                    if 'suspend' in k and x.endswith('/overlay_'+side): x+='_paused'
                    if f in SIDES: x=re.sub('overlay_(top|side)','overlay_side',x); q['overlay_top']=q['overlay_side']=x; q['overlay_top_emissive']=q['overlay_side_emissive']=x+'_emissive'; break
                    q['overlay_'+side]=x; q['overlay_'+side+'_emissive']=x+'_emissive'
        if json.dumps(j)!=before: z.writestr(n,json.dumps(j)); models+=1
    icon=skin(TIER['MV']); i,g=plated('chemical_reactor'); icon.alpha_composite(over(i,g)); b=io.BytesIO(); icon.resize((128,128),0).save(b,'PNG'); z.writestr('pack.png',b.getvalue())
    z.writestr('pack.mcmeta',json.dumps({'pack':{'pack_format':15,'description':text}})); z.write(__file__,'source/pack.py')
    z.writestr('credits.txt','Drawn for Monifactory by a script (source/pack.py). For personal use, CC BY-NC-SA 4.0.\nThe simple hatches follow GregTech Revival 32x by ILAORE (CC BY-NC-SA 4.0).\nThe model files are GregTech CEu\'s (LGPL-3.0) with glowing layers added.\n')
    print(name,len(done),'pictures',models,'models'); z.close()
if __name__=='__main__': pack('Greg Pictures','GregTech machines with small pictures on a dark plate')
