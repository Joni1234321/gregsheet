"""The fronts, sides and tops of machines and multiblocks: which inside (insides.py) goes where, the coloured glass in the sides of single machines, and the sign of a machine that is stuck. And the machines that hold and pass on energy."""
import insides
from tiers import *
from files import P
# the colour of the glass in the sides of each single machine
PANE=dict(reconstructor=(110,150,255),air_scrubber=(70,222,104),alloy_smelter=(255,206,72),arc_furnace=(255,122,30),assembler=(92,140,255),
    autoclave=(236,104,255),bender=(255,208,56),block_breaker=(130,190,235),brewery=(214,140,255),canner=(70,222,104),centrifuge=(236,104,255),
    chemical_bath=(70,160,255),chemical_reactor=(70,222,104),circuit_assembler=(38,160,92),coal=(255,122,30),compressor=(255,164,52),cutter=(176,122,70),
    distillery=(70,160,255),electric_furnace=(255,122,30),electrolyzer=(255,214,56),electromagnetic_separator=(255,86,70),extractor=(60,190,255),
    extruder=(255,122,30),fermenter=(150,200,60),fluid_heater=(70,160,255),fluid_solidifier=(120,216,255),forge_hammer=(255,122,30),forming_press=(255,206,72),
    gas_collector=(70,160,255),laser_engraver=(130,150,220),lathe=(220,238,162),lava=(255,122,30),macerator=(255,86,70),miner=(255,206,72),mixer=(40,206,190),
    ore_washer=(70,160,255),packer=(176,122,70),polarizer=(70,160,255),rock_crusher=(70,160,255),scanner=(40,206,190),sifter=(236,134,84),
    thermal_centrifuge=(255,122,30),wiremill=(236,134,84))
def window(name,state,k=0):
    """The window in a single machine's sides, 64 x 64, as the wall and what glows on it: glass in the machine's colour, dark when it stands still, lit with small lights rising while it runs, and with a rim in the colour of its sign when it is stuck (STUCK).
    The user picked this over two others that also work, and for the front the machine's inside (insides.py): the machine's own picture, small, on the side, and that picture moving behind the glass (this function in commit 7df7b436 draws it)."""
    wall,glow=Image.new('RGBA',(64,64),(0,0,0,0)),Image.new('RGBA',(64,64),(0,0,0,0)); w=ImageDraw.Draw(wall); q=PANE[name]; run=state=='run'; x=glow if run else wall; d=ImageDraw.Draw(x)
    w.rounded_rectangle((22,15,41,46),4,fill=(24,26,31)); w.line((26,47,38,47),fill=(255,255,255,90)); w.line((26,14,38,14),fill=(0,0,0,110)); w.rounded_rectangle((23,16,40,45),3,outline=(92,98,110)); w.line((26,16,37,16),fill=(126,133,146)); w.rounded_rectangle((24,17,39,44),2,fill=(16,18,22))
    for y in range(19,43):
        f=(y-19)/23; g=mix(q,(62,66,74),.8) if state in STUCK else q; d.line((25,y,38,y),fill=mix(mix(g,(255,255,255),.22),mix(g,(0,0,0),.30),f) if run else mix(mix(g,(34,37,44),.62),mix(g,(18,20,25),.80),f))
    if run:
        for n in range(4): y=42-int((k/8+n*.29)%1*23); a=(27,34,30,36)[n]; d.rectangle((a,y,a+1,min(42,y+1)),fill=mix(q,(255,255,255),.72))
    px=x.load()
    for X,Y,h,s in ((26,21,11,.7 if run else .22),(27,21,5,.4 if run else .12)):   # light on the glass
        for y in range(Y,Y+h): px[X,y]=mix(px[X,y][:3],(255,255,255),s)+(255,)
    if state in STUCK: ImageDraw.Draw(glow).rounded_rectangle((24,17,39,44),2,outline=STUCK[state])
    return wall,glow
STUCK=dict(power=(255,184,40),steam=(255,184,40),full=(255,96,70),pause=(150,190,255),charged=(92,226,120))
def stuck(i,why):
    """A machine that stands still for a reason: its window goes dark and a sign glows in it, and so does the frame around it, to be seen from across the base. As the wall and what glows, which swells and fades unless the machine is only paused.
    A bolt: out of power halfway (GregTech shows that like a working machine). An exclamation mark: a steam machine without steam or with its vent blocked. Boxes: no room for what it made (CompatGregtechMultiblocks says when). Bars: paused. A full battery: a generator whose power nobody takes."""
    c=STUCK[why]; i=i.copy(); box=(14,15,50,49); i.paste(Image.eval(i.crop(box).convert('RGB'),lambda v:round(v*.34)).convert('RGBA'),box[:2]); sign=Image.new('RGBA',(36,34)); e=ImageDraw.Draw(sign)
    if why=='power': e.polygon([(20,3),(9,18),(16,18),(13,30),(26,13),(19,13),(23,3)],fill=c)
    elif why=='steam': e.polygon([(14,4),(21,4),(19,20),(16,20)],fill=c); e.rounded_rectangle((15,24,20,29),1,fill=c)
    elif why=='full': [(e.rectangle((x,y,x+9,y+8),fill=c),e.line((x+3,y+2,x+6,y+2),fill=lit(c,-.5))) for x,y in ((7,21),(19,21),(13,11))]; e.polygon(((14,7),(21,7),(17,2)),fill=c)
    elif why=='pause': [e.rectangle((x,8,x+5,25),fill=c) for x in (10,20)]
    else: e.rounded_rectangle((10,6,25,29),2,outline=c,width=2); e.rectangle((15,3,20,5),fill=c); [e.rectangle((13,y,22,y+3),fill=c) for y in (9,14,19,24) if y<24 or not e.rectangle((13,24,22,26),fill=c)]
    halo=sign.filter(ImageFilter.GaussianBlur(3)); halo.alpha_composite(edged(sign)); glow=[]
    for k in range(1 if why=='pause' else 8):
        f=.62+.38*math.cos(math.tau*k/8); g=Image.new('RGBA',(64,64)); d=ImageDraw.Draw(g); w=i.crop(box); w.alpha_composite(Image.merge('RGBA',[*halo.split()[:3],halo.getchannel('A').point(lambda v:round(v*f))])); near=halo.getchannel('A').filter(ImageFilter.MaxFilter(3)).point(lambda v:255*(v>12)); g.paste(w,box[:2],near)
        for m,q in ((0,.0),(1,-.35)): d.rounded_rectangle((12-m,13-m,51+m,50+m),3,outline=mix((26,28,34),lit(c,q),f))
        glow.append(g)
    return i,film(glow)
def signs(folder):
    """What this machine can be stuck for, by the ending of its pictures; the folder of a single machine serves the steam machine too."""
    first='charged' if 'generator' in folder and 'boiler' not in folder else 'steam' if 'steam' in folder or 'boiler' in folder else 'power'; return {'_paused':'pause','_waiting':first,'_full':'full',**({'_waiting_steam':'steam'} if folder.startswith('machines/') else {})}
SPEED=dict(centrifuge=1,cutter=1,mixer=2,thermal_centrifuge=1,forge_hammer=2,lathe=2,autoclave=4,canner=4,chemical_bath=4,ore_washer=4)
SAME='alloy_smelter arc_furnace assembler autoclave bender block_breaker brewery canner centrifuge chemical_bath chemical_reactor circuit_assembler compressor cutter distillery electric_furnace electrolyzer electromagnetic_separator extractor extruder fermenter fluid_heater fluid_solidifier forge_hammer forming_press gas_collector air_scrubber laser_engraver lathe macerator miner mixer ore_washer packer polarizer rock_crusher scanner sifter thermal_centrifuge wiremill'.split()
FRONTS={'machines/'+m:m for m in SAME}
FRONTS.update({'machines/furnace':'electric_furnace','machines/steam_miner':'miner','machines/high_pressure_steam_miner':'miner',
    'generators/boiler/coal':'coal','generators/boiler/lava':'lava'})
FRONTS.update({'multiblock/'+a:b for a,b in dict(assembly_line='assembly_line',bedrock_ore_miner='miner',coke_oven='coke_oven',cracking_unit='cracking_unit',data_bank='data_bank',distillation_tower='distillation_tower',electric_blast_furnace='ebf',
    evaporation_plant='evaporation_plant',fluid_drilling_rig='drilling_rig',fusion_reactor='fusion_reactor',hpca='hpca',implosion_compressor='implosion_compressor',large_chemical_reactor='chemical_reactor',large_miner='miner',multi_furnace='multi_furnace',
    multiblock_tank='tank',network_switch='network_switch',power_substation='power_substation',primitive_blast_furnace='primitive_blast_furnace',primitive_pump='primitive_pump',pyrolyse_oven='pyrolyse_oven',research_station='research_station',
    steam_grinder='macerator',steam_oven='electric_furnace',tank_valve='tank_valve',vacuum_freezer='freezer',processing_array='processing_array',advanced_processing_array='processing_array',multiblock_workable='gear',blast_furnace='ebf').items()})
FRONTS.update({'multiblock/gcym/'+a:b for a,b in dict(blast_alloy_smelter='alloy_smelter',large_arc_smelter='arc_furnace',large_assembler='assembler',large_autoclave='autoclave',large_brewer='brewery',large_centrifuge='centrifuge',large_chemical_bath='chemical_bath',
    large_circuit_assembler='circuit_assembler',large_cutter='cutter',large_distillery='distillery',large_electrolyzer='electrolyzer',large_engraving_laser='laser_engraver',large_extractor='extractor',large_extruder='extruder',large_maceration_tower='macerator',
    large_material_press='forming_press',large_mixer='mixer',large_packer='packer',large_sifting_funnel='sifter',large_solidifier='fluid_solidifier',large_wiremill='wiremill',mega_blast_furnace='ebf',mega_vacuum_freezer='freezer').items()})
FRONTS.update({'multiblock/generator/'+a:b for a,b in dict(extreme_combustion_engine='combustion',large_combustion_engine='combustion',large_gas_turbine='gas_turbine',large_plasma_turbine='plasma_turbine',large_steam_turbine='steam_turbine',large_bronze_boiler='boiler',
    large_steel_boiler='boiler',large_titanium_boiler='boiler',large_tungstensteel_boiler='boiler').items()})
# Monifactory's own multiblocks: casing, folder of the pictures and what is inside. There they show pictures of Monifactory's, or of a machine of GregTech's that often has little to do with them (a Greenhouse that implodes).
STEEL_,GCYM_,NETHERITE_='gtceu:block/casings/solid/machine_casing_solid_steel','gtceu:block/casings/gcym/','monilabs:block/casing/netherite'
DARK_='kubejs:block/casing/dark_steel/casing'
MULTIS=dict(simulation_supercomputer=(DARK_,'simulation_chamber','simulation'),simulation_quantumcomputer=(DARK_,'simulation_chamber','simulation'),
    loot_superfabricator=(DARK_,'loot_fabricator','loot'),loot_quantumfabricator=(DARK_,'loot_fabricator','loot'),
    matter_alterator=(GCYM_+'laser_safe_engraving_casing','matter_alterator','reconstructor'),
    antimatter_collider=(NETHERITE_,'generator/antimatter_collider','collider'),greenhouse=(STEEL_,'greenhouse','greenhouse'),
    naquadah_reactor=(GCYM_+'reaction_safe_mixing_casing','generator/naquadah_reactor','naquadah_reactor'),
    large_naquadah_reactor=(GCYM_+'atomic_casing','generator/naquadah_reactor','naquadah_reactor'),
    naquadah_refinery=(GCYM_+'stress_proof_casing','naquadah_refinery','naquadah_refinery'),
    quintessence_infuser=('kubejs:block/casing/soularium/casing','quintessence_infuser','quintessence'),
    discharger=('monilabs:block/casing/cryolobus','discharger','discharger'),omnic_synthesizer=(GCYM_+'atomic_casing','omnic_synthesizer','omnic'),
    antimatter_manipulator=(NETHERITE_,'antimatter_manipulator','manipulator'),
    dimensional_superassembler=(NETHERITE_,'dimensional_superassembler','superassembler'),
    rock_cycle_simulator=(GCYM_+'high_temperature_smelting_casing','rock_cycle_simulator','rock_crusher'),
    atmospheric_accumulator=(GCYM_+'corrosion_proof_casing','atmospheric_accumulator','gas_collector'),
    helical_fusion_reactor=(GCYM_+'atomic_casing','helical_fusion_reactor','helix'),implosion_collider=(STEEL_,'implosion_compressor','implosion_compressor'),
    mega_alloy_blast_smelter=(GCYM_+'high_temperature_smelting_casing','gcym/blast_alloy_smelter','alloy_smelter'))
NEW={**{'multiblock/'+f:m for _,f,m in MULTIS.values()},'multiblock/prismatic_crucible':'prism','multiblock/sculk_vat':'sculk_vat',
    'multiblock/generator/lapotronic':'lapotronic','machines/reconstructor':'reconstructor'}
FRONTS.update(NEW)
WINDOWS=[f for f in FRONTS if not f.startswith('multiblock/')]   # single machines, steam machines and boilers: with coloured glass on their sides
# GregTech never says that these run, so they move once they are assembled
ALIVE=['multiblock/multiblock_tank','multiblock/tank_valve','multiblock/primitive_pump']
# generators stand upright, so their top shows something else than their sides: the wheel of a turbine and its shaft, an engine's cylinder from above (the user found the same picture all round unreal)
SIDES={'generators/lapotronic':'lapotronic','generators/combustion':'combustion','generators/steam_turbine':'steam_turbine_side',
    'generators/gas_turbine':'gas_turbine_side'}
TOP={'generators/lapotronic':'lapotronic_top','generators/boiler/solar':'solar','generators/combustion':'combustion_top',
    'generators/steam_turbine':'steam_turbine','generators/gas_turbine':'gas_turbine'}
led=lambda i,c:(ImageDraw.Draw(i).rectangle((46,17,48,19),fill=c),i)[1]
# of a window: the room is lit, its frame is not
bright=lambda i:(lambda o,b:(o.paste(calm(i.crop(b)),b),o)[1])(Image.new('RGBA',i.size),(insides.X0,insides.Y0+3,insides.X1+1,insides.Y1+4))
dull=lambda q:mix((sum(q)//3,)*3,(40,42,46),.45)
def halted(p,name,dark,folder=''):
    """This front, greyed, with a sign for all it can be stuck for."""
    for q,why in signs(folder).items(): i,g=stuck(dark,why); p.glow(name+q,i,g,moves(4) if g.height>64 else None)
def fronts(p,folder,name,face='front'):
    """Idle stands still with a grey lamp, running moves with a green one, and a machine that is stuck shows a sign (stuck()). A window shows the machine's inside (insides.py), single machines have coloured glass on their sides too.
    In the inventory they show it at work but still, for at rest it is too dull to tell apart at that size. What else GregTech has there is left out."""
    a=f'{folder}/overlay_{face}'; i=insides.icon(name); p.glow(f'{folder}/icon'+'_top'*(face=='top'),i,bright(i))
    rest=insides.still(name); idle,run=led(rest.copy(),OFFC),[led(insides.picture(name,k),LAMP) for k in range(insides.N)]
    p.glow(a,idle,bright(idle)); halted(p,a,each(idle,dull),folder)
    p.glow(a+'_active',run[0],film([bright(i) for i in run]),moves(2 if name in insides.SLOW else 1))
    if folder in WINDOWS:
        a=f'{folder}/overlay_side'; l=[window(name,'run',k) for k in range(8)]
        p.glow(a,window(name,'idle')[0],clear); p.glow(a+'_active',l[0][0],film([g for _,g in l]),moves(SPEED.get(name,3)))
        for q,why in signs(folder).items(): p.glow(a+q,*window(name,why))
    for n in p.names:
        if n.startswith(P+folder+'/overlay_') and n.endswith('.png') and not p.drawn(n) and not ('/overlay_top' in n and folder in TOP and face!='top'):
            p.put(n,clear)
def power(p):
    """Battery buffers, chargers, transformers, diodes and energy converters: the inside in the front, with how many amps go through in its corner, and sockets on the other sides."""
    W='machines/power/'; rounds=lambda n:[insides.picture(n,k) for k in range(insides.N)]
    def front(n,l,amps='',way='out'):
        b=insides.badge(amps,way) if amps else insides.new(); p.glow(W+n,over(l[0],b),film([over(bright(i),b) for i in l]),moves(2) if len(l)>1 else None)
    for t in TIERS:   # what their tier brings lies still on top
        how=p.hull(t),t,LABEL[t]; e='_'+t.lower(); p.put(W+'transformer'+e,windings(t,LABEL[t])); p.put(W+'converter'+e,flanges(*how))
        p.put(W+'charger'+e,cases(*how,[(15+c*9,17,7,20) for c in range(4)]))
        for a,l in insides.BUFFERS.items(): p.put(f'{W}battery_buffer_{a}{e}',cases(*how,[x[2:] for x in l]))
    for a in ('4','8','16'):
        n='battery_buffer_'+a; front(n,rounds(n),a); front(n+'_icon',[insides.icon(n)],a); b=insides.badge(a,'out')
        for level in range(-1,5):   # what glows of it with all batteries alike, for Gregsheet
            l=[over(bright(insides.picture(n,k,level=level)),b) for k in range(insides.N if level>0 else 1)]
            p.put(f"{W}{n}_{'none' if level<0 else level}",film(l),moves(2) if level>0 else None)
    for n,amps in (('transformer',('1','2','4','16')),('diode',('1','2','4','8','16'))):
        for a in amps:
            front(f'{n}_{a}_in',rounds(n),a,'in'); front(f'{n}_{a}_icon',[insides.icon(n)],a,'in')
            if n=='transformer': front(f'{n}_{a}_out',rounds(n)[::-1],a)   # turned round with a wrench, the flux runs the other way too
    front('charger_idle',[led(insides.still('charger'),OFFC)]); front('charger_running',[led(i,LAMP) for i in rounds('charger')])
    front('charger_finished',[led(insides.picture('charger_full',0),LAMP)]); front('charger_icon',[insides.icon('charger')])
    for a in ('1','4','8','16','64'):
        for out in ('eu','fe'):
            l=[insides.picture('converter',k,amps=int(a),out=out) for k in range(insides.N)]; front(f'converter_{a}_{out}',l,a if out=='eu' else 'FE')
        front(f'converter_{a}_icon',l[4:5],'FE')   # a new one turns EU into FE
    for a,way in (('','in'),('FE','in'),*((a,way) for a in ('1','2','4','8','16','64') for way in ('in','out'))):
        p.glow(f'{W}socket_{a}{way}'.lower(),*insides.socket(a,way))
def place(p):
    for folder,name in FRONTS.items():
        if folder in NEW or any(n.startswith(P+folder+'/overlay_front') for n in p.names): fronts(p,folder,name)
    for folder,name in SIDES.items(): fronts(p,folder,name,'side')
    for folder,name in TOP.items(): fronts(p,folder,name,'top')
    power(p)
