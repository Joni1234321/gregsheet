"""The model files: what glows and how bright, which picture a machine shows when, and the layers that GregTech's own models lack. Drawn last, since it looks at which pictures the pack has."""
import json,re
import microverse
from files import P,at
from machines import ALIVE,FRONTS,MULTIS,SIDES,TOP,WINDOWS
from tiers import METALS,SHINING,TIERS
# How bright the pictures glow, of 15. Shaders make full light about twice as bright as the picture itself: colours turn white, and idle machines shone like running ones.
RUN,IDLE,HATCH,ORE=11,7,9,6
M,ROOT='gtceu:block/machine/','gtceu:block/'; VOID=ROOT+'void'; T='|'.join(TIERS).lower(); HIGH=[t.lower() for t in SHINING]
def shine(level): return {'block_light':level,'sky_light':0}
def held(n): return n.replace('block/machine/','item/')   # the model of a machine's item
def lines(level):
    return {'from':[-.005]*3,'to':[16.005]*3,'forge_data':shine(level),'shade':False,
        'faces':{f:{'uv':[0,0,16,16],'texture':'#lines','cullface':f} for f in ('north','south','west','east','up','down')}}
def variants(j):
    """Every model in a machine's file, with its condition. Steam machines are built from parts, each with its own."""
    for k,l in [*j.get('variants',{}).items(),*((json.dumps(q.get('when','')),q.get('apply')) for q in j.get('multipart',[]))]:
        for v in l if isinstance(l,list) else [l]:
            if isinstance(v,dict): yield k,v
def made(p):
    """The models that are in no file of GregTech's: Monifactory's are made while the game starts, after those of the Vacuum Freezer and the Centrifuge, and MoniLabs' get folders of their own for their pictures."""
    o={}; read=lambda jar,f:jar.read(at(f,'models','.json')).decode()
    def swapped(s,*pairs):
        for a,b in pairs: s=s.replace(a,b)
        return json.loads(s)
    freezer,centrifuge=read(p.gregtech,M+'vacuum_freezer'),read(p.gregtech,M+'lv_centrifuge')
    for n,(casing,f,_) in MULTIS.items():
        j=o[M+n]=swapped(freezer,('gtceu:vacuum_freezer','gtceu:'+n),(ROOT+'casings/solid/machine_casing_frost_proof',casing),
            ('multiblock/vacuum_freezer/',f'multiblock/{f}/'))
        if n=='greenhouse': j['dynamic_renders']=[{'type':'gtceu:growing_plant','offsets':[[x,1,z] for z in (-1,-3,-5) for x in (-1,1)]}]
        if n=='helical_fusion_reactor': j['dynamic_renders']=[{'type':'monilabs:helical_fusion'}]
    for t in map(str.lower,TIERS[1:11]):
        n=t+'_atomic_reconstructor'
        o[M+n]=swapped(centrifuge,('gtceu:lv_centrifuge','gtceu:'+n),('voltage/lv','voltage/'+t),('machines/centrifuge/','machines/reconstructor/'))
    was='monilabs:block/overlay/machine/lapotronic'
    for n in ('mv_lapotronic','hv_lapotronic','large_lapotronic_generator','extreme_lapotronic_generator','prismatic_crucible','sculk_vat'):
        f='monilabs:block/machine/'+n; o[f]=swapped(read(p.monilabs,f),(was+'_multi/',ROOT+'multiblock/generator/lapotronic/'),(was+'/',ROOT+'generators/lapotronic/'),
            ('multiblock/processing_array/','multiblock/prismatic_crucible/'),('machines/fermenter/','multiblock/sculk_vat/'))
    for j in o.values():
        for v in j['variants'].values():
            m=v['model']
            m['textures']={k:x for k,x in m['textures'].items() if not k.startswith(('overlay_side','overlay_back','overlay_top')) or 'lapotronic/' in x}
    return {at(n,'models','.json'):j for n,j in o.items()}
class Models:
    """The models of machines. lit has the base models made so far, by what they were made from."""
    def __init__(self,p): self.p=p; self.lit={}
    def light(self,parent,level,plain=''):
        """A machine's base model again, with its glowing layer at this light; plain='_plain': without a high tier's lines, for a hatch in an assembled multiblock."""
        if (parent,level,plain) not in self.lit:
            q,t=parent,parent.rsplit('/',1)[1]
            while 'elements' not in (j:=self.p.read(q)): q=j['parent']
            # a single machine has a picture of its own around the window in its front, a generator around those in its sides and top
            e=j['elements']; own={}; faces=e[0]['faces']
            for x in e:
                if 'forge_data' in x: x['forge_data']=shine(level)
            for f in ('north',) if 'casings/voltage/' in parent else ('west','east','up') if 'generator' in parent else ():
                faces[f]['texture']='#front'; own['front']='#side'
            if parent==f'{ROOT}casings/voltage/{t}' and t in HIGH and not plain:
                l=lines(level); l['faces']['north']['texture'],l['faces']['up']['texture']='#lines_front','#lines_top'
                own.update(lines_front='#lines',lines_top='#lines'); e.insert(1,l)
            n=self.lit[parent,level,plain]=f'{ROOT}lit/{parent[len(ROOT):]}_{level}{plain}'; self.p.model(n,{'parent':parent,'textures':own,'elements':e})
        return self.lit[parent,level,plain]
    def topped(self,parent):
        """That model with one more still picture on its front, #tier."""
        n=parent+'_tier'
        if n not in self.lit:
            j=self.p.read(parent,self.p.zip); self.lit[n]=n
            j['elements'].append({'from':[-.03]*3,'to':[16.03]*3,'forge_data':shine(HATCH),'shade':False,
                'faces':{'north':{'uv':[0,0,16,16],'texture':'#tier','cullface':'north'}}})
            self.p.model(n,j)
        return n
    def outlined(self,parent):
        """That model with the lines of a high tier around its block. The front of quantum chests and tanks is a frame around a window: there the lines are only on the frame."""
        if parent not in self.lit:
            q=parent
            read=lambda n:self.p.read(n,next(j for j in (self.p.zip,self.p.gregtech,self.p.monilabs,*self.p.mutils) if at(n,'models','.json') in j.NameToInfo))
            self.lit[parent]=parent
            while 'elements' not in (e:=read(q)): q=e['parent']
            e=e['elements']; last=max((n for n,x in enumerate(e) if any(f['texture']=='#side' for f in x['faces'].values())),default=None)
            if last is not None and not any(f['texture']=='#lines' for x in e for f in x['faces'].values()):
                l=lines(IDLE); frame=[x for x in e if x['faces'].get('north',{}).get('texture')=='#side' and x['from'][2]==x['to'][2]==0]
                front=l['faces'].pop('north') if frame else {}
                e[last+1:last+1]=[l,*({**l,'from':[*x['from'][:2],-.005],'to':[*x['to'][:2],-.005],
                    'faces':{'north':{**front,'uv':x['faces']['north']['uv']}}} for x in frame)]
                n=self.lit[parent]=f'{ROOT}lit/lines/'+parent.split('block/',1)[1]; self.p.model(n,{'parent':parent,'elements':e})
        return self.lit[parent]
    def lined(self,j):
        """The lines of a high tier on blocks that are no single machine: hatches, transformers, battery buffers, chargers, quantum chests and tanks. A hatch has them only while it is loose, for an assembled multiblock gives it its own casing. Says whether it changed anything."""
        found=False
        for k,v in variants(j):
            m=v.get('model')
            if not isinstance(m,dict) or 'replaceable_textures' in j and not re.search(r'is_formed\W+false',k): continue
            x=re.fullmatch(ROOT+r'(casings/voltage/(\w+))/side',m.get('textures',{}).get('side',''))
            if x and x[2] in HIGH and (n:=self.outlined(m['parent']))!=m['parent']: m['parent']=n; m['textures']['lines']=f'{ROOT}{x[1]}/lines'; found=True
        return found
    def dress(self,q,body,run=False):
        """The better surface of single machines, their roof and what their tier brings, in a model's pictures."""
        for s,x in dict(side='side_machine',bottom='bottom_machine',front='front_machine',top='top_machine',lines='lines_side',lines_front='lines_front',
            lines_top='lines_top').items():
            if self.p.drawn(body+x): q[s]=ROOT+body+x+'_active'*(run and self.p.drawn(body+x+'_active'))
    # a machine's item looks like this model, but for these pictures
    def item(self,n,model,**new): self.p.model(held(n),{**model,'textures':{**model['textures'],**new}})
    def swap(self,n,glow=False,**new):
        """This block's model again, with other pictures; glow: with its bright layer as bright as other hatches."""
        b=self.p.monifactory(M+n,'models','.json'); j=json.loads(b) if b else self.p.read(M+n)   # Monifactory made ME stocking EV
        for k,v in j['variants'].items():
            m=v['model']; m.setdefault('textures',{}).update({x:ROOT+f for x,f in new.items()})
            if glow: m['parent']=self.light(m['parent'],HATCH,'_plain'*('is_formed=true' in k))
        self.lined(j); self.p.model(M+n,j)
    def machine(self,n,j,items):
        """A machine or multiblock of machines.py: its pictures for running, paused, stuck and idle, and its item, if it is one of these."""
        before=json.dumps(j); shown=(*FRONTS,*SIDES,*TOP)
        for k,v in variants(j):
            # only machines have a roof and a better surface, not hulls and hatches
            m=v.get('model'); q=m.get('textures',{}) if isinstance(m,dict) else {}; body=m['parent'][len(ROOT):]+'/' if q else ''
            for side in ('front','top','side'):
                x=q.get('overlay_'+side,''); f=x[len(ROOT):].rsplit('/',1)[0]
                if not x.startswith(ROOT) or not (side=='front' and f in FRONTS or f in SIDES or side=='top' and f in TOP): continue
                if 'suspend' in k and x.endswith('/overlay_'+side): x+='_paused'
                elif 'waiting' in k: x=f"{ROOT}{f}/overlay_{side}_waiting{'_steam' if f.startswith('machines/') and re.search(r'/[lh]p_steam',n) else ''}"
                elif f in ALIVE and 'is_formed=false' not in k: x=f'{ROOT}{f}/overlay_front_active'
                if f in SIDES:
                    body=q['side'][len(ROOT):-4]; x=re.sub('overlay_(top|side)','overlay_side',x); y=x.replace('overlay_side','overlay_top') if f in TOP else x
                    q.update(overlay_side=x,overlay_side_emissive=x+'_emissive',overlay_top=y,overlay_top_emissive=y+'_emissive'); break
                q['overlay_'+side]=x; q[f'overlay_{side}_emissive']=x+'_emissive'
                if f in WINDOWS: x=x.replace('overlay_front','overlay_side'); q['overlay_side']=x; q['overlay_side_emissive']=x+'_emissive'; break
            if any('_emissive' in s and x.rsplit('/',1)[0][len(ROOT):] in shown for s,x in q.items()):
                run='_active' in json.dumps(q); m['parent']=self.light(m['parent'],RUN if run or 'waiting' in k else IDLE); self.dress(q,body,run)
            if 'idle' in k and held(n) in items and held(n) not in self.p.zip.NameToInfo:
                for f in dict.fromkeys(shown):
                    icons={f'{ROOT}{f}/overlay_{side}':f'{ROOT}{f}/{i}' for l,side,i in
                        ((FRONTS,'front','icon'),(SIDES,'side','icon'),(TOP,'top','icon_top')) if f in l}
                    if any(x.startswith(tuple(icons)) for x in q.values()):
                        l=dict(q)
                        for a,i in icons.items(): l={s:x.replace(a,i).replace(i+'_active',i) for s,x in l.items()}
                        self.p.model(held(n),{**m,'textures':l}); break
        if json.dumps(j)!=before: self.p.model(n,j)
def templates(p):
    """The arrows of hatches glow, and so does what shines on a computer's parts; ores in the ground, which are GregTech's, shine a little in the dark; and machines from ZPM up have lines, a layer of their own between the casing and the picture, soft at rest and brighter while the machine runs."""
    for n in ('part/hatch_machine_emissive','part/hatch_machine_emissive_color_ring','part/hatch_machine','part/hatch_machine_color_ring',
        'transformer_like_machine'):
        n=f'{M}template/{n}'; j=p.read(n)
        for e in j['elements']:
            if any(f['texture'] in('#overlay','#overlay_emissive','#overlay_in_io_emissive') for f in e['faces'].values()):
                e.update(forge_data=shine(HATCH),shade=False)
        p.model(n,j)
    n=M+'template/part/hpca_part_machine'; j=p.read(n); j['elements'][-1].update(forge_data=shine(RUN)); p.model(n,j)
    for f in p.names:
        if re.fullmatch(r'assets/gtceu/models/block/material_sets/\w+/ore\.json',f):
            j=p.read(f); [e.update(forge_data=shine(ORE)) for e in j['children']['ore_texture']['elements']]; p.model(f,j)
    for t in HIGH:
        n=f'{ROOT}casings/voltage/{t}'; e=p.read(M+'template/sided/sided')['elements']; e.insert(1,lines(IDLE)); j=p.read(n); j['textures']['lines']=n+'/lines'
        p.model(n,{**j,'elements':e})
def power(m):
    """Battery buffers, chargers, transformers, diodes and converters."""
    p=m.p; W=ROOT+'machines/power/'
    for jar,n in [(jar,n) for jar in (p.gregtech,*p.mutils) for n in jar.namelist()]:   # the converters for 64A are GregTech Mutils'
        x=re.fullmatch(rf'assets/\w+/models/block/machine/({T})_(?:(\d+)a_energy_)?(battery_buffer|charger|transformer|diode|converter)(?:_(\d+)[ax])?\.json',n)
        if not x: continue
        j=p.read(n,jar); t,a,kind,b=x.groups(); a=a or b; body=f'casings/voltage/{t}'
        for k,v in j['variants'].items():
            on='true' in k
            # energy goes in everywhere but in the front: GregTech's "out" there is only what its template says when nobody asks
            if kind=='battery_buffer': face,plug=a,'in'
            elif kind=='charger': face,plug=k.split('=')[1],''
            elif kind=='transformer': face,plug=f"{a}_{'out' if on else 'in'}",f"{int(a)*4}{'in' if on else 'out'}"
            # energy leaves through the front in both modes: GregTech shows EU to FE the wrong way round
            elif kind=='converter': face,plug=f"{a}_{'eu' if on else 'fe'}",'fein' if on else a+'in'
            else: a=re.search(r'amp_mode=(\d+)a',k)[1]; face,plug=a+'_in',a+'out'
            q={s:v['model']['textures'][s] for s in ('side','top','bottom')}; run=face=='running'; inside=f'{W}{kind}_{face}'
            for side in ('back','side','top','bottom') if plug else ():
                q['overlay_'+side]=f'{W}socket_{plug}'; q[f'overlay_{side}_emissive']=f'{W}socket_{plug}_emissive'
            if 'is_formed=true' in k: parent=m.light(M+'template/sided/sided',HATCH)   # a diode in the wall of a cleanroom looks like the wall
            else: parent=m.light(ROOT+body,RUN if run else IDLE if face=='idle' else HATCH); m.dress(q,body+'/',run)
            if kind!='diode': parent=m.topped(parent); q['tier']=f"{W}{kind}_{a+'_' if kind=='battery_buffer' else ''}{t}"
            v['model']={'parent':parent,'textures':{**q,'overlay_front':inside,'overlay_front_emissive':inside+'_emissive'}}
            if k in ('','charger_state=idle','transform_up=false','fe_to_eu=false','amp_mode=1a,is_formed=false'):
                icon=f"{W}{kind}_{'icon' if kind=='charger' else a+'_icon'}"; m.item(n,v['model'],overlay_front=icon,overlay_front_emissive=icon+'_emissive')
        p.model(n,j)
def tiered(m):
    """World Accelerators with a clock on every side instead of a window, Super and Quantum Chests and Tanks, and Item Collectors."""
    p=m.p
    for t in map(str.lower,TIERS[1:9]):
        n=f'{M}{t}_world_accelerator'; j=p.read(n); body=f'casings/voltage/{t}'; f=f'{ROOT}machines/world_accelerator/{t}'; sides=('front','back','side')
        for k,v in j['variants'].items():
            q={x:v['model']['textures'][x] for x in ('side','top','bottom')}; run='active=true' in k and 'working_enabled=true' in k; m.dress(q,body+'/',run)
            [q.pop(x,None) for x in ('front','lines_front')]
            for x in sides: q['overlay_'+x]=f+'_leaf'*('mode=true' in k); q[f'overlay_{x}_emissive']=f+'_emissive' if run else VOID
            v['model']={'parent':m.light(ROOT+body,RUN if run else IDLE),'textures':q}
            if run and 'mode=false' in k: m.item(n,v['model'],**{f'overlay_{x}_emissive':f+'_icon' for x in sides})
        p.model(n,j)
    for kind in ('chest','tank'):
        V=M+'template/quantum/vault_'+kind; e=p.read(M+'template/quantum/quantum_container')['elements']
        layer=lambda a,q,**more:{'from':[-a]*3,'to':[16+a]*3,**more,
            'faces':{f:{'uv':[0,0,16,16],'texture':'#vault'+'_top'*(f=='up')+q,'cullface':f} for f in ('south','west','east','up')}}
        p.model(V,{'parent':f'{M}template/quantum/quantum_{kind}','elements':[*e,layer(.01,''),layer(.02,'_glow',forge_data=shine(HATCH),shade=False)]})
        for k,t in enumerate(map(str.lower,TIERS[1:14]),1):
            n=f"{M}{t}_{'quantum' if k>4 else 'super'}_{kind}"; f=f'{ROOT}machines/vault/{kind}_{t}'
            if at(n,'models','.json') not in p.have: continue
            j=p.read(n); q=j['variants']['']['model']; q['parent']=V; g,top,top_glow=(f+'_emissive',f,f+'_emissive') if k>4 else (VOID,)*3
            q['textures'].update(vault=f,vault_glow=g,vault_top=top,vault_top_glow=top_glow); m.lined(j); p.model(n,j)
    for t in map(str.lower,TIERS[1:5]):
        n=f'{M}{t}_item_collector'; j=p.read(n); body=f'casings/voltage/{t}'; f=f'{ROOT}machines/item_collector/{t}'
        for k,v in j['variants'].items():
            q=v['model']['textures']; run=k=='active=true,working_enabled=true'; top=q['top']; m.dress(q,body+'/'); q.pop('front',None)
            q.update(top=top,overlay_top=f,overlay_top_emissive=f+'_emissive' if run else VOID); v['model']['parent']=m.light(ROOT+body,RUN if run else IDLE)
            if run: m.item(n,v['model'],overlay_top_emissive=f+'_icon')
        p.model(n,j)
    for t in microverse.UNIVERSES:
        n=f'monilabs:block/machine/{t}_microverse_projector'; j=p.read(n,p.monilabs); f='monilabs:block/machines/projectors/'+t
        for k,v in j['variants'].items():
            q='_active' if 'working' in k else '_waiting' if 'waiting' in k else '_paused' if 'suspend' in k else ''; v=v['model']
            v['parent']=m.light(v['parent'],RUN if q in ('_active','_waiting') else IDLE)
            v['textures'].update(overlay_front=f+q,overlay_front_emissive=f+q+'_emissive' if q else VOID)
            if k=='is_formed=false,recipe_logic_status=working': m.item(n,v,overlay_front_emissive=f+'_icon')
        p.model(n,j)
def crates(p):
    """Crates and drums in two layers, of which the game tints the lower."""
    two=ROOT+'cube_2_layer/tinted_bot/'; D=ROOT+'storage/drums/'; W=D+'wooden_drum/'
    for n,x in (('block/machine/template/drum/wooden_drum','side_glass'),('item/wood_drum','side')):
        p.model('gtceu:'+n,{'parent':'block/cube_bottom_top','textures':{'bottom':W+'bottom','top':W+'top','side':W+x}})
    for n in METALS:
        f=f'{ROOT}storage/crates/{n}'
        if n!='gold':
            taped={f'taped={k}':{'model':{'parent':two+'all','textures':{'bot_all':f,'top_all':f+x,'particle':f}}} for k,x in (('false','_parts'),('true','_taped'))}
            p.model(f'{M}{n}_crate',{**p.read(f'{M}{n}_crate'),'variants':taped})
        f=f'{D}{n}/'
        drum=lambda x:{'parent':two+'bottom_top',
            'textures':dict(bot_bottom=f+'top',bot_top=f+'top',bot_side=f+'side',top_bottom=VOID,top_top=f+'top_parts',top_side=f+x)}
        p.model(f'{M}{n}_drum',{**p.read(f'{M}{n}_drum'),'variants':{'':{'model':drum('side_glass')}}}); p.model(f'gtceu:item/{n}_drum',drum('side_parts'))
def hatches(m):
    """Hatches that share one picture in GregTech get one each, and all glow alike."""
    p=m.p; H='overlay/machine/overlay_'
    for k in ('input','output'):
        for amp in ('','_4a','_16a','_64a'):
            n=f'{M}part/energy_{k}_hatch{amp}'; j=p.read(n); [e.update(forge_data=shine(HATCH)) for e in j['elements'] if 'forge_data' in e]; p.model(n,j)
    for n in p.names:
        if x:=re.fullmatch(r'assets/gtceu/models/block/machine/(\w+_(\d+a)_laser_(source|target)_hatch|\w+_parallel_hatch)\.json',n):
            q=H+f'laser_{x[3]}_{x[2]}'; m.swap(x[1],True,**({f'overlay_laser_{x[3]}':q,f'overlay_laser_{x[3]}_emissive':q+'_emissive'} if x[2] else {}))
    for n in p.monilabs.namelist():   # MoniLabs' parallel hatches have no glowing picture in their models
        if re.fullmatch(r'assets/monilabs/models/block/machine/\w+_parallel_hatch\.json',n):
            j=p.read(n,p.monilabs)
            for k,v in j['variants'].items():
                v=v['model']; v['textures']['overlay_front_emissive']=v['textures']['overlay_front']+'_emissive'
                v['parent']=m.light(v['parent'],HATCH,'_plain'*('is_formed=true' in k))
            p.model(n,j)
    for n in ('bus','hatch'): m.swap(f'me_stocking_input_{n}',overlay=f'overlay/appeng/me_stocking_input_{n}')
    for n,q in (('data_receiver','optical_in'),('data_transmitter','optical_out'),('computation_receiver','computation_in'),('computation_transmitter','computation_out')):
        m.swap(n+'_hatch',overlay=H+q,overlay_emissive=H+q+'_emissive')
    # its arrows point in
    f=at(M+'steam_input_hatch','models','.json'); p.zip.writestr(f,p.gregtech.read(f).decode().replace('cover/pump"','cover/pump_inverted"'))
def place(p):
    m=Models(p); templates(p); power(m); tiered(m); crates(p); hatches(m); more=made(p); items=p.have|{held(n) for n in more}
    shown=[f'{ROOT}{f}/overlay_' for f in (*FRONTS,*SIDES,*TOP)]
    for n in p.names:
        if not n.startswith('assets/gtceu/models/block/machine/') or not n.endswith('.json') or '/template/' in n: continue
        text=p.gregtech.read(n).decode()
        if n.endswith('/pyrolyse_oven.json'): text=text.replace('voltage/ulv/side','voltage/ulv/wall')   # its hatches take the picture from here once it is formed
        if any(f in text for f in shown): m.machine(n,json.loads(text),items)
    for n,j in more.items(): m.machine(n,j,items)
    n=ROOT+'ulv_machine_casing'; j=p.read(n); j['textures']=dict.fromkeys(j['textures'],ROOT+'casings/voltage/ulv/wall'); p.model(n,j)
    low=[t.lower() for t in TIERS]
    for jar in (p.gregtech,p.monilabs,*p.mutils):   # what is left: the lines of high tiers, and how many slots a bus and how large a tank a hatch has
        for n in jar.namelist():
            if not re.fullmatch(r'assets/\w+/models/block/machine/\w+\.json',n) or n in p.zip.NameToInfo: continue
            j=p.read(n,jar); new=m.lined(j); x=re.search(rf'/({T}|steam)_(in|out)put_(bus|hatch)\.json',n)
            if x:
                k=(1 if x[3]=='bus' else 3) if x[1]=='steam' else low.index(x[1])
                [v['model']['textures'].update(overlay_pipe=f"{ROOT}overlay/machine/{'slots' if x[3]=='bus' else 'tank'}_{k}") for v in j['variants'].values()]
            if x or new: p.model(n,j)
    # running coils, fireboxes and other casings shine as bright as running machines; the lamps that share their model keep their light
    n='kubejs:block/omnic_matrix_coil_block_active'
    l=[(n,p.read(n)) for n in p.names if n.startswith('assets/gtceu/models/block/') and n.endswith('_active.json')]
    for n,j in ((n,json.loads(p.monifactory(n,'models','.json'))),*l):
        if j.get('parent') not in ('gtceu:block/cube_2_layer/all','gtceu:block/fire_box_active'): continue
        if 'fire' in j['parent']: j['textures']['active_side']=j['textures']['side']+'_bloom'   # GregTech has one fire for all of them
        j['parent']=m.light(j['parent'],RUN); p.model(n,j)
