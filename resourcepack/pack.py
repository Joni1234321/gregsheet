"""Draws the Greg Pictures resource pack. python pack.py <folder for the zip> <GregTech jar> <Monifactory's kubejs/assets> <MoniLabs jar>"""
import sys,site; sys.path.append(site.getusersitepackages())
import glob,os,warnings,zipfile
import buckets,casings,circuits,crafting,drawers,electronics,fluids,gregtech,hatches,insides,machines,materials,microverse,models,mods,monifactory,parts,pipes,\
    scenes,screens,storage,suits,tiers,tools
from files import *
from tiers import *
warnings.filterwarnings('error','Duplicate name')   # Windows does not unpack a zip that holds a file twice
OUT,G,KUBE,MONI=sys.argv[1],zipfile.ZipFile(sys.argv[2]),sys.argv[3],zipfile.ZipFile(sys.argv[4])
# models last: it looks at which pictures there are
THEMES=machines,tiers,casings,scenes,pipes,hatches,parts,circuits,electronics,gregtech,monifactory,microverse,crafting,storage,drawers,mods, \
    suits,materials,buckets,fluids,tools,screens,models
if __name__=='__main__':
    p=Pack(OUT+'/Greg Pictures.zip',G,KUBE,MONI)
    for theme in THEMES: theme.place(p)
    icon=bolts(skin(TIER['MV']),TIER['MV']).resize((64,64),0); icon.alpha_composite(insides.picture('chemical_reactor',0)); b=io.BytesIO()
    icon.resize((128,128),0).save(b,'PNG'); p.zip.writestr('pack.png',b.getvalue())
    p.zip.writestr('pack.mcmeta',json.dumps({'pack':{'pack_format':15,'description':'GregTech machines with a window that shows them at work'}}))
    p.zip.writestr('credits.txt',
        'Drawn for Monifactory by a script (source/pack.py). For personal use, CC BY-NC-SA 4.0.\nThe simple hatches follow GregTech Revival 32x by ILAORE (CC BY-NC-SA 4.0).\nThe model files are GregTech CEu\'s (LGPL-3.0) with glowing layers added.\n')
    for f in glob.glob(os.path.join(os.path.dirname(__file__),'*.py')): p.zip.write(f,'source/'+os.path.basename(f))
    n=p.zip.namelist(); print('Greg Pictures',sum(f.endswith('.png') for f in n),'pictures',sum(f.endswith('.json') for f in n),'models'); p.zip.close()
