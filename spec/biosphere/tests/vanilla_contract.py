"""Pinned Minecraft 26.4.1: check the new seal tag in a disposable server world, and freeze recipes via the official shaped codec/matcher/assembly."""
import argparse, hashlib, json, os, re, shutil, subprocess, tempfile, zipfile
from pathlib import Path
HERE=Path(__file__).resolve().parent
ROOT=HERE.parent
PIN='ca9ff6a1b27e603d4abb3660eb00884019675471f8cfe99a4f4659d2c79ffa96'
def put(dest,name,data):
    p=dest/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(data if isinstance(data,str) else json.dumps(data),encoding='utf-8')

def main():
    p=argparse.ArgumentParser(description=__doc__);p.add_argument('jar',type=Path);p.add_argument('--java',default='java',help='JDK 25 java (also needs adjacent javac)');p.add_argument('--out',type=Path)
    a=p.parse_args();jar=a.jar.resolve()
    if hashlib.sha256(jar.read_bytes()).hexdigest()!=PIN: raise ValueError('expected pinned 26.4.1 server')
    java=Path(shutil.which(a.java) or a.java).resolve();javac=java.with_name('javac')
    r=json.loads(re.search(r'<!-- recipe-contract -->\s*~~~json\s*(.*?)\s*~~~',(ROOT/'recipes_and_tags.md').read_text(),re.S)[1])
    with tempfile.TemporaryDirectory(prefix='biosphere-freeze-test-') as tmp:
        w=Path(tmp);pack=w/'packs/contract'
        put(pack,'pack.mcmeta',{'pack':{'description':'isolated block-tag check','min_format':[129,0],'max_format':[129,0]}})
        put(pack,'data/convert_table/tags/block/biosphere_seals.json',{'replace':False,'values':r['seal_values']})
        put(pack,'data/freeze/test_environment/contract.json',{'type':'minecraft:function','setup':'freeze:begin'})
        put(pack,'data/freeze/test_instance/contract.json',{'type':'minecraft:function','function':'minecraft:always_pass','structure':'minecraft:empty','environment':'freeze:contract','max_ticks':10,'setup_ticks':120,'required':True})
        put(pack,'data/freeze/function/begin.mcfunction','forceload add 0 0\nschedule function freeze:ready 2t\n')
        put(pack,'data/freeze/function/ready.mcfunction','execute if loaded 8 160 8 run function freeze:run\nexecute unless loaded 8 160 8 run schedule function freeze:ready 2t\n')
        cmds=['scoreboard objectives add fc dummy','scoreboard players set #wall fc 0','scoreboard players set #outside fc 0'];controls=['stone','chest','diamond_ore','white_concrete_powder','redstone_wire']
        for k in r['seal_values']:
            cmds+=['setblock 10 160 12 '+k,'execute if block 10 160 12 #convert_table:biosphere_seals run scoreboard players add #wall fc 1']
        for k in controls:
            cmds+=['setblock 10 159 12 minecraft:stone','setblock 10 160 12 minecraft:'+k,'execute unless block 10 160 12 #convert_table:biosphere_seals run scoreboard players add #outside fc 1']
        for key,count in [('wall',len(r['seal_values'])),('outside',len(controls))]:
            cmds.append(f'execute if score #{key} fc matches {count} run say FREEZE_{key.upper()}_{count}_PASS')
        put(pack,'data/freeze/function/run.mcfunction','\n'.join(cmds)+'\n')
        run=subprocess.run([str(java),'-Xmx768m','-XX:ActiveProcessorCount=2','-DbundlerMainClass=net.minecraft.gametest.Main','-jar',str(jar),'--universe',str(w/'temp-world'),'--packs',str(w/'packs'),'--tests','freeze:contract','--report',str(w/'probe.xml')],stdout=subprocess.PIPE,stderr=subprocess.STDOUT,cwd=w,text=True,timeout=180)
        seen=sorted(re.findall(r'\[Server\] (FREEZE_\w+_PASS)\s*$',run.stdout,re.M))
        if seen!=['FREEZE_OUTSIDE_5_PASS','FREEZE_WALL_74_PASS'] or run.returncode!=0: raise ValueError('world counters: '+str(seen))
        defs=[]
        for row,standin in zip(r['workbench'],['dragon_breath','name_tag','nautilus_shell']):
            defs.append({'type':'minecraft:crafting_shaped','category':'misc','pattern':row['pattern'],'key':{k:'minecraft:'+v for k,v in row['keys'].items()},'result':{'id':'minecraft:'+standin,'count':1}})
        put(w,'defs.json',defs);cp=[]
        with zipfile.ZipFile(jar) as bundle:
            for group in ('versions','libraries'):
                for ln in bundle.read('META-INF/'+group+'.list').decode().splitlines():
                    sha,_,name=ln.split('\t');f=w/group/name
                    if not f.is_file() or hashlib.sha256(f.read_bytes()).hexdigest()!=sha:raise ValueError('bad unpacked game dependency '+name)
                    cp.append(str(f))
        classpath=os.pathsep.join(cp)
        subprocess.run([str(javac),'--release','25','-cp',classpath,'-d',str(w),str(HERE/'RecipeCodecProbe.java')],check=True)
        codec=subprocess.run([str(java),'-XX:ActiveProcessorCount=2','-Xmx512m','-cp',classpath+os.pathsep+str(w),'RecipeCodecProbe',str(w/'defs.json')],cwd=w,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,text=True,timeout=60)
        match=re.search(r'FREEZE_RECIPE_CODEC (\d+) (\d+) (\d+)',codec.stdout)
        if not match or codec.returncode:raise ValueError('recipe runtime probe: '+codec.stdout[-2500:])
        outputs,positive,negative=map(int,match.groups())
        if outputs!=3 or positive<6 or negative!=2*positive:raise ValueError('incomplete recipe test')
        report={'server_sha256':PIN,'version':'26.4.1','positive_seal_blocks':74,'true_nonseals':5,'server_readback':seen,'shaped_recipes':outputs,'mirror_translation_positive_assemblies':positive,'missing_or_wrong_ingredient_negative':negative,'scope':'Real blocks/registry tags in a new vanilla game world. Actual official shaped codec, CraftingInput, matcher and assembly in a second pinned JVM, using three vanilla result sentinels for future custom IDs. No claim of client UI or physical Crafter automation.'}
        if a.out:a.out.write_text(json.dumps(report,ensure_ascii=False,indent=2)+'\n')
        print(json.dumps(report,ensure_ascii=False))
if __name__=='__main__':main()
