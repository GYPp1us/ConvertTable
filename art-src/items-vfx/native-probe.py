#!/usr/bin/env python3
"""Exercise the actual unmodified Minecraft 26.4.1 client asset parsers offline, without running a world.
Requires a lawfully installed 26.4.1 client.jar, its official launcher metadata, Java 25, and local library roots.
The tiny transient source-mode program only invokes Mojang's loaders. It is not mod code.
"""
import argparse,hashlib,json,os,subprocess,tempfile,zipfile
from pathlib import Path
from collections import defaultdict
H=Path(__file__).resolve().parent
P=argparse.ArgumentParser(description=__doc__);P.add_argument('--root',type=Path,default=H.parents[1]);P.add_argument('--client',type=Path,required=True);P.add_argument('--meta',type=Path,required=True);P.add_argument('--jars',nargs='+',type=Path,required=True);P.add_argument('--java',default='java');P.add_argument('--receipt',type=Path);a=P.parse_args()
client=a.client.resolve();meta=json.loads(a.meta.read_text());assert meta['id']=='26.4.1'
def sha(p):return hashlib.sha1(p.read_bytes()).hexdigest()
assert sha(client)==meta['downloads']['client']['sha1']
game=json.loads(zipfile.ZipFile(client).read('version.json'))
assert game['id']==meta['id'] and game['pack_version']['resource_major']==104 and game['pack_version']['resource_minor']==0
jars=defaultdict(list)
for root in a.jars:
    for p in root.resolve().rglob('*.jar'):jars[p.name].append(p)
missing=[];cp=[str(client)];lib=0
for item in meta['libraries']:
    art=item['downloads'].get('artifact',{});name=Path(art.get('path','')).name
    if not name:continue
    hits=[p for p in jars[name] if sha(p)==art['sha1']]
    if hits:cp.append(str(hits[0]));lib+=1
    else:missing.append(name)
source='''import java.nio.file.*; import java.io.*; import java.util.*; import java.util.function.*;
import com.google.gson.*; import com.mojang.serialization.*; import net.minecraft.SharedConstants; import net.minecraft.server.Bootstrap;
import net.minecraft.client.renderer.item.ClientItem; import net.minecraft.client.resources.model.cuboid.CuboidModel;
import net.minecraft.client.resources.metadata.gui.GuiMetadataSection; import net.minecraft.client.particle.ParticleDescription;
class Probe {
 static JsonObject read(Path p) throws Exception {try(var r=Files.newBufferedReader(p)){return JsonParser.parseReader(r).getAsJsonObject();}}
 public static void main(String[] args) throws Exception {
 SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); net.minecraft.client.ClientBootstrap.bootstrap();
 var root=Path.of(args[0]); var assets=root.resolve("src/main/resources/assets/convert_table");
 var models=List.of("quaestio_kytiai","intuitus_oguna","arcanum_valama","quaestio_kytiai_in_hand","intuitus_oguna_in_hand","adventus_faeda","adventus_faeda_body","adventus_faeda_orbit");int m=0,p=0,g=0,d=0;
 for(var id:models) {try(var r=Files.newBufferedReader(assets.resolve("models/item/"+id+".json"))){CuboidModel.fromStream(r); ++m;}}
 var manifest=read(root.resolve("art-src/items-vfx/bindings/vfx.json"));for(var k:manifest.getAsJsonObject("particles").keySet()){var f=read(assets.resolve("particles/"+k+".json")); var frames=ParticleDescription.fromJson(f).getTextures(); if(frames.size()!=manifest.getAsJsonObject("particles").getAsJsonObject(k).get("frames").getAsInt())throw new RuntimeException(k);++p;}
 for(var t:List.of("frame","background")){var meta=read(assets.resolve("textures/gui/sprites/tooltip/frost_silver_"+t+".png.mcmeta"));var style=GuiMetadataSection.CODEC.parse(JsonOps.INSTANCE,meta.get("gui")).getOrThrow(); if(!(style.scaling() instanceof net.minecraft.client.resources.metadata.gui.GuiSpriteScaling.NineSlice))throw new RuntimeException("not nine sliced");++g;}
 for(var id:List.of("quaestio_kytiai","intuitus_oguna","arcanum_valama","adventus_faeda")){var def=read(root.resolve("art-src/items-vfx/bindings/items/"+id+".json"));ClientItem.CODEC.parse(JsonOps.INSTANCE,def).getOrThrow();++d;}
 var parser=new net.minecraft.commands.arguments.item.ItemParser(net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(net.minecraft.core.registries.BuiltInRegistries.REGISTRY));
 for(var id:List.of("quaestio_kytiai","intuitus_oguna","arcanum_valama","adventus_faeda")){
 String spec="minecraft:stick[minecraft:item_model='convert_table:"+id+"',minecraft:tooltip_style='convert_table:frost_silver']";
 var reader=new com.mojang.brigadier.StringReader(spec); var stack=parser.parse(reader).components();
 if(reader.canRead() || !("convert_table:"+id).equals(String.valueOf(stack.get(net.minecraft.core.component.DataComponentMap.EMPTY,net.minecraft.core.component.DataComponents.ITEM_MODEL))) || !"convert_table:frost_silver".equals(String.valueOf(stack.get(net.minecraft.core.component.DataComponentMap.EMPTY,net.minecraft.core.component.DataComponents.TOOLTIP_STYLE)))) throw new RuntimeException(spec);
 }
 System.out.println("VFX_MOJANG_OK "+m+" "+p+" "+g+" "+d+" 4");
 }}
'''
java=str(Path(a.java).resolve()) if '/' in a.java else a.java
with tempfile.TemporaryDirectory() as t:
    t=Path(t);javafile=t/'Probe.java';javafile.write_text(source)
    proc=subprocess.run([java,'-Xmx700m','-Djava.awt.headless=true','--enable-native-access=ALL-UNNAMED','-cp',os.pathsep.join(cp),str(javafile),str(a.root.resolve())],cwd=t,text=True,capture_output=True)
    summary=proc.stdout+'\n'+proc.stderr
    if proc.returncode or 'VFX_MOJANG_OK 8 12 2 4 4' not in summary:raise SystemExit(summary[-6000:])
rec={'game':game['id'],'resource_format':[104,0],'client_sha1':sha(client),'official_libraries_matched':lib,'cuboid_models_parsed':8,'particle_definitions_parsed':12,'nine_slice_codecs':2,'client_item_dispatch_codecs':4,'player_item_specs_read_back':4,'test':'Mojang client loaders, headless; not an in-world playtest'}
print(json.dumps(rec))
if a.receipt:a.receipt.write_text(json.dumps(rec,indent=2)+'\n')
