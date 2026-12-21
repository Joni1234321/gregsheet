"""Turns flowchart pages of the Chinese GTNH wiki, saved from a browser, into our Notes pages (gregsheet_notes/gtnh/flowcharts).
python dev/gtnh-flowcharts.py <folder with the saved .html files> <recipes.txt of dev/check.ps1 recipes>
The wiki allows no bulk downloads: open a chart (its list is Template:FlowChart), save it with Ctrl+S as HTML only, then run this again."""
import glob, html, json, os, re, sys

# Our page: its charts by the wiki's names, with ours.
PAGES = {
    'Oil and Fuels': {'轻燃油': 'Light Fuel', '柴油': 'Diesel', '高十六烷值柴油': 'Cetane-Boosted Diesel', '粗汽油': 'Raw Gasoline', '乙醇汽油': 'Ethanol Gasoline',
        '抗爆剂': 'Anti-Knock Agent', '高辛烷值汽油': 'High Octane Gasoline', '硝基苯': 'Nitrobenzene', '火箭燃料': 'Rocket Fuels', '石油化工概览': 'Petrochemicals'},
    'Wood and Plants': {'苯': 'Benzene', '木材干馏概览': 'Wood Distillation', '生物柴油': 'Biodiesel', '绿色高十六烷值柴油': 'Green Cetane-Boosted Diesel',
        '发酵生物质': 'Fermented Biomass', '松油': 'Pine Oil'},
    'Plastics': {'聚乙烯': 'Polyethylene', '聚四氟乙烯': 'Polytetrafluoroethylene', '环氧树脂': 'Epoxy', '聚苯并咪唑': 'Polybenzimidazole', '凯芙拉': 'Kevlar',
        '氰基丙烯酸乙酯': 'Ethyl Cyanoacrylate', '拉多X聚合物': 'Radox Polymer'},
    'Chemicals': {'磷酸制氢': 'Hydrogen from Phosphoric Acid', '硅氧产线': 'Silicon and Oxygen', '钢氧产线': 'Steel and Oxygen', '三氯化铁': 'Iron III Chloride',
        '过硫酸钠': 'Sodium Persulfate', '过氧化氢': 'Hydrogen Peroxide', '工业氢氟酸': 'Industrial Strength Hydrofluoric Acid', '氟锑酸': 'Fluoroantimonic Acid', '碘': 'Iodine',
        '活性炭滤网': 'Activated Carbon Filter', '聚氯化铝': 'Polyaluminium Chloride', '净化水': 'Purified Water'},
    'Metals': {'红宝石浆': 'Ruby Juice (Chromium)', '金红石': 'Rutile (Titanium)', '钛铁矿': 'Ilmenite', '铝土矿': 'Bauxite', '钨': 'Tungsten', '铟': 'Indium',
        '氟金云母': 'Fluorophlogopite', '太阳能级硅(多晶硅)(三氯化硅法)': 'Solar Grade Silicon, by Trichlorosilane',
        '太阳能级硅(多晶硅)(四氯化硅法)': 'Solar Grade Silicon, by Silicon Tetrachloride', '锌钍合金': 'Zn-Th Alloy', '钫': 'Francium', '下界合金': 'Netherite',
        '六硼化镧': 'Lanthanum Hexaboride'},
    'Platinum Group': {'铂处理': 'Overview', '铂': 'Platinum', '钯': 'Palladium', '铂渣': 'Platinum Residue', '铑': 'Rhodium', '钌': 'Ruthenium', '锇': 'Osmium', '铱': 'Iridium'},
    'Rare Earths': {'稀土处理': 'Overview', '独居石/主线': 'Monazite', '独居石/铪锆': 'Hafnium and Zirconium', '独居石/铈': 'Cerium', '独居石/铕钐钆': 'Europium, Samarium and Gadolinium',
        '氟碳镧铈主线': 'Bastnasite', '氟碳镧铈矿': 'Bastnasite Ore', '钐稀土精粉': 'Samaric Rare Earth Concentrate', '钕稀土精粉': 'Neodymium Rare Earth Concentrate',
        'GT++稀土处理': 'GT++ Rare Earths', '钐精粉': 'Samarium Ore Concentrate', '钐精粉简单处理': 'Samarium Ore Concentrate, the Simple Way'},
    'Naquadah': {'硅岩处理': 'Overview', '硅岩': 'Naquadah', '富集硅岩': 'Enriched Naquadah', '超能硅岩': 'Naquadria',
        '轻质硅岩燃料与重质硅岩燃料': 'Light and Heavy Naquadah Fuel', '硅岩基流体燃料': 'Naquadah-Based Liquid Fuels'},
    'Late Game': {'下界之星循环': 'Nether Star Loop', '晶体循环': 'Crystal Chip Loop', '海晶酸': 'Prismatic Acid', '培养基原液': 'Raw Growth Medium',
        '生物培养基原液': 'Raw Bio Growth Medium', '天体钨等离子体': 'Celestial Tungsten Plasma', '掺铈镥铝石榴石循环高压釜线': 'Ce:LuAG Loop, Autoclave',
        '掺铈镥铝石榴石循环真空炉线': 'Ce:LuAG Loop, Vacuum Furnace', '超时空金属': 'Spacetime', '永恒': 'Eternity', '无损声子传输介质': 'Phonon Medium',
        '宇宙蜂培育路线': 'Cosmic Bees'},
}
MACHINES = {'LCR': 'Large Chemical Reactor', 'CR': 'Chemical Reactor', 'DT': 'Distillation Tower', 'VF': 'Vacuum Freezer', 'EBF': 'Blast Furnace', 'Mixing': 'Mixer',
    '工业Mixing': 'Industrial Mixer', '工业Centrifuge': 'Industrial Centrifuge', '热力Centrifuge': 'Thermal Centrifuge', 'Chemical Bath 或 CR': 'Chemical Bath or Reactor', '脱水机': 'Dehydrator', 'Oil Cracking Unit': 'Oil Cracker', '艾萨Macerator': 'IsaMill'}
MULTIBLOCKS = {'Large Chemical Reactor': 'large_chemical_reactor', 'Distillation Tower': 'distillation_tower', 'Vacuum Freezer': 'vacuum_freezer',
    'Blast Furnace': 'electric_blast_furnace', 'Oil Cracker': 'cracker', 'Pyrolyse Oven': 'pyrolyse_oven'}
# What the wiki's English names leave in Chinese; the charts' own names are known from PAGES.
WORDS = {'小机器': 'small machine', '循环增值': 'makes more', '一次性': 'single use', '石英矿砂': 'Quartz Sand', '木材干馏': 'Wood Distillation', '二氧化铈': 'Cerium',
    '铕钐钆': 'Europium, Samarium and Gadolinium', '铪锆': 'Hafnium and Zirconium', '独居石': 'Monazite', '氟碳镧铈': 'Bastnasite', '束流蚀刻线': 'Beam Etching',
    '原木拟生场': 'Tree Growth Simulator', '工业熔炉': 'Industrial Furnace', '极限工业温室': 'Extreme Industrial Greenhouse', '珠海渔场': 'Zhuhai Fishing Pond',
    '可硫酸铜加速': 'faster with Copper Sulfate', '氧化硼粉': 'Boron Oxide Dust', '硅岩燃料精炼厂': 'Naquadah Fuel Refinery', '聚变反应堆': 'Fusion Reactor',
    'UIV无尽线圈': 'with Infinity Coils (UIV)', '回收': ' (recycling)', '掺铈镥铝石榴石 (Ce LuAG)': 'Ce:LuAG', '无瑕的': 'Flawless ', '精致的': 'Exquisite ', '粉': ' Dust',
    '织女座公主蜂': 'Vega Princess', '织女B公主蜂': 'Vega B Princess'}
# The other parent, the block and the climate a bee needs.
BEES = {'黏土': 'Clay', '铁': 'Iron', '宇宙': 'Space', '月球': 'Moon', '钛': 'Titanium', '火星': 'Mars', '火山': 'Volcanic', '铂': 'Platinum', '木星': 'Jupiter', '锇': 'Osmium',
    '木卫一': 'Io', '冻结': 'Frozen', '冰封': 'Glacial', '铅': 'Lead', '铬': 'Chrome', '镍': 'Nickel', '铱': 'Iridium', '绿宝石矿': 'Emerald', '土星': 'Saturn', '锡': 'Tin',
    '天王星': 'Uranus', '金': 'Gold', '铜': 'Copper', '钚': 'Plutonium', '硅岩': 'Naquadah', '超能硅岩': 'Naquadria', '流水': 'Water', '鲸鱼座T星': 'T Ceti', '钍': 'Thorium',
    '戴斯': 'Desh', '不稳定金属': 'Unstable', '镅': 'Americium', '中子': 'Neutronium', '魔晶': 'Magic Crystal', '宇宙中子态素': 'Cosmic Neutronium', '石油': 'Oil',
    '严寒': 'Icy', '地狱': 'Hellish', '月球石头': 'Moon Stone', '谷神星地底岩石': 'Ceres Underground Rock', '陨铁块': 'Meteoric Iron Block', '火星地表岩石': 'Mars Surface Rock',
    '火卫二地底岩石': 'Deimos Underground Rock', '火卫一石头': 'Phobos Stone', '戴斯块': 'Desh Block', '深铅块': 'Ledox Block', '木卫二表面方块': 'Europa Surface Block',
    '木卫一地表岩石': 'Io Surface Rock', '木卫三地表岩石': 'Ganymede Surface Rock', '秘银块': 'Mithril Block', '金星地表岩石': 'Venus Surface Rock', '量子块': 'Quantium Block',
    '深空秘银块': 'Mytryl Block', '木卫四地表岩石': 'Callisto Surface Rock', '木卫四玄冰块': 'Callisto Ice Block', '土卫二雪': 'Enceladus Snow', '土卫六地表岩石': 'Titan Surface Rock',
    '三元金属块': 'Trinium Block', '神秘水晶块': 'Mysterious Crystal Block', '装饰奥利哈钢块': 'Decorative Oriharukon Block', '天卫五地表岩石': 'Miranda Surface Rock',
    '天卫四地表岩石': 'Oberon Surface Rock', '海卫一地表岩石': 'Triton Surface Rock', '海卫八地表岩石': 'Proteus Surface Rock', '冥王星地表冰': 'Pluto Surface Ice',
    '妊神星岩石': 'Haumea Rock', '黑钚块': 'Black Plutonium Block', '鲸鱼座T星E地表岩石': 'T Ceti E Surface Rock', '鸟神星地表岩石': 'Makemake Surface Rock',
    '织女一B地表岩石': 'Vega B Surface Rock', '巴纳德E地表岩石': 'Barnarda E Surface Rock', '巴纳德C地表岩石': 'Barnarda C Surface Rock', '巴纳德F地表岩石': 'Barnarda F Surface Rock',
    '半人马Bb地表岩石': 'Centauri Bb Surface Rock', '宇宙中子态素块': 'Cosmic Neutronium Block', '无尽之块': 'Infinity Block', '无尽箱子': 'Infinity Chest',
    '史诗元素聚合者': 'Epic Element Aggregator', '时空框架': 'Spacetime Frame', '注魔金块': 'Infused Gold Block'}
# GTNH's names of what Monifactory has under another one.
SAME = {'spruce wood': 'minecraft:spruce_log', 'spruce sapling': 'minecraft:spruce_sapling', 'dirt': 'minecraft:dirt', 'charcoal': 'minecraft:charcoal', 'ashes': 'gtceu:ash_dust',
    'chrome dust': 'gtceu:chromium_dust', 'raw silicon dust': 'gtceu:silicon_dust', 'cetane-boosted diesel': 'gtceu:cetane_boosted_diesel', 'mulch': 'gtceu:bio_chaff',
    'molten polyethylene': 'gtceu:polyethylene', 'molten polytetrafluoroethylene': 'gtceu:polytetrafluoroethylene', 'molten epoxid': 'gtceu:epoxy',
    'molten polybenzimidazole': 'gtceu:polybenzimidazole', 'hydrochloric acid': 'gtceu:hydrochloric_acid', 'titaniumtetrachloride': 'gtceu:titanium_tetrachloride',
    'magnesiumchloride dust': 'gtceu:magnesium_chloride_dust', 'alumina dust': 'gtceu:alumina_dust', 'uranium 238 dust': 'gtceu:uranium_dust', 'water': 'minecraft:water',
    '1,1-dimethylhydrazine': 'gtceu:dimethylhydrazine', '1,2-dimethylbenzene': 'gtceu:dimethylbenzene', 'cerium dioxide dust': 'gtceu:cerium_oxide_dust'}
TIER = re.compile(r'\b(ULV|LV|MV|HV|EV|IV|LuV|ZPM|UV|UHV|UEV|UIV|UXV|OpV|MAX)\b')
CREDIT = ('{grey From the} [flowcharts of the Chinese GTNH wiki](https://gtnh.huijiwiki.com/wiki/%E6%A8%A1%E6%9D%BF:FlowChart){grey , December 2026, redrawn. Shared under} '
    '[CC BY-NC-SA 3.0](https://creativecommons.org/licenses/by-nc-sa/3.0/){grey .}')
folder, recipes = sys.argv[1:]
IDS = set()
for line in open(recipes, encoding='utf8'): IDS.update(re.findall(r'\b(?:gtceu|minecraft):[a-z0-9_./]+', ' '.join(line.split('\t')[5:7])))
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), '../src/main/resources/assets/gregsheet/gregsheet_notes/gtnh/flowcharts')
chinese = set()


def english(text):
    bare = re.sub('(主线|支线|产线|分支|处理|线)+$', '', text)
    for known in (WORDS, *PAGES.values()):
        if bare in known: return known[bare]
    for word in sorted(WORDS, key=len, reverse=True): text = text.replace(word, WORDS[word])
    if re.search('[\u4e00-\u9fff]', text): chinese.add(text)
    return text


def icon(name):
    name = name.lower()
    path = re.sub(r'[^a-z0-9]+', '_', name).strip('_')
    crushed = re.sub(r'^(crushed|purified)_(.*)_ore$', lambda m: ('' if m[1] == 'crushed' else 'purified_') + ('crushed_' if m[1] == 'crushed' else '') + m[2] + '_ore', path)
    ids = [SAME.get(name), 'gtceu:' + path, 'gtceu:' + crushed, 'minecraft:' + path]
    return next((f':{i}: ' for i in ids if i in IDS), '')


def bee(label):
    """The box and the tooltip of a cross of two bees."""
    parts = dict(p.split(':', 1) if ':' in p else ('', p) for p in label.split('\n'))
    def of(key): return BEES.get(parts[key]) or english(parts[key])
    return ((f"with {of('与')}<br>" if '与' in parts else '') + parts.get('', ''),
        '<br>'.join(f'{name} {of(key)}' for key, name in (('基石', 'On'), ('维度限制', 'In'), ('温度', 'Temperature:')) if key in parts))


def machine(label):
    """The box of a machine: its name, tier and what the wiki adds."""
    parts = label.split('\n')
    tier = next((p for p in parts if TIER.fullmatch(p.strip())), None)
    rest = ' '.join(p for p in parts if p != tier)
    known = next((m for m in sorted(MACHINES, key=len, reverse=True) if rest == m or rest.startswith(m + ' ')), None)
    name = MACHINES[known] if known else rest
    more = english(rest[len(known):].strip()) if known else ''
    single = f"gtceu:{(tier or 'lv').lower()}_" + name.lower().replace(' ', '_')
    found = 'gtceu:' + MULTIBLOCKS[name] if name in MULTIBLOCKS else single
    return (f':{found}: ' if found in IDS else '') + english(name) + (f' :{tier.lower()}:' if tier else '') + (f'<br>{more}' if more else '')


def tooltips(page):
    """The first recipe of every machine: what goes in, what comes out, power and time."""
    start = page.find('fcd3-language-sources" data-lang="en"')
    if start < 0: return {}
    found = {}
    for part in page[start:].split('<div class="fcd3-tooltip-source" ')[1:]:
        node = re.match(r'data-node="(\w+)"', part)
        arrow = re.search(r'recipe-progress"[^>]*?left:(\d+)', part)
        power = re.search(r'([\d,]+)\s*EU/t', re.sub('<[^>]+>', '', part))
        time = re.search(r'Time:\s*([\d.,]+)\s*(\w+)', re.sub('<[^>]+>', '', part))
        if not (node and arrow and power and time): continue
        part = part[:part.find('recipe-information-text')]
        sides = ([], [])
        for left, data in re.findall(r'griditem grid-item-component" style="top:\d+px;left:(\d+)px.*?data-json="([^"]*)"', part, re.S):
            data = json.loads(html.unescape(data))
            name = data.get('originalName') or data.get('name', '')
            if 'integrated_circuit' in data.get('key', ''): name = 'Circuit ' + data['key'].split(':')[-1]
            elif re.search('[\u4e00-\u9fff]', name): name = english(name)
            amount = data['liquid'].replace('L', ' mB ') if data.get('liquid') else f"{data['amount']} " if data.get('amount') else ''
            line = amount + name
            side = sides[int(left) > int(arrow[1])]
            if line not in side: side.append(line)
        time = f"{time[1]} {'ticks' if time[2].startswith('tick') else 's'}"
        found[node[1]] = '<br>'.join(sides[0] + ['→ ' + s for s in sides[1]] + [f'{power[1]} EU/t, {time}'])
    return found


def chart(page):
    data = json.loads(html.unescape(re.search(r'<span class="fcd3-payload"[^>]*>(.*?)</span>', page, re.S)[1]))['views']['en']
    tips = tooltips(page)
    place = {n['id']: f"{round(n['x'], 2):g},{round(n['y'], 2):g}" for n in data['nodes']}
    rows = []
    for n in data['nodes']:
        if '基石:' in n['label']: text, tips[n['id']] = bee(n['label'])
        elif n['class'] == 'recipe': text = machine(n['label'])
        else:
            name = english(n['label'].replace('\n', ' '))
            text = name if n['class'] == 'process' else icon(name) + name
        color = {'recipe': 'blue', 'start': 'green', 'end': 'orange', 'lossy': 'yellow', 'surplus': 'yellow', 'process': 'purple'}.get(n['class'])
        if color: text = '<br>'.join(f'{{{color} {line}}}' for line in text.split('<br>'))
        ways = [{'prime': '*', 'selective': '?'}.get(e['class'], '') + place[e['target']] + (f"~{e['curveness']:g}" if e.get('curveness') else '')
            for e in data['edges'] if e['source'] == n['id']]
        rows.append(f"| {place[n['id']]} | {text} | {' '.join(ways)} | {tips.get(n['id'], '')} |")
    return rows


saved = {}
for file in glob.glob(os.path.join(folder, '*.html')):
    page = open(file, encoding='utf8').read()
    name = re.search(r'"wgPageName":"模板:FlowChart/([^"]*)"', page)
    if name and 'fcd3-payload' in page: saved[name[1].replace('_', ' ').replace('独居石处理/', '独居石/').replace('稀土处理/二氧化铈', '独居石/铈').replace('稀土处理/', '独居石/')] = page
    elif not name or name[1]: print('No chart in', os.path.basename(file))
os.makedirs(OUT, exist_ok=True)
for position, (title, charts) in enumerate(PAGES.items()):
    parts = [f'## {ours}\n\nmap:\n' + '\n'.join(chart(saved.pop(wiki))) for wiki, ours in charts.items() if wiki in saved]
    file = os.path.join(OUT, title.lower().replace(' ', '-') + '.md')
    if parts:
        open(file, 'w', encoding='utf8', newline='\n').write(f'---\nparent: gtnh/flowcharts\nposition: {position + 1}\n---\n\n# {title}\n\n' + '\n\n'.join(parts + [CREDIT]) + '\n')
        print(title, len(parts))
if saved: print('Charts of no page (add them to PAGES):', *saved)
if chinese: print('Still Chinese (add them to WORDS):', *sorted(chinese), sep='\n  ')
