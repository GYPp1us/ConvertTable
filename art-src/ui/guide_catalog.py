"""One-to-one presentation projection of the accepted BIO frozen catalog."""
from pathlib import Path
import argparse,json,hashlib,subprocess
HERE=Path(__file__).resolve().parent
BIO='c0bd756cf2b3f989a26f85c19d6d2efb904e28c8'
LABELS={
'wheat_seeds':'小麦种子','yellow_dye':'黄色染料','oxeye_daisy':'滨菊',
'oak_sapling':'橡树苗','birch_sapling':'白桦苗','birch_log':'白桦原木','brown_mushroom':'棕蘑菇','lily_of_the_valley':'铃兰','orange_tulip':'橙郁金香',
'spruce_sapling':'云杉苗','snow_block':'雪块','mossy_cobblestone':'苔石','spruce_log':'云杉原木',
'vine':'藤蔓','melon_slice':'西瓜片','bamboo':'竹子','cactus':'仙人掌','terracotta':'陶瓦','red_sand':'红沙','dead_bush':'枯灌木',
'acacia_sapling':'金合欢苗','acacia_log':'金合欢原木','coarse_dirt':'砂土','snowball':'雪球','icicle':'冰锥',
'cobblestone':'圆石','gravel':'沙砾','fern':'蕨','calcite':'方解石','sweet_berries':'甜浆果','white_wool':'白羊毛','flint':'燧石','cornflower':'矢车菊','pink_tulip':'粉郁金香',
'sugar_cane':'甘蔗','lily_pad':'睡莲','mud':'泥巴','snow':'雪','ice_crystal':'冰晶','kelp':'海带','dried_kelp':'干海带','seagrass':'海草','ink_sac':'墨囊',
'sand':'沙子','clay_ball':'黏土球','pufferfish':'河豚','sandstone':'砂岩','andesite':'安山岩','red_mushroom':'红蘑菇','water_bucket':'水桶','magma_block':'岩浆块','cobbled_deepslate':'深板岩圆石'}
SEAL_EXAMPLES=[('minecraft:glass','玻璃',True),('minecraft:glass_pane','玻璃板',True),('minecraft:light_gray_concrete','混凝土',True),
               ('minecraft:stone','普通石',False),('minecraft:white_concrete_powder','混凝土粉',False),('minecraft:oak_stairs','楼梯',False)]
STONES=[
 {'id':'lux_liosa','name':'白日照临','verb':'加速','state':'on','detail':'扩张与再生加快，负载略增'},
 {'id':'recessus_flota','name':'声形渐远','verb':'缓停','state':'frozen','detail':'缓行或冻结边界'},
 {'id':'vallum_herma','name':'坚石冰寒','verb':'护地','state':'active','detail':'抑制萎缩，每核最多一座'},
 {'id':'venatus_vidima','name':'逐猎无终','verb':'采收','state':'working','detail':'按样本收获；吃紧先停采收'}]
def git_blob(root,path):return subprocess.check_output(['git','-C',str(root),'show',BIO+':'+path])
def main(root):
    climate=git_blob(root,'spec/biosphere/climate_biomes.json');rules=git_blob(root,'spec/biosphere/recipes_and_tags.md')
    c=json.loads(climate);contract=json.loads(rules.decode().split('~~~json\n',1)[1].split('\n~~~',1)[0])
    rows=[]
    for id,pool in c['pools'].items():
        members=[]
        for m in pool['members']:
            key=m['key_item'];members.append({'biome':m['biome'],'target':m['label'],'key':key,'key_label':LABELS[key.split(':')[1]]})
        rows.append({'pool':id,'landform':pool['landform'],'landform_label':c['landforms'][pool['landform']],'title':pool['title'],'members':members})
    tags=contract['seal_values']
    for id,label,v in SEAL_EXAMPLES:assert (id in tags)==v
    o={'source_commit':BIO,'climate_sha256':hashlib.sha256(climate).hexdigest(),'seal_contract_sha256':hashlib.sha256(rules).hexdigest(),
       'source_is_frozen_presentation_fixture':True,'live_bind_to':'CatalogView from biosphere Catalog, not duplicated runtime authority',
       'pools':rows,'members':sum(len(r['members']) for r in rows),'seal_ids':tags,'seal_examples':[{'id':id,'label':label,'seals':v} for id,label,v in SEAL_EXAMPLES], 'stones':STONES}
    (HERE/'guide-catalog.json').write_text(json.dumps(o,ensure_ascii=False,indent=2)+'\n');print('guide',len(rows),o['members'],len(tags))
if __name__=='__main__':
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('--bio-checkout',type=Path,required=True);a=p.parse_args();main(a.bio_checkout)
