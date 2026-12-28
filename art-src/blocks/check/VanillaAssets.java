import com.google.gson.JsonObject;
import com.mojang.blaze3d.platform.NativeImage;
import javax.imageio.ImageIO;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelDispatcher;
import net.minecraft.client.resources.model.cuboid.CuboidModel;

/** Offline reader test only: these are vanilla client classes, not mod code. */
class VanillaAssets {
    public static void main(String[] args) throws Exception {
        Path assets=Path.of(args[0]);
        int models=0,dispatchers=0;
        try (Stream<Path> paths=Files.walk(assets.resolve("models/block/frost"))) {
            for (Path path:paths.filter(p->p.toString().endsWith(".json")).sorted().toList()) {
                try (Reader reader=Files.newBufferedReader(path)) {
                    var model=CuboidModel.fromStream(reader);
                    if (model.geometry()==null || !Boolean.TRUE.equals(model.ambientOcclusion()) || model.parent()==null)
                        throw new IllegalStateException("Incomplete model: "+path);
                }
                models++;
            }
        }
        try (Stream<Path> paths=Files.list(assets.resolve("blockstates/frost"))) {
            for (Path path:paths.filter(p->p.toString().endsWith(".json")).sorted().toList()) {
                try (Reader reader=Files.newBufferedReader(path)) {
                    var model=BlockStateModelDispatcher.CODEC.parse(JsonOps.INSTANCE,JsonParser.parseReader(reader)).getOrThrow();
                    if (model.simpleModels().isEmpty()) throw new IllegalStateException("No variants: "+path);
                }
                dispatchers++;
            }
        }
        int textures=0, checked=0, hiddenSpec=0;
        try (Stream<Path> paths=Files.list(assets.resolve("textures/block/frost"))) {
            for (Path path:paths.filter(p->p.toString().endsWith(".png")).sorted().toList()) {
                var reference=ImageIO.read(path.toFile());
                try (var stream=Files.newInputStream(path);var pixels=NativeImage.read(stream)) {
                    if (pixels.getWidth()!=16 || pixels.getHeight()!=16) throw new IllegalStateException("Wrong image extent: "+path);
                    for (int y=0;y<16;y++) for (int x=0;x<16;x++) {
                        int argb=pixels.getPixel(x,y);
                        if (argb!=reference.getRGB(x,y)) throw new IllegalStateException("Native RGBA mismatch: "+path+" ("+x+","+y+")");
                        if (path.getFileName().toString().endsWith("_s.png") && argb>>>24==0 && (argb&0xffffff)!=0) hiddenSpec++;
                        checked++;
                    }
                }
                textures++;
            }
        }
        JsonObject out=new JsonObject();out.addProperty("native_pngs",textures);out.addProperty("rgba_pixels_exact",checked);
        out.addProperty("zero_emission_spec_rgb_preserved",hiddenSpec);out.addProperty("models_read_from_stream",models);
        out.addProperty("native_blockstate_dispatchers",dispatchers);
        out.addProperty("world_started",false);out.addProperty("shaderpack_loaded",false);
        System.out.println(out);
    }
}
