"""What the things of several mods are drawn with. Items are 32 x 32, blocks and windows 64 x 64."""
from basics import *
from files import at,flat
from insides import STEEL
from tiers import edged,rbox,shine,skin,charge_colour,GOLD,LABEL,TIERS
PIT=(74,78,90); IRON2=(150,156,170); ITEMS,FLUIDS=(255,150,50),(56,150,255)
new=lambda n=32:Image.new('RGBA',(n,n))
rainbow=lambda x:tuple(round(127+127*math.cos(TAU*(x+z))) for z in (0,-.333,-.667))
poly=lambda d,c,*l:d.polygon(l,fill=c)
ball=lambda d,x,y,r,c:d.ellipse((x-r,y-r,x+r,y+r),fill=c)
def frame(d,w,h,c,s=4): [rbox(d,*z,c,.3) for z in ((0,0,w-1,s-1),(0,h-s,w-1,h-1),(0,0,s-1,h-1),(w-s,0,w-1,h-1))]
def plate(i,c=IRON2): i=i.copy(); frame(ImageDraw.Draw(i),64,64,lit(c,.05)); return i
block=lambda c,edge=0,soft=.05:skin(c,edge,soft).resize((64,64),Image.NEAREST)
