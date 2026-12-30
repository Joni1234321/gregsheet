"""The windows of GregTech's machines, twice as sharp as GregTech's: in the metal of the machine's tier, with a line in the tier's colour around it, and dark where there is no tier. GregTech stretches its pictures from their middle, so the dark one can only be plain; those of the tiers are laid out by Gregsheet.
What it writes on them is white, but the title and the signs on its buttons are black: the plate of the title and the buttons are steel, so both can be read. The progress bars, too, are drawn by Gregsheet, from the insides of the machines (CompatGregtechGui.Windows).
Monifactory's Dark Mode Everywhere makes every window darker, greys the most. The colours here are those to be seen on the screen, and seen() stores each picture that much lighter."""
import re,zipfile
from basics import *
from insides import still,icon
from tiers import LABEL,TIERS,shine
PANEL,PIT,STEEL,BLUE=(85,89,99),(55,58,65),(146,152,165),(56,150,255)
#  how light a grey of GregTech's is, and what it becomes: on dark parts, and on buttons
DARK=((0,(18,19,23)),(55,(32,34,40)),(85,(44,47,54)),(139,(60,63,71)),(198,PANEL),(255,(140,146,160)))
KEY=((0,(18,19,23)),(55,(62,66,75)),(139,(134,140,153)),(198,(150,156,169)),(255,(160,166,179)))
@functools.lru_cache(None)
def undim(c):
    """The colour that Dark Mode Everywhere turns into this one, at its setting Toasted Light: it divides a grey by 2 and a strong colour by about 1 (its dark_position_tex.fsh)."""
    def after(k):
        q=[v*k/255 for v in c]; g=dot(q,(.299,.587,.114)); return k/(2-math.hypot(*(abs(v-g)**e for v,e in zip(q,(.701,.413,.886))))**.35)
    low,high=1,min(2,255/max(1,*c))
    for _ in range(12): k=(low+high)/2; low,high=(k,high) if after(k)<1 else (low,k)
    return tuple(round(v*high) for v in c)
def seen(i):
    o=i.convert('RGBA'); o.putdata([undim(q[:3])+q[3:] for q in o.getdata()]); return o
def shade(v,to): return next(mix(c,e,(v-a)/(b-a)) for (a,c),(b,e) in zip(to,to[1:]) if v<=b)
def regrey(i,to,edge=False):
    """The greys of a picture in other colours; edge: only its background and its rim, so what is drawn on a button keeps its colours."""
    o=i.convert('RGBA'); p=o.load(); w,h=o.size; tall=h//(h//w) if h>w and h%w==0 else h
    for y in range(h):
        for x in range(w):
            r,g,b,a=p[x,y]
            if a and max(r,g,b)-min(r,g,b)<8 and (not edge or r in (139,140) or x in (0,w-1) or y%tall in (0,tall-1)): p[x,y]=shade(r,to)+(a,)
    return o
def frame(n,c,corner=0,fall=0,rims=(-.65,.42,.16)):
    i=Image.new('RGBA',(n,n)); d=ImageDraw.Draw(i)
    for y in range(n): d.line((0,y,n,y),fill=lit(c,fall*(.5-y/(n-1))))
    for k,f in enumerate(rims): d.rectangle((k,k,n-1-k,n-1-k),outline=lit(c,f))
    for x,y in ((0,0),(n-1,0),(0,n-1),(n-1,n-1)): i.putpixel((x,y),(0,0,0,0))
    return i
def background():
    i=frame(32,PANEL,fall=.16); d=ImageDraw.Draw(i)
    for x in (4,26):
        for y in (4,26): d.rectangle((x,y,x+1,y+1),fill=lit(PANEL,.35)); d.point((x+1,y+1),fill=lit(PANEL,-.5))
    return i
def tier(metal,line):
    """A rim of 5 pixels around a middle of 40 that repeats: tread plate in the metal of the tier, about as light for all of them, so that slots, white text and dark items stand out."""
    grey=(.299,.587,.114); l=dot(metal,grey); c=mix(metal,(.95*l,l,1.12*l),.5); c=tuple(round(v*(68+.11*l)/dot(c,grey)) for v in c); i=Image.new('RGBA',(50,50)); d=ImageDraw.Draw(i)
    for x in range(50):
        for y in range(50): a,b=(x+y)%40,(x-y)%40; i.putpixel((x,y),lit(c,-.13 if a==1 or b==0 else .08 if a==2 or b==39 else .02-.0008*b)+(255,))
    for k,q in enumerate((lit(c,-.65),lit(c,.42),lit(c,.16),line,lit(line,-.45))): d.rectangle((k,k,49-k,49-k),outline=q)
    for x in (0,49): i.putpixel((x,0),(0,0,0,0)); i.putpixel((x,49),(0,0,0,0))
    return i
def inverse(): return frame(32,lit(PANEL,-.35),rims=(.3,-.6,-.35))
def slot(corners=None):
    """A pit in the panel, dark along the top and left and light along the bottom and right, and not so dark that coal is lost in it."""
    i=Image.new('RGBA',(36,36),lit(PIT,-.5)+(255,)); d=ImageDraw.Draw(i); d.rectangle((2,34,35,35),fill=lit(PANEL,.3)); d.rectangle((34,2,35,35),fill=lit(PANEL,.3)); d.rectangle((2,2,33,33),fill=PIT)
    if corners: [d.rectangle(q,fill=corners) for q in ((1,1,7,1),(1,1,1,7),(28,34,34,34),(34,28,34,34))]
    return i
def sign(i):
    """The faint picture in an empty slot of what goes there: GregTech's go from almost black to white, here all are equally light."""
    o=i.convert('RGBA'); top=max(q[0] for q in o.getdata() if q[3]); o.putdata([mix(BLACK,(112,117,129),q[0]/top)+q[3:] for q in o.getdata()]); return o
def title():
    """An engraved plate, open below, where it meets the window."""
    i=frame(32,STEEL); i.paste(i.crop((0,8,32,16)),(0,24)); return i
def button(): return frame(64,STEEL,fall=.22,rims=(-.8,.35,.12))
def bar(name):
    """The inside of a machine as a progress bar that stands still, for the two whose layout GregTech drew by hand."""
    o=Image.new('RGBA',(40,80)); a,b=(f(name).crop((12,12,52,52)) for f in (still,icon)); o.paste(Image.merge('RGBA',[q.point(lambda v:v//2) for q in a.split()[:3]]+[a.getchannel('A')]),(0,0)); o.paste(b,(0,40)); return o
def pictures(read):
    """Path to picture, all of them; read gives one of GregTech's own by its path in gui/. The player's own slots are LDLib's."""
    r={'base/background':background(),'base/background_inverse':inverse(),'base/slot':slot(),'ldlib:gui/slot':slot(),'ldlib:gui/fluid_slot':slot(BLUE),'base/slot_dark':slot(),'base/fluid_slot':slot(BLUE),'base/title_bar_background':title(),'widget/button':button()}
    r.update({n:regrey(read(n),DARK) for n in ('base/bordered_background','base/fluid_tank_background','base/darkened_slot','widget/energy_bar_background','widget/slider_background','widget/slider_background_row','widget/slider_background_vertical','widget/number_background',*(f'tab/tabs_{s}' for s in ('left','right','top','bottom')))})
    r.update({f'widget/{n}':regrey(read(f'widget/{n}'),KEY,True) for n in ('vanilla_button','toggle_button_background',*(f'button_{s}' for s in 'allow_import_export batch blacklist blocks_input chunk_mode circuit_minus circuit_plus clear_grid detector_cover_energy_mode detector_cover_inverted distinct_buses filter_damage filter_nbt me_auto_pull miner_modes power public_private silk_touch_mode switch_view void_multiblock working_enable'.split()))})
    P='progress_bar/progress_bar_'; r.update({'widget/slider':regrey(read('widget/slider'),KEY),P+'hammer':bar('forge_hammer'),P+'hammer_base':Image.new('RGBA',(20,6)),P+'lathe':bar('lathe'),P+'lathe_base':Image.new('RGBA',(5,18))})
    for n in ('assembly_line','assembly_line_arrow','distillation_tower','distillation_tower_coil','distillation_tower_bubbles','research_station_1','research_station_2','research_station_base'):   # black lines that wait for their turn
        i=read(P+n).convert('RGBA'); p=i.load(); [p.__setitem__((x,y),(140,146,160,p[x,y][3])) for x in range(i.width) for y in range(i.height) if p[x,y][3] and max(p[x,y][:3])<60]; r[P+n]=i
    return r
def place(p):
    U='gtceu:gui/'
    for n,i in pictures(lambda n:p.picture(p.gregtech,U+n)).items(): p.put(n if ':' in n else U+n,seen(i))
    for n in p.names:
        if re.fullmatch(r'assets/gtceu/textures/gui/overlay/\w+_overlay(_\d)?\.png',n) and not re.search('arrow_|/tool_[a-z]+_overlay',n): p.put(n,seen(sign(p.picture(p.gregtech,n))))
    for t in TIERS: p.put(f'{U}base/tier_{t.lower()}',seen(tier(p.hull(t),shine(LABEL[t]))))
    with zipfile.ZipFile(io.BytesIO(p.gregtech.read(next(n for n in p.names if '/ldlib-forge' in n)))) as l:
        n='ldlib:gui/button_common'; p.put(n,seen(regrey(p.picture(l,n),KEY,True)))
