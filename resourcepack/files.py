"""The pack while it is drawn: what it is made from (GregTech, Monifactory, MoniLabs and the other mods) and the zip it goes into. Every theme has a place(p), which draws its pictures and puts them in p."""
import glob,io,json,os,re,zipfile
from basics import *
from tiers import TIER
P='assets/gtceu/textures/block/'   # where a picture is when its name says nothing else
def at(name,kind='textures',end='.png'):
    """The file behind a name: 'gtceu:item/battery' as the game writes it, 'casings/pipe' for one of GregTech's blocks, or a whole path."""
    mod,_,rest=name.partition(':'); f=f'assets/{mod}/{kind}/{rest}' if rest else name if name.startswith('assets/') else P+name
    return f if f.endswith(end) else f+end
def flat(*layers): return {'parent':'minecraft:item/generated','textures':{f'layer{k}':n for k,n in enumerate(layers)}}
class Pack:
    def __init__(self,target,gregtech,kubejs,monilabs):
        """kubejs is the folder with Monifactory's own pictures and models; the other mods lie beside GregTech."""
        self.gregtech,self.kubejs,self.monilabs=gregtech,kubejs,monilabs; self.mods=os.path.dirname(gregtech.filename)
        self.mutils=[zipfile.ZipFile(f) for f in glob.glob(os.path.join(self.mods,'gtmutils-*.jar'))]
        self.zip=zipfile.ZipFile(target,'w',zipfile.ZIP_DEFLATED); self.names=gregtech.namelist(); self.have=set(self.names)
    def jar(self,mod): return zipfile.ZipFile(glob.glob(os.path.join(self.mods,mod+'-*.jar'))[0])
    def has(self,name): return at(name) in self.have   # GregTech has this picture
    def drawn(self,name): return at(name) in self.zip.NameToInfo
    def put(self,name,i,meta=None):
        b=io.BytesIO(); i.save(b,'PNG',optimize=True); self.zip.writestr(at(name),b.getvalue())
        if meta: self.zip.writestr(at(name)+'.mcmeta',json.dumps(meta))
    def glow(self,name,i,g,meta=None):
        """A picture and what of it shines, which is what moves."""
        self.put(name,i); self.put(name+'_emissive',g,meta)
    def casing(self,name,draw,meta={}):
        """A multiblock's casing, loose, and beside it what the game puts together once it is assembled (Gregsheet says when: CompatGregtechMultiblocks.Assembled): the middle of a wall, its left and right edge, its top and bottom edge, and an inner corner."""
        l=[draw(on) for on in ('','LR','TB','C')]; w=l[0][0].width; joined=[Image.new('RGBA',(2*w,2*w)) for _ in l[0]]
        f=re.sub(r'assets/(\w+)/textures/(.*)\.png',r'\1:\2_ctm',at(name))
        for k,o in enumerate(joined): [o.paste(x[k],(n%2*w,n//2*w)) for n,x in enumerate(l)]
        self.put(name,film(draw('LRTB')),{**meta,'ldlib':{'connection':f}}); self.put(f,film(joined),meta)
    def read(self,name,jar=None): return json.loads((jar or self.gregtech).read(at(name,'models','.json')))
    def model(self,name,j): self.zip.writestr(at(name,'models','.json'),json.dumps(j))
    def monifactory(self,name,kind='textures',end='.png'):
        """Monifactory's own file, or None."""
        f=os.path.join(self.kubejs,at(name,kind,end)[len('assets/'):])
        if os.path.exists(f):
            with open(f,'rb') as b: return b.read()
    def picture(self,jar,name): return Image.open(io.BytesIO(jar.read(at(name))))
    def colour(self,name,cut=0,*how): return rich(mean(self.gregtech.read(at(name)),cut),*how)   # of one of GregTech's pictures
    def hull(self,t):
        """The colour of a tier's casing."""
        f=f'casings/voltage/{t.lower()}/top'; return TIER.get(t) or rich(mean(self.monifactory(f) or self.gregtech.read(at(f))),1.4,1.1)
