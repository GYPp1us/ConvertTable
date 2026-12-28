import com.google.gson.*;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.JsonOps;
import net.minecraft.client.ClientBootstrap;
import net.minecraft.client.particle.ParticleDescription;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelDispatcher;
import net.minecraft.client.renderer.item.ClientItem;
import net.minecraft.client.resources.metadata.gui.GuiMetadataSection;
import net.minecraft.client.resources.model.cuboid.CuboidModel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.SharedConstants;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;

/** Source-mode offline probe, deliberately outside the shipping mod. */
class MergedPackProbe {
    static void require(boolean ok, String msg) { if(!ok) throw new IllegalStateException(msg); }
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); ClientBootstrap.bootstrap();
        Path destination=Path.of(args[0]);
        boolean archive=Files.isRegularFile(destination);
        FileSystem zip=archive?FileSystems.newFileSystem(destination):null;
        Path root=archive?zip.getPath("/"):destination, assets=root.resolve("assets/convert_table");
        int png=0, models=0, states=0, items=0, particles=0, sprites=0, definitions=0, frames=0, fontFiles=0, fontGlyphs=0, fontAdvances=0;
        long pixels=0, alphaMid=0, hiddenMaterial=0;
        var type=PackType.CLIENT_RESOURCES;
        var info=new PackLocationInfo("frost-assembly",Component.literal("Resource audit"),PackSource.DEFAULT,Optional.empty());
        PackResources opened;
        if(archive){
            var supplier=new FilePackResources.FileResourcesSupplier(destination);
            var metadata=net.minecraft.server.packs.repository.Pack.readPackMetadata(info,supplier,net.minecraft.server.packs.metadata.pack.PackFormat.of(104,0),type);
            require(metadata!=null&&metadata.compatibility().isCompatible(),"pack metadata rejected by 26.4.1");
            try(var distribution=supplier.openResources(info,metadata)){opened=distribution.findFirst().orElseThrow();}
        } else opened=new PathPackResources(info,root);
        try(var pack=opened;var all=Files.walk(assets)){
            require(pack.getNamespaces(type).contains("convert_table"),"namespace not registered");
            for(var path:all.filter(Files::isRegularFile).sorted().toList()){
                String file=assets.relativize(path).toString().replace('\\','/');
                var id=Identifier.parse("convert_table:"+file);
                var source=pack.getResource(type,id);
                require(source!=null,"missing from pack: "+id);
                if(file.endsWith(".png")){
                    try(var in=source.get();var image=NativeImage.read(in)){
                        java.awt.image.BufferedImage reference; try(var ref=Files.newInputStream(path)){reference=ImageIO.read(ref);}
                        require(reference.getWidth()==image.getWidth()&&reference.getHeight()==image.getHeight(),"extent "+file);
                        for(int y=0;y<image.getHeight();y++)for(int x=0;x<image.getWidth();x++){
                            int argb=image.getPixel(x,y),alpha=argb>>>24;
                            require(argb==reference.getRGB(x,y),"pixel "+file+" "+x+","+y);
                            if(alpha>0&&alpha<255)alphaMid++;
                            if(file.endsWith("_s.png")&&alpha==0&&(argb&0xffffff)!=0)hiddenMaterial++;
                            pixels++;
                        }
                        png++;
                    }
                } else if(file.endsWith(".json") || file.endsWith(".png.mcmeta")){
                    try(var in=source.get();var reader=new InputStreamReader(in,java.nio.charset.StandardCharsets.UTF_8)){
                        if(file.startsWith("models/")){CuboidModel.fromStream(reader);models++;continue;}
                        JsonElement raw=JsonParser.parseReader(reader);
                        if(file.startsWith("blockstates/")){BlockStateModelDispatcher.CODEC.parse(JsonOps.INSTANCE,raw).getOrThrow();states++;}
                        else if(file.startsWith("items/")){ClientItem.CODEC.parse(JsonOps.INSTANCE,raw).getOrThrow();items++;}
                        else if(file.startsWith("particles/")){frames+=ParticleDescription.fromJson(raw.getAsJsonObject()).getTextures().size();particles++;}
                        else if(file.endsWith(".png.mcmeta")&&raw.getAsJsonObject().has("gui")){GuiMetadataSection.CODEC.parse(JsonOps.INSTANCE,raw.getAsJsonObject().get("gui")).getOrThrow();sprites++;}
                        else if(file.startsWith("font/snowline_")&&file.endsWith(".json")){
                            var manager=new net.minecraft.server.packs.resources.MultiPackResourceManager(type,List.of(pack));
                            var providers=raw.getAsJsonObject().getAsJsonArray("providers");
                            require(providers.size()==3,"font provider count");
                            for(var element:providers){
                                var def=net.minecraft.client.gui.font.providers.GlyphProviderDefinition.MAP_CODEC.codec().parse(JsonOps.INSTANCE,element).getOrThrow();
                                var loader=def.unpack().left();
                                if(loader.isEmpty())continue;
                                try(var glyphs=loader.get().load(manager)){
                                    if(def instanceof net.minecraft.client.gui.font.providers.BitmapProvider.Definition bitmap){
                                        var grid=bitmap.codepointGrid();
                                        var texture=manager.getResource(bitmap.file().withPrefix("textures/")).orElseThrow();
                                        try(var f=texture.open();var img=NativeImage.read(f)){
                                            int size=bitmap.height();require(img.getWidth()==grid[0].length*size && img.getHeight()==grid.length*size,"font dimensions");
                                            int count=0;
                                            for(int y=0;y<grid.length;y++)for(int x=0;x<grid[y].length;x++){
                                                int cp=grid[y][x];if(cp==0)continue;
                                                int right=-1;
                                                for(int yy=0;yy<size;yy++)for(int xx=0;xx<size;xx++)
                                                    if((img.getPixel(x*size+xx,y*size+yy)>>>24)>0)right=Math.max(right,xx);
                                                require(right>=0 && glyphs.getGlyph(cp)!=null,"missing native glyph "+cp);
                                                require(glyphs.getGlyph(cp).info().getAdvance()==right+2,"native glyph advance mismatch "+cp);
                                                count++;fontAdvances++;
                                            }
                                            require(glyphs.getSupportedGlyphs().size()==count,"native glyph coverage");fontGlyphs+=count;
                                        }
                                    }else{
                                        require(glyphs.getGlyph(32)!=null && glyphs.getGlyph(0x3000)!=null,"actual space glyphs");
                                    }
                                }
                            }
                            fontFiles++;
                        }
                        else definitions++;
                    }
                }
            }
            require(pack.getResource(type,Identifier.parse("convert_table:textures/arc_negative_missing.png"))==null,"negative lookup");
        }
        // Read the promised text with the actual client component codecs. These are fixtures,
        // not registrations or proof of the ordinary player's in-game tooltip.
        int titleCount=0, lineCount=0;
        for(var ent:JsonParser.parseString(Files.readString(Path.of(args[1]))).getAsJsonArray()){
            var row=ent.getAsJsonObject();
            var title=net.minecraft.network.chat.ComponentSerialization.CODEC.parse(JsonOps.INSTANCE,row.get("title")).getOrThrow();
            require(title.getString().matches("[A-Za-z ]+") && title.getStyle().getFont() instanceof net.minecraft.network.chat.FontDescription.Resource res && res.id().toString().equals("minecraft:alt"),"rune title "+row.get("id"));
            var lore=net.minecraft.world.item.component.ItemLore.CODEC.parse(JsonOps.INSTANCE,row.get("lore")).getOrThrow();
            var lines=lore.lines();
            require(lines.size()==3 && lines.get(0).getString().contains(" · ") && lines.get(1).getString().isEmpty() && !lines.get(2).getString().isBlank(),"three-part lore "+row.get("id"));
            titleCount++;lineCount+=lines.size();
        }
        require(titleCount==15 && lineCount==45,"presentation count");
        if(zip!=null)zip.close();
        var result=new JsonObject();result.addProperty("source",archive?"FilePackResources":"PathPackResources");if(archive)result.addProperty("archive_compatible",true);result.addProperty("alt_titles_fixture",titleCount);result.addProperty("lore_lines_fixture",lineCount);result.addProperty("game","26.4.1");result.addProperty("verified_namespace","convert_table");
        result.addProperty("models",models);result.addProperty("blockstates",states);result.addProperty("item_dispatches",items);result.addProperty("particle_definitions",particles);result.addProperty("particle_frame_refs",frames);result.addProperty("gui_metadata",sprites);result.addProperty("other_json",definitions);
        result.addProperty("pngs",png);result.addProperty("pixels_exact_argb",pixels);result.addProperty("partial_alpha_pixels",alphaMid);result.addProperty("spec_rgb_preserved_at_zero_alpha",hiddenMaterial);
        result.addProperty("font_provider_files",fontFiles);result.addProperty("bitmap_glyphs_loaded",fontGlyphs);result.addProperty("native_glyph_advances_matched",fontAdvances);result.addProperty("known_missing_lookup_rejected",true);result.addProperty("world_started",false);result.addProperty("shaderpack_loaded",false);
        System.out.println("ARC_RESULT "+result);
    }
}
