import com.mojang.blaze3d.platform.NativeImage;
import com.google.gson.JsonObject;
import java.nio.file.*;
import java.util.*;
import javax.imageio.ImageIO;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.*;
import net.minecraft.server.packs.repository.PackSource;

/** Read-only proof using unmodified Minecraft 26.4.1 classes; not shipped as mod code. */
class PackProbe {
    public static void main(String[] args) throws Exception {
        Path root=Path.of(args[0]);
        var info=new PackLocationInfo("folio-frost-ui",Component.literal("Pixel proof"),PackSource.DEFAULT,Optional.empty());
        var prefix="textures/gui/frost/";
        var type=PackType.CLIENT_RESOURCES;
        int files=0,pixels=0,translucent=0;
        try(var pack=new PathPackResources(info,root)){
            if(!pack.getNamespaces(type).contains("convert_table"))throw new AssertionError("pack namespace");
            var ids=new TreeSet<Identifier>();
            pack.listResources(type,"convert_table","textures/gui/frost",(id,supplier)->ids.add(id));
            if(ids.size()!=11)throw new AssertionError("resource list: "+ids);
            for(var id:ids){
                if(!id.getPath().startsWith(prefix))throw new AssertionError("unexpected path "+id);
                var vanilla=pack.getResource(type,id);
                if(vanilla==null)throw new AssertionError(id);
                try(var stream=vanilla.get();var img=NativeImage.read(stream)){
                    var ref=ImageIO.read(root.resolve("assets/convert_table").resolve(id.getPath()).toFile());
                    if(img.getWidth()!=ref.getWidth()||img.getHeight()!=ref.getHeight())throw new AssertionError("extent "+id);
                    for(int y=0;y<img.getHeight();++y)for(int x=0;x<img.getWidth();++x){
                        int argb=img.getPixel(x,y);
                        if(argb!=ref.getRGB(x,y))throw new AssertionError(id+" at "+x+","+y);
                        int a=argb>>>24;
                        if(a>0&&a<255)++translucent;
                        ++pixels;
                    }
                    ++files;
                }
            }
            if(pack.getResource(type,Identifier.parse("convert_table:textures/gui/frost/nonexistent.png"))!=null)
                throw new AssertionError("negative lookup returned a file");
        }
        var j=new JsonObject();j.addProperty("minecraft","26.4.1");j.addProperty("client_sha1","c51ee711a01fe08367403248f57ab6be85b372ac");
        j.addProperty("path_pack_resources",files);j.addProperty("nativeimage_decodes",files);j.addProperty("exact_argb_pixels",pixels);
        j.addProperty("partial_alpha_pixels",translucent);j.addProperty("missing_lookup_rejected",true);j.addProperty("world_started",false);
        System.out.println(j);
    }
}
