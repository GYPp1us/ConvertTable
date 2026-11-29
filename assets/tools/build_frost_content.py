"""Publish the mountain crafting routes, discoverable advancement chain and field observations."""
import json
from pathlib import Path
from build_frost_art import ROOT, ART, output

DATA = ROOT / "src/main/resources/data/convert_table"
PREFIX = "convert_table:"
ITEM_NAMES = {
    "snow_rite_staff": ("姬缇娅i·雪祀杖", "Jitiya i · Snow Rite Staff"),
    "terroir_crystal": ("风土凝晶", "Terroir Crystal"),
}
RELICS = {
    "boughbound_reverie":"spruce_sapling", "stillwater_palimpsest":"kelp",
    "unbroken_cognizance":"book", "unwrought_facet":"amethyst_shard",
}
# Each description tells a player exactly how to obtain this advancement.
STEPS = [
    ("staff", "convert_table:snow_rite_staff", "雪祀之始","First Snow Rite","以木棍、雪球与紫水晶碎片合成雪祀杖。","Craft a snow rite staff from a stick, snowball and amethyst shard."),
    ("foundation","minecraft:gravel","莫琳娜 · 砂石","Molina · Scree","雪祀杖轻触薄雪覆盖的砂砾。","Touch gravel capped with a snow layer with the staff."),
    ("awaken","minecraft:lantern","比约妲 · 大地","Biyoda · Living Earth","让冻土见天。在三格内点亮莉欧莎的暖光，引来瓦滕娜的水或冰。","Leave open sky. Bring Liosha’s warm light and Vatenna’s water or ice within three blocks of the soil."),
    ("shrub","minecraft:sweet_berries","卢恩娜 · 灌木","Luenna · Underbrush","手持甜浆果照料苏醒的大地，给灌丛留下落脚处。","Tend the living earth with sweet berries and leave room for its bushes."),
    ("grove","minecraft:spruce_sapling","阿柏菈 · 乔木","Arbera · Frostwood","把云杉树苗交给灌丛生境，留出树冠空间。","Offer a spruce sapling to the underbrush and leave room for a canopy."),
    ("refuge","minecraft:rabbit_foot","狄尔芩 · 兽域","Dierqin · Refuge","让兔、狐或山羊在霜杉周围停留。","Shelter a rabbit, fox or goat close to the frostwood."),
    ("harvest","convert_table:terroir_crystal","风土所赠","Gift of the Soil","空手采下一枚盘旋的凝晶。查看地力再决定是否采第二枚。","Take an orbiting crystal with an empty hand. Read the soil before taking another."),
    ("scar","minecraft:coarse_dirt","安妲萨 · 伤痕","Andasa · Scar","留意地力降至 20 时冻土裂开的纹路。","Witness the red fractures when repeated harvests leave fertility at 20 or below."),
    ("restore","minecraft:snowball","姬缇娅i · 雪祀","Jitiya i · Renewal","让伤痕在适宜气候中静养，或主手持杖、副手持雪球，潜行施祀。","Rest the scar in a suitable climate, or crouch-use the staff with a snowball in your off hand."),
]
WORLD = {
    "guide.black_gold_conversion_table":("角落放材料与金粒，空手点中心开始。","Use the corners for materials and nuggets. Touch the center to start."),
    "guide.end_conversion_table":("中心拍目标样本，或持雪祀杖点顶面选目标。","Touch the center with a sample, or use the snow rite staff on top to choose."),
    "guide.sculk_conversion_table":("雪祀杖点顶面选目标，潜行点侧面观测收魂地面。","Use the staff on top to tune. Crouch-use a side to trace soul surfaces."),
    "guide.crystal_table":("空手或持杖点台子，点亮相连的晶脉。","Touch the table with an empty hand or staff to trace its crystal vein."),
    "guide.catalyst_pedestal":("西北放触媒，东北放源本；雪祀杖选目标，空手点中心启停。","Catalyst NW, original NE. Tune with the staff, then touch the center to start."),
    "orbit":("调谐环","Tuning orbit"), "orbit_aim":("瞄准环上的实物，再次使用雪祀杖","Aim at an orbiting item and use the staff"),
    "orbit_expand":("使用雪祀杖展开这组目标","Use staff to inspect this group"), "orbit_lock":("使用雪祀杖锁定这个目标","Use staff to tune this target"),
    "orbit_back":("潜行使用返回 · 换手持物收起","Crouch-use to go back · change item to close"), "sector":("%s … %s（%s 项）","%s … %s (%s)"),
    "soil":("地力 %s/100   凝晶 %s/3","Fertility %s/100   Crystals %s/3"),
    "climate":("暖%s  水%s  天光%s  兽息%s","Heat %s   Water %s   Sky %s   Fauna %s"),
    "balance.0":("金粒 %s   每批 %s","Nuggets %s   Cost %s/batch"),"balance.1":("相位 %s   每批 %s","Phase %s   Cost %s/batch"),
    "balance.2":("可用灵魂 %s   本次 %s","Souls %s   Cost %s/batch"),"target":("目标 · %s","Target · %s"),
    "modes":("%s · %s","%s · %s"),"rate":("供给 %s/s   吸收 %s/s","Supply %s/s   Draw %s/s"),"growth_cost":("已凝聚 %s / %s 因子","Stored %s / %s factors"),
    "network":("母岩 %s   基座 %s","Mother rock %s   Pedestals %s"),"links":("输入连接 %s   输出 %s   %s","Links in %s   out %s   %s"),
    "accessible":("可达输入 %s/%s   输出 %s/%s   %s","Accessible links: in %s/%s   out %s/%s   %s"),
    "continuous":("连续","Continuous"),"manual":("手动","Manual"),"trace":("右击点亮实际连通范围","Use to illuminate the connected network"),
    "set_input":("杖点西侧 · 切换输入模式","Use west face to change input mode"),"set_match":("杖点东侧 · 切换匹配方式","Use east face to change matching"),
    "open_ring":("杖点台面 · 打开调谐环","Use staff on top to open the orbit"), "toggle":("右击启停连续运行","Use to toggle continuous operation"),
    "start":("空手右击启动一批 · 潜行切连续","Use empty hand to start · crouch-use for continuous"),
    "sample":("此处轻拍目标实物定标","Touch here with an output sample to tune"),
    "empty":("空","Empty"), "stack":("%s ×%s","%s ×%s"),
    "random_center":("随机转换 · 腾空主手后点中心启动","Random conversion · touch the center with an empty hand to start"),
    "zone.put":("%s · %s  |  右击放一件，潜行放整组","%s · %s  |  Insert one, crouch-use for a stack"),
    "zone.take":("%s · %s  |  右击取一件，潜行取整组","%s · %s  |  Take one, crouch-use for a stack"),
    "zone.free_hand":("%s · %s  |  空手右击收取","%s · %s  |  Take with an empty hand"),
    "slot.input":("投入","Input"), "slot.source":("源本","Original"), "slot.reagent":("催化材料","Reagent"),"slot.catalyst":("触媒","Catalyst"),
    "slot.fuel":("燃料","Fuel"), "slot.output":("成品","Output"),"slot.return":("返还","Remainder"),
}

def read(path):
    return json.loads(path.read_text(encoding="utf-8-sig"))

def inventory(item):
    return {"trigger":"minecraft:inventory_changed","conditions":{"items":[{"items":item}]}}

def main():
    # Copy each original line directly from the word bank into the Chinese discovery journal.
    poetry = {}
    for row in (ROOT / "规划/雪山主题备用词库.md").read_text(encoding="utf-8").splitlines():
        cells = [cell.strip() for cell in row.strip("|").split("|")]
        if len(cells) == 3:
            name, _, verse = cells
            poetry[name] = verse
    speakers = {"foundation":"莫琳娜", "awaken":"比约妲", "shrub":"卢恩娜", "grove":"阿柏菈",
                "refuge":"狄尔芩", "scar":"安妲萨", "restore":"姬缇娅i"}
    recipes = {"snow_rite_staff":(["minecraft:stick","minecraft:snowball","minecraft:amethyst_shard"],"snow_rite_staff")}
    for relic, binder in RELICS.items():
        recipes["frost_" + relic] = ([PREFIX+"terroir_crystal"]*4 + ["minecraft:"+binder],relic)
    for key, (items, result) in recipes.items():
        output(DATA / ("recipe/"+key+".json"),{"type":"minecraft:crafting_shapeless","category":"misc",
            "ingredients":items,"result":{"id":PREFIX+result,"count":1}})
        first="minecraft:snowball" if key=="snow_rite_staff" else PREFIX+"terroir_crystal"
        output(DATA / ("advancement/recipes/misc/"+key+".json"),{"parent":"minecraft:recipes/root",
            "criteria":{"material":inventory(first)},"rewards":{"recipes":[PREFIX+key]}})
    parent="convert_table:root"
    for key,icon,*_ in STEPS:
        lk="advancement.convert_table.ecology."+key
        output(DATA / ("advancement/ecology/"+key+".json"),{"parent":parent,"display":{
            "icon":{"id":icon},"title":{"translate":lk+".title"},"description":{"translate":lk+".description"},
            "frame":"challenge" if key=="restore" else "goal" if key in ("grove","refuge") else "task",
            "show_toast":True,"announce_to_chat":False,"hidden":False},
            "criteria":{"observed":inventory(PREFIX+"snow_rite_staff") if key=="staff" else {"trigger":"minecraft:impossible"}}})
        parent=PREFIX+"ecology/"+key
    for col,lang in enumerate(("zh_cn","en_us")):
        path=ART / ("lang/"+lang+".json")
        strings=read(path)
        for key, names in ITEM_NAMES.items(): strings["item.convert_table."+key]=names[col]
        strings["block.convert_table.frost_habitat"]=("冻土生境","Frost Habitat")[col]
        for key,pair in WORLD.items(): strings["world.convert_table."+key]=pair[col]
        for key,_,zh,en,description,english in STEPS:
            strings["advancement.convert_table.ecology."+key+".title"]=(zh,en)[col]
            text = (description,english)[col]
            if lang == "zh_cn" and key in speakers:
                text += "\n" + poetry[speakers[key]]
            strings["advancement.convert_table.ecology."+key+".description"]=text
        for key in RELICS:
            line="tooltip.convert_table."+key+".use"
            strings[line]=strings[line].replace("Found by fishing","Fishing or terroir crystals").replace("钓鱼获得","垂钓或风土凝晶合成")
        output(path,strings)
    path=ROOT/"assets/tools/recipe_item_names.json"
    names=read(path)
    names.update({PREFIX+key:value[0] for key,value in ITEM_NAMES.items()})
    names.update({"minecraft:snowball":"雪球","minecraft:book":"书"})
    output(path,names)

if __name__=="__main__":
    main()
