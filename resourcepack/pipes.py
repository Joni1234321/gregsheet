"""Pipes, cables and wires, which CompatGregtechPipes puts together: GregTech has one picture for all of them. The user picked them for being calm: smooth straight runs, and a ring only where a pipe ends, turns, branches or meets something else."""
from basics import *
# pipes, cables and wires (CompatGregtechPipes puts them together): each kind's sizes in pixels, and how many tubes or cords lie side by side
PIPES=dict(fluid={8:1,12:1,16:1,20:1,24:1},fluid4={28:2},fluid9={28:3},item={12:1,16:1,20:1,24:1},cable={8:1,12:2,16:2,20:3,28:4},
    wire={6:1,10:2,14:2,18:3,26:4})
PIPES.update(fluid_wood=PIPES['fluid'],item_wood=PIPES['item'])
def pipe(kind,T,n):
    """The side as it runs on, the joint with a hole for its light, and the end, all in greys: the game colours them like the metal. Fluids are round, items square; a cable has as many cords as it carries amps, each in a woven sleeve.
    The user found windows, bolts and a ring on every block too busy."""
    grey=lambda v:(round(v*255),)*3+(255,); a=16-T//2; b=a+T-1; w=T/n; item,cable,wood=kind.startswith('item'),kind=='cable',kind.endswith('wood'); side,joint,end=[Image.new('RGBA',(32,32),grey(.88)) for _ in range(3)]
    low=.38 if cable else .58 if n>1 or kind=='wire' else .62; d=ImageDraw.Draw(side)
    for x in range(32):
        k=min(max(x-a,0),T-1); u=abs((k-int(k/w)*w+.5)/w*2-1); v=low+(1-low)*max(0,1-u**2.5); e=1 if T<16 else 2
        if item: v=1 if k<e else .56 if k>=T-e else .8
        if wood and k%4==3: v*=.8
        d.line((x,0,x,31),fill=grey(v))
        for y in range(32 if cable else 0):   # strands of four pixels, which go over and under each other
            c=int(k%w-w/2+32); over=((c+y)//4+(c-y)//4)%2; side.putpixel((x,y),grey(v*((1,.96,.88,.5) if over else (.88,.82,.72,.42))[(c+y if over else c-y)%4]))
    d=ImageDraw.Draw(joint); d.rectangle((a,a,b,b),fill=grey(.72 if cable else .86),outline=grey(.45 if cable else .56)); r=max(1.5,T*.2); q=[16-r,16-r,15+r,15+r]; hole=Image.new('L',(32,32),255); e=ImageDraw.Draw(hole); (e.rectangle if item else e.ellipse)([round(v) for v in q],fill=0); joint.putalpha(hole)
    d=ImageDraw.Draw(end); d.rectangle((0,0,31,31),fill=grey(.15 if cable else .42 if kind=='wire' else .86)); core=grey(1) if kind in ('cable','wire') else (15,18,24,255)
    if kind not in ('cable','wire'): d.rectangle((a,a,b,b),outline=grey(.56))
    if item: d.rectangle((a+2,a+2,b-2,b-2),fill=core); return side,joint,end
    # 2x has two cords and 8x eight, which make no square
    many=[(x,y) for x in range(n) for y in range(n) if not (kind in ('cable','wire') and (T in (10,12) and x!=y or T in (18,20) and x==y==1))]; s=.17 if n>1 else 2/T
    for x,y in many: d.ellipse((round(a+(x+s)*w),round(a+(y+s)*w),round(a+(x+1-s)*w)-1,round(a+(y+1-s)*w)-1),fill=core)
    return side,joint,end
def glowing(c):
    """The ring round a pipe, darker towards its edges; its middle is also the light on a joint."""
    i=none(); d=ImageDraw.Draw(i)
    for x in range(32): u=abs((x+.5)/16-1); d.line((x,0,x,31),fill=mix(mix(c,(255,255,255),.18),mix(c,(0,0,0),.4),u*u)+(255,))
    return i
def place(p):
    L='gregsheet:block/pipe/'
    for kind,sizes in PIPES.items():
        for T,n in sizes.items(): [p.put(f'{L}{kind}_{T}{q}',i) for q,i in zip(('','_joint','_end'),pipe(kind,T,n))]
    for n,c in dict(fluid=BLUE,item=ORANGE,restrictive=(235,56,48)).items(): p.put(f'{L}light_{n}',glowing(c))
    p.put(L+'light_metal',Image.new('RGBA',(32,32),WHITE+(255,)))
