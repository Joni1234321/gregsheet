"""What every drawing uses: colours, light and dark, and pictures on or under each other."""
from PIL import Image,ImageChops,ImageDraw,ImageFilter
import colorsys,functools,io,math,random
WHITE,BLACK,TAU=(255,255,255),(0,0,0),2*math.pi
ORANGE,BLUE=(255,138,36),(56,150,255)   # items and fluids
LAMP,OFFC=(80,220,110),(92,99,109)   # the lamp of a machine that runs, and of one that does not
mix=lambda a,b,t:tuple(round(x+(y-x)*t) for x,y in zip(a,b))
lit=lambda c,f:mix(c,WHITE,min(1,f)) if f>0 else mix(c,BLACK,min(1,-f))
dot=lambda a,b:a[0]*b[0]+a[1]*b[1]+a[2]*b[2]
cross=lambda a,b:(a[1]*b[2]-a[2]*b[1],a[2]*b[0]-a[0]*b[2],a[0]*b[1]-a[1]*b[0])
def stamp(i,mask,at,c): i.paste(Image.new('RGBA',mask.size,c+(255,)),at,mask)
none=lambda:Image.new('RGBA',(32,32),(0,0,0,0))
def calm(i):
    """Glowing pictures: white steel a little darker, or shaders turn it into one white spot."""
    o=i.copy(); p=o.load()
    for y in range(o.height):
        for x in range(o.width):
            r,g,b,a=p[x,y]
            if a and min(r,g,b)>150 and max(r,g,b)-min(r,g,b)<45: p[x,y]=(round(r*.92),round(g*.93),round(b*.95),a)
    return o
clear=none()
def each(i,f):
    o=i.copy(); p=o.load()
    for y in range(o.height):
        for x in range(o.width):
            if p[x,y][3]: p[x,y]=tuple(f(p[x,y][:3]))+(255,)
    return o
over=lambda i,g:(lambda o:(o.alpha_composite(g),o)[1])(i.copy())
def mean(b,cut=0): i=Image.open(io.BytesIO(b)).convert('RGB'); w=i.width; return i.crop((round(w*cut),)*2+(w-round(w*cut),)*2).resize((1,1),Image.BOX).getpixel((0,0))
def rich(c,colour=1.25,light=1.0): g=sum(c)/3; return tuple(max(0,min(255,round((g+(v-g)*colour)*light))) for v in c)
def film(l):
    """Pictures under each other, as Minecraft wants a moving one."""
    w=l[0].width; o=Image.new('RGBA',(w,w*len(l)))
    for k,i in enumerate(l): o.paste(i,(0,w*k))
    return o
moves=lambda time,soft=False:{'animation':{'frametime':time,'interpolate':soft}}
